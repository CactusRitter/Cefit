package com.cefit.app

import androidx.test.core.app.ApplicationProvider
import com.ce.kit.net.Box
import com.ce.kit.net.BoxGoneException
import com.ce.kit.net.BoxKey
import com.ce.kit.share.Secrets
import com.cefit.app.data.From
import com.cefit.app.data.Json
import com.cefit.app.data.Look
import com.cefit.app.data.Meal
import com.cefit.app.share.Role
import com.cefit.app.share.Share
import com.cefit.app.share.ShareProblem
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The two sides of sharing, against a small copy of the server (the real one has its own test in Ce/sync-worker). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShareTest {
    private val app = ApplicationProvider.getApplicationContext<CefitApp>()
    private val server = MockWebServer()
    private val blobs = ConcurrentHashMap<String, Pair<String, ByteArray>>()
    @Volatile private var there = false
    @Volatile private var down = false
    private var tags = 0
    private val puts = mutableListOf<String>()
    private val base get() = server.url("/").toString().trimEnd('/')

    private fun secrets() = object : Secrets {
        val kept = mutableMapOf<String, String>()
        override fun load(name: String) = kept[name]
        override fun save(name: String, value: String) { kept[name] = value }
        override fun clear(name: String) { kept.remove(name) }
    }
    private fun share() = Share(app, OkHttpClient(), base, "word", secrets(), {})

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (down) return MockResponse().setResponseCode(500)
                val name = request.requestUrl!!.pathSegments.getOrNull(2)
                if (request.method == "PUT" && name == null) { there = true; return MockResponse().setResponseCode(201) }
                if (!there) return MockResponse().setResponseCode(404)
                return when (request.method to (name != null)) {
                    "GET" to false -> MockResponse().setBody(JSONObject(blobs.mapValues { it.value.first }).toString())
                    "DELETE" to false -> { there = false; blobs.clear(); MockResponse().setResponseCode(204) }
                    "GET" to true -> blobs[name]?.let { MockResponse().setBody(Buffer().write(it.second)) } ?: MockResponse().setResponseCode(410)
                    "PUT" to true -> { synchronized(puts) { puts += name!! }; blobs[name!!] = "t${++tags}" to request.body.readByteArray(); MockResponse().setBody("{}") }
                    else -> { blobs.remove(name); MockResponse().setResponseCode(204) }
                }
            }
        }
        server.start()
        app.getSharedPreferences("share", 0).edit().clear().commit()
        runBlocking { app.awaitReady() }
        listOf(app.body, app.meals, app.recipes, app.plan).forEach { it.frozen = false }
        app.meals.change { emptyList() }
    }

    @After fun end() { app.getSharedPreferences("share", 0).edit().clear().commit(); server.shutdown() }

    private fun meal(id: String, photo: String?) = Meal(id, 1_000, "Soup $id", Look.SOUP, photo = photo)

    @Test fun theOneThatWritesSendsOnlyWhatChanged() = runBlocking {
        app.meals.photo("a-1.jpg").writeBytes(byteArrayOf(1, 2, 3))
        app.meals.add(meal("1", "a-1.jpg"))
        val share = share()
        assertTrue(share.write())
        val key = BoxKey.of(share.code()!!, "cefit")!!
        val other = Box(OkHttpClient(), base, "word", key)
        assertEquals(listOf("1"), Json.meals(JSONObject(String(other.get("meals")))).map { it.id })
        assertArrayEquals(byteArrayOf(1, 2, 3), other.get("photo/a-1.jpg"))
        assertFalse("nothing readable on the server", blobs.values.any { String(it.second, Charsets.ISO_8859_1).contains("Soup") })

        puts.clear()
        assertTrue(share.sync())
        assertEquals("only when it was", listOf(key.name("about")), puts)
        app.meals.remove("1")
        share.sync()
        assertFalse("a photo no longer used leaves the server", blobs.containsKey(key.name("photo/a-1.jpg")))
        assertEquals(0, Json.meals(JSONObject(String(other.get("meals")))).size)

        down = true
        app.meals.add(meal("2", null))
        assertFalse("to be tried again", share.sync())
        assertEquals(ShareProblem.CONNECTION, share.state.value.problem)
        down = false
        assertTrue(share.sync())
        assertEquals(listOf("2"), Json.meals(JSONObject(String(other.get("meals")))).map { it.id })

        share.stop()
        assertEquals(Role.ALONE, share.state.value.role)
        assertEquals("what is here stays", 1, app.meals.state.value.size)
        assertThrows(BoxGoneException::class.java) { runBlocking { other.list() } }
        Unit
    }

    @Test fun aMirrorShowsTheOtherOneAndGetsItsOwnBack() = runBlocking {
        // How this device looks is its own; what belongs to the data comes from the other.
        app.settings.setVersion(com.cefit.app.data.Version.NUMBERS); app.settings.setHeight(160)
        app.meals.add(meal("mine", null))
        val key = BoxKey.new()
        val writer = Box(OkHttpClient(), base, "word", key, "w".repeat(43))
        writer.create()
        suspend fun send(vararg ids: String) = writer.put("meals", Json.meals(ids.map { meal(it, if (it == "p") "b-2.jpg" else null) }).toString().toByteArray())
        send("1", "p"); writer.put("photo/b-2.jpg", byteArrayOf(7))
        writer.put("settings", JSONObject().put("height_cm", JSONObject().put("i", 180)).put("version", JSONObject().put("s", "CALM")).toString().toByteArray())
        val share = share()
        assertTrue(share.read(key.code("cefit")))
        assertEquals("without the sign that somebody writes, nothing is touched", Role.ALONE, share.state.value.role)
        assertEquals(listOf("mine"), app.meals.state.value.map { it.id })

        writer.put("about", JSONObject().put("device", "Phone").put("at", 5L).toString().toByteArray())
        assertFalse(share.read("cefit:1:nonsense"))
        assertTrue(share.read(key.code("cefit")))
        assertEquals(Role.READS, share.state.value.role)
        assertEquals("Phone", share.state.value.from)
        assertEquals(listOf("1", "p"), app.meals.state.value.map { it.id })
        assertArrayEquals(byteArrayOf(7), app.meals.photo("b-2.jpg").readBytes())
        assertEquals(180, app.settings.state.value.heightCm)
        assertTrue(app.settings.state.value.numbers)

        app.meals.add(meal("no", null)); app.body.weigh(80.0)
        assertEquals("nothing is written on a mirror", 2, app.meals.state.value.size)
        assertTrue(app.body.state.value.weights.none { it.source == From.HAND && it.kg == 80.0 })

        send("1", "2", "3"); assertTrue(share.sync())
        assertEquals(3, app.meals.state.value.size)
        down = true; assertFalse(share.sync()); down = false
        assertEquals("without connection, what had arrived stays", 3, app.meals.state.value.size)
        blobs[key.name("meals")] = "bad" to byteArrayOf(1, 2, 3); share.sync()
        assertEquals("nor does something damaged replace it", 3, app.meals.state.value.size)

        writer.erase(); share.sync()
        assertEquals(ShareProblem.GONE, share.state.value.problem)
        assertEquals(3, app.meals.state.value.size)
        share.stop()
        assertEquals(listOf("mine"), app.meals.state.value.map { it.id })
        app.meals.add(meal("again", null))
        assertEquals(2, app.meals.state.value.size)
        assertNull(share.state.value.from)
    }
}
