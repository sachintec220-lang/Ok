package com.example.data

enum class SmsProvider(
    val id: String,
    val displayName: String,
    val host: String,
    val baseUrl: String,
    val description: String
) {
    RECEIVE_SMS_CC(
        id = "receive_sms_cc",
        displayName = "receive-sms.cc",
        host = "receive-sms.cc",
        baseUrl = "https://receive-sms.cc/",
        description = "Global public inbox pages with fast refresh"
    ),
    RECEIVE_SMSS_COM(
        id = "receive_smss_com",
        displayName = "receive-smss.com",
        host = "receive-smss.com",
        baseUrl = "https://receive-smss.com/",
        description = "Wide range of temporary US, UK, and EU numbers"
    ),
    SMS24_ME(
        id = "sms24_me",
        displayName = "sms24.me",
        host = "sms24.me",
        baseUrl = "https://sms24.me/en/numbers",
        description = "Structured public SMS tables across countries"
    ),
    QUACKR_IO(
        id = "quackr_io",
        displayName = "quackr.io",
        host = "quackr.io",
        baseUrl = "https://quackr.io/temporary-numbers",
        description = "Clean temporary US, UK, and India numbers"
    ),
    SMSONLINE_CLOUD(
        id = "smsonline_cloud",
        displayName = "smsonline.cloud",
        host = "smsonline.cloud",
        baseUrl = "https://smsonline.cloud/free-sms-online",
        description = "Lightweight text-based public SMS receiver"
    );

    companion object {
        fun fromId(id: String?): SmsProvider =
            entries.firstOrNull { it.id == id } ?: RECEIVE_SMSS_COM
    }
}

data class TempNumber(
    val id: String,
    val displayNumber: String,
    val country: String,
    val flagEmoji: String,
    val inboxUrl: String,
    val provider: SmsProvider
)

data class SmsMessage(
    val id: String,
    val sender: String,
    val body: String,
    val timestamp: String,
    val otpCode: String?
)

data class FetchDiagnostics(
    val providerName: String,
    val statusLabel: String,
    val httpCode: Int?,
    val latencyMs: Long,
    val timestampLabel: String,
    val isError: Boolean
)

data class GhostOtpPreferences(
    val selectedProviderId: String = SmsProvider.RECEIVE_SMSS_COM.id,
    val pollIntervalSeconds: Int = 5,
    val autoPollOnSelect: Boolean = true,
    val hapticOnNewOtp: Boolean = true
)

sealed interface SmsResult<out T> {
    data class Success<T>(val data: T, val diagnostics: FetchDiagnostics) : SmsResult<T>
    data class Error(
        val message: String,
        val isBlocked: Boolean = false,
        val diagnostics: FetchDiagnostics
    ) : SmsResult<Nothing>
}
