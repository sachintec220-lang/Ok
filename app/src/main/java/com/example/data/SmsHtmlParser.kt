package com.example.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.security.MessageDigest

object SmsHtmlParser {

    private val numberPathRegex = Regex(
        """/(?:sms|number|phone|temporary-numbers|free-sms-online|en/numbers)/[a-zA-Z0-9+_-]{5,24}|/\d{7,16}/?"""
    )
    private val phoneDigitsRegex = Regex("""\+?\d[\d\s\-()]{6,18}\d""")
    private val otpKeywordRegex = Regex(
        """(?i)(?:otp|code|pin|passcode|verification|verify|token|secret|password|auth)[^0-9]{0,20}(\d{3}[\s-]\d{3}|\d{4,8})"""
    )
    private val otpFallbackRegex = Regex("""(?<!\d)(\d{4,8})(?!\d)""")
    private val yearLikeRegex = Regex("""^(19|20)\d{2}$""")

    private val countryKeywords = listOf(
        Triple("united states", "United States", "🇺🇸"),
        Triple("usa", "United States", "🇺🇸"),
        Triple("united kingdom", "United Kingdom", "🇬🇧"),
        Triple("uk", "United Kingdom", "🇬🇧"),
        Triple("england", "United Kingdom", "🇬🇧"),
        Triple("canada", "Canada", "🇨🇦"),
        Triple("india", "India", "🇮🇳"),
        Triple("germany", "Germany", "🇩🇪"),
        Triple("france", "France", "🇫🇷"),
        Triple("netherlands", "Netherlands", "🇳🇱"),
        Triple("sweden", "Sweden", "🇸🇪"),
        Triple("finland", "Finland", "🇫🇮"),
        Triple("poland", "Poland", "🇵🇱"),
        Triple("spain", "Spain", "🇪🇸"),
        Triple("italy", "Italy", "🇮🇹"),
        Triple("australia", "Australia", "🇦🇺"),
        Triple("brazil", "Brazil", "🇧🇷"),
        Triple("indonesia", "Indonesia", "🇮🇩"),
        Triple("philippines", "Philippines", "🇵🇭"),
        Triple("russia", "Russia", "🇷🇺"),
        Triple("ukraine", "Ukraine", "🇺🇦"),
        Triple("belgium", "Belgium", "🇧🇪"),
        Triple("denmark", "Denmark", "🇩🇰"),
        Triple("austria", "Austria", "🇦🇹"),
        Triple("switzerland", "Switzerland", "🇨🇭"),
        Triple("portugal", "Portugal", "🇵🇹"),
        Triple("israel", "Israel", "🇮🇱"),
        Triple("malaysia", "Malaysia", "🇲🇾"),
        Triple("mexico", "Mexico", "🇲🇽"),
        Triple("hong kong", "Hong Kong", "🇭🇰"),
        Triple("china", "China", "🇨🇳"),
        Triple("estonia", "Estonia", "🇪🇪"),
        Triple("latvia", "Latvia", "🇱🇻"),
        Triple("lithuania", "Lithuania", "🇱🇹"),
        Triple("romania", "Romania", "🇷🇴"),
        Triple("czech", "Czech Republic", "🇨🇿"),
        Triple("nigeria", "Nigeria", "🇳🇬"),
        Triple("south africa", "South Africa", "🇿🇦"),
        Triple("vietnam", "Vietnam", "🇻🇳"),
        Triple("thailand", "Thailand", "🇹🇭"),
        Triple("singapore", "Singapore", "🇸🇬"),
        Triple("japan", "Japan", "🇯🇵")
    )

    private val prefixCountries = listOf(
        "+1" to ("North America" to "🇺🇸"),
        "+44" to ("United Kingdom" to "🇬🇧"),
        "+91" to ("India" to "🇮🇳"),
        "+49" to ("Germany" to "🇩🇪"),
        "+33" to ("France" to "🇫🇷"),
        "+31" to ("Netherlands" to "🇳🇱"),
        "+46" to ("Sweden" to "🇸🇪"),
        "+358" to ("Finland" to "🇫🇮"),
        "+48" to ("Poland" to "🇵🇱"),
        "+34" to ("Spain" to "🇪🇸"),
        "+39" to ("Italy" to "🇮🇹"),
        "+61" to ("Australia" to "🇦🇺"),
        "+55" to ("Brazil" to "🇧🇷"),
        "+62" to ("Indonesia" to "🇮🇩"),
        "+63" to ("Philippines" to "🇵🇭"),
        "+7" to ("Russia / KZ" to "🇷🇺"),
        "+380" to ("Ukraine" to "🇺🇦"),
        "+32" to ("Belgium" to "🇧🇪"),
        "+45" to ("Denmark" to "🇩🇰"),
        "+43" to ("Austria" to "🇦🇹"),
        "+41" to ("Switzerland" to "🇨🇭"),
        "+351" to ("Portugal" to "🇵🇹"),
        "+972" to ("Israel" to "🇮🇱"),
        "+60" to ("Malaysia" to "🇲🇾"),
        "+52" to ("Mexico" to "🇲🇽"),
        "+852" to ("Hong Kong" to "🇭🇰"),
        "+86" to ("China" to "🇨🇳"),
        "+372" to ("Estonia" to "🇪🇪")
    )

    /**
     * Resolves a relative or absolute href and strictly validates that it uses HTTPS
     * and stays on the allowlisted provider host (or its www subdomain).
     */
    fun resolveSafeProviderUrl(rawHref: String, baseUrl: String, provider: SmsProvider): String? {
        val trimmed = rawHref.trim()
        if (trimmed.isEmpty() ||
            trimmed.startsWith("javascript:", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true) ||
            trimmed.startsWith("file:", ignoreCase = true)
        ) {
            return null
        }
        val base = baseUrl.toHttpUrlOrNull() ?: return null
        val resolved = base.resolve(trimmed) ?: return null
        if (resolved.scheme != "https") return null
        val host = resolved.host.lowercase()
        val allowed = provider.host.lowercase()
        if (host != allowed && host != "www.$allowed") return null
        return resolved.toString()
    }

    fun isChallengePage(html: String): Boolean {
        val lower = html.lowercase()
        return lower.contains("cf-browser-verification") ||
            lower.contains("challenge-platform") ||
            lower.contains("just a moment...") ||
            lower.contains("attention required! | cloudflare")
    }

    fun parseNumbers(html: String, provider: SmsProvider): List<TempNumber> {
        val doc: Document = Jsoup.parse(html, provider.baseUrl)
        val seenUrls = LinkedHashSet<String>()
        val results = ArrayList<TempNumber>()

        val anchors = doc.select("a[href]")
        for (anchor in anchors) {
            val href = anchor.attr("href")
            val safeUrl = resolveSafeProviderUrl(href, provider.baseUrl, provider) ?: continue
            if (safeUrl == provider.baseUrl || safeUrl == "${provider.baseUrl}#") continue

            val path = safeUrl.toHttpUrlOrNull()?.encodedPath ?: continue
            val pathMatches = numberPathRegex.containsMatchIn(path) || path.count { it.isDigit() } >= 8
            if (!pathMatches) continue
            if (!seenUrls.add(safeUrl)) continue

            val extractedNumber = extractPhoneNumber(anchor, path) ?: continue
            val normalizedNumber = normalizePhoneDisplay(extractedNumber)
            val ownContext = buildString {
                append(anchor.text()).append(' ')
                append(anchor.attr("title")).append(' ')
                append(path.replace('-', ' ').replace('/', ' '))
            }
            val (country, flag) = detectCountry(
                primaryContext = ownContext,
                fallbackContext = anchor.parent()?.text()?.take(60).orEmpty(),
                normalizedNumber = normalizedNumber
            )
            results.add(
                TempNumber(
                    id = stableId(safeUrl),
                    displayNumber = normalizedNumber,
                    country = country,
                    flagEmoji = flag,
                    inboxUrl = safeUrl,
                    provider = provider
                )
            )
            if (results.size >= 80) break
        }
        return results
    }

    fun parseMessages(html: String, sourceUrl: String, provider: SmsProvider): List<SmsMessage> {
        val doc: Document = Jsoup.parse(html, sourceUrl)
        val parsed = ArrayList<SmsMessage>()
        val seenSignatures = HashSet<String>()

        // Strategy 1: Structured message rows / cards used across receive-sms sites
        val rowSelectors = listOf(
            "div.row.message_details",
            "div.row.border-bottom",
            "div.table-panel > div.row",
            "div.callout",
            "div.list-group-item",
            "div.message-row",
            "article",
            "div.sms-box"
        )
        for (selector in rowSelectors) {
            val elements = doc.select(selector)
            if (elements.isEmpty()) continue
            for (el in elements) {
                val msg = extractMessageFromElement(el) ?: continue
                val signature = "${msg.sender}|${msg.body}|${msg.timestamp}"
                if (seenSignatures.add(signature)) {
                    parsed.add(msg)
                }
            }
            if (parsed.isNotEmpty()) break
        }

        // Strategy 2: Classic HTML tables (tr/td)
        if (parsed.isEmpty()) {
            val rows = doc.select("table tr")
            for (row in rows) {
                val cells = row.select("td")
                if (cells.size < 2) continue
                val texts = cells.map { it.text().trim() }.filter { it.isNotEmpty() }
                if (texts.size < 2) continue

                val rawSender = texts[0]
                val body = texts.maxByOrNull { it.length }?.takeIf { it.length >= 6 } ?: continue
                if (looksLikeHeaderRow(rawSender, body)) continue
                val sender = cleanSender(rawSender)
                if (body == sender && texts.size >= 3) continue
                val timestamp = texts.lastOrNull { it != body && it != rawSender && it != sender }
                    ?: if (texts.size >= 3) texts[2] else ""

                val msg = buildMessage(sender, body, timestamp)
                val signature = "${msg.sender}|${msg.body}|${msg.timestamp}"
                if (seenSignatures.add(signature)) {
                    parsed.add(msg)
                }
            }
        }

        // Strategy 3: Definition lists (<dl><dt>sender/time</dt><dd>message</dd></dl>)
        if (parsed.isEmpty()) {
            val dls = doc.select("dl")
            for (dl in dls) {
                val children = dl.children()
                var lastSender = ""
                var lastTime = ""
                for (child in children) {
                    when (child.tagName().lowercase()) {
                        "dt" -> {
                            val raw = child.text().trim()
                            lastSender = cleanSender(raw.substringBefore("•").substringBefore("|").trim())
                            lastTime = child.selectFirst("span, small, time")?.text()?.trim().orEmpty()
                        }
                        "dd" -> {
                            val body = child.text().trim()
                            if (body.length < 6) continue
                            val msg = buildMessage(lastSender, body.take(480), lastTime.take(40))
                            val signature = "${msg.sender}|${msg.body}|${msg.timestamp}"
                            if (seenSignatures.add(signature)) {
                                parsed.add(msg)
                            }
                        }
                    }
                }
            }
        }

        // Strategy 4: Generic fallback for pages using .sender / .msg / .time classes
        if (parsed.isEmpty()) {
            val containers = doc.select(".table, .msg-item, .sms-item, .messages > div")
            for (box in containers) {
                val sender = box.select(".sender, .from, .wrp-from").text().trim()
                val body = box.select(".msg, .message, .text, .content, .body").text().trim()
                val time = box.select(".time, .date, .ago").text().trim()
                if (body.length < 6) continue
                val msg = buildMessage(cleanSender(sender), body, time)
                val signature = "${msg.sender}|${msg.body}|${msg.timestamp}"
                if (seenSignatures.add(signature)) {
                    parsed.add(msg)
                }
            }
        }

        return parsed.take(60)
    }

    fun extractOtpCode(text: String): String? {
        val keywordMatch = otpKeywordRegex.find(text)
        if (keywordMatch != null) {
            return keywordMatch.groupValues[1].replace(Regex("""[\s-]"""), "")
        }

        val candidates = otpFallbackRegex.findAll(text)
            .map { it.groupValues[1] }
            .filterNot { candidate ->
                candidate.length == 4 && yearLikeRegex.matches(candidate)
            }
            .toList()

        return candidates.firstOrNull { it.length in 5..6 }
            ?: candidates.firstOrNull { it.length == 4 }
            ?: candidates.firstOrNull()
    }

    private fun extractMessageFromElement(el: Element): SmsMessage? {
        val senderRaw = el.selectFirst(
            ".wrp-from, .from, .sender, .msender, .mobile_hide.col-md-3, a[href*='/sender/']"
        )?.text()?.trim().orEmpty()
        val timeRaw = el.selectFirst(
            ".wrp-time, .time, .date, .mtime, .ago, span.text-muted"
        )?.text()?.trim().orEmpty()
        val bodyRaw = el.selectFirst(
            ".wrp-msg, .msg, .message, .mmsg, .msgt, .col-md-6, p"
        )?.text()?.trim().orEmpty()

        val fullText = el.text().trim()
        val body = when {
            bodyRaw.length >= 6 -> bodyRaw
            fullText.length in 10..500 -> fullText
            else -> return null
        }

        if (looksLikeHeaderRow(senderRaw, body)) return null
        val sender = cleanSender(senderRaw)
        val cleanedTime = timeRaw.take(40)
        return buildMessage(sender, body.take(480), cleanedTime)
    }

    private fun buildMessage(sender: String, body: String, timestamp: String): SmsMessage {
        val cleanBody = body.replace(Regex("""\s+"""), " ").trim()
        val cleanTime = timestamp.replace(Regex("""\s+"""), " ").trim()
        val otp = extractOtpCode(cleanBody)
        return SmsMessage(
            id = stableId("$sender|$cleanBody|$cleanTime"),
            sender = sender.ifBlank { "SMS Service" },
            body = cleanBody,
            timestamp = cleanTime,
            otpCode = otp
        )
    }

    private fun looksLikeHeaderRow(sender: String, body: String): Boolean {
        val s = sender.lowercase()
        val b = body.lowercase()
        return (s == "from" || s == "sender") && (b.startsWith("message") || b.startsWith("sms"))
    }

    private fun cleanSender(raw: String): String {
        val cleaned = raw
            .replace(Regex("""(?i)^from\s*:?\s*"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return cleaned.take(32)
    }

    private fun extractPhoneNumber(anchor: Element, path: String): String? {
        val candidates = listOf(
            anchor.text(),
            anchor.attr("title"),
            anchor.parent()?.text().orEmpty().take(60),
            path.substringAfterLast('/').replace('-', ' ')
        )
        for (text in candidates) {
            val match = phoneDigitsRegex.find(text)?.value?.trim()
            if (match != null) {
                val digitCount = match.count { it.isDigit() }
                if (digitCount in 7..15) return match
            }
        }
        val pathDigits = path.filter { it.isDigit() }
        return if (pathDigits.length in 7..15) "+$pathDigits" else null
    }

    private fun normalizePhoneDisplay(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (raw.trim().startsWith("+")) {
            raw.replace(Regex("""\s+"""), " ").trim()
        } else {
            "+$digits"
        }
    }

    private fun detectCountry(
        primaryContext: String,
        fallbackContext: String,
        normalizedNumber: String
    ): Pair<String, String> {
        val primaryLower = primaryContext.lowercase()
        for ((keyword, country, flag) in countryKeywords) {
            if (primaryLower.contains(keyword)) return country to flag
        }
        val digitsOnly = normalizedNumber.replace(Regex("""[^\d+]"""), "")
        for ((prefix, info) in prefixCountries.sortedByDescending { it.first.length }) {
            if (digitsOnly.startsWith(prefix)) return info
        }
        val fallbackLower = fallbackContext.lowercase()
        if (fallbackLower.length <= 60) {
            for ((keyword, country, flag) in countryKeywords) {
                if (fallbackLower.contains(keyword)) return country to flag
            }
        }
        return "Public" to "🌐"
    }

    private fun stableId(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
