package jp.linkserver.nittcsc.ml

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import java.io.File
import java.net.InetSocketAddress
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelDownloadTlsTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun authorizationIsOnlyAddedToTheHuggingFaceHttpsOrigin() {
        val token = "test-token"
        assertEquals("Bearer $token", modelDownloadRequest("https://huggingface.co/org/model", token).header("Authorization"))
        assertNull(modelDownloadRequest("https://huggingface.co:8443/org/model", token).header("Authorization"))
        assertNull(modelDownloadRequest("https://cdn-lfs.huggingface.co/file", token).header("Authorization"))
        assertNull(modelDownloadRequest("https://huggingface.co.example.org/file", token).header("Authorization"))
        assertNull(modelDownloadRequest("https://huggingface.co/org/model", null).header("Authorization"))
        assertThrows(IllegalArgumentException::class.java) { modelDownloadRequest("http://huggingface.co/org/model", token) }
    }

    @Test fun rejectsUntrustedCertificatesAndWrongHostsAndDownloadsOverTrustedHttps() {
        val certificateFile = File(files.root, "local-test.p12")
        val keytool = File(System.getProperty("java.home"), "bin/keytool" +
            if (System.getProperty("os.name").orEmpty().startsWith("Windows")) ".exe" else "")
        val password = "local-test"
        val tool = ProcessBuilder(keytool.path, "-genkeypair", "-alias", "test", "-keyalg", "RSA",
            "-keysize", "2048", "-validity", "2", "-dname", "CN=localhost", "-ext", "SAN=dns:localhost",
            "-storetype", "PKCS12", "-keystore", certificateFile.path, "-storepass", password, "-noprompt")
            .redirectErrorStream(true).start()
        assertTrue(tool.waitFor(20, TimeUnit.SECONDS))
        assertEquals(tool.inputStream.bufferedReader().use { it.readText() }, 0, tool.exitValue())

        val keyStore = KeyStore.getInstance("PKCS12").apply {
            certificateFile.inputStream().use { load(it, password.toCharArray()) }
        }
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, password.toCharArray())
        }
        val serverContext = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
        val server = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val cdn = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        try {
            server.httpsConfigurator = HttpsConfigurator(serverContext)
            cdn.httpsConfigurator = HttpsConfigurator(serverContext)
            cdn.createContext("/") { exchange ->
                exchange.responseHeaders.set("X-Test-Authorization-Present", exchange.requestHeaders.containsKey("Authorization").toString())
                val data = "model-data".toByteArray()
                exchange.sendResponseHeaders(200, data.size.toLong())
                exchange.responseBody.use { it.write(data) }
            }
            server.createContext("/") { exchange ->
                exchange.responseHeaders.add("Location", "https://localhost:${cdn.address.port}/asset")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            server.start()
            cdn.start()

            val request = Request.Builder().url("https://localhost:${server.address.port}/model")
                .header("Authorization", "Bearer test-token").build()
            val client = newModelDownloadClient()
            assertThrows(SSLHandshakeException::class.java) { client.newCall(request).execute().close() }

            val trustStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null)
                setCertificateEntry("local-test", keyStore.getCertificate("test"))
            }
            val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(trustStore)
            }.trustManagers.single() as X509TrustManager
            val trustContext = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
            val trusted = client.newBuilder().sslSocketFactory(trustContext.socketFactory, trust).build()
            val wrongHost = request.newBuilder().url("https://127.0.0.1:${server.address.port}/model").build()
            assertThrows(SSLPeerUnverifiedException::class.java) { trusted.newCall(wrongHost).execute().close() }
            trusted.newCall(request).execute().use { response ->
                assertEquals(200, response.code)
                assertEquals("model-data", response.body!!.string())
                assertEquals("false", response.header("X-Test-Authorization-Present"))
            }
        } finally {
            server.stop(0)
            cdn.stop(0)
        }
    }
}
