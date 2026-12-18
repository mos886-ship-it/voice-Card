package com.example.wristai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class PhotoRelay(private val endpoint: String, private val token: String) {
    suspend fun relayPut(peer: String, photoId: String, sealed: ByteArray): Int = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "POST"; doOutput = true; connectTimeout = 8_000; readTimeout = 30_000
                setRequestProperty("Content-Type", "application/octet-stream")
                setRequestProperty("X-Contact-Token", token)
                setRequestProperty("X-To", peer)
                setRequestProperty("X-Photo", photoId)
                setFixedLengthStreamingMode(sealed.size)
            }
            try { conn.outputStream.use { it.write(sealed) }; conn.responseCode } finally { conn.disconnect() }
        }.getOrDefault(0)
    }

    suspend fun relayGet(sender: String, photoId: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val url = endpoint + "?from=" + java.net.URLEncoder.encode(sender, "UTF-8") + "&photo=" + photoId
            val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 8_000; readTimeout = 30_000
                setRequestProperty("X-Contact-Token", token)
            }
            try {
                if (conn.responseCode != 200) { DirectDiag.log("relay get ${DirectDiag.short(photoId)} -> ${conn.responseCode}"); null }
                else conn.inputStream.use { stream ->
                    val result = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        check(result.size() + count <= 1_600_000)
                        result.write(buffer, 0, count)
                    }
                    result.toByteArray()
                }
            } finally { conn.disconnect() }
        }.getOrNull()
    }
}
