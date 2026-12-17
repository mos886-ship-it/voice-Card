package com.example.voiceai.talkcore

/**
 * 帳號註冊的年齢驗證（M1 規格・交接/M1_ACCOUNT_REGISTRATION_HANDOFF.md 第 2 節）。
 *
 * 鐵律：伺服器只存「年齢區間＋確認時間」，不存出生年月、不存精確年齢。
 * 本檔是純判斷邏輯（KMP 安全：只用 Int／Long／enum，不用 java.time），
 * Android（app）與 iOS（經 TalkCore.xcframework）共用，不兩邊各寫一份。
 *
 * 規則：
 * - 預設最低 13 歲；管理端可「調高」，不可調低至 13 以下（floor 見 clampMinAge）。
 * - 未達最低年齢 → 無法建立帳號、不收集任何資料、該裝置 24 小時內擋重填（只存本機、不上傳）。
 * - 達標者存區間：13–17＝Minor、18＋＝Adult。
 */

/** 年齢區間（伺服器只存這個，不存出生年月／精確年齢）。 */
enum class AgeBracket {
    /** 未達最低年齢：無法建立帳號、不收集資料。 */
    TooYoung,

    /** 13–17 歲。 */
    Minor,

    /** 18 歲以上。 */
    Adult,
}

/** 最低年齢下限：預設 13，管理端可調高、不可調低至 13 以下。 */
const val MIN_AGE_FLOOR = 13

/** 把管理端設定的最低年齢夾到合法範圍（至少 13）。 */
fun clampMinAge(configured: Int): Int = configured.coerceAtLeast(MIN_AGE_FLOOR)

/**
 * 由出生年、月與目前年、月算出年齢區間（純邏輯，不存出生年月）。
 *
 * - 出生月份不在 1..12、出生年早於 1900、或出生在目前之後（months<0）→ TooYoung（擋）。
 * - 年齢＝整年數（未過今年生日則少一歲）。
 * - 年齢 < 最低（經 clampMinAge）→ TooYoung；13–17 → Minor；18＋ → Adult。
 */
fun ageBracket(birthYear: Int, birthMonth: Int, nowYear: Int, nowMonth: Int, minAge: Int = MIN_AGE_FLOOR): AgeBracket {
    if (birthMonth !in 1..12 || birthYear < 1900) return AgeBracket.TooYoung
    val months = (nowYear - birthYear) * 12 + (nowMonth - birthMonth)
    if (months < 0) return AgeBracket.TooYoung
    val age = months / 12
    val floor = clampMinAge(minAge)
    return when {
        age < floor -> AgeBracket.TooYoung
        age < 18 -> AgeBracket.Minor
        else -> AgeBracket.Adult
    }
}

/** 24 小時本機擋重填：被擋（TooYoung）後，該裝置 24 小時內不再讓填出生年月（只存本機、不上傳）。 */
fun lockoutActive(lastBlockedAt: Long?, now: Long, windowMs: Long = 24L * 60L * 60L * 1000L): Boolean =
    lastBlockedAt != null && now - lastBlockedAt < windowMs