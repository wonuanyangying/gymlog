package app.gymlog

import app.gymlog.system.Coach
import app.gymlog.system.CoachCall
import app.gymlog.system.CoachError
import java.io.Closeable
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import kotlin.concurrent.thread
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 本机的一台假机器：记下收到了什么，按测试给的回。没给 POST 的回答，就一直不收正文，装作网断在半路。 */
private class Machine(folder: File, private val replies: Map<String, Pair<Int, String>>) : Closeable {
    val asked = CopyOnWriteArrayList<String>()
    private val server: SSLServerSocket
    val coach: Coach

    init {
        val file = File(folder, "machine.p12")
        val word = "sample"
        check(ProcessBuilder(File(System.getProperty("java.home"), "bin/keytool").path, "-genkeypair", "-keyalg", "EC", "-alias", "a", "-dname", "CN=localhost",
            "-storetype", "PKCS12", "-keystore", file.path, "-storepass", word, "-validity", "2").redirectErrorStream(true).start().waitFor() == 0)
        val keys = KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it, word.toCharArray()) } }
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, word.toCharArray()) }.keyManagers
        server = SSLContext.getInstance("TLS").apply { init(managers, null, null) }.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        server.receiveBufferSize = 32 * 1024
        val pin = MessageDigest.getInstance("SHA-256").digest(keys.getCertificate("a").encoded).joinToString("") { "%02x".format(it) }
        coach = Coach.from("https://127.0.0.1:${server.localPort}", word, pin)!!
        thread(isDaemon = true) { while (!server.isClosed) runCatching { val one = server.accept(); thread(isDaemon = true) { runCatching { serve(one) } } } }
    }

    private fun serve(socket: java.net.Socket) = socket.use {
        val input = it.getInputStream().buffered()
        fun line(): String = buildString { while (true) { val c = input.read(); if (c < 0 || c == 10) break; if (c != 13) append(c.toChar()) } }
        val what = line().substringBeforeLast(' ')
        var size = 0
        while (true) { val l = line(); if (l.isEmpty()) break; if (l.startsWith("Content-Length:", true)) size = l.substringAfter(':').trim().toInt() }
        asked += what.substringBefore("/v1/looks/").ifEmpty { what } + if ("/v1/looks/" in what) "looks/id" else ""
        if ("POST" in what && "POST" !in replies) Thread.sleep(20_000)
        repeat(size) { input.read() }
        val (code, body) = if ("ping" in what) 200 to """{"ok":true,"version":1}""" else replies.getValue(what.substringBefore(' '))
        it.getOutputStream().run { write("HTTP/1.1 $code X\r\nConnection: close\r\nContent-Length: ${body.length}\r\n\r\n$body".toByteArray()); flush() }
    }

    override fun close() = server.close()
}

class CoachCallTest {
    @get:Rule val temp = TemporaryFolder()
    private val id = UUID.randomUUID().toString()
    private fun row(state: String) = """{"id":"$id","state":"$state"}"""
    private fun JsonObject.state() = toString().substringAfter("\"state\":\"").substringBefore('"')

    private fun send(sentBefore: Boolean, get: Pair<Int, String>): Pair<String, List<String>> =
        Machine(temp.newFolder(), mapOf("GET" to get, "DELETE" to (204 to ""), "POST" to (202 to row("waiting")))).use {
            it.coach.send(id, buildJsonObject { put("id", id) }, sentBefore).state() to it.asked.toList()
        }

    @Test fun `发过没等到回信的先问机器_看完的直接用_没看成的删掉重发_没有的才再发`() {
        val post = listOf("GET /v1/ping", "POST /v1/looks")
        assertEquals("waiting" to post, send(false, 200 to row("done")))
        for (state in listOf("waiting", "looking", "done")) assertEquals(state to listOf("GET looks/id"), send(true, 200 to row(state)))
        assertEquals("waiting" to listOf("GET looks/id", "DELETE looks/id") + post, send(true, 200 to row("failed")))
        assertEquals("waiting" to listOf("GET looks/id") + post, send(true, 404 to "{}"))
        assertEquals(503, assertThrows(CoachError::class.java) { send(true, 503 to "{}") }.status)
    }

    @Test fun `网断在半路_马上看得出写不动了`() = Machine(temp.newFolder(), mapOf("GET" to (200 to "{}"))).use { machine ->
        val call = CoachCall()
        val body = buildJsonObject { put("note", "x".repeat(7_000_000)) }
        val sending = thread(isDaemon = true) { runCatching { machine.coach.post(body, call) } }
        val end = System.nanoTime() + 8_000_000_000
        while (!call.stuck(400) && System.nanoTime() < end) Thread.sleep(20)
        assertTrue(call.stuck(400) && sending.isAlive)
        assertFalse(call.stuck()) // 离断定卡死的 30 秒还早
        assertTrue("${call.sent}", call.sent > 0 && call.sent < .9f) // 界面上写的是真传出去的，不是一下子跳到头
    }

    @Test fun `传完了就是十成`() = Machine(temp.newFolder(), mapOf("GET" to (200 to "{}"), "POST" to (202 to row("waiting")))).use { machine ->
        val call = CoachCall()
        assertEquals(0f, call.sent)
        assertEquals("waiting", machine.coach.post(buildJsonObject { put("note", "x".repeat(200_000)) }, call).state())
        assertEquals(1f, call.sent)
    }

    @Test fun `离开时断开了的_不会再去连机器`() = Machine(temp.newFolder(), mapOf("GET" to (200 to row("done")))).use { machine ->
        val call = CoachCall()
        assertEquals("done", machine.coach.poll(id, call).state())
        call.cut()
        assertEquals(0, assertThrows(CoachError::class.java) { machine.coach.poll(id, call) }.status)
        assertEquals(1, machine.asked.size)
    }
}
