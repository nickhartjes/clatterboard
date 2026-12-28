package io.github.nickhartjes.clatterboard

import io.github.nickhartjes.clatterboard.home.Plan
import io.github.nickhartjes.clatterboard.phone.Household
import io.github.nickhartjes.clatterboard.phone.Note
import io.github.nickhartjes.clatterboard.phone.PhoneApi
import io.github.nickhartjes.clatterboard.phone.PhoneServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.time.LocalDateTime

/** Talks to the real server over a real connection. */
class PhoneTest {
    private val home = object : Household {
        override var note: Note? = null
        override var plans = emptyList<Plan>()
        override fun change(edit: (List<Plan>) -> List<Plan>) {
            plans = edit(plans)
        }
    }
    private var now = LocalDateTime.of(2026, 12, 28, 17, 42)
    private val server =
        PhoneServer("secret", PhoneApi(home) { now }) { if (it == "phone.html") "<p>".toByteArray() else null }

    @Before fun start() = server.start(0)

    @After fun stop() = server.stop()

    private fun ask(path: String, body: String? = null): Pair<Int, String> {
        val c = URL("http://127.0.0.1:${server.port}$path").openConnection() as HttpURLConnection
        if (body != null) {
            c.doOutput = true
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val status = c.responseCode
        return status to (if (status < 400) c.inputStream else c.errorStream).use { String(it.readBytes()) }
    }

    private fun raw(request: String): String = Socket("127.0.0.1", server.port).use {
        it.soTimeout = 8_000
        it.getOutputStream().write(request.toByteArray())
        it.shutdownOutput()
        String(it.getInputStream().readBytes())
    }

    @Test fun nothingWithoutTheSecret() {
        for (path in listOf("/", "/state", "/wrong/", "/secre/state", "/secret2/state", "//secret/state")) {
            assertEquals(path, 404, ask(path).first)
        }
        assertEquals(404, ask("/wrong/note", """{"text":"HI","minutes":1}""").first)
        assertNull(home.note)
        assertEquals(200 to "<p>", ask("/secret/"))
    }

    @Test fun planFromStartToFinish() {
        val (status, answer) = ask(
            "/secret/plan",
            """{"title":"Diner bij Zoë","note":"Keuken","time":"18:30","date":"2026-12-28"}""",
        )
        assertEquals(200, status)
        val plan = JSONObject(answer).getJSONArray("plans").getJSONObject(0)
        assertEquals("DINER BIJ ZOE", plan.getString("title"))
        assertEquals("Today", plan.getJSONObject("next").getString("day"))
        val id = plan.getString("id")

        repeat(2) { ask("/secret/delay", """{"id":"$id","minutes":10}""") }
        assertEquals(20, home.plans.single().change?.delayMin)
        ask("/secret/delay", """{"id":"$id","minutes":-20}""")
        assertNull(home.plans.single().change)
        ask("/secret/cancel", """{"id":"$id"}""")
        assertTrue(home.plans.single().change!!.cancelled)
        ask("/secret/plan", """{"id":"$id","title":"Pizza","days":[1,2]}""")
        assertEquals("PIZZA", home.plans.single().title)
        ask("/secret/delete", """{"id":"$id"}""")
        assertTrue(home.plans.isEmpty())
    }

    @Test fun messageIsReducedToWhatTheFlapsCanShow() {
        assertEquals(200, ask("/secret/note", """{"text":"  Eten is klaar 🍕 — nu!  ","minutes":600}""").first)
        assertEquals("ETEN IS KLAAR - NU!", home.note?.text)
        assertTrue(home.note!!.until <= System.currentTimeMillis() + 3_600_000)
        assertEquals(200, ask("/secret/clear", "{}").first)
        assertNull(home.note)
    }

    @Test fun nonsenseIsRefusedWithAReason() {
        val bad = mapOf(
            "note" to listOf("""{"text":"🍕","minutes":1}""", """{"text":"A"}""", "nonsense", ""),
            "plan" to listOf(
                """{"title":"","date":"2026-12-29"}""",
                """{"title":"A"}""",
                """{"title":"A","date":"2026-12-27"}""",
                """{"title":"A","date":"tomorrow"}""",
                """{"title":"A","days":[9]}""",
            ),
            "delay" to listOf("{}"),
            "explode" to listOf("{}"),
        )
        for ((action, bodies) in bad) {
            for (body in bodies) {
                val (status, answer) = ask("/secret/$action", body)
                assertEquals("$action $body", 400, status)
                assertFalse(JSONObject(answer).getString("error").isEmpty())
            }
        }
        assertTrue(home.plans.isEmpty())
    }

    @Test fun oversizedAndBrokenRequestsDoNoHarm() {
        assertTrue(raw("POST /secret/note HTTP/1.1\r\nContent-Length: 99999999\r\n\r\n").startsWith("HTTP/1.1 413"))
        assertTrue(raw("POST /secret/note HTTP/1.1\r\nContent-Length: -5\r\n\r\n").startsWith("HTTP/1.1 413"))
        assertTrue(raw("DELETE /secret/state HTTP/1.1\r\n\r\n").startsWith("HTTP/1.1 405"))
        assertEquals("", raw("GET /" + "a".repeat(10_000)))
        raw("\r\n\r\n")
        assertEquals(200, ask("/secret/state").first)
    }

    @Test fun plansThatHavePassedAreCleanedUp() {
        ask("/secret/plan", """{"title":"Old","date":"2026-12-28"}""")
        now = now.plusDays(3)
        assertEquals(0, JSONObject(ask("/secret/state").second).getJSONArray("plans").length())
        ask("/secret/plan", """{"title":"New","date":"2027-01-05"}""")
        assertEquals(listOf("NEW"), home.plans.map { it.title })
    }
}
