package com.cefit.app

import com.cefit.app.hevy.HevyApi
import com.cefit.app.hevy.HevyKeyException
import com.cefit.app.think.Muscle
import com.cefit.app.think.Works
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented answers with the shape of developers.hevy.com/openapi.json. */
class HevyApiTest {
    private val server = MockWebServer().apply { start() }
    private val api = HevyApi(OkHttpClient(), server.url("/"), pause = 1)
    private val key = "00000000-0000-4000-8000-000000000000"
    @After fun stop() = server.shutdown()

    private fun answer(vararg bodies: String) = bodies.forEach { server.enqueue(MockResponse().setBody(it)) }
    private fun workout(id: String, title: String) = """{"id":"$id","title":"$title","description":null,"start_time":"2027-01-04T18:00:00+01:00","end_time":"2027-01-04T18:50:00+01:00","exercises":[
        {"index":0,"title":"Row","superset_id":null,"sets":[{"index":0,"type":"warmup","weight_kg":20,"reps":12,"distance_meters":null,"duration_seconds":null,"rpe":null},{"index":1,"type":"normal","weight_kg":42.5,"reps":10}]},{"title":"Plank","sets":[{"type":"normal","weight_kg":null,"duration_seconds":45}]}]}"""

    @Test fun readsEveryPage() = runBlocking {
        answer("""{"page":1,"page_count":2,"workouts":[${workout("a", "Back")}]}""", """{"page":2,"page_count":2,"workouts":[${workout("b", "Legs")}]}""")
        val seen = mutableListOf<Float>()
        val all = api.all(key) { seen += it }
        assertEquals(listOf("a", "b"), all.map { it.id }); assertEquals(listOf(0.5f, 1f), seen); assertEquals(50, all[0].minutes)
        assertEquals(42.5, all[0].exercises[0].sets[1].kg!!, 0.0); assertTrue(all[0].exercises[0].sets[0].warmUp); assertEquals(45, all[0].exercises[1].sets[0].seconds)
        server.takeRequest().let { assertEquals(key, it.getHeader("api-key")); assertEquals("/v1/workouts?page=1&pageSize=10", it.path) }
    }

    @Test fun theLastThingThatHappenedCounts() = runBlocking {
        answer("""{"page":1,"page_count":1,"events":[{"type":"deleted","id":"a","deleted_at":"x"},{"type":"updated","workout":${workout("a", "Old")}},{"type":"updated","workout":${workout("b", "New")}},{"type":"updated","workout":${workout("b", "Before")}}]}""")
        val changes = api.changes(key, Instant.parse("2027-01-05T10:00:00Z"))
        assertEquals(listOf("New"), changes.updated.map { it.title }); assertEquals(listOf("a"), changes.deleted)
        assertTrue(server.takeRequest().path!!.contains("since=2027-01-05T09%3A50%3A00Z") )
    }

    @Test fun saysWhatEachExerciseWorks() = runBlocking {
        answer("""{"page":1,"page_count":1,"exercise_templates":[{"id":"1","title":"Row","type":"weight_reps","primary_muscle_group":"upper_back","secondary_muscle_groups":["biceps","lats","other"],"is_custom":false},{"id":"2","title":"Treadmill","primary_muscle_group":"cardio","secondary_muscle_groups":[]}]}""")
        assertEquals(mapOf("Row" to Works(Muscle.BACK, setOf(Muscle.BICEPS, Muscle.BACK)), "Treadmill" to Works(null)), api.muscles(key))
        assertEquals("/v1/exercise_templates?page=1&pageSize=100", server.takeRequest().path)
    }

    @Test fun whatGoesWrongIsSaid() {
        assertThrows(HevyKeyException::class.java) { runBlocking { api.count("not a key!") } }
        assertEquals("nothing was sent", 0, server.requestCount)
        server.enqueue(MockResponse().setResponseCode(401)); assertThrows(HevyKeyException::class.java) { runBlocking { api.count(key) } }
        answer("""{"page":1,"page_count":1}"""); assertThrows(IOException::class.java) { runBlocking { api.all(key) } }
        answer("<html>"); assertThrows(IOException::class.java) { runBlocking { api.count(key) } }
        repeat(3) { server.enqueue(MockResponse().setResponseCode(503)) }; assertThrows(IOException::class.java) { runBlocking { api.count(key) } }
        server.enqueue(MockResponse().setResponseCode(429)); answer("""{"workout_count":7}"""); assertEquals(7, runBlocking { api.count(key) })
    }
}
