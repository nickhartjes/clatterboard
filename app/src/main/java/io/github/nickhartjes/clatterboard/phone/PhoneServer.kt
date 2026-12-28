package io.github.nickhartjes.clatterboard.phone

import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.time.DateTimeException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * A very small web server for phones on the same network. Every address starts with [token], which
 * is only in the QR code on the TV; without it there is no answer beyond "not found".
 */
class PhoneServer(private val token: String, private val api: PhoneApi, private val file: (String) -> ByteArray?) {
    private val socket = ServerSocket()
    private val workers = ThreadPoolExecutor(0, 4, 10, TimeUnit.SECONDS, ArrayBlockingQueue(1)) { job ->
        Thread(job, "phone-request").apply { isDaemon = true }
    }
    val port: Int get() = socket.localPort

    /** Takes [preferred], so that a bookmark on the phone keeps working, or else any free port. */
    fun start(preferred: Int) {
        socket.reuseAddress = true
        try {
            socket.bind(InetSocketAddress(preferred))
        } catch (_: IOException) {
            socket.bind(InetSocketAddress(0))
        }
        thread(name = "phone-server", isDaemon = true) {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: IOException) {
                    continue
                }
                try {
                    workers.execute { client.use(::serve) }
                } catch (_: RejectedExecutionException) {
                    client.close() // busy, or stopping
                }
            }
        }
    }

    fun stop() {
        socket.close()
        workers.shutdownNow()
    }

    private class Reply(val status: String, val type: String, val body: ByteArray)

    private fun serve(client: Socket) = try {
        client.soTimeout = 5_000
        val reply = answer(BufferedInputStream(client.getInputStream()))
        val head = "HTTP/1.1 ${reply.status}\r\nContent-Type: ${reply.type}\r\nContent-Length: ${reply.body.size}\r\n" +
            "Connection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n" +
            "X-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\n" +
            "Content-Security-Policy: default-src 'self'; style-src 'unsafe-inline'; script-src 'unsafe-inline'\r\n\r\n"
        client.getOutputStream().run {
            write(head.toByteArray())
            write(reply.body)
            flush()
        }
    } catch (_: IOException) {
        // The phone has gone; there is nobody left to tell.
    }

    private fun answer(input: InputStream): Reply {
        val request = line(input).split(' ')
        if (request.size != 3) return text("400 Bad Request", "Bad request")
        var length = 0
        repeat(MAX_HEADERS) {
            val header = line(input)
            if (header.isEmpty()) return route(request[0], request[1], length, input)
            if (header.startsWith("Content-Length:", ignoreCase = true)) {
                length = header.substringAfter(':').trim().toIntOrNull() ?: -1
            }
        }
        return text("431 Request Header Fields Too Large", "Too large")
    }

    private fun route(method: String, target: String, length: Int, input: InputStream): Reply {
        val path = target.substringBefore('?').removePrefix("/").split('/')
        // Compared in constant time, so that the time taken gives nothing away.
        if (!MessageDigest.isEqual(path[0].toByteArray(), token.toByteArray())) {
            return text(
                "404 Not Found",
                "Not found",
            )
        }
        val name = path.getOrElse(1) { "" }
        if (method == "GET") {
            return when (name) {
                "" -> file("phone.html")?.let { Reply("200 OK", "text/html; charset=utf-8", it) }
                "font" -> file("font")?.let { Reply("200 OK", "font/ttf", it) }
                "state" -> json("200 OK", api.state())
                else -> null
            } ?: text("404 Not Found", "Not found")
        }
        if (method != "POST") return text("405 Method Not Allowed", "Not allowed")
        if (length !in 0..MAX_BODY) return text("413 Content Too Large", "Too large")
        return try {
            json("200 OK", api.act(name, JSONObject(String(read(input, length), Charsets.UTF_8))))
        } catch (e: PhoneApi.Refused) {
            json("400 Bad Request", JSONObject().put("error", e.message))
        } catch (_: JSONException) {
            json("400 Bad Request", JSONObject().put("error", "Something is missing."))
        } catch (_: DateTimeException) {
            json("400 Bad Request", JSONObject().put("error", "That is not a date or time."))
        }
    }

    private fun line(input: InputStream): String {
        val line = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) throw IOException("Request ended early")
            if (c == '\n'.code) return line.toString().trimEnd('\r')
            if (line.length >= MAX_LINE) throw IOException("Line too long")
            line.append(c.toChar())
        }
    }

    private fun read(input: InputStream, length: Int): ByteArray {
        val body = ByteArray(length)
        var have = 0
        while (have < length) {
            val n = input.read(body, have, length - have)
            if (n < 0) throw IOException("Request ended early")
            have += n
        }
        return body
    }

    private fun text(status: String, body: String) = Reply(status, "text/plain; charset=utf-8", body.toByteArray())
    private fun json(status: String, body: JSONObject) =
        Reply(status, "application/json; charset=utf-8", body.toString().toByteArray())

    private companion object {
        const val MAX_LINE = 4096
        const val MAX_HEADERS = 64
        const val MAX_BODY = 16 * 1024
    }
}
