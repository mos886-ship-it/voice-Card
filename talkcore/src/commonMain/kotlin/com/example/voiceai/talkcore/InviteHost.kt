package com.example.voiceai.talkcore

object InviteHost {
    /** A LAN address in an invitation needs a same-network reminder, without DNS lookups. */
    fun isLanOnly(host: String): Boolean {
        val value = host.lowercase().removeSurrounding("[", "]").trimEnd('.')
        if (value.contains(':')) {
            return value == "::1" || value.startsWith("fc") || value.startsWith("fd") ||
                value.take(3) in setOf("fe8", "fe9", "fea", "feb")
        }
        val octets = value.split('.').mapNotNull(String::toIntOrNull)
        if (octets.size == 4 && octets.all { it in 0..255 }) {
            val first = octets[0]
            val second = octets[1]
            return first == 10 || first == 127 || (first == 172 && second in 16..31) ||
                (first == 192 && second == 168) || (first == 169 && second == 254)
        }
        return value.isNotEmpty() && ('.' !in value || value.endsWith(".local"))
    }
}
