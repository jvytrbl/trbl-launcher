package com.jvytrbl.lyrics.music

import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** One request at a time, with nothing that stays open afterwards */
internal object Http {
    class Response(val status: Int, val bytes: ByteArray) {
        val text get() = bytes.toString(Charsets.UTF_8)
    }

    private const val UserAgent = "LyricsClient/1.0 (Android)"

    fun get(url: String, vararg parameters: Pair<String, String?>): Response {
        val address = Uri.parse(url).buildUpon()
            .apply { for ((name, value) in parameters) if (value != null) appendQueryParameter(name, value) }.build()
        return load(address.toString(), maxBytes = 2_000_000)
    }

    /** @throws IOException also if there is more than [maxBytes] */
    fun load(url: String, maxBytes: Int): Response {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("User-Agent", UserAgent)
            val status = connection.responseCode
            if (status != 200) return Response(status, ByteArray(0))
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            connection.inputStream.use { input ->
                while (true) {
                    val size = input.read(buffer)
                    if (size < 0) break
                    if (out.size() + size > maxBytes) throw IOException("Too large")
                    out.write(buffer, 0, size)
                }
            }
            return Response(status, out.toByteArray())
        } finally {
            connection.disconnect()
        }
    }
}
