package com.example.voiceai.talkcore

/**
 * 「邀請新朋友加入大D」的連結與 QR 碼（2026-12-10）。Android、iOS 共用。
 *
 * 主機給的邀請連結是 `https://主機/join#c=<12 碼>`（24 小時、用一次）。朋友掃 QR：
 * - 沒裝大D → 系統相機開 /join 頁，照步驟安裝，最後按「開啟大D」配對。
 * - 已裝大D、用 App 內「掃描 QR 碼」→ [parse] 認出來，轉成配對連結 `dylan://pair?url=…&code=…` 走配對流程。
 */
object InviteLink {
    /** 認得的邀請：[base] = 主機位址（scheme://host[:port]），[code] = 一次性邀請碼。 */
    /** [chat] = 新版藍鵲（app.bluemagpie.chat）的邀請：`/join?edition=chat` 或 `dylan-chat://pair`。 */
    data class Invite(val base: String, val code: String, val chat: Boolean = false) {
        /** App 內的配對連結（跟 /join 頁「開啟大D」一樣）。 */
        val pairLink: String get() = pairLink("dylan")

        /** 指定 App 的配對 scheme（舊版 `dylan`、新版 iOS `dylan-chat`）。 */
        fun pairLink(scheme: String): String = scheme + "://pair?url=" + encode(base) + "&code=" + code
    }

    private val code = Regex("[A-Za-z0-9_-]{12}")
    private val origin = Regex("(https?)://([A-Za-z0-9.-]+|\\[[0-9A-Fa-f:.]+\\])(:\\d{1,5})?", RegexOption.IGNORE_CASE)
    /** App 的配對連結 scheme：舊版 dylan、新版 iOS dylan-chat。 */
    private val pairScheme = Regex("^(dylan|dylan-chat)://pair\\?", RegexOption.IGNORE_CASE)

    /**
     * 掃到的文字是不是邀請：`https://主機/join#c=碼`（也接受 `/join/`、`/join?edition=chat`、多餘的 # 參數），
     * 或 `dylan://pair?url=…&code=…`、`dylan-chat://pair?…`（主機配對頁、/join 頁的連結）。都不是 → null。
     */
    fun parse(raw: String): Invite? {
        val s = raw.trim()
        pairScheme.find(s)?.let { m ->
            val q = query(s.substring(m.range.last + 1).substringBefore('#'))
            val c = q["code"]?.takeIf { code.matches(it) } ?: return null
            val u = q["url"] ?: q["lan"] ?: return null
            val chat = m.groupValues[1].equals("dylan-chat", ignoreCase = true)
            return originOf(u)?.let { Invite(it, c, chat) }
        }
        val hash = s.indexOf('#')
        if (hash < 0) return null
        val before = s.substring(0, hash)
        val o = originOf(before) ?: return null
        val rest = before.substring(o.length)
        val path = rest.substringBefore('?').trimEnd('/')
        if (!path.equals("/join", ignoreCase = true)) return null
        val chat = query(rest.substringAfter('?', ""))["edition"] == "chat"
        val c = query(s.substring(hash + 1))["c"]?.takeIf { code.matches(it) } ?: return null
        return Invite(o, c, chat)
    }

    /**
     * 邀請連結只在區網用得了（主機沒設對外網址）：位址是私有 IP、localhost 或 .local。
     * 這時 QR 碼照樣顯示，但要提醒朋友連到同一個 Wi‑Fi。
     */
    fun lanOnly(link: String): Boolean {
        val o = originOf(link.trim()) ?: return false
        val hostPort = o.substringAfter("://")
        val host = (if (hostPort.startsWith("[")) hostPort.substringBefore(']').drop(1) else hostPort.substringBefore(':')).lowercase()
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan")) return true
        if (host.contains(':')) return host.startsWith("fe80") || host.startsWith("fc") || host.startsWith("fd") || host == "::1"
        val p = host.split('.').map { it.toIntOrNull() ?: return false }
        if (p.size != 4) return false
        return p[0] == 10 || p[0] == 127 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31) ||
            (p[0] == 169 && p[1] == 254) || (p[0] == 100 && p[1] in 64..127)
    }

    private fun originOf(url: String): String? {
        val m = origin.find(url.trim()) ?: return null
        if (m.range.first != 0) return null
        val rest = url.trim().substring(m.range.last + 1)
        if (rest.isNotEmpty() && rest[0] !in "/?#") return null
        val scheme = m.groupValues[1].lowercase()
        return scheme + m.value.substring(scheme.length)
    }

    private fun query(q: String): Map<String, String> = q.split('&').mapNotNull { kv ->
        val i = kv.indexOf('=')
        if (i <= 0) null else kv.substring(0, i) to decode(kv.substring(i + 1))
    }.toMap()

    private fun decode(s: String): String {
        val out = StringBuilder()
        val bytes = ArrayList<Byte>()
        fun flush() { if (bytes.isNotEmpty()) { out.append(bytes.toByteArray().decodeToString()); bytes.clear() } }
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch == '%' && i + 2 < s.length) {
                val v = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) { bytes.add(v.toByte()); i += 3; continue }
            }
            flush()
            out.append(if (ch == '+') ' ' else ch)
            i++
        }
        flush()
        return out.toString()
    }

    private fun encode(s: String): String = buildString {
        for (b in s.encodeToByteArray()) {
            val c = b.toInt() and 0xFF
            if (c.toChar().let { it.isLetterOrDigit() && c < 128 || it in "-_.~" }) append(c.toChar())
            else append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
        }
    }
}
