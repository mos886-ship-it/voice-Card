package com.example.voiceai.talkcore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 帳號註冊的年齢驗證（M1 規格）：≥13、只存區間、24 小時本機擋重填。 */
class AccountAgeTest {
    @Test fun adultIs18Plus() = assertEquals(AgeBracket.Adult, ageBracket(2000, 1, 2026, 12))
    @Test fun minorIs13To17() = assertEquals(AgeBracket.Minor, ageBracket(2010, 6, 2026, 12))          // 年齢 16
    @Test fun tooYoungUnder13() = assertEquals(AgeBracket.TooYoung, ageBracket(2015, 6, 2026, 12))     // 年齢 11
    @Test fun exactly13IsMinor() = assertEquals(AgeBracket.Minor, ageBracket(2013, 12, 2026, 12))      // 剛好 13 歲
    @Test fun birthdayThisYearNotYet() {
        // 2013 年 11 月生、現在 2026 年 12 月 → 13 歲（生日已過）→ Minor
        assertEquals(AgeBracket.Minor, ageBracket(2013, 11, 2026, 12))
        // 2013 年 11 月生、現在 2026 年 10 月 → 12 歲（生日未到）→ TooYoung
        assertEquals(AgeBracket.TooYoung, ageBracket(2013, 11, 2026, 10))
    }
    @Test fun adminCanRaiseMinAge() {
        assertEquals(AgeBracket.TooYoung, ageBracket(2011, 1, 2026, 12, minAge = 16))   // 年齢 15 < 16 → 擋
        assertEquals(AgeBracket.Minor, ageBracket(2010, 1, 2026, 12, minAge = 16))      // 年齢 16 ≥ 16 → Minor
    }
    @Test fun minAgeNeverBelow13() = assertEquals(AgeBracket.TooYoung, ageBracket(2014, 6, 2026, 12, minAge = 10))  // 請求 10、floor 是 13；年齢 12 仍擋
    @Test fun clampMinAgeFloorsAt13() {
        assertEquals(13, clampMinAge(10))
        assertEquals(16, clampMinAge(16))
        assertEquals(20, clampMinAge(20))
    }
    @Test fun futureBirthIsTooYoung() = assertEquals(AgeBracket.TooYoung, ageBracket(2030, 1, 2026, 12))
    @Test fun invalidMonthIsTooYoung() = assertEquals(AgeBracket.TooYoung, ageBracket(2010, 13, 2026, 12))
    @Test fun lockoutBlocks24h() {
        val now = 1_000_000_000L
        assertTrue(lockoutActive(now - 60_000L, now))                          // 1 分鐘前→仍在擋內
        assertFalse(lockoutActive(now - 25L * 60 * 60 * 1000, now))            // 25 小時前→擋已過
        assertFalse(lockoutActive(null, now))                                  // 從未擋過→不擋
    }
    @Test fun lockoutBoundary() {
        val now = 1_000_000_000L
        val window = 24L * 60 * 60 * 1000
        assertTrue(lockoutActive(now - (window - 1), now))                     // 差 1ms 才滿窗口→仍在擋內
        assertFalse(lockoutActive(now - window, now))                          // 正好满窗口→擋已過（strict < 判斷）
    }
}