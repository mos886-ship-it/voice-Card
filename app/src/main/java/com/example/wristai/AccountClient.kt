package com.example.wristai

import com.example.voiceai.talkcore.*
import com.example.wristai.ai.Http
import org.json.JSONArray
import org.json.JSONObject

/**
 * 帳號服務（V2 帳號註冊）的用戶端：S1 的 /v1/accounts 端點（chat.bluemagpie.app 同一個 origin）。
 * 公開註冊不經過大D的主機配對、不用存取碼（母規格 2026-12-12）；
 * 後續請求帶裝置憑證標頭 X-Account-Token。錯誤一律包成 [AccountServiceError]（代碼＋伺服器字），
 * 給使用者看的字由 talkcore 的 accountErrorText 決定（共用、可翻）。
 */
object AccountClient {
    /** 測試／模擬可換掉（模擬器沒有正式帳號服務）；null → BuildConfig.DEFAULT_DYLAN_HOST。 */
    var baseUrlOverride: String? = null

    fun baseUrl(): String = baseUrlOverride?.takeIf { it.isNotBlank() } ?: BuildConfig.DEFAULT_DYLAN_HOST

    private fun url(path: String): String {
        val base = baseUrl()
        if (base.isBlank()) throw AccountServiceError(503, "帳號服務尚未接線")   // 開發／模擬版沒有正式入口
        return "$base$path"
    }

    private fun call(path: String, method: String, headers: Map<String, String>, jsonBody: String?,
                     readTimeoutMs: Int = 20_000): String {
        val r = Http.request(
            url(path), method, headers,
            jsonBody?.toByteArray(Charsets.UTF_8),
            if (jsonBody != null) "application/json" else null, readTimeoutMs = readTimeoutMs,
        )
        if (r.code !in 200..299) throw AccountServiceError(r.code, runCatching { accountServerMessage(r.body) }.getOrNull())
        return r.body
    }

    fun begin(register: Boolean): AccountChallenge {
        val action = if (register) "register" else "login"
        val challenge = parseAccountChallenge(call("/v1/accounts/$action/begin", "POST", emptyMap(), null))
        check(challenge.rpId == java.net.URI(baseUrl()).host && challenge.challenge.isNotBlank())
        return challenge
    }

    fun login(assertion: AccountAssertion) = parseAccountRedeemResult(
        call("/v1/accounts/login/verify", "POST", emptyMap(), encodeAccountAssertion(assertion))
    )

    fun friends(secret: String) = parseAccountFriends(
        call("/v1/accounts/friends", "GET", mapOf("X-Account-Token" to secret), null)
    )

    /** 一對一輪詢／送訊的原始回應（含 msgs、reacts、peer_read…）。 */
    fun dmPollRaw(secret: String, peer: String, after: Int, text: String? = null, client: String? = null,
                  lang: String? = null, re: Int? = null): JSONObject {
        val body = JSONObject().put("peer", peer).put("after", after)
        if (text != null) body.put("text", text).put("client", requireNotNull(client))
        if (lang != null) body.put("lang", lang)
        if (re != null) body.put("re", re)
        return JSONObject(call("/v1/accounts/dm", "POST", mapOf("X-Account-Token" to secret), body.toString()))
    }

    fun messages(secret: String, peer: String, after: Int, text: String? = null, client: String? = null,
                 lang: String? = null, re: Int? = null): List<TalkMsg> =
        TalkProtocol.msgs(dmPollRaw(secret, peer, after, text, client, lang, re).toString())

    /** A15：一對一表情回應（POST /v1/accounts/dm/react {peer,seq,emoji}；空 emoji＝取消）。 */
    fun dmReact(secret: String, peer: String, seq: Int, emoji: String): JSONObject =
        JSONObject(call("/v1/accounts/dm/react", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("peer", peer).put("seq", seq).put("emoji", emoji).toString()))

    /** A19：群組表情回應（POST /v1/talk/groups/<gid>/react {seq,emoji}；空 emoji＝取消）。 */
    fun groupReact(secret: String, gid: String, seq: Int, emoji: String): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/react", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("seq", seq).put("emoji", emoji).toString()))

    /** A11：收回自己的訊息（POST /v1/accounts/dm/recall）。 */
    fun recallDm(secret: String, peer: String, seq: Int): List<TalkMsg> =
        TalkProtocol.msgs(call("/v1/accounts/dm/recall", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("peer", peer).put("seq", seq).toString(), readTimeoutMs = 30_000))

    /** A14：送照片／影片（kind=photo|video）或帶 pack/sticker 的貼圖；body 由呼叫端組好（peer、kind、media_id、sticker…）。 */
    fun dmRaw(secret: String, body: JSONObject): List<TalkMsg> =
        TalkProtocol.msgs(call("/v1/accounts/dm", "POST", mapOf("X-Account-Token" to secret), body.toString(), readTimeoutMs = 90_000))

    /** A14：上傳照片／影片（JSON base64；照片 ≤10MB、影片 ≤50MB 必附 JPEG 縮圖）。回 media_id。 */
    fun uploadDmMedia(secret: String, kind: String, mime: String, name: String, bytes: ByteArray,
                      thumb: ByteArray? = null, dur: Int? = null): String {
        val b = JSONObject().put("kind", kind).put("mime", mime).put("name", name.take(120))
            .put("bytes_base64", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP))
        if (thumb != null) b.put("thumb_base64", android.util.Base64.encodeToString(thumb, android.util.Base64.NO_WRAP))
        if (dur != null) b.put("dur", dur)
        val out = JSONObject(call("/v1/accounts/dm/media", "POST", mapOf("X-Account-Token" to secret), b.toString(), readTimeoutMs = 120_000))
        return out.getString("media_id")
    }

    /** A14：取媒體原檔或縮圖（thumb=true）位元組；只有上傳者與其好友可讀。 */
    fun dmMediaBytes(secret: String, id: String, thumb: Boolean = false): ByteArray {
        val enc = java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20")
        val url = baseUrl() + "/v1/accounts/dm/media/" + enc + (if (thumb) "/thumb" else "")
        return getBytes(url, secret)
    }

    /** A12：上傳貼圖包（每張 PNG 512×512 ≤2MB、張數 8 的倍數）。回 pack_id。 */
    fun stickerPackCreate(secret: String, title: String, stickers: List<Triple<String, String, ByteArray>>): String {
        val arr = org.json.JSONArray()
        stickers.forEach { (id, label, png) ->
            arr.put(JSONObject().put("id", id).put("label", label)
                .put("png_base64", android.util.Base64.encodeToString(png, android.util.Base64.NO_WRAP)))
        }
        val out = JSONObject(call("/v1/accounts/stickers/packs", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("title", title.take(40)).put("stickers", arr).toString(), readTimeoutMs = 120_000))
        return out.getString("pack_id")
    }

    /** A12：發布／收回貼圖包（shared=true 好友可讀）。 */
    fun stickerPackShare(secret: String, packId: String, shared: Boolean) {
        val enc = java.net.URLEncoder.encode(packId, "UTF-8").replace("+", "%20")
        call("/v1/accounts/stickers/packs/" + enc + "/share", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("shared", shared).toString())
    }

    /** A12：取貼圖包的一張 PNG bytes。 */
    fun stickerFileBytes(secret: String, packId: String, stickerId: String): ByteArray {
        val enc = { s: String -> java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20") }
        return getBytes(baseUrl() + "/v1/accounts/stickers/file/" + enc(packId) + "/" + enc(stickerId), secret)
    }

    /** 帶 X-Account-Token 抓二進位（媒體／貼圖）。 */
    private fun getBytes(url: String, secret: String, timeoutMs: Int = 30_000): ByteArray {
        val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 10_000; readTimeout = timeoutMs
            setRequestProperty("X-Account-Token", secret)
        }
        try {
            if (conn.responseCode != 200) throw AccountServiceError(conn.responseCode, null)
            return conn.inputStream.use { it.readBytes() }
        } finally { conn.disconnect() }
    }

    /** A2：自己的帳號個人檔案。 */
    fun profile(secret: String): AccountProfile = parseAccountProfile(
        call("/v1/accounts/profile", "GET", mapOf("X-Account-Token" to secret), null))

    /** A2：好友（或自己）的帳號個人檔案。 */
    fun profileOf(secret: String, contact: String): AccountProfile = parseAccountProfile(
        call("/v1/accounts/profile/" + java.net.URLEncoder.encode(contact, "UTF-8").replace("+", "%20"),
            "GET", mapOf("X-Account-Token" to secret), null))

    /** A2：改自己的個人檔案（只送要改的欄位）。 */
    fun updateProfile(secret: String, body: JSONObject): AccountProfile = parseAccountProfile(
        call("/v1/accounts/profile", "POST", mapOf("X-Account-Token" to secret), body.toString()))

    /** A3：帳號一對一對話清單。 */
    fun chats(secret: String): AccountChatsList = parseAccountChats(
        call("/v1/accounts/chats", "GET", mapOf("X-Account-Token" to secret), null))

    /** A5：一對一已讀回報（seq 只往前）。 */
    fun markRead(secret: String, peer: String, seq: Int): AccountReadResult = parseAccountRead(
        call("/v1/accounts/messages/read", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("peer", peer).put("seq", seq).toString()))

    /** 帳號端群組（S1 /v1/talk/groups 吃 X-Account-Token）：清單（含 invited）。 */
    fun talkGroups(secret: String): List<com.example.voiceai.talkcore.TalkGroup> =
        com.example.voiceai.talkcore.TalkProtocol.groups(baseUrl(),
            call("/v1/talk/groups", "GET", mapOf("X-Account-Token" to secret), null))

    /** 帳號端的群組邀請：/v1/talk/groups 只回已加入的群組，未接受的邀請在 POST /v1/talk/presence 的 group_invites（S1 吃 X-Account-Token）。 */
    fun talkInvites(secret: String): List<com.example.voiceai.talkcore.TalkInvite> =
        com.example.voiceai.talkcore.TalkProtocol.invites(baseUrl(),
            com.example.voiceai.talkcore.TalkProtocol.obj(
                call("/v1/talk/presence", "POST", mapOf("X-Account-Token" to secret),
                    JSONObject().put("watch", org.json.JSONArray()).put("hidden", false).toString())))
            ?: emptyList()

    /** 建群：{name, members:[好友 contact id], kind?}（S1 一律邀請制：members 進 invited，接受才加入）。 */
    fun createTalkGroup(secret: String, name: String, members: List<String>, kind: String = "friend",
                        canHost: String = "all", pinned: List<String> = emptyList(), eventDate: String = ""):
        com.example.voiceai.talkcore.TalkGroup {
        val body = JSONObject().put("name", name).put("members", org.json.JSONArray(members)).put("kind", kind)
            .put("can_host", canHost).put("pinned_samples", org.json.JSONArray(pinned))
        if (eventDate.isNotBlank()) body.put("event_date", eventDate)
        return com.example.voiceai.talkcore.TalkProtocol.group(baseUrl(),
            call("/v1/talk/groups", "POST", mapOf("X-Account-Token" to secret), body.toString()))
    }

    /** 接受／婉拒群組邀請（/v1/talk/groups/<gid>/accept|decline）。 */
    fun answerTalkGroup(secret: String, gid: String, accept: Boolean) {
        call("/v1/talk/groups/" + enc(gid) + (if (accept) "/accept" else "/decline"), "POST",
            mapOf("X-Account-Token" to secret), "{}")
    }

    /** 群組訊息：{kind:"text",text} 或 {kind:"location",lat,lon,acc,place}。 */
    fun groupPost(secret: String, gid: String, body: JSONObject): String =
        call("/v1/talk/groups/" + enc(gid) + "/msg", "POST", mapOf("X-Account-Token" to secret), body.toString())

    /** 群組長輪詢：回 (群組, 新訊息)。wait=0 只取不等待。 */
    fun talkGroupPoll(secret: String, gid: String, after: Int, wait: Int = 0):
        Pair<com.example.voiceai.talkcore.TalkGroup, List<com.example.voiceai.talkcore.TalkMsg>> {
        val raw = call("/v1/talk/groups/" + enc(gid) + "?after=$after&wait=$wait", "GET",
            mapOf("X-Account-Token" to secret), null, readTimeoutMs = if (wait > 0) 40_000 else 20_000)
        val o = com.example.voiceai.talkcore.TalkProtocol.obj(raw)
        return com.example.voiceai.talkcore.TalkProtocol.group(baseUrl(), o) to
            com.example.voiceai.talkcore.TalkProtocol.msgs(o)
    }

    /** 群組已讀：POST /v1/talk/groups/<gid>/read {seq}。 */
    fun groupRead(secret: String, gid: String, seq: Int) {
        call("/v1/talk/groups/" + enc(gid) + "/read", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("seq", seq).toString())
    }

    /** A17：群組設定（can_host／pinned_samples／event_date…；POST /v1/talk/groups/<gid>/settings）。 */
    fun groupSettings(secret: String, gid: String, body: JSONObject): com.example.voiceai.talkcore.TalkGroup =
        com.example.voiceai.talkcore.TalkProtocol.group(baseUrl(),
            call("/v1/talk/groups/" + enc(gid) + "/settings", "POST", mapOf("X-Account-Token" to secret), body.toString()))

    /** A18：加入群組前預覽（GET /v1/talk/groups/join/<code>；code＝群組 id）。 */
    fun joinPreview(secret: String, code: String): JSONObject =
        JSONObject(call("/v1/talk/groups/join/" + enc(code), "GET", mapOf("X-Account-Token" to secret), null))

    /** A18：確認加入（POST /v1/talk/groups/join {code}）→ 群組 JSON。 */
    fun joinGroup(secret: String, code: String): com.example.voiceai.talkcore.TalkGroup =
        com.example.voiceai.talkcore.TalkProtocol.group(baseUrl(),
            call("/v1/talk/groups/join", "POST", mapOf("X-Account-Token" to secret), JSONObject().put("code", code).toString()))

    /** A20：群組活動清單（GET /v1/talk/groups/<gid>/events）。 */
    fun groupEvents(secret: String, gid: String): org.json.JSONArray =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events", "GET", mapOf("X-Account-Token" to secret), null))
            .optJSONArray("events") ?: org.json.JSONArray()

    /** A20：建立活動（POST /v1/talk/groups/<gid>/events）。 */
    fun createGroupEvent(secret: String, gid: String, body: JSONObject): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events", "POST", mapOf("X-Account-Token" to secret), body.toString()))

    /** A21：活動詳情（GET /v1/talk/groups/<gid>/events/<eid>）。 */
    fun groupEvent(secret: String, gid: String, eid: String): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events/" + enc(eid), "GET", mapOf("X-Account-Token" to secret), null))

    /** A20：活動動作（rsvp／reschedule／cancel／duplicate／archive／PATCH）。body 由呼叫端組。 */
    fun groupEventAction(secret: String, gid: String, eid: String, action: String, body: JSONObject = JSONObject(),
                         method: String = "POST"): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events/" + enc(eid) + (if (action.isBlank()) "" else "/" + action),
            method, mapOf("X-Account-Token" to secret), body.toString()))

    /** A22：整團封存／解除封存（POST /v1/talk/groups/<gid>/archive|unarchive；限 owner）→ 群組 JSON。 */
    fun archiveTalkGroup(secret: String, gid: String): com.example.voiceai.talkcore.TalkGroup =
        com.example.voiceai.talkcore.TalkProtocol.group(baseUrl(),
            call("/v1/talk/groups/" + enc(gid) + "/archive", "POST", mapOf("X-Account-Token" to secret), "{}"))

    fun unarchiveTalkGroup(secret: String, gid: String): com.example.voiceai.talkcore.TalkGroup =
        com.example.voiceai.talkcore.TalkProtocol.group(baseUrl(),
            call("/v1/talk/groups/" + enc(gid) + "/unarchive", "POST", mapOf("X-Account-Token" to secret), "{}"))

    /** A22：封存活動團「再發起一次」＝新 activity 團（duplicate {new_team:true}；原團成員自動加入、原團保持封存）→ {event, group}。 */
    fun duplicateNewTeam(secret: String, gid: String, eid: String, at: Long? = null, name: String = ""): JSONObject {
        val body = JSONObject().put("new_team", true)
        if (at != null && at > 0) body.put("at", at)
        if (name.isNotBlank()) body.put("name", name)
        return groupEventAction(secret, gid, eid, "duplicate", body)
    }

    /** A23：建立活動投票（POST /v1/talk/groups/<gid>/events/<eid>/polls {question, options, kind?}）。 */
    fun groupEventPollCreate(secret: String, gid: String, eid: String, body: JSONObject): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events/" + enc(eid) + "/polls", "POST",
            mapOf("X-Account-Token" to secret), body.toString()))

    /** A23：投活動投票（POST .../polls/<pid>/vote {option_id}；重投改票）。 */
    fun groupEventPollVote(secret: String, gid: String, eid: String, pid: String, optionId: String): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events/" + enc(eid) + "/polls/" + enc(pid) + "/vote", "POST",
            mapOf("X-Account-Token" to secret), JSONObject().put("option_id", optionId).toString()))

    /** A23：投票截止（action="close"）或刪除（action="delete"；DELETE）。 */
    fun groupEventPollAction(secret: String, gid: String, eid: String, pid: String, action: String): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events/" + enc(eid) + "/polls/" + enc(pid) + (if (action == "delete") "" else "/close"),
            if (action == "delete") "DELETE" else "POST", mapOf("X-Account-Token" to secret), if (action == "delete") null else "{}"))

    /** A23.5：活動費用繳費（POST .../events/<eid>/fee/pay {amount?}；省略＝用活動 fee）。回 {event, fee_paid, amount, my_fee_paid}。 */
    fun groupEventFeePay(secret: String, gid: String, eid: String, body: JSONObject = JSONObject()): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events/" + enc(eid) + "/fee/pay", "POST",
            mapOf("X-Account-Token" to secret), body.toString()))

    /** A23.5：活動照片打卡（POST .../events/<eid>/photos {media_id, caption?}；自己的同團 A19 photo 媒體）。回 {photo, event}。 */
    fun groupEventPhotoAdd(secret: String, gid: String, eid: String, body: JSONObject): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events/" + enc(eid) + "/photos", "POST",
            mapOf("X-Account-Token" to secret), body.toString()))

    /** A23.5：活動 GPS 共享（POST .../events/<eid>/gps_share {active, until?}）。回 {event, gps_share}。 */
    fun groupEventGpsShare(secret: String, gid: String, eid: String, body: JSONObject): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events/" + enc(eid) + "/gps_share", "POST",
            mapOf("X-Account-Token" to secret), body.toString()))

    /** A24：活動深度專頁資料（GET .../events/<eid>/deep → {deep:{schema,updated_at,<module>:{…}}}）。 */
    fun groupEventDeep(secret: String, gid: String, eid: String): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events/" + enc(eid) + "/deep", "GET", mapOf("X-Account-Token" to secret), null))

    /** A24：活動深度專頁寫入（POST .../events/<eid>/deep/<module>/<action> → {deep:{<module>:{…}}}）。 */
    fun groupEventDeepAction(secret: String, gid: String, eid: String, module: String, action: String, body: JSONObject = JSONObject()): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/events/" + enc(eid) + "/deep/" + enc(module) + "/" + enc(action), "POST",
            mapOf("X-Account-Token" to secret), body.toString()))

    /** A25：建立可撤銷好友 QR／連結 token（kind＝qr 10 分鐘／link 7 天；舊 token 立刻撤銷）→ {token, url, expires_at}。 */
    fun createFriendToken(secret: String, kind: String): JSONObject =
        JSONObject(call("/v1/accounts/friend-tokens", "POST", mapOf("X-Account-Token" to secret), JSONObject().put("kind", kind).toString()))

    /** A25：好友 token 預覽（公開；帶 token 可判斷自己掃）。200 → {contact, name, status:"ok"|"paused"|"expired"|"used", kind}。 */
    fun friendTokenPreview(secret: String?, token: String): JSONObject =
        JSONObject(call("/v1/accounts/friend-tokens/" + enc(token), "GET",
            if (secret.isNullOrBlank()) emptyMap() else mapOf("X-Account-Token" to secret), null))

    /** A25：接受好友 QR／連結（token 不消耗、期限內可多人）。→ {friends:[contact], contact}。 */
    fun acceptFriendToken(secret: String, token: String): JSONObject =
        JSONObject(call("/v1/accounts/friend-tokens/" + enc(token) + "/accept", "POST", mapOf("X-Account-Token" to secret), "{}"))

    /** A25：暫停／恢復讓人掃我的 QR（只影響 qr token）。→ {paused}。 */
    fun pauseFriendTokens(secret: String, paused: Boolean): JSONObject =
        JSONObject(call("/v1/accounts/friend-tokens/pause", "POST", mapOf("X-Account-Token" to secret), JSONObject().put("paused", paused).toString()))

    /** A25：手機聯絡人雜湊比對（sha256(E.164) hex）→ {matches:[{hash, contact, name}]}。 */
    fun contactsMatch(secret: String, hashes: List<String>): JSONObject =
        JSONObject(call("/v1/accounts/contacts/match", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("hashes", org.json.JSONArray(hashes)).toString()))

    /** A25：我的常用活動（跨裝置）。GET → {prefs:{favorites, updated_at, has_favorites}}。 */
    fun prefsGet(secret: String): JSONObject =
        JSONObject(call("/v1/accounts/prefs", "GET", mapOf("X-Account-Token" to secret), null))

    /** A25：我的常用活動（跨裝置）。PUT {favorites:[...]}（最多 4 個、依序）→ {prefs:{...}}。 */
    fun prefsPutFavorites(secret: String, favorites: List<String>): JSONObject =
        JSONObject(call("/v1/accounts/prefs", "PUT", mapOf("X-Account-Token" to secret),
            JSONObject().put("favorites", org.json.JSONArray(favorites)).toString()))

    /** A19：上傳群組媒體（同 A14 格式；JSON base64）。 */
    fun uploadGroupMedia(secret: String, gid: String, body: JSONObject): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/media", "POST", mapOf("X-Account-Token" to secret), body.toString(), readTimeoutMs = 120_000))

    /** A19：上傳群組照片／影片（同 A14 JSON base64 格式）。回 media_id。 */
    fun uploadGroupMediaBytes(secret: String, gid: String, kind: String, mime: String, name: String,
                              bytes: ByteArray, thumb: ByteArray? = null, dur: Int? = null): String {
        val b = JSONObject().put("kind", kind).put("mime", mime).put("name", name.take(120))
            .put("bytes_base64", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP))
        if (thumb != null) b.put("thumb_base64", android.util.Base64.encodeToString(thumb, android.util.Base64.NO_WRAP))
        if (dur != null) b.put("dur", dur)
        return uploadGroupMedia(secret, gid, b).getString("media_id")
    }

    /** A19：讀群組媒體 bytes（原檔／縮圖）。 */
    fun groupMediaBytes(secret: String, gid: String, mediaId: String, thumb: Boolean = false): ByteArray =
        getBytes(url("/v1/talk/groups/" + enc(gid) + "/media/" + enc(mediaId) + (if (thumb) "/thumb" else "")), secret)

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** A7：群組活動回覆（S1 2026-12-19：/v1/talk/groups/<gid>/rsvp 也吃 X-Account-Token）。 */
    fun groupRsvp(secret: String, base: String, gid: String, eventId: String, answer: Boolean) {
        val url = base.trimEnd('/') + "/v1/talk/groups/" + java.net.URLEncoder.encode(gid, "UTF-8").replace("+", "%20") + "/rsvp"
        val r = Http.request(url, "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("event_id", eventId).put("answer", answer).toString().toByteArray(Charsets.UTF_8),
            "application/json", readTimeoutMs = 15_000)
        if (r.code !in 200..299) throw AccountServiceError(r.code, runCatching { accountServerMessage(r.body) }.getOrNull())
    }

    /** A13（兩段式第一段）：大D 伺服器限量貼圖生成。POST /v1/accounts/stickers/generate {prompt,count} → {id,status,model,remaining} */
    fun stickerGenerate(secret: String, prompt: String, count: Int): JSONObject = JSONObject(
        call("/v1/accounts/stickers/generate", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("prompt", prompt).put("count", count).toString()))

    /** A13：查生成狀態（status：queued／running／done／failed；done 有 files:[{id}]、model、remaining）。 */
    fun stickerGenerateStatus(secret: String, id: String): JSONObject = JSONObject(
        call("/v1/accounts/stickers/generate/" + java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20"),
            "GET", mapOf("X-Account-Token" to secret), null))

    /** A13：下載生成好的貼圖 PNG（GET .../generate/<id>/file/<file_id>）。 */
    fun stickerGenerateFile(secret: String, id: String, fileId: String, out: java.io.File): Boolean {
        val enc = { s: String -> java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20") }
        val url = baseUrl() + "/v1/accounts/stickers/generate/" + enc(id) + "/file/" + enc(fileId)
        val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 8_000; readTimeout = 30_000
            setRequestProperty("X-Account-Token", secret)
        }
        try {
            if (conn.responseCode != 200) return false
            out.parentFile?.mkdirs()
            conn.inputStream.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
            return true
        } finally { conn.disconnect() }
    }

    /** A8：待我處理的好友邀請（指定對象佇列）。 */
    fun incomingInvites(secret: String): List<AccountIncomingInvite> = parseAccountIncomingInvites(
        call("/v1/accounts/invites/incoming", "GET", mapOf("X-Account-Token" to secret), null))

    /** A8：接受待處理的好友邀請 → 對方 contact。 */
    fun acceptIncoming(secret: String, id: String): FriendAcceptance = parseFriendAcceptance(
        call("/v1/accounts/invites/incoming/" + java.net.URLEncoder.encode(id, "UTF-8") + "/accept",
            "POST", mapOf("X-Account-Token" to secret), null))

    /** A8：婉拒待處理的好友邀請。 */
    fun declineIncoming(secret: String, id: String) {
        call("/v1/accounts/invites/incoming/" + java.net.URLEncoder.encode(id, "UTF-8") + "/decline",
            "POST", mapOf("X-Account-Token" to secret), null)
    }

    fun invite(secret: String) = parseFriendTicket(
        call("/v1/accounts/invites", "POST", mapOf("X-Account-Token" to secret), null)
    )

    fun accept(secret: String, code: String) = parseFriendAcceptance(
        call("/v1/accounts/invites/accept", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("code", code.trim()).toString())
    )

    /** 公開自助註冊：只送出生年、月與 Passkey 材料（不送日、不送身分、不用存取碼）。 */
    fun register(birthYear: Int, birthMonth: Int, passkey: AccountPasskey): AccountRegisterResult {
        val body = encodeAccountRegisterRequest(AccountRegisterRequest(birthYear, birthMonth, passkey))
        return parseAccountRegisterResult(call("/v1/accounts/register", "POST", emptyMap(), body))
    }

    /** 兌換一次性代碼（purpose＝device 新裝置憑證／recovery 全數遺失）。好友邀請（friend）是 M4。 */
    fun redeem(code: String, purpose: String): AccountRedeemResult {
        val body = JSONObject().put("code", code).put("purpose", purpose).toString()
        return parseAccountRedeemResult(call("/v1/accounts/redeem", "POST", emptyMap(), body))
    }

    /** 這個帳號的有效裝置清單（X-Account-Token＝裝置憑證）。 */
    fun devices(deviceSecret: String): List<AccountDevice> {
        val body = call("/v1/accounts/devices", "GET", mapOf("X-Account-Token" to deviceSecret), null)
        return parseAccountDevices(body)
    }

    /** 撤銷這帳號的一台裝置（只能撤銷自己的；200＝成功）。 */
    fun revoke(deviceSecret: String, deviceId: String) {
        val body = JSONObject().put("id", deviceId).toString()
        call("/v1/accounts/devices/revoke", "POST", mapOf("X-Account-Token" to deviceSecret), body)
    }

    /** 登出：撤銷這台裝置（X-Account-Token）；呼叫後本機再清狀態。 */
    fun logout(deviceSecret: String) {
        call("/v1/accounts/logout", "POST", mapOf("X-Account-Token" to deviceSecret), null)
    }

    /** 補發／重置復原碼（已登入的裝置）；舊碼立即失效，新碼只回這一次。 */
    fun reissueRecoveryCode(deviceSecret: String): AccountRecoveryCode = parseAccountRecoveryCode(
        call("/v1/accounts/recovery-code", "POST", mapOf("X-Account-Token" to deviceSecret), null)
    )

    /** 認領舊帳號（舊聊天身分）：用舊身分的 X-Contact-Token 取得 Passkey challenge。 */
    fun claimBegin(contactToken: String): AccountChallenge = parseAccountChallenge(
        call("/v1/accounts/claim/begin", "POST", mapOf("X-Contact-Token" to contactToken), null)
    )

    /** 認領：把舊聊天身分接到新帳號（送出生年、月與 Passkey 材料；好友與聊天沿同一個 contact_id）。 */
    fun claim(contactToken: String, birthYear: Int, birthMonth: Int, passkey: AccountPasskey): AccountRegisterResult {
        val body = encodeAccountRegisterRequest(AccountRegisterRequest(birthYear, birthMonth, passkey))
        return parseAccountRegisterResult(call("/v1/accounts/claim", "POST",
            mapOf("X-Contact-Token" to contactToken), body))
    }

    // ---------------- A26：帳號模式的語音／視訊通話（S1 2026-12-20；全部吃 X-Account-Token） ----------------
    // 通話與 signaling 都在 S1 記憶體（重啟清空）；呼叫端用 [AccountCall] 解析。長輪詢 wait=20 秒 → 逾時設 35 秒。

    /** 撥打：to（好友）或 gid（群組 2–4 人）二選一；回 {call:{…}}。 */
    fun callCreate(secret: String, to: String? = null, gid: String? = null, video: Boolean = false): JSONObject {
        val body = JSONObject().put("video", video)
        if (to != null) body.put("to", to) else if (gid != null) body.put("gid", gid)
        return JSONObject(call("/v1/accounts/calls", "POST", mapOf("X-Account-Token" to secret), body.toString()))
    }

    /** 來電／通話狀態長輪詢：回 {calls:[…]}（響我的來電＋live 清單目前狀態）。 */
    fun callsPresence(secret: String, live: List<String>, wait: Int = 20): JSONObject {
        val body = JSONObject().put("wait", wait).put("live", org.json.JSONArray(live))
        return JSONObject(call("/v1/accounts/calls/presence", "POST", mapOf("X-Account-Token" to secret), body.toString(),
            readTimeoutMs = if (wait > 0) 35_000 else 20_000))
    }

    /** 通話動作：answer／decline／hangup／cancel；回 {call:{…}}。 */
    fun callAction(secret: String, cid: String, action: String): JSONObject =
        JSONObject(call("/v1/accounts/calls/" + enc(cid) + "/" + action, "POST", mapOf("X-Account-Token" to secret), "{}"))

    /** 取一通電話目前狀態（成員）；回 {call:{…}}。 */
    fun callGet(secret: String, cid: String): JSONObject =
        JSONObject(call("/v1/accounts/calls/" + enc(cid), "GET", mapOf("X-Account-Token" to secret), null))

    /** 送 WebRTC 訊號（offer／answer／candidate／caption／bye；群組 caption 可 to="*"）；回 {ok, seq}。 */
    fun callSignal(secret: String, cid: String, to: String, signal: JSONObject): JSONObject =
        JSONObject(call("/v1/accounts/calls/" + enc(cid) + "/signal", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("to", to).put("signal", signal).toString()))

    /** 收訊號長輪詢：回 {signals:[{from,seq,signal,at}]}。 */
    fun callSignals(secret: String, cid: String, after: Int, wait: Int = 20): JSONObject =
        JSONObject(call("/v1/accounts/calls/" + enc(cid) + "/signals", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("after", after).put("wait", wait).toString(),
            readTimeoutMs = if (wait > 0) 35_000 else 20_000))

    /** ICE 設定：回 {ice_servers:[…], ttl_sec}（STUN／短效 TURN；可能空陣列＝只走 P2P）。 */
    fun callsIce(secret: String): JSONObject =
        JSONObject(call("/v1/accounts/calls/ice", "GET", mapOf("X-Account-Token" to secret), null))

    /** 登記來電推播 token（token 空＝取消該平台）；回 {ok:true}。 */
    fun accountPush(secret: String, platform: String, token: String, env: String? = null,
                    call: Boolean = true, video: Boolean = true): JSONObject {
        val body = JSONObject().put("platform", platform).put("token", token).put("call", call).put("video", video)
        if (env != null) body.put("env", env)
        return JSONObject(call("/v1/accounts/push", "POST", mapOf("X-Account-Token" to secret), body.toString()))
    }

    // ── A31（2026-12-20）解除好友・封鎖・退群・轉讓・解散（等 S1 上線；沒端點時丟 AccountServiceError 404）──
    /** 解除好友：互刪、對方不收到通知；deleteHistory=true 同時刪我這邊的紀錄。 */
    fun removeFriend(secret: String, peer: String, deleteHistory: Boolean = false) {
        call("/v1/accounts/friends/remove", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("peer", peer).put("delete_history", deleteHistory).toString())
    }
    /** 封鎖：對方訊息／通話／邀請進不來、搜不到我；對方不知道。 */
    fun blockUser(secret: String, peer: String) {
        call("/v1/accounts/blocks", "POST", mapOf("X-Account-Token" to secret), JSONObject().put("peer", peer).toString())
    }
    fun unblockUser(secret: String, peer: String) {
        call("/v1/accounts/blocks/" + enc(peer), "DELETE", mapOf("X-Account-Token" to secret), null)
    }
    /** 封鎖名單：回 {blocks:[{contact, name, at}]}。 */
    fun blocks(secret: String): JSONArray =
        JSONObject(call("/v1/accounts/blocks", "GET", mapOf("X-Account-Token" to secret), null)).optJSONArray("blocks") ?: JSONArray()
    /** 退出好友群／活動團（成員自己退）。 */
    fun leaveGroup(secret: String, gid: String, reason: String = "", deleteHistory: Boolean = false) {
        call("/v1/talk/groups/" + enc(gid) + "/leave", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("reason", reason).put("delete_history", deleteHistory).toString())
    }
    /** 轉讓群主／主辦人（只有群主可做）→ to 為接手成員 contact。 */
    fun transferGroup(secret: String, gid: String, to: String) {
        call("/v1/talk/groups/" + enc(gid) + "/transfer", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("to", to).toString())
    }
    /** 解散全群（只有群主／主辦人；不能復原；全員通知）。 */
    fun dissolveGroup(secret: String, gid: String, reason: String = "", deleteHistory: Boolean = false) {
        call("/v1/talk/groups/" + enc(gid) + "/dissolve", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("reason", reason).put("delete_history", deleteHistory).toString())
    }

    // ── A24 家庭平安（群組層 deep/safety；state＝ok|help|unknown）──
    /** GET /v1/talk/groups/<gid>/deep/safety → {safety:{statuses:[{contact,name,state,at}], week:["YYYY-MM-DD N 次"], next_appointments:[…]}}。 */
    fun groupSafety(secret: String, gid: String): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/deep/safety", "GET", mapOf("X-Account-Token" to secret), null))
            .optJSONObject("safety") ?: JSONObject()
    /** POST /v1/talk/groups/<gid>/deep/safety/report {state:"ok"|"help"} → {safety:{…}}。 */
    fun groupSafetyReport(secret: String, gid: String, state: String): JSONObject =
        JSONObject(call("/v1/talk/groups/" + enc(gid) + "/deep/safety/report", "POST", mapOf("X-Account-Token" to secret),
            JSONObject().put("state", state).toString())).optJSONObject("safety") ?: JSONObject()
}
