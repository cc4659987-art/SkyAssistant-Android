package com.sky.assistant

import android.os.Handler
import android.os.Looper
import com.sky.assistant.core.Cancellable
import com.sky.assistant.core.Json
import com.sky.assistant.core.Llm
import com.sky.assistant.core.Session
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Talks to your own backend. The model provider's key is never on the phone. */
internal class HttpLlm(private val url: String, private val token: String, private val session: Session) : Llm {
    private val main = Handler(Looper.getMainLooper())

    override fun next(request: String, done: (Result<String>) -> Unit): Cancellable {
        val cancelled = AtomicBoolean(false)
        val open = AtomicReference<HttpURLConnection?>(null)
        Thread {
            val result = try {
                Result.success(call(request, cancelled, open))
            } catch (e: IOException) {
                Result.failure<String>(Exception("No connection to the server."))
            } catch (e: Exception) {
                Result.failure<String>(Exception(e.message ?: "Unexpected reply."))
            }
            main.post { if (!cancelled.get() && session.live) done(result) }
        }.start()
        return object : Cancellable {
            override fun cancel() {
                cancelled.set(true)
                Thread { open.get()?.disconnect() }.start()
            }
        }
    }

    private fun call(body: String, cancelled: AtomicBoolean, open: AtomicReference<HttpURLConnection?>): String {
        require(url.startsWith("https://")) { "The server address must start with https://" }
        val c = URL(url.trimEnd('/') + "/v1/next").openConnection() as HttpURLConnection
        open.set(c)
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 10_000
            c.readTimeout = 25_000
            c.instanceFollowRedirects = false
            c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (cancelled.get() || !session.live) throw IOException("cancelled") // nothing leaves after STOP
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            if (code != 200) throw Exception(when (code) {
                401 -> "The device token was rejected."
                429 -> "The usage limit was reached."
                else -> "The server returned error $code."
            })
            val text = c.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
                val buffer = CharArray(20_000)
                var length = 0
                while (length < buffer.size) {
                    val n = r.read(buffer, length, buffer.size - length)
                    if (n < 0) break
                    length += n
                }
                String(buffer, 0, length)
            }
            val reply = Json.parse(text) as? Map<*, *> ?: throw Exception("Unexpected reply.")
            val action = reply["action"] ?: throw Exception("The reply had no action.")
            return Json.write(action)
        } finally {
            c.disconnect()
        }
    }
}
