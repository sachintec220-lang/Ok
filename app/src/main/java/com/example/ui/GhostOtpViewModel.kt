package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FetchDiagnostics
import com.example.data.GhostOtpPreferences
import com.example.data.PreferencesManager
import com.example.data.SmsMessage
import com.example.data.SmsProvider
import com.example.data.SmsRepository
import com.example.data.SmsResult
import com.example.data.TempNumber
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class InboxFilter {
    ALL,
    OTP_ONLY
}

enum class PollingStatus {
    IDLE,
    FETCHING_NUMBER,
    LIVE,
    REFRESHING,
    PAUSED,
    ERROR
}

data class GhostOtpUiState(
    val preferences: GhostOtpPreferences = GhostOtpPreferences(),
    val selectedProvider: SmsProvider = SmsProvider.RECEIVE_SMSS_COM,
    val availableNumbers: List<TempNumber> = emptyList(),
    val activeNumber: TempNumber? = null,
    val messages: List<SmsMessage> = emptyList(),
    val inboxFilter: InboxFilter = InboxFilter.ALL,
    val searchQuery: String = "",
    val selectedCountry: String = "All",
    val pollingStatus: PollingStatus = PollingStatus.IDLE,
    val secondsUntilNextPoll: Int = 5,
    val isPollingEnabled: Boolean = true,
    val isLoadingNumbers: Boolean = false,
    val isRefreshingMessages: Boolean = false,
    val errorMessage: String? = null,
    val errorIsBlocked: Boolean = false,
    val lastSyncedLabel: String? = null,
    val diagnostics: FetchDiagnostics? = null
) {
    val displayedMessages: List<SmsMessage>
        get() = when (inboxFilter) {
            InboxFilter.ALL -> messages
            InboxFilter.OTP_ONLY -> messages.filter { it.otpCode != null }
        }

    val otpCount: Int
        get() = messages.count { it.otpCode != null }

    val availableCountries: List<String>
        get() = listOf("All") + availableNumbers
            .map { it.country }
            .distinct()
            .sorted()

    val filteredNumbers: List<TempNumber>
        get() = availableNumbers.filter { num ->
            val countryMatch = selectedCountry == "All" || num.country == selectedCountry
            val query = searchQuery.trim().lowercase()
            val queryMatch = query.isEmpty() ||
                num.displayNumber.lowercase().contains(query) ||
                num.country.lowercase().contains(query)
            countryMatch && queryMatch
        }
}

sealed interface GhostOtpEvent {
    data class ShowMessage(val text: String) : GhostOtpEvent
    data object NewOtpArrived : GhostOtpEvent
    data object NavigateToInbox : GhostOtpEvent
}

class GhostOtpViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SmsRepository()
    private val preferencesManager = PreferencesManager(application.applicationContext)

    private val _uiState = MutableStateFlow(GhostOtpUiState())
    val uiState: StateFlow<GhostOtpUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<GhostOtpEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<GhostOtpEvent> = _events.asSharedFlow()

    private var pollingJob: Job? = null
    private val knownMessageIds = HashSet<String>()
    private var lastPickedNumberId: String? = null

    init {
        viewModelScope.launch {
            preferencesManager.preferencesFlow.collect { prefs ->
                val provider = SmsProvider.fromId(prefs.selectedProviderId)
                _uiState.update { state ->
                    state.copy(
                        preferences = prefs,
                        selectedProvider = provider,
                        secondsUntilNextPoll = if (state.pollingStatus == PollingStatus.IDLE) {
                            prefs.pollIntervalSeconds
                        } else {
                            state.secondsUntilNextPoll.coerceAtMost(prefs.pollIntervalSeconds)
                        }
                    )
                }
            }
        }
    }

    fun generateNewNumber() {
        val state = _uiState.value
        val provider = state.selectedProvider
        val cachedForProvider = state.availableNumbers.filter { it.provider == provider }

        if (cachedForProvider.size > 1) {
            val candidates = cachedForProvider.filterNot { it.id == lastPickedNumberId }
            val next = candidates.randomOrNull() ?: cachedForProvider.first()
            selectNumber(next, navigateToInbox = false)
            return
        }

        viewModelScope.launch {
            stopPollingLoop()
            _uiState.update {
                it.copy(
                    isLoadingNumbers = true,
                    pollingStatus = PollingStatus.FETCHING_NUMBER,
                    errorMessage = null,
                    errorIsBlocked = false
                )
            }
            val candidates = orderedProviders(provider)
            var lastError: SmsResult.Error? = null

            for ((index, candidateProvider) in candidates.withIndex()) {
                when (val result = repository.fetchNumbers(candidateProvider)) {
                    is SmsResult.Success -> {
                        val numbers = result.data
                        val pool = numbers.filterNot { it.id == lastPickedNumberId }
                        val picked = pool.randomOrNull() ?: numbers.first()
                        if (index > 0) {
                            preferencesManager.setProvider(candidateProvider)
                            _events.tryEmit(
                                GhostOtpEvent.ShowMessage(
                                    "Switched to ${candidateProvider.displayName} (${provider.displayName} was unavailable)"
                                )
                            )
                        }
                        _uiState.update {
                            it.copy(
                                selectedProvider = candidateProvider,
                                availableNumbers = numbers,
                                selectedCountry = "All",
                                isLoadingNumbers = false,
                                diagnostics = result.diagnostics
                            )
                        }
                        selectNumber(picked, navigateToInbox = false)
                        return@launch
                    }

                    is SmsResult.Error -> {
                        lastError = result
                    }
                }
            }

            _uiState.update {
                it.copy(
                    isLoadingNumbers = false,
                    pollingStatus = PollingStatus.ERROR,
                    errorMessage = lastError?.message
                        ?: "All public SMS sources are currently blocked or unreachable.",
                    errorIsBlocked = lastError?.isBlocked ?: true,
                    diagnostics = lastError?.diagnostics
                )
            }
        }
    }

    fun loadAvailableNumbers() {
        val provider = _uiState.value.selectedProvider
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingNumbers = true,
                    errorMessage = null,
                    errorIsBlocked = false
                )
            }
            val candidates = orderedProviders(provider)
            var lastError: SmsResult.Error? = null

            for ((index, candidateProvider) in candidates.withIndex()) {
                when (val result = repository.fetchNumbers(candidateProvider)) {
                    is SmsResult.Success -> {
                        if (index > 0) {
                            preferencesManager.setProvider(candidateProvider)
                            _events.tryEmit(
                                GhostOtpEvent.ShowMessage(
                                    "Loaded from ${candidateProvider.displayName} (${provider.displayName} was unavailable)"
                                )
                            )
                        }
                        _uiState.update {
                            it.copy(
                                selectedProvider = candidateProvider,
                                availableNumbers = result.data,
                                selectedCountry = "All",
                                isLoadingNumbers = false,
                                diagnostics = result.diagnostics
                            )
                        }
                        return@launch
                    }

                    is SmsResult.Error -> {
                        lastError = result
                    }
                }
            }

            _uiState.update {
                it.copy(
                    isLoadingNumbers = false,
                    errorMessage = lastError?.message
                        ?: "All public SMS sources are currently blocked or unreachable.",
                    errorIsBlocked = lastError?.isBlocked ?: true,
                    diagnostics = lastError?.diagnostics
                )
            }
        }
    }

    private fun orderedProviders(preferred: SmsProvider): List<SmsProvider> =
        listOf(preferred) + SmsProvider.entries.filterNot { it == preferred }

    fun selectNumber(number: TempNumber, navigateToInbox: Boolean = true) {
        stopPollingLoop()
        knownMessageIds.clear()
        lastPickedNumberId = number.id
        val autoPoll = _uiState.value.preferences.autoPollOnSelect
        val interval = _uiState.value.preferences.pollIntervalSeconds

        _uiState.update {
            it.copy(
                activeNumber = number,
                messages = emptyList(),
                errorMessage = null,
                errorIsBlocked = false,
                isPollingEnabled = autoPoll,
                secondsUntilNextPoll = interval,
                pollingStatus = if (autoPoll) PollingStatus.REFRESHING else PollingStatus.PAUSED
            )
        }

        if (navigateToInbox) {
            _events.tryEmit(GhostOtpEvent.NavigateToInbox)
        }

        viewModelScope.launch {
            fetchMessagesOnce(number, isInitial = true)
            if (_uiState.value.isPollingEnabled) {
                startPollingLoop()
            }
        }
    }

    fun refreshInboxNow() {
        val active = _uiState.value.activeNumber
        if (active == null) {
            generateNewNumber()
            return
        }
        viewModelScope.launch {
            fetchMessagesOnce(active, isInitial = false)
            if (_uiState.value.isPollingEnabled) {
                _uiState.update {
                    it.copy(secondsUntilNextPoll = it.preferences.pollIntervalSeconds)
                }
            }
        }
    }

    fun togglePolling() {
        val current = _uiState.value
        if (current.activeNumber == null) return
        val newEnabled = !current.isPollingEnabled
        _uiState.update {
            it.copy(
                isPollingEnabled = newEnabled,
                pollingStatus = if (newEnabled) PollingStatus.LIVE else PollingStatus.PAUSED,
                secondsUntilNextPoll = it.preferences.pollIntervalSeconds
            )
        }
        if (newEnabled) {
            startPollingLoop()
        } else {
            stopPollingLoop()
        }
    }

    fun setInboxFilter(filter: InboxFilter) {
        _uiState.update { it.copy(inboxFilter = filter) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectCountry(country: String) {
        _uiState.update { it.copy(selectedCountry = country) }
    }

    fun selectProvider(provider: SmsProvider) {
        viewModelScope.launch {
            stopPollingLoop()
            preferencesManager.setProvider(provider)
            _uiState.update {
                it.copy(
                    selectedProvider = provider,
                    availableNumbers = emptyList(),
                    selectedCountry = "All",
                    searchQuery = "",
                    errorMessage = null,
                    errorIsBlocked = false
                )
            }
            _events.tryEmit(GhostOtpEvent.ShowMessage("Switched source to ${provider.displayName}"))
            loadAvailableNumbers()
        }
    }

    fun cycleNextProvider() {
        val entries = SmsProvider.entries
        val currentIndex = entries.indexOf(_uiState.value.selectedProvider)
        val next = entries[(currentIndex + 1) % entries.size]
        selectProvider(next)
    }

    fun setPollInterval(seconds: Int) {
        viewModelScope.launch {
            preferencesManager.setPollInterval(seconds)
            _uiState.update {
                it.copy(secondsUntilNextPoll = seconds.coerceAtMost(it.secondsUntilNextPoll).coerceAtLeast(1))
            }
        }
    }

    fun setAutoPollOnSelect(enabled: Boolean) {
        viewModelScope.launch {
            preferencesManager.setAutoPollOnSelect(enabled)
        }
    }

    fun setHapticOnNewOtp(enabled: Boolean) {
        viewModelScope.launch {
            preferencesManager.setHapticOnNewOtp(enabled)
        }
    }

    fun notifyMessage(text: String) {
        _events.tryEmit(GhostOtpEvent.ShowMessage(text))
    }

    fun onAppPaused() {
        stopPollingLoop()
    }

    fun onAppResumed() {
        val state = _uiState.value
        if (state.activeNumber != null && state.isPollingEnabled && pollingJob == null) {
            startPollingLoop()
        }
    }

    private fun startPollingLoop() {
        stopPollingLoop()
        pollingJob = viewModelScope.launch {
            while (isActive) {
                val active = _uiState.value.activeNumber ?: break
                if (!_uiState.value.isPollingEnabled) break

                val interval = _uiState.value.preferences.pollIntervalSeconds
                for (remaining in interval downTo 1) {
                    if (!isActive || !_uiState.value.isPollingEnabled) return@launch
                    _uiState.update {
                        it.copy(
                            secondsUntilNextPoll = remaining,
                            pollingStatus = if (it.isRefreshingMessages) {
                                PollingStatus.REFRESHING
                            } else if (it.errorMessage != null) {
                                PollingStatus.ERROR
                            } else {
                                PollingStatus.LIVE
                            }
                        )
                    }
                    delay(1000L)
                }

                if (isActive && _uiState.value.isPollingEnabled) {
                    fetchMessagesOnce(active, isInitial = false)
                }
            }
        }
    }

    private suspend fun fetchMessagesOnce(number: TempNumber, isInitial: Boolean) {
        _uiState.update {
            it.copy(
                isRefreshingMessages = true,
                pollingStatus = PollingStatus.REFRESHING
            )
        }
        when (val result = repository.fetchMessages(number)) {
            is SmsResult.Success -> {
                if (_uiState.value.activeNumber?.id != number.id) return
                val freshMessages = result.data
                var foundNewOtp = false
                if (!isInitial) {
                    for (msg in freshMessages) {
                        if (knownMessageIds.add(msg.id) && msg.otpCode != null) {
                            foundNewOtp = true
                        }
                    }
                } else {
                    freshMessages.forEach { knownMessageIds.add(it.id) }
                }

                _uiState.update {
                    it.copy(
                        messages = freshMessages,
                        isRefreshingMessages = false,
                        errorMessage = null,
                        errorIsBlocked = false,
                        lastSyncedLabel = result.diagnostics.timestampLabel,
                        diagnostics = result.diagnostics,
                        pollingStatus = if (it.isPollingEnabled) PollingStatus.LIVE else PollingStatus.PAUSED
                    )
                }

                if (foundNewOtp && _uiState.value.preferences.hapticOnNewOtp) {
                    _events.tryEmit(GhostOtpEvent.NewOtpArrived)
                }
            }

            is SmsResult.Error -> {
                if (_uiState.value.activeNumber?.id != number.id) return
                _uiState.update {
                    it.copy(
                        isRefreshingMessages = false,
                        errorMessage = result.message,
                        errorIsBlocked = result.isBlocked,
                        diagnostics = result.diagnostics,
                        pollingStatus = PollingStatus.ERROR
                    )
                }
            }
        }
    }

    private fun stopPollingLoop() {
        pollingJob?.cancel()
        pollingJob = null
    }

    override fun onCleared() {
        stopPollingLoop()
        super.onCleared()
    }
}
