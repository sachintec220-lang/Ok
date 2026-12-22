package com.example

import com.example.data.SmsHtmlParser
import com.example.data.SmsProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsHtmlParserTest {

    @Test
    fun extractOtpCode_keywordAndHyphenFormats() {
        assertEquals("482910", SmsHtmlParser.extractOtpCode("Your verification code is 482910. Do not share."))
        assertEquals("731904", SmsHtmlParser.extractOtpCode("Use OTP 731-904 to sign in."))
        assertEquals("5512", SmsHtmlParser.extractOtpCode("Security PIN: 5512"))
        assertEquals("902418", SmsHtmlParser.extractOtpCode("Your login token is 902 418"))
    }

    @Test
    fun extractOtpCode_ignoresPlainYearOnly() {
        assertNull(SmsHtmlParser.extractOtpCode("Welcome to our newsletter for 2026!"))
    }

    @Test
    fun resolveSafeProviderUrl_blocksUnsafeSchemesAndHosts() {
        val provider = SmsProvider.RECEIVE_SMS_CC
        assertEquals(
            "https://receive-sms.cc/US-Phone-Number/12025550199",
            SmsHtmlParser.resolveSafeProviderUrl(
                "/US-Phone-Number/12025550199",
                provider.baseUrl,
                provider
            )
        )
        assertNull(SmsHtmlParser.resolveSafeProviderUrl("javascript:alert(1)", provider.baseUrl, provider))
        assertNull(SmsHtmlParser.resolveSafeProviderUrl("http://receive-sms.cc/12345678", provider.baseUrl, provider))
        assertNull(SmsHtmlParser.resolveSafeProviderUrl("https://evil.example.com/12345678", provider.baseUrl, provider))
    }

    @Test
    fun parseNumbers_extractsValidLinks() {
        val html = """
            <html><body>
              <a href="/US-Phone-Number/12025550199">United States +1 202 555 0199</a>
              <a href="/UK-Phone-Number/447700900123">United Kingdom +44 7700 900123</a>
              <a href="https://other-site.com/1234567890">Ignored</a>
            </body></html>
        """.trimIndent()
        val numbers = SmsHtmlParser.parseNumbers(html, SmsProvider.RECEIVE_SMS_CC)
        assertEquals(2, numbers.size)
        assertEquals("United States", numbers[0].country)
        assertEquals("United Kingdom", numbers[1].country)
    }

    @Test
    fun parseMessages_extractsTableRowsAndOtp() {
        val html = """
            <html><body>
              <table>
                <tr><td>From</td><td>Message</td><td>Time</td></tr>
                <tr><td>VerifyApp</td><td>Your OTP code is 614820. Expires in 5 min.</td><td>1 min ago</td></tr>
              </table>
            </body></html>
        """.trimIndent()
        val msgs = SmsHtmlParser.parseMessages(
            html,
            "https://receive-sms.cc/US-Phone-Number/12025550199",
            SmsProvider.RECEIVE_SMS_CC
        )
        assertEquals(1, msgs.size)
        assertEquals("VerifyApp", msgs[0].sender)
        assertEquals("614820", msgs[0].otpCode)
        assertNotNull(msgs[0].timestamp)
        assertFalse(SmsHtmlParser.isChallengePage(html))
        assertTrue(SmsHtmlParser.isChallengePage("<html><title>Just a moment...</title></html>"))
    }

    @Test
    fun parseMessages_extractsDefinitionListRows() {
        val html = """
            <html><body>
              <dl>
                <dt>AuthApp • <span>2 min ago</span></dt>
                <dd>Your sign-in verification code is 519204</dd>
              </dl>
            </body></html>
        """.trimIndent()
        val msgs = SmsHtmlParser.parseMessages(
            html,
            "https://sms24.me/en/numbers/12025550199",
            SmsProvider.SMS24_ME
        )
        assertEquals(1, msgs.size)
        assertEquals("519204", msgs[0].otpCode)
    }

    @Test
    fun parseMessages_extractsMessageDetailsRows() {
        val html = """
            <html><body>
              <div class="row message_details">
                <div class="col-md-3 wrp-from">ServiceX</div>
                <div class="col-md-6 wrp-msg">Use code 884-120 to verify</div>
                <div class="col-md-3 wrp-time">Just now</div>
              </div>
            </body></html>
        """.trimIndent()
        val msgs = SmsHtmlParser.parseMessages(
            html,
            "https://receive-smss.com/sms/12025550199",
            SmsProvider.RECEIVE_SMSS_COM
        )
        assertEquals(1, msgs.size)
        assertEquals("ServiceX", msgs[0].sender)
        assertEquals("884120", msgs[0].otpCode)
    }
}
