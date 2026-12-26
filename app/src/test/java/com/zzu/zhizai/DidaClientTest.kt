package com.zzu.zhizai

import com.zzu.zhizai.data.dida.DidaClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DidaClientTest {

    @Test
    fun `buildAuthorizeUrl targets cn and intl hosts with encoded params`() {
        val cnUrl = DidaClient.buildAuthorizeUrl(
            host = "dida365.com",
            clientId = "abc123",
            redirectUri = "zhizaizzu://dida/callback",
            state = "s1",
        )
        assertTrue(cnUrl.startsWith("https://dida365.com/oauth/authorize?"))
        assertTrue(cnUrl.contains("client_id=abc123"))
        assertTrue(cnUrl.contains("state=s1"))
        assertTrue(cnUrl.contains("response_type=code"))
        assertTrue(cnUrl.contains("redirect_uri=zhizaizzu%3A%2F%2Fdida%2Fcallback"))

        val intlUrl = DidaClient.buildAuthorizeUrl(
            host = "ticktick.com",
            clientId = "xyz",
            redirectUri = "zhizaizzu://dida/callback",
        )
        assertTrue(intlUrl.startsWith("https://ticktick.com/oauth/authorize?"))
        assertEquals("https://api.ticktick.com/open/v1", DidaClient.apiBaseUrl("ticktick.com"))
        assertEquals("https://api.dida365.com/open/v1", DidaClient.apiBaseUrl("unknown-host"))
    }

    @Test
    fun `extractCodeFromCallback handles full deep link query string and bare code`() {
        assertEquals(
            "code_98765",
            DidaClient.extractCodeFromCallback("zhizaizzu://dida/callback?code=code_98765&state=zhizaizzu"),
        )
        assertEquals(
            "code_abc",
            DidaClient.extractCodeFromCallback("state=1&code=code_abc#frag"),
        )
        assertEquals("bareCode123", DidaClient.extractCodeFromCallback("bareCode123"))
        assertNull(DidaClient.extractCodeFromCallback("   "))
        assertNull(DidaClient.extractCodeFromCallback("zhizaizzu://dida/callback?error=denied"))
    }

    @Test
    fun `parseDueDateToMillisAndText parses UTC offsets and Z format cleanly`() {
        val shanghai = ZoneId.of("Asia/Shanghai")

        val (ms1, text1) = DidaClient.parseDueDateToMillisAndText("2026-12-28T15:59:00.000+0000", shanghai)
        assertNotNull(ms1)
        assertEquals("12月28日 23:59", text1)

        val (ms2, text2) = DidaClient.parseDueDateToMillisAndText("2026-12-29T00:00:00+08:00", shanghai)
        assertNotNull(ms2)
        assertEquals("12月29日", text2)

        val (ms3, text3) = DidaClient.parseDueDateToMillisAndText("2026-12-30T08:30:00Z", shanghai)
        assertNotNull(ms3)
        assertEquals("12月30日 16:30", text3)

        val (msEmpty, textEmpty) = DidaClient.parseDueDateToMillisAndText(null, shanghai)
        assertNull(msEmpty)
        assertEquals("", textEmpty)
    }

    @Test
    fun `formatDeadlineToDidaIso converts millis and chinese deadlines`() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val today = LocalDate.of(2026, 12, 26)

        val tomorrowIso = DidaClient.formatDeadlineToDidaIso(null, "明天 18:30", today = today, zone = shanghai)
        assertNotNull(tomorrowIso)
        assertTrue(tomorrowIso!!.startsWith("2026-12-27T18:30:00.000+0800"))

        val crossYearIso = DidaClient.formatDeadlineToDidaIso(null, "1月5日 09:00", today = today, zone = shanghai)
        assertNotNull(crossYearIso)
        assertTrue(crossYearIso!!.startsWith("2027-01-05T09:00:00.000+0800"))

        assertNull(DidaClient.formatDeadlineToDidaIso(null, "近期", today = today, zone = shanghai))
    }
}
