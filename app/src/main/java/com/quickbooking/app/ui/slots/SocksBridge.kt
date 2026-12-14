package com.quickbooking.app.ui.slots

import com.quickbooking.app.data.model.ProxyConfig
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.Charset
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Lightweight local HTTP proxy relay for SOCKS5 upstream slots.
 *
 * Android WebView's ProxyController reliably routes http:// proxies but often
 * rejects/ignores socks5:// rules (especially authenticated ones). For SOCKS5
 * slots we therefore run this tiny CONNECT/absolute-URI relay on
 * 127.0.0.1:<ephemeral> inside the slot process and point ProxyController at
 * http://127.0.0.1:<port>. Upstream connections use SOCKS5 (RFC 1928) with
 * optional username/password auth (RFC 1929) and domain-form addresses, so DNS
 * also resolves through the proxy.
 *
 * Fail-closed: any upstream handshake/auth/connect failure is answered with
 * HTTP 502 and the client connection is dropped — there is no direct fallback.
 * Pure java.net code so it is fully JVM-unit-testable.
 */
class SocksBridge(private val upstream: ProxyConfig) : Closeable {

    private var serverSocket: ServerSocket? = null

    @Volatile
    private var running: Boolean = false

    private val workers = Executors.newCachedThreadPool { r ->
        Thread(r, "socks-bridge").apply { isDaemon = true }
    }

    val localPort: Int
        get() = serverSocket?.localPort ?: -1

    /** Binds 127.0.0.1:0 and starts accepting. Returns the ephemeral port. */
    fun start(): Int {
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
        serverSocket = ss
        running = true
        Thread({ acceptLoop(ss) }, "socks-bridge-accept").apply { isDaemon = true }.start()
        return ss.localPort
    }

    override fun close() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { workers.shutdownNow() }
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (running) {
            val client = try {
                ss.accept()
            } catch (e: IOException) {
                break
            }
            try {
                workers.execute { handle(client) }
            } catch (e: Exception) {
                runCatching { client.close() }
            }
        }
    }

    private fun handle(client: Socket) {
        client.use { c ->
            val input = BufferedInputStream(c.getInputStream())
            val headerBlock = readHeaderBlock(input) ?: return
            val headerText = headerBlock.toString(Charset.forName("ISO-8859-1"))
            val requestLine = headerText.lineSequence().firstOrNull()?.trim().orEmpty()
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                writeStatus(c, 400, "Bad Request")
                return
            }
            val method = parts[0].uppercase()
            val target = parts[1]
            val (host, port, originPath) = when {
                method == "CONNECT" -> {
                    val hp = parseAuthority(target) ?: run {
                        writeStatus(c, 400, "Bad CONNECT target")
                        return
                    }
                    Triple(hp.first, hp.second, null)
                }
                target.contains("://") -> {
                    val hp = parseAbsoluteUri(target) ?: run {
                        writeStatus(c, 400, "Bad absolute URI")
                        return
                    }
                    Triple(hp.first, hp.second, hp.third)
                }
                else -> {
                    writeStatus(c, 501, "Only CONNECT and absolute-form requests are supported")
                    return
                }
            }

            val remote = socksConnect(host, port)
            if (remote == null) {
                // Fail-closed: never fall back to a direct connection.
                writeStatus(c, 502, "Bad Gateway")
                return
            }
            remote.use { r ->
                val out = c.getOutputStream()
                if (method == "CONNECT") {
                    out.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.US_ASCII))
                } else {
                    // Rewrite absolute-form request line to origin-form; forward
                    // the remaining header block verbatim, then stream the body.
                    val restHeaders = headerText.substringAfter('\n')
                    val rewritten = "$method $originPath ${parts.getOrElse(2) { "HTTP/1.1" }}\r\n$restHeaders"
                    r.getOutputStream().write(rewritten.toByteArray(Charset.forName("ISO-8859-1")))
                    r.getOutputStream().flush()
                }
                out.flush()
                relay(c, input, r)
            }
        }
    }

    private fun relay(client: Socket, clientIn: InputStream, remote: Socket) {
        val remoteIn = remote.getInputStream()
        val toRemote = Thread({
            try {
                copy(clientIn, remote.getOutputStream())
            } catch (e: Exception) {
                // peer closed; fall through to close both sockets
            } finally {
                runCatching { remote.shutdownOutput() }
                runCatching { client.close() }
            }
        }, "socks-bridge-up").apply { isDaemon = true }
        toRemote.start()
        try {
            copy(remoteIn, client.getOutputStream())
        } catch (e: Exception) {
            // peer closed
        } finally {
            runCatching { client.shutdownOutput() }
            runCatching { remote.close() }
        }
        // Give the upload thread a brief chance to finish; sockets are closed
        // by the caller (use{}) regardless.
        try {
            toRemote.join(2000)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun copy(input: InputStream, output: OutputStream) {
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            output.write(buf, 0, n)
            output.flush()
        }
    }

    /** SOCKS5 handshake + CONNECT (domain form). Returns null on any failure. */
    private fun socksConnect(host: String, port: Int): Socket? {
        val wantAuth = upstream.username.isNotBlank()
        var socket: Socket? = null
        return try {
            val s = Socket()
            socket = s
            s.connect(InetSocketAddress(upstream.host.trim(), upstream.port), 10_000)
            s.tcpNoDelay = true
            val inn = s.getInputStream()
            val out = s.getOutputStream()

            // Greeting: VER=5, NMETHODS, METHODS (0=none, 2=user/pass)
            if (wantAuth) {
                out.write(byteArrayOf(5, 2, 0, 2))
            } else {
                out.write(byteArrayOf(5, 1, 0))
            }
            out.flush()
            val ver = inn.read()
            val method = inn.read()
            if (ver != 5 || method < 0) throw IOException("SOCKS5 greeting rejected")
            if (method == 2) {
                if (!wantAuth) throw IOException("SOCKS5 server requires auth")
                val user = upstream.username.toByteArray(Charsets.UTF_8)
                val pass = upstream.password.toByteArray(Charsets.UTF_8)
                require(user.size in 1..255 && pass.size <= 255)
                out.write(byteArrayOf(1, user.size.toByte()))
                out.write(user)
                out.write(byteArrayOf(pass.size.toByte()))
                out.write(pass)
                out.flush()
                val aVer = inn.read()
                val aStatus = inn.read()
                if (aVer != 1 || aStatus != 0) throw IOException("SOCKS5 auth failed")
            } else if (method != 0) {
                throw IOException("SOCKS5 method not acceptable: $method")
            }

            // Request: VER=5 CMD=1 RSV=0 ATYP=3(domain) LEN HOST PORT
            val hostBytes = host.toByteArray(Charsets.UTF_8)
            require(hostBytes.isNotEmpty() && hostBytes.size <= 255)
            val req = ByteArrayOutputStream()
            req.write(byteArrayOf(5, 1, 0, 3, hostBytes.size.toByte()))
            req.write(hostBytes)
            req.write((port ushr 8) and 0xFF)
            req.write(port and 0xFF)
            out.write(req.toByteArray())
            out.flush()

            val rVer = inn.read()
            val rRep = inn.read()
            val rRsv = inn.read()
            val rAtyp = inn.read()
            if (rVer != 5 || rRep != 0 || rRsv != 0 || rAtyp < 0) {
                throw IOException("SOCKS5 connect rejected rep=$rRep")
            }
            when (rAtyp) {
                1 -> skipFully(inn, 4 + 2)
                3 -> {
                    val len = inn.read()
                    if (len < 0) throw IOException("SOCKS5 bad reply")
                    skipFully(inn, len + 2)
                }
                4 -> skipFully(inn, 16 + 2)
                else -> throw IOException("SOCKS5 bad atyp $rAtyp")
            }
            socket = null // ownership transferred to caller
            s
        } catch (e: Exception) {
            runCatching { socket?.close() }
            null
        }
    }

    private fun skipFully(input: InputStream, count: Int) {
        var remaining = count
        while (remaining > 0) {
            val skipped = input.skip(remaining.toLong())
            if (skipped <= 0) {
                if (input.read() < 0) throw IOException("SOCKS5 reply truncated")
                remaining--
            } else {
                remaining -= skipped.toInt()
            }
        }
    }

    /** Reads until CRLFCRLF (or LFLF), capped at 64 KiB. Returns the raw block. */
    private fun readHeaderBlock(input: InputStream): ByteArray? {
        val buf = ByteArrayOutputStream(1024)
        var matched = 0 // progress matching "\r\n\r\n"
        val pattern = byteArrayOf(13, 10, 13, 10)
        while (buf.size() < 64 * 1024) {
            val b = input.read()
            if (b < 0) return if (buf.size() > 0) buf.toByteArray() else null
            buf.write(b)
            matched = when {
                b == pattern[matched].toInt() -> matched + 1
                b == 13 -> 1
                else -> 0
            }
            if (matched == 4) break
            // tolerate LF-only line endings
            if (buf.size() >= 2) {
                val arr = buf.toByteArray()
                if (arr[arr.size - 2] == 10.toByte() && arr[arr.size - 1] == 10.toByte()) break
            }
        }
        return buf.toByteArray()
    }

    private fun writeStatus(client: Socket, code: Int, label: String) {
        runCatching {
            client.getOutputStream().write(
                "HTTP/1.1 $code $label\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    .toByteArray(Charsets.US_ASCII)
            )
            client.getOutputStream().flush()
        }
    }

    private fun parseAuthority(authority: String): Pair<String, Int>? {
        val a = authority.trim()
        val idx = a.lastIndexOf(':')
        if (idx <= 0 || idx == a.lastIndex) return null
        val host = a.substring(0, idx).trim()
        val port = a.substring(idx + 1).trim().toIntOrNull() ?: return null
        if (host.isBlank() || port !in 1..65535) return null
        return host to port
    }

    /** Parses http://host[:port]/path -> (host, port, origin-form path incl. query). */
    private fun parseAbsoluteUri(uri: String): Triple<String, Int, String>? {
        val schemeEnd = uri.indexOf("://")
        if (schemeEnd < 0) return null
        val scheme = uri.substring(0, schemeEnd).lowercase()
        val rest = uri.substring(schemeEnd + 3)
        val slash = rest.indexOf('/')
        val authority = if (slash >= 0) rest.substring(0, slash) else rest
        val path = if (slash >= 0) rest.substring(slash) else "/"
        val hp = parseAuthority(
            if (authority.contains(':')) authority else "$authority:${if (scheme == "https") 443 else 80}"
        ) ?: return null
        return Triple(hp.first, hp.second, path)
    }
}
