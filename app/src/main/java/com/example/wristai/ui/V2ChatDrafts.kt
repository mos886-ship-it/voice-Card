package com.example.wristai.ui

import android.content.SharedPreferences

/**
 * 對話草稿：每個帳號、每個對話各一份，存在模擬工作區自己的 SharedPreferences（key「chatDraft:帳號:對話」），
 * 關掉 App 再開也還在；清空輸入或送出就刪掉。V2Chat 照舊當 MutableMap 用。
 */
internal class SavedChatDrafts(private val prefs: SharedPreferences, private val map: MutableMap<Pair<Int,Int>,String> = mutableMapOf()) :
    MutableMap<Pair<Int,Int>,String> by map {
    init {
        prefs.all.forEach { (k,v) ->
            if(k.startsWith(PREFIX) && v is String) {
                val ids=k.removePrefix(PREFIX).split(":").mapNotNull {it.toIntOrNull()}
                if(ids.size==2) map[ids[0] to ids[1]]=v
            }
        }
    }
    override fun put(key:Pair<Int,Int>,value:String):String? {
        val old=map.put(key,value)
        if(old!=value) prefs.edit().putString(name(key),value).apply()
        return old
    }
    override fun remove(key:Pair<Int,Int>):String? {
        val old=map.remove(key)
        if(old!=null) prefs.edit().remove(name(key)).apply()
        return old
    }
    companion object {
        const val PREFIX="chatDraft:"
        fun name(key:Pair<Int,Int>)="$PREFIX${key.first}:${key.second}"
    }
}
