package com.wbbridge.app.server

import android.util.Log
import com.wbbridge.app.account.Account
import com.wbbridge.app.net.ModelCatalog
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 只监听回环地址的 OpenAI 兼容端点。
 *
 * 目前实现 `/v1/models` 与 `/health`；chat 在下一步接。请求按字节读：
 * body 里可能有中文，先转字符再按字符数读会和 Content-Length 对不上。
 *
 * 每个请求都要带共享密钥，因为端点背后握着一个账号凭证；同设备上的
 * 其它应用即使能连上端口，没有密钥也用不了。
 */
class LocalServer(
    private val port: Int,
    private val apiKey: () -> String,
    private val account: () -> Account?,
) {

    private val running = AtomicBoolean(false)
    private val pool = Executors.newCachedThreadPool()
    private var socket: ServerSocket? = null

    fun start(): Boolean {
        if (!running.compareAndSet(false, true)) return true
        val bound = try {
            ServerSocket(port, 32, InetAddress.getByName("127.0.0.1"))
        } catch (e: Exception) {
            running.set(false)
            ServerStatus.lastError = e.message ?: "端口 $port 被占用"
            return false
        }
        socket = bound
        Thread {
            while (running.get()) {
                val client = try {
                    bound.accept()
                } catch (e: SocketException) {
                    break
                } catch (e: Exception) {
                    if (running.get()) Log.w(TAG, "accept failed", e)
                    continue
                }
                pool.submit { handle(client) }
            }
        }.apply {
            isDaemon = true
            name = "wb-accept"
            start()
        }
        Log.i(TAG, "listening on 127.0.0.1:$port")
        return true
    }

    fun stop() {
        running.set(false)
        runCatching { socket?.close() }
        socket = null
        pool.shutdownNow()
    }

    private fun handle(client: Socket) {
        client.use { conn ->
            runCatching {
                conn.soTimeout = 20_000
                val input = BufferedInputStream(conn.getInputStream())
                val output = BufferedOutputStream(conn.getOutputStream())

                val requestLine = readLine(input) ?: return@use
                val headers = HashMap<String, String>()
                while (true) {
                    val line = readLine(input) ?: return@use
                    if (line.isEmpty()) break
                    val index = line.indexOf(':')
                    if (index > 0) {
                        headers[line.substring(0, index).trim().lowercase()] =
                            line.substring(index + 1).trim()
                    }
                }
                drain(input, headers["content-length"]?.toIntOrNull() ?: 0)

                val method = requestLine.substringBefore(' ')
                val path = requestLine.split(' ').getOrNull(1)?.substringBefore('?').orEmpty()

                val presented = headers["authorization"].orEmpty().trim()
                    .let { if (it.startsWith("Bearer ", ignoreCase = true)) it.substring(7).trim() else it }
                    .ifEmpty { headers["x-api-key"].orEmpty().trim() }
                    .ifEmpty { headers["api-key"].orEmpty().trim() }
                if (presented != apiKey()) {
                    send(output, 401, errorJson("invalid api key", "unauthorized"))
                    return@use
                }

                // 绑定回环不等于只能被本机访问：网页可以把域名解析到 127.0.0.1
                // 再发请求。要求 Host 是本机名，挡掉 DNS rebinding。
                if (!hostAllowed(headers["host"])) {
                    send(output, 403, errorJson("host not allowed", "host_not_allowed"))
                    return@use
                }

                ServerStatus.bump()

                when {
                    method == "GET" && path == "/v1/models" -> models(output)
                    method == "GET" && (path == "/health" || path == "/healthz") ->
                        send(output, 200, "{\"ok\":true,\"service\":\"wb-bridge\",\"port\":$port}")
                    else -> send(output, 404, errorJson("not found", "not_found"))
                }
            }.onFailure { Log.e(TAG, "request failed", it) }
        }
    }

    private fun models(output: OutputStream) {
        val current = account()
        if (current == null) {
            send(output, 401, errorJson("no account selected", "no_account"))
            return
        }
        val ids = try {
            ModelCatalog.list(current)
        } catch (e: Exception) {
            send(output, 502, errorJson("model catalog unavailable: ${e.message ?: "upstream error"}", "upstream_error"))
            return
        }
        val data = ids.joinToString(",") { id ->
            "{\"id\":\"${id.replace("\"", "")}\",\"object\":\"model\",\"owned_by\":\"workbuddy\"}"
        }
        send(output, 200, "{\"object\":\"list\",\"data\":[$data]}")
    }

    /** `Host` 必须是本机名字；没有 Host（HTTP/1.0）的请求放行。 */
    private fun hostAllowed(host: String?): Boolean {
        val value = host?.trim().orEmpty()
        if (value.isEmpty()) return true
        val name = if (value.startsWith("[")) {
            value.substringBefore(']') + "]"
        } else {
            value.substringBefore(':')
        }
        return name.equals("127.0.0.1", ignoreCase = true) ||
            name.equals("localhost", ignoreCase = true) ||
            name == "[::1]"
    }

    /** 读掉请求体，避免客户端在等我们收完时被 RST。 */
    private fun drain(input: InputStream, length: Int) {
        if (length <= 0) return
        val buffer = ByteArray(minOf(length, 16 * 1024))
        var left = length
        while (left > 0) {
            val read = input.read(buffer, 0, minOf(left, buffer.size))
            if (read < 0) return
            left -= read
        }
    }

    private fun readLine(input: InputStream): String? {
        val builder = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (builder.isEmpty()) null else builder.toString()
            if (b == '\n'.code) return builder.toString().removeSuffix("\r")
            builder.append(b.toChar())
        }
    }

    private fun send(output: OutputStream, code: Int, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val reason = when (code) {
            200 -> "OK"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            502 -> "Bad Gateway"
            else -> "Error"
        }
        val head = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        output.write(head.toByteArray(StandardCharsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private fun errorJson(message: String, type: String): String =
        "{\"error\":{\"message\":\"${message.replace("\"", "'")}\",\"type\":\"$type\"}}"

    private companion object {
        const val TAG = "WBBridge"
    }
}
