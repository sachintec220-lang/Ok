package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.TempNumber
import com.example.ui.GhostOtpUiState
import com.example.ui.InboxFilter
import com.example.ui.components.ActiveNumberHeroCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LiveStatusPill
import com.example.ui.components.PublicNoticeStrip
import com.example.ui.components.SmsMessageCard

@Composable
fun InboxScreen(
    uiState: GhostOtpUiState,
    onGenerateNewNumber: () -> Unit,
    onCopyNumber: (String) -> Unit,
    onCopyOtp: (String) -> Unit,
    onCopyBody: (String) -> Unit,
    onTogglePolling: () -> Unit,
    onRefreshNow: () -> Unit,
    onFilterChange: (InboxFilter) -> Unit,
    onBrowseNumbers: () -> Unit,
    onSwitchSource: () -> Unit,
    onOpenPage: (TempNumber) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val messages = uiState.displayedMessages

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_ghostotp_badge),
                            contentDescription = stringResource(R.string.app_name),
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                color = colorScheme.onBackground
                            )
                            Text(
                                text = stringResource(R.string.brand_subtitle),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    LiveStatusPill(
                        status = uiState.pollingStatus,
                        secondsRemaining = uiState.secondsUntilNextPoll
                    )
                }
            }

            item(key = "hero_card") {
                ActiveNumberHeroCard(
                    activeNumber = uiState.activeNumber,
                    providerName = uiState.selectedProvider.displayName,
                    isLoading = uiState.isLoadingNumbers && uiState.activeNumber == null,
                    secondsRemaining = uiState.secondsUntilNextPoll,
                    pollIntervalSeconds = uiState.preferences.pollIntervalSeconds,
                    isPollingActive = uiState.activeNumber != null && uiState.isPollingEnabled,
                    onCopyNumber = onCopyNumber,
                    onOpenPage = onOpenPage
                )
            }

            item(key = "primary_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onGenerateNewNumber,
                        enabled = !uiState.isLoadingNumbers,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 54.dp)
                            .testTag("get_new_number_button"),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.secondary,
                            contentColor = colorScheme.onSecondary,
                            disabledContainerColor = colorScheme.secondary.copy(alpha = 0.5f),
                            disabledContentColor = colorScheme.onSecondary.copy(alpha = 0.8f)
                        )
                    ) {
                        if (uiState.isLoadingNumbers) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = colorScheme.onSecondary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_finding_number),
                                style = MaterialTheme.typography.labelLarge
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_get_new_number),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onBrowseNumbers,
                        modifier = Modifier
                            .heightIn(min = 54.dp)
                            .testTag("browse_numbers_button"),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, colorScheme.outline),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = colorScheme.onSurface
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dialpad,
                            contentDescription = stringResource(R.string.action_browse_numbers),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (uiState.errorMessage != null) {
                item(key = "error_banner") {
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        ErrorBanner(
                            message = uiState.errorMessage,
                            showSwitchSource = true,
                            onRetry = onRefreshNow,
                            onSwitchSource = onSwitchSource
                        )
                    }
                }
            }

            item(key = "notice") {
                PublicNoticeStrip(text = stringResource(R.string.public_warning_banner))
            }

            item(key = "inbox_toolbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.section_incoming_otps),
                            style = MaterialTheme.typography.titleMedium,
                            color = colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (uiState.otpCount > 0) {
                                colorScheme.primaryContainer
                            } else {
                                colorScheme.surfaceVariant
                            }
                        ) {
                            Text(
                                text = "${uiState.messages.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (uiState.otpCount > 0) {
                                    colorScheme.primary
                                } else {
                                    colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (uiState.activeNumber != null) {
                            IconButton(
                                onClick = onTogglePolling,
                                modifier = Modifier.testTag("toggle_poll_button")
                            ) {
                                Icon(
                                    imageVector = if (uiState.isPollingEnabled) {
                                        Icons.Rounded.Pause
                                    } else {
                                        Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = if (uiState.isPollingEnabled) {
                                        stringResource(R.string.action_pause_poll)
                                    } else {
                                        stringResource(R.string.action_resume_poll)
                                    },
                                    tint = if (uiState.isPollingEnabled) {
                                        colorScheme.primary
                                    } else {
                                        colorScheme.tertiary
                                    },
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = onRefreshNow,
                                modifier = Modifier.testTag("refresh_inbox_button")
                            ) {
                                if (uiState.isRefreshingMessages) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = colorScheme.primary
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.action_refresh),
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (uiState.messages.isNotEmpty()) {
                item(key = "filter_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = uiState.inboxFilter == InboxFilter.ALL,
                            onClick = { onFilterChange(InboxFilter.ALL) },
                            label = {
                                Text(
                                    text = "${stringResource(R.string.filter_all)} (${uiState.messages.size})",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colorScheme.primaryContainer,
                                selectedLabelColor = colorScheme.primary
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("filter_all_chip")
                        )
                        FilterChip(
                            selected = uiState.inboxFilter == InboxFilter.OTP_ONLY,
                            onClick = { onFilterChange(InboxFilter.OTP_ONLY) },
                            label = {
                                Text(
                                    text = "${stringResource(R.string.filter_otp_only)} (${uiState.otpCount})",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colorScheme.primaryContainer,
                                selectedLabelColor = colorScheme.primary
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("filter_otp_chip")
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        if (uiState.lastSyncedLabel != null) {
                            Text(
                                text = stringResource(R.string.last_synced_format, uiState.lastSyncedLabel),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (messages.isEmpty()) {
                item(key = "empty_state") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp, horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_radar_empty),
                            contentDescription = stringResource(R.string.empty_inbox_title),
                            modifier = Modifier
                                .size(156.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Text(
                            text = if (uiState.messages.isNotEmpty() && uiState.inboxFilter == InboxFilter.OTP_ONLY) {
                                stringResource(R.string.empty_filtered_title)
                            } else {
                                stringResource(R.string.empty_inbox_title)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (uiState.messages.isNotEmpty() && uiState.inboxFilter == InboxFilter.OTP_ONLY) {
                                stringResource(R.string.empty_filtered_subtitle)
                            } else {
                                stringResource(
                                    R.string.empty_inbox_subtitle,
                                    uiState.preferences.pollIntervalSeconds
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                items(items = messages, key = { it.id }) { msg ->
                    SmsMessageCard(
                        message = msg,
                        onCopyOtp = onCopyOtp,
                        onCopyBody = onCopyBody
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}
