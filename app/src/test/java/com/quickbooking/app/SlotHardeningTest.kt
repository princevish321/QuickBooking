package com.quickbooking.app

import com.quickbooking.app.data.model.ProxyConfig
import com.quickbooking.app.ui.slots.SlotWebDataWipe
import com.quickbooking.app.ui.slots.SocksBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files

/**
 * JVM tests for the slot hardening fixes: the local HTTP→SOCKS5 bridge
 * (handshake, auth, forwarding, fail-closed) and the full WebView storage
 * wipe used by "New Random Device" (pendingReset).
 */
class SlotHardeningTest {

    // ------------------------------------------------------------------
    // Fake servers (test doubles for the SOCKS5 upstream and echo target)
    // ------------------------------------------------------------------

    private class EchoServer : AutoCloseable {
        private val server = ServerSocket(0)
        val port: Int = server.localPort
        @Volatile private var running = true

        init {
            Thread({
                while (running) {
                    val s = try { server.accept() } catch (e: Exception) { break }
                    Thread({
                        s.use { sock ->
                            try {
                                val buf = ByteArray(1024)
                                val inn = sock.getInputStream()
                                val out = sock.getOutputStream()
                                while (true) {
                                    val n = inn.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n); out.flush()
                                }
                            } catch (e: Exception) { }
                        }
                    }).apply { isDaemon = true }.start()
                }
            }).apply { isDaemon = true }.start()
        }

        override fun close() {
            running = false
            runCatching { server.close() }
        }
    }

    /** Reads one line, replies "GOT:<line>", then echoes the rest. */
    private class FirstLineServer : AutoCloseable {
        private val server = ServerSocket(0)
        val port: Int = server.localPort
        @Volatile private var running = true
        @Volatile var firstLine: String = ""

        init {
            Thread({
                while (running) {
                    val s = try { server.accept() } catch (e: Exception) { break }
                    Thread({
                        s.use { sock ->
                            try {
                                val inn = sock.getInputStream()
                                val out = sock.getOutputStream()
                                val line = readLineRaw(inn)
                                firstLine = line
                                out.write("GOT:$line\r\n".toByteArray(Charsets.US_ASCII))
                                out.flush()
                                val buf = ByteArray(1024)
                                while (true) {
                                    val n = inn.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n); out.flush()
                                }
                            } catch (e: Exception) { }
                        }
                    }).apply { isDaemon = true }.start()
                }
            }).apply { isDaemon = true }.start()
        }

        private fun readLineRaw(input: InputStream): String {
            val sb = StringBuilder()
            while (true) {
                val b = input.read()
                if (b < 0) break
                if (b == 10) break
                if (b != 13) sb.append(b.toChar())
            }
            return sb.toString()
        }

        override fun close() {
            running = false
            runCatching { server.close() }
        }
    }

    private class FakeSocksServer(
        private val expectedUser: String?,
        private val expectedPass: String?,
        private val targetPort: Int
    ) : AutoCloseable {
        private val server = ServerSocket(0)
        val port: Int = server.localPort
        @Volatile private var running = true
        @Volatile var lastAuthUser: String? = null
        @Volatile var lastAuthPass: String? = null
        @Volatile var lastRequestedHost: String? = null
        @Volatile var lastRequestedPort: Int = -1

        init {
            Thread({
                while (running) {
                    val s = try { server.accept() } catch (e: Exception) { break }
                    Thread({ handle(s) }).apply { isDaemon = true }.start()
                }
            }).apply { isDaemon = true }.start()
        }

        private fun handle(client: Socket) {
            client.use { c ->
                try {
                    val inn = c.getInputStream()
                    val out = c.getOutputStream()
                    val ver = inn.read()
                    val nMethods = inn.read()
                    if (ver != 5 || nMethods < 0) return
                    val methods = ByteArray(nMethods)
                    readFully(inn, methods)
                    val wantAuth = expectedUser != null
                    if (wantAuth && 2 !in methods.map { it.toInt() }) {
                        out.write(byteArrayOf(5, 0xFF.toByte())); out.flush(); return
                    }
                    out.write(byteArrayOf(5, if (wantAuth) 2 else 0)); out.flush()
                    if (wantAuth) {
                        val aVer = inn.read()
                        val ulen = inn.read()
                        if (aVer != 1 || ulen < 0) return
                        val userBytes = ByteArray(ulen); readFully(inn, userBytes)
                        val plen = inn.read()
                        if (plen < 0) return
                        val passBytes = ByteArray(plen); readFully(inn, passBytes)
                        lastAuthUser = userBytes.toString(Charsets.UTF_8)
                        lastAuthPass = passBytes.toString(Charsets.UTF_8)
                        val ok = lastAuthUser == expectedUser && lastAuthPass == expectedPass
                        out.write(byteArrayOf(1, if (ok) 0 else 1)); out.flush()
                        if (!ok) return
                    }
                    val rVer = inn.read(); inn.read(); inn.read()
                    val atyp = inn.read()
                    if (rVer != 5) return
                    val host: String
                    when (atyp) {
                        3 -> {
                            val len = inn.read()
                            val hb = ByteArray(len); readFully(inn, hb)
                            host = hb.toString(Charsets.UTF_8)
                        }
                        1 -> {
                            val b = ByteArray(4); readFully(inn, b)
                            host = b.joinToString(".") { (it.toInt() and 0xFF).toString() }
                        }
                        else -> return
                    }
                    val hi = inn.read(); val lo = inn.read()
                    lastRequestedHost = host
                    lastRequestedPort = (hi shl 8) or lo
                    val target = Socket()
                    target.connect(InetSocketAddress("127.0.0.1", targetPort), 5000)
                    target.use { t ->
                        out.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0)); out.flush()
                        relayBoth(c, inn, out, t)
                    }
                } catch (e: Exception) {
                    // test double: drop the connection
                }
            }
        }

        private fun relayBoth(client: Socket, clientIn: InputStream, clientOut: OutputStream, target: Socket) {
            val up = Thread({
                try { copy(clientIn, target.getOutputStream()) } catch (e: Exception) { }
                runCatching { target.close() }
            }).apply { isDaemon = true }
            up.start()
            try { copy(target.getInputStream(), clientOut) } catch (e: Exception) { }
            runCatching { client.close() }
            try { up.join(2000) } catch (e: InterruptedException) { }
        }

        override fun close() {
            running = false
            runCatching { server.close() }
        }
    }

    private fun clientToBridge(bridgePort: Int): Socket {
        val s = Socket()
        s.connect(InetSocketAddress("127.0.0.1", bridgePort), 5000)
        s.soTimeout = 5000
        return s
    }

    private fun readLine(socket: Socket): String {
        val sb = StringBuilder()
        val inn = socket.getInputStream()
        while (true) {
            val b = inn.read()
            if (b < 0) break
            if (b == 10) break
            if (b != 13) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun readExactly(socket: Socket, count: Int): String {
        val buf = ByteArray(count)
        readFully(socket.getInputStream(), buf)
        return buf.toString(Charsets.UTF_8)
    }

    /** Consumes header lines until the blank line after a status line already read. */
    private fun drainHeaders(socket: Socket) {
        while (true) {
            val line = readLine(socket)
            if (line.isEmpty()) break
        }
    }

    private fun upstream(socksPort: Int, user: String = "", pass: String = "") =
        ProxyConfig(scheme = "SOCKS5", host = "127.0.0.1", port = socksPort, username = user, password = pass)

    // ------------------------------------------------------------------
    // Bridge: CONNECT forwarding (no auth / with auth / wrong password)
    // ------------------------------------------------------------------

    @Test(timeout = 20_000)
    fun socksBridgeConnectForwardsBytesWithoutAuth() {
        EchoServer().use { echo ->
            FakeSocksServer(expectedUser = null, expectedPass = null, targetPort = echo.port).use { socks ->
                SocksBridge(upstream(socks.port)).use { bridge ->
                    bridge.start()
                    clientToBridge(bridge.localPort).use { client ->
                        client.getOutputStream().write(
                            "CONNECT example.com:443 HTTP/1.1\r\nHost: example.com\r\n\r\n"
                                .toByteArray(Charsets.US_ASCII)
                        )
                        client.getOutputStream().flush()
                        assertEquals(
                            "HTTP/1.1 200 Connection Established",
                            readLine(client)
                        )
                        drainHeaders(client)
                        assertEquals("example.com", socks.lastRequestedHost)
                        assertEquals(443, socks.lastRequestedPort)
                        client.getOutputStream().write("hello-bridge".toByteArray(Charsets.UTF_8))
                        client.getOutputStream().flush()
                        assertEquals("hello-bridge", readExactly(client, "hello-bridge".length))
                    }
                }
            }
        }
    }

    @Test(timeout = 20_000)
    fun socksBridgeConnectUsesUsernamePasswordAuth() {
        EchoServer().use { echo ->
            FakeSocksServer(expectedUser = "alice", expectedPass = "s3cret", targetPort = echo.port).use { socks ->
                SocksBridge(upstream(socks.port, user = "alice", pass = "s3cret")).use { bridge ->
                    bridge.start()
                    clientToBridge(bridge.localPort).use { client ->
                        client.getOutputStream().write(
                            "CONNECT internal.example:8443 HTTP/1.1\r\nHost: internal.example\r\n\r\n"
                                .toByteArray(Charsets.US_ASCII)
                        )
                        client.getOutputStream().flush()
                        assertTrue(readLine(client).contains("200"))
                        drainHeaders(client)
                        assertEquals("alice", socks.lastAuthUser)
                        assertEquals("s3cret", socks.lastAuthPass)
                        client.getOutputStream().write("ping".toByteArray(Charsets.UTF_8))
                        client.getOutputStream().flush()
                        assertEquals("ping", readExactly(client, 4))
                    }
                }
            }
        }
    }

    @Test(timeout = 20_000)
    fun socksBridgeWrongPasswordFailsClosed() {
        EchoServer().use { echo ->
            FakeSocksServer(expectedUser = "alice", expectedPass = "s3cret", targetPort = echo.port).use { socks ->
                SocksBridge(upstream(socks.port, user = "alice", pass = "WRONG")).use { bridge ->
                    bridge.start()
                    clientToBridge(bridge.localPort).use { client ->
                        client.getOutputStream().write(
                            "CONNECT example.com:443 HTTP/1.1\r\nHost: example.com\r\n\r\n"
                                .toByteArray(Charsets.US_ASCII)
                        )
                        client.getOutputStream().flush()
                        val status = readLine(client)
                        assertTrue("expected 502 fail-closed, got: $status", status.contains("502"))
                        drainHeaders(client)
                        // No tunnel: further bytes get no echo (connection closed).
                        val got = try {
                            client.getOutputStream().write("hello".toByteArray(Charsets.UTF_8))
                            client.getOutputStream().flush()
                            val b = client.getInputStream().read()
                            if (b < 0) "" else "byte:$b"
                        } catch (e: Exception) {
                            "" // reset by peer = closed, also fine
                        }
                        assertEquals("", got)
                    }
                }
            }
        }
    }

    @Test(timeout = 20_000)
    fun socksBridgeUnreachableUpstreamFailsClosed() {
        // Reserve then release a port so nothing listens there.
        val deadPort = ServerSocket(0).use { it.localPort }
        SocksBridge(upstream(deadPort)).use { bridge ->
            bridge.start()
            clientToBridge(bridge.localPort).use { client ->
                client.getOutputStream().write(
                    "CONNECT example.com:443 HTTP/1.1\r\nHost: example.com\r\n\r\n"
                        .toByteArray(Charsets.US_ASCII)
                )
                client.getOutputStream().flush()
                val status = readLine(client)
                assertTrue("expected 502 fail-closed, got: $status", status.contains("502"))
            }
        }
    }

    @Test(timeout = 20_000)
    fun socksBridgeAbsoluteGetRewritesRequestLine() {
        FirstLineServer().use { target ->
            FakeSocksServer(expectedUser = null, expectedPass = null, targetPort = target.port).use { socks ->
                SocksBridge(upstream(socks.port)).use { bridge ->
                    bridge.start()
                    clientToBridge(bridge.localPort).use { client ->
                        client.getOutputStream().write(
                            "GET http://example.com/index.html?a=1 HTTP/1.1\r\nHost: example.com\r\n\r\n"
                                .toByteArray(Charsets.US_ASCII)
                        )
                        client.getOutputStream().flush()
                        val line = readLine(client)
                        assertEquals("GOT:GET /index.html?a=1 HTTP/1.1", line)
                        assertFalse(line.contains("http://"))
                        assertEquals("example.com", socks.lastRequestedHost)
                        assertEquals(80, socks.lastRequestedPort)
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // SlotWebDataWipe: pendingReset full-directory wipe logic
    // ------------------------------------------------------------------

    private fun touch(file: File): File {
        file.parentFile?.mkdirs()
        file.writeText("x")
        return file
    }

    @Test
    fun wipeSlotDataRemovesStorageDirsAndLeavesOthersAlone() {
        val dataDir = Files.createTempDirectory("qb-wipe").toFile()
        try {
            val slot1 = File(dataDir, "app_webview_slot_1/Default")
            touch(File(slot1, "Local Storage/leveldb/0001.log"))
            touch(File(slot1, "IndexedDB/db/idx.data"))
            touch(File(slot1, "Session Storage/sess.data"))
            touch(File(slot1, "Cache/cachefile.bin"))
            val keep = touch(File(slot1, "Bookmarks"))
            val slot2Cache = touch(File(dataDir, "app_webview_slot_2/Default/Cache/keep.bin"))

            val removed = SlotWebDataWipe.wipeSlotData(dataDir, slot = 1)

            assertEquals(4, removed)
            assertFalse(File(slot1, "Local Storage").exists())
            assertFalse(File(slot1, "IndexedDB").exists())
            assertFalse(File(slot1, "Session Storage").exists())
            assertFalse(File(slot1, "Cache").exists())
            assertTrue("unrelated files in the same root survive", keep.exists())
            assertTrue("other slots are untouched", slot2Cache.exists())
        } finally {
            dataDir.deleteRecursively()
        }
    }

    @Test
    fun wipeRootHandlesLegacyLayoutAndMissingRoot() {
        assertEquals(0, SlotWebDataWipe.wipeRoot(File("definitely/not/here")))
        val dataDir = Files.createTempDirectory("qb-wipe2").toFile()
        try {
            // Legacy layout: storage dirs directly under the WebView root.
            val root = File(dataDir, "app_webview_slot_3")
            touch(File(root, "Local Storage/a"))
            touch(File(root, "Cache/b"))
            assertEquals(2, SlotWebDataWipe.wipeSlotData(dataDir, slot = 3))
            assertFalse(File(root, "Local Storage").exists())
            assertFalse(File(root, "Cache").exists())
        } finally {
            dataDir.deleteRecursively()
        }
    }
}

private fun readFully(input: InputStream, buf: ByteArray) {
    var off = 0
    while (off < buf.size) {
        val n = input.read(buf, off, buf.size - off)
        if (n < 0) throw java.io.EOFException()
        off += n
    }
}

private fun copy(input: InputStream, output: OutputStream) {
    val buf = ByteArray(16 * 1024)
    while (true) {
        val n = input.read(buf)
        if (n < 0) break
        output.write(buf, 0, n); output.flush()
    }
}
