package bar.verdantbloom.mesh

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import bar.verdantbloom.mesh.feedback.Sender
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.URL
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Takes the place of the feedback service, inside the test itself. It speaks HTTPS, because the app allows nothing
 * else, with a key made on the device; only [sender] trusts it.
 */
class StandInServer : AutoCloseable {
    class Request(val line: String, val headers: Map<String, String>, val body: ByteArray) {
        val json: JsonObject get() = Json.parseToJsonElement(body.decodeToString()).jsonObject
    }

    val requests = CopyOnWriteArrayList<Request>()
    @Volatile var code = 200

    private val tls: SSLContext = run {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(ALIAS)) {
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply { initialize(spec) }.generateKeyPair()
        }
        val trusted = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null)
            setCertificateEntry(ALIAS, store.getCertificate(ALIAS))
        }
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, null) }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(trusted) }
        SSLContext.getInstance("TLS").apply { init(keys.keyManagers, trust.trustManagers, null) }
    }
    private val socket = tls.serverSocketFactory.createServerSocket(0, 5, InetAddress.getByName("127.0.0.1")) as SSLServerSocket

    val sender = Sender("https://127.0.0.1:${socket.localPort}/api/feedback", FEEDBACK_ORIGIN, "test-agent") { url: URL ->
        (url.openConnection() as HttpsURLConnection).apply {
            sslSocketFactory = tls.socketFactory
            setHostnameVerifier { host, _ -> host == "127.0.0.1" }
        }
    }

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                try {
                    socket.accept().use { s ->
                        val input = BufferedInputStream(s.getInputStream())
                        val line = input.line()
                        val headers = generateSequence { input.line().ifEmpty { null } }
                            .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
                        val body = ByteArray(headers.getValue("content-length").toInt())
                        DataInputStream(input).readFully(body)
                        requests += Request(line, headers, body)
                        s.getOutputStream().write("HTTP/1.1 $code X\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                } catch (_: IOException) {
                    // Closed, or a connection that was given up.
                }
            }
        }
    }

    override fun close() = socket.close()

    private fun InputStream.line(): String {
        val out = StringBuilder()
        while (true) {
            val c = read()
            if (c < 0) throw IOException("cut short")
            if (c == '\n'.code) return out.toString().trimEnd('\r')
            out.append(c.toChar())
        }
    }

    private companion object {
        const val ALIAS = "feedback-stand-in"
    }
}
