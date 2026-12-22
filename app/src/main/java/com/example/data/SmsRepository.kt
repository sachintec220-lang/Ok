package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class SmsRepository {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .build()

    private val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    suspend fun fetchNumbers(provider: SmsProvider): SmsResult<List<TempNumber>> =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            val response = executeSafeGet(provider.baseUrl, provider)
            val latency = System.currentTimeMillis() - startMs

            when (response) {
                is HttpFetchOutcome.Failure -> {
                    SmsResult.Error(
                        message = response.message,
                        isBlocked = response.isBlocked,
                        diagnostics = buildDiag(
                            provider = provider,
                            statusLabel = response.shortLabel,
                            httpCode = response.httpCode,
                            latencyMs = latency,
                            isError = true
                        )
                    )
                }

                is HttpFetchOutcome.Success -> {
                    if (SmsHtmlParser.isChallengePage(response.body)) {
                        return@withContext SmsResult.Error(
                            message = "${provider.displayName} returned a browser verification challenge. Try switching to another source.",
                            isBlocked = true,
                            diagnostics = buildDiag(
                                provider = provider,
                                statusLabel = "Challenge blocked",
                                httpCode = response.httpCode,
                                latencyMs = latency,
                                isError = true
                            )
                        )
                    }
                    val numbers = SmsHtmlParser.parseNumbers(response.body, provider)
                    if (numbers.isEmpty()) {
                        SmsResult.Error(
                            message = "No public numbers could be parsed from ${provider.displayName}. The site layout may have changed or blocked automated access.",
                            isBlocked = false,
                            diagnostics = buildDiag(
                                provider = provider,
                                statusLabel = "0 numbers parsed",
                                httpCode = response.httpCode,
                                latencyMs = latency,
                                isError = true
                            )
                        )
                    } else {
                        SmsResult.Success(
                            data = numbers,
                            diagnostics = buildDiag(
                                provider = provider,
                                statusLabel = "${numbers.size} numbers loaded",
                                httpCode = response.httpCode,
                                latencyMs = latency,
                                isError = false
                            )
                        )
                    }
                }
            }
        }

    suspend fun fetchMessages(number: TempNumber): SmsResult<List<SmsMessage>> =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            val safeUrl = SmsHtmlParser.resolveSafeProviderUrl(
                rawHref = number.inboxUrl,
                baseUrl = number.provider.baseUrl,
                provider = number.provider
            )
            if (safeUrl == null) {
                return@withContext SmsResult.Error(
                    message = "Blocked unexpected inbox URL for ${number.provider.displayName}.",
                    isBlocked = true,
                    diagnostics = buildDiag(
                        provider = number.provider,
                        statusLabel = "Invalid URL blocked",
                        httpCode = null,
                        latencyMs = 0,
                        isError = true
                    )
                )
            }

            val response = executeSafeGet(safeUrl, number.provider)
            val latency = System.currentTimeMillis() - startMs

            when (response) {
                is HttpFetchOutcome.Failure -> {
                    SmsResult.Error(
                        message = response.message,
                        isBlocked = response.isBlocked,
                        diagnostics = buildDiag(
                            provider = number.provider,
                            statusLabel = response.shortLabel,
                            httpCode = response.httpCode,
                            latencyMs = latency,
                            isError = true
                        )
                    )
                }

                is HttpFetchOutcome.Success -> {
                    if (SmsHtmlParser.isChallengePage(response.body)) {
                        return@withContext SmsResult.Error(
                            message = "${number.provider.displayName} blocked polling with a verification challenge. Switch sources or open the page in a browser.",
                            isBlocked = true,
                            diagnostics = buildDiag(
                                provider = number.provider,
                                statusLabel = "Challenge blocked",
                                httpCode = response.httpCode,
                                latencyMs = latency,
                                isError = true
                            )
                        )
                    }
                    val messages = SmsHtmlParser.parseMessages(response.body, safeUrl, number.provider)
                    SmsResult.Success(
                        data = messages,
                        diagnostics = buildDiag(
                            provider = number.provider,
                            statusLabel = "${messages.size} messages synced",
                            httpCode = response.httpCode,
                            latencyMs = latency,
                            isError = false
                        )
                    )
                }
            }
        }

    private fun executeSafeGet(initialUrl: String, provider: SmsProvider): HttpFetchOutcome {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) { hop ->
            val request = Request.Builder()
                .url(currentUrl)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Cache-Control", "no-cache")
                .header("Upgrade-Insecure-Requests", "1")
                .header("Sec-Fetch-Dest", "document")
                .header("Sec-Fetch-Mode", "navigate")
                .header("Sec-Fetch-Site", "none")
                .build()

            try {
                client.newCall(request).execute().use { res ->
                    if (res.code in 300..399) {
                        val location = res.header("Location")
                        if (location.isNullOrBlank()) {
                            return HttpFetchOutcome.Failure(
                                message = "${provider.displayName} returned an incomplete redirect.",
                                shortLabel = "HTTP ${res.code}",
                                httpCode = res.code,
                                isBlocked = false
                            )
                        }
                        if (hop == MAX_REDIRECTS) {
                            return HttpFetchOutcome.Failure(
                                message = "Too many redirects from ${provider.displayName}.",
                                shortLabel = "Redirect loop",
                                httpCode = res.code,
                                isBlocked = true
                            )
                        }
                        val nextUrl = SmsHtmlParser.resolveSafeProviderUrl(location, currentUrl, provider)
                            ?: return HttpFetchOutcome.Failure(
                                message = "Redirected outside ${provider.displayName}; request cancelled for safety.",
                                shortLabel = "Unsafe redirect blocked",
                                httpCode = res.code,
                                isBlocked = true
                            )
                        currentUrl = nextUrl
                    } else if (!res.isSuccessful) {
                        val isBlocked = res.code == 403 || res.code == 429 || res.code == 503
                        return HttpFetchOutcome.Failure(
                            message = when (res.code) {
                                403, 503 -> "${provider.displayName} blocked this request (HTTP ${res.code}). Try another source."
                                429 -> "Rate limited by ${provider.displayName} (HTTP 429). Increase poll interval or switch sources."
                                else -> "${provider.displayName} returned HTTP ${res.code}."
                            },
                            shortLabel = "HTTP ${res.code}",
                            httpCode = res.code,
                            isBlocked = isBlocked
                        )
                    } else {
                        val body = readLimitedBody(res.body?.bytes(), MAX_RESPONSE_BYTES)
                        return HttpFetchOutcome.Success(body = body, httpCode = res.code)
                    }
                }
            } catch (e: IOException) {
                return HttpFetchOutcome.Failure(
                    message = "Could not reach ${provider.displayName}: ${e.localizedMessage ?: "network error"}",
                    shortLabel = "Network error",
                    httpCode = null,
                    isBlocked = false
                )
            } catch (_: IllegalArgumentException) {
                return HttpFetchOutcome.Failure(
                    message = "Invalid provider URL for ${provider.displayName}.",
                    shortLabel = "Bad URL",
                    httpCode = null,
                    isBlocked = false
                )
            }
        }
        return HttpFetchOutcome.Failure(
            message = "Too many redirects from ${provider.displayName}.",
            shortLabel = "Redirect loop",
            httpCode = null,
            isBlocked = true
        )
    }

    private fun readLimitedBody(bytes: ByteArray?, maxBytes: Int): String {
        if (bytes == null || bytes.isEmpty()) return ""
        val length = minOf(bytes.size, maxBytes)
        return String(bytes, 0, length, Charsets.UTF_8)
    }

    private fun buildDiag(
        provider: SmsProvider,
        statusLabel: String,
        httpCode: Int?,
        latencyMs: Long,
        isError: Boolean
    ): FetchDiagnostics {
        return FetchDiagnostics(
            providerName = provider.displayName,
            statusLabel = statusLabel,
            httpCode = httpCode,
            latencyMs = latencyMs,
            timestampLabel = timeFormatter.format(Date()),
            isError = isError
        )
    }

    private sealed interface HttpFetchOutcome {
        data class Success(val body: String, val httpCode: Int) : HttpFetchOutcome
        data class Failure(
            val message: String,
            val shortLabel: String,
            val httpCode: Int?,
            val isBlocked: Boolean
        ) : HttpFetchOutcome
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
        private const val MAX_REDIRECTS = 3
    }
}
