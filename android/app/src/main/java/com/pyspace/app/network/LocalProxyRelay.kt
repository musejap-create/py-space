package com.pyspace.app.network

import com.pyspace.app.data.ProxyProtocol
import com.pyspace.app.data.TunnelConfig
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocketFactory

/**
 * Lightweight local HTTP loopback proxy relay (127.0.0.1:<ephemeralPort>)
 * so Android WebView ProxyController can route traffic through upstream
 * HTTP, HTTPS, or SOCKS5 proxies with optional username:password auth.
 */
class LocalProxyRelay {
    private var serverSocket: ServerSocket? = null
    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    var localPort: Int = -1
        private set

    fun start(config: TunnelConfig): Int {
        stop()
        val server = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        serverSocket = server
        localPort = server.localPort
        running.set(true)

        executor.execute {
            while (running.get()) {
                try {
                    val client = server.accept()
                    executor.execute { handleClient(client, config) }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }
        return localPort
    }

    fun stop() {
        running.set(false)
        localPort = -1
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(client: Socket, config: TunnelConfig) {
        client.soTimeout = 30_000
        var upstream: Socket? = null
        try {
            val clientIn = BufferedInputStream(client.getInputStream())
            val clientOut = client.getOutputStream()

            val headerBytes = readHeaderBlock(clientIn) ?: return
            val headerText = headerBytes.toString(Charsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val target = parts[1]

            val plainSocket = Socket().apply {
                connect(InetSocketAddress(config.host, config.port), 10_000)
                soTimeout = 30_000
            }
            upstream = if (config.protocol == ProxyProtocol.HTTPS) {
                val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                (sslFactory.createSocket(plainSocket, config.host, config.port, true) as javax.net.ssl.SSLSocket).apply {
                    soTimeout = 30_000
                    startHandshake()
                }
            } else {
                plainSocket
            }
            val upIn = upstream.getInputStream()
            val upOut = upstream.getOutputStream()

            if (config.protocol == ProxyProtocol.SOCKS5) {
                val (destHost, destPort) = parseTargetHostPort(method, target, lines)
                if (!performSocks5Handshake(upIn, upOut, destHost, destPort, config)) {
                    clientOut.write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray())
                    return
                }
                if (method.equals("CONNECT", ignoreCase = true)) {
                    clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                    clientOut.flush()
                } else {
                    upOut.write(headerBytes)
                    upOut.flush()
                }
            } else {
                // HTTP / HTTPS proxy forwarding with optional Proxy-Authorization header
                val forwarded = if (config.username.isNotBlank()) {
                    injectProxyAuth(headerText, config.username, config.password).toByteArray(Charsets.ISO_8859_1)
                } else {
                    headerBytes
                }
                upOut.write(forwarded)
                upOut.flush()
            }

            // Bidirectional stream pipe
            val t1 = executor.submit { pipe(clientIn, upOut) }
            val t2 = executor.submit { pipe(upIn, clientOut) }
            t1.get()
            t2.get()
        } catch (_: Exception) {
            // Silently close failed tunnel socket (fail-closed)
        } finally {
            runCatching { upstream?.close() }
            runCatching { client.close() }
        }
    }

    private fun readHeaderBlock(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        var state = 0
        while (true) {
            val b = input.read()
            if (b == -1) return null
            out.write(b)
            when (state) {
                0 -> state = if (b == '\r'.code) 1 else 0
                1 -> state = if (b == '\n'.code) 2 else 0
                2 -> state = if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) return out.toByteArray() else state = 0
            }
            if (out.size() > 65536) return null
        }
    }

    private fun injectProxyAuth(headerText: String, user: String, pass: String): String {
        val token = Base64.getEncoder().encodeToString("$user:$pass".toByteArray(Charsets.UTF_8))
        val endIdx = headerText.indexOf("\r\n\r\n")
        return if (endIdx != -1) {
            val head = headerText.substring(0, endIdx)
            "$head\r\nProxy-Authorization: Basic $token\r\n\r\n"
        } else {
            headerText
        }
    }

    private fun parseTargetHostPort(method: String, target: String, headers: List<String>): Pair<String, Int> {
        if (method.equals("CONNECT", ignoreCase = true)) {
            val idx = target.lastIndexOf(':')
            return if (idx > 0) {
                target.substring(0, idx).trim('[', ']') to (target.substring(idx + 1).toIntOrNull() ?: 443)
            } else target to 443
        }
        val hostHeader = headers.firstOrNull { it.startsWith("Host:", ignoreCase = true) }
            ?.substringAfter(":")?.trim().orEmpty()
        val idx = hostHeader.lastIndexOf(':')
        return if (idx > 0) {
            hostHeader.substring(0, idx).trim('[', ']') to (hostHeader.substring(idx + 1).toIntOrNull() ?: 80)
        } else hostHeader to 80
    }

    private fun performSocks5Handshake(
        upIn: InputStream,
        upOut: OutputStream,
        destHost: String,
        destPort: Int,
        config: TunnelConfig
    ): Boolean {
        val hasAuth = config.username.isNotBlank()
        // Greeting
        if (hasAuth) {
            upOut.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
        } else {
            upOut.write(byteArrayOf(0x05, 0x01, 0x00))
        }
        upOut.flush()

        val resp = ByteArray(2)
        if (!readFully(upIn, resp) || resp[0] != 0x05.toByte()) return false

        when (resp[1].toInt()) {
            0x02 -> {
                if (!hasAuth) return false
                val u = config.username.toByteArray(Charsets.UTF_8)
                val p = config.password.toByteArray(Charsets.UTF_8)
                val auth = ByteArray(3 + u.size + p.size)
                auth[0] = 0x01
                auth[1] = u.size.toByte()
                System.arraycopy(u, 0, auth, 2, u.size)
                auth[2 + u.size] = p.size.toByte()
                System.arraycopy(p, 0, auth, 3 + u.size, p.size)
                upOut.write(auth)
                upOut.flush()
                val authResp = ByteArray(2)
                if (!readFully(upIn, authResp) || authResp[1] != 0x00.toByte()) return false
            }
            0x00 -> Unit
            else -> return false
        }

        // CONNECT request (domain name type 0x03)
        val hostBytes = destHost.toByteArray(Charsets.UTF_8)
        val req = ByteArray(7 + hostBytes.size)
        req[0] = 0x05
        req[1] = 0x01
        req[2] = 0x00
        req[3] = 0x03
        req[4] = hostBytes.size.toByte()
        System.arraycopy(hostBytes, 0, req, 5, hostBytes.size)
        req[5 + hostBytes.size] = ((destPort shr 8) and 0xFF).toByte()
        req[6 + hostBytes.size] = (destPort and 0xFF).toByte()
        upOut.write(req)
        upOut.flush()

        val replyHead = ByteArray(4)
        if (!readFully(upIn, replyHead) || replyHead[1] != 0x00.toByte()) return false

        val addrLen = when (replyHead[3].toInt()) {
            0x01 -> 4
            0x04 -> 16
            0x03 -> {
                val l = upIn.read()
                if (l < 0) return false
                l
            }
            else -> return false
        }
        val skip = ByteArray(addrLen + 2)
        return readFully(upIn, skip)
    }

    private fun readFully(input: InputStream, buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n <= 0) return false
            off += n
        }
        return true
    }

    private fun pipe(input: InputStream, output: OutputStream) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                output.write(buf, 0, n)
                output.flush()
            }
        } catch (_: Exception) {
            // Stream closed
        }
    }
}
