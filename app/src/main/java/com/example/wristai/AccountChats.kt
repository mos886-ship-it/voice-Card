package com.example.wristai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 帳號好友（/v1/accounts 的一對一）聊過的對象：主機目前沒有「對話清單」API，
 * 先把每個對象的最後一則記在手機，讓聊天「對話」分頁列得出來（只列聊過的，照最近訊息排）。
 */
object AccountChats {
    data class Last(val peer: String, val name: String, val text: String, val at: Long, val mine: Boolean)

    private fun prefs(c: Context) = c.getSharedPreferences("account_chats", Context.MODE_PRIVATE)

    fun load(c: Context): List<Last> {
        val arr = runCatching { JSONArray(prefs(c).getString("last", "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Last(o.optString("peer"), o.optString("name"), o.optString("text"), o.optLong("at"), o.optBoolean("mine"))
        }.sortedByDescending { it.at }
    }

    fun record(c: Context, peer: String, name: String, text: String, at: Long, mine: Boolean) {
        val old = load(c).filterNot { it.peer == peer }
        val row = Last(peer, name.ifBlank { old.firstOrNull { it.peer == peer }?.name.orEmpty() }, text, at, mine)
        val arr = JSONArray()
        (listOf(row) + old).take(100).forEach { k ->
            arr.put(JSONObject().put("peer", k.peer).put("name", k.name).put("text", k.text).put("at", k.at).put("mine", k.mine))
        }
        prefs(c).edit().putString("last", arr.toString()).apply()
    }
}


/** 好友顯示名稱（這台手機自己取；主機只有 contact id，沒有名字）。 */
object FriendRemark {
    private fun prefs(c: Context) = c.getSharedPreferences("friend_remark", Context.MODE_PRIVATE)

    fun load(c: Context): Map<String, String> {
        val arr = runCatching { JSONArray(prefs(c).getString("names", "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            o.optString("id") to o.optString("name")
        }.filter { it.first.isNotBlank() && it.second.isNotBlank() }.toMap()
    }

    fun set(c: Context, id: String, name: String) {
        val now = load(c) - id
        val next = if (name.isBlank()) now else now + (id to name.trim().take(24))
        val arr = JSONArray()
        next.forEach { (k, v) -> arr.put(JSONObject().put("id", k).put("name", v)) }
        prefs(c).edit().putString("names", arr.toString()).apply()
    }
}
