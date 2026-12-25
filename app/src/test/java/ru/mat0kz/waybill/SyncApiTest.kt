package ru.mat0kz.waybill

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SyncApiTest {
    private val item = Waybill("1", "Маршрут", LocalDate.of(2026, 12, 25), Driver())

    @Test fun reloadsRevisionAndPreservesUnrelatedObjects() {
        MockWebServer().use { server ->
            fun list(revision: Int) = MockResponse().setBody(
                """{"revision":$revision,"objects":[{"id":"other","payload":{"kind":"note"}}]}"""
            )
            server.enqueue(list(5))
            server.enqueue(MockResponse().setResponseCode(400).setBody("""{"errors":["unsynchronizedData"]}"""))
            server.enqueue(list(6))
            val saved = item.copy(title = "Результат сервера")
            val obj = JSONObject().put("id", item.id.toString()).put("payload", saved.json.put("kind", "waybill"))
            server.enqueue(MockResponse().setBody("""
                {"revision":7,"results":[{"action":"updated","object":$obj},
                {"action":"removed","object":$obj},{"action":"kept","object":null}]}
            """.trimIndent()))
            val api = SyncApi(server.url("/todo/").toString(), "device", OkHttpClient())
            val result = api.synchronize("demo", listOf(Change(item.id, item, 123)))
            assertEquals(listOf(saved), result)
            for (revision in 5..6) {
                val get = server.takeRequest()
                assertEquals("/todo/objects", get.path)
                assertEquals("Bearer demo", get.getHeader("Authorization"))
                val patch = server.takeRequest()
                assertEquals("PATCH", patch.method)
                assertEquals(revision.toString(), patch.getHeader("X-Last-Known-Revision"))
                val sent = JSONObject(patch.body.readUtf8()).getJSONArray("objects")
                assertEquals(2, sent.length())
                assertEquals("other", sent.getJSONObject(0).getString("id"))
                assertEquals(item.id.toString(), sent.getJSONObject(1).getString("id"))
            }
        }
    }

    @Test fun emptyCacheOnlyGetsServerList() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"revision":1,"objects":[]}"""))
            val api = SyncApi(server.url("/").toString(), "device", OkHttpClient())
            assertTrue(api.synchronize("demo", emptyList()).isEmpty())
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun explicitDeleteOmitsOnlySelectedSheet() {
        MockWebServer().use { server ->
            val obj = JSONObject().put("id", item.id.toString()).put("payload", item.json.put("kind", "waybill"))
            server.enqueue(MockResponse().setBody("""{"revision":7,"objects":[$obj,{"id":"other","payload":{}}]}"""))
            server.enqueue(MockResponse().setBody("""{"revision":8,"results":[{"action":"removed","object":$obj}]}"""))
            val api = SyncApi(server.url("/").toString(), "device", OkHttpClient())
            val result = api.synchronize("demo", listOf(Change(item.id, null, 123)))
            assertTrue(result.isEmpty())
            server.takeRequest()
            val sent = JSONObject(server.takeRequest().body.readUtf8()).getJSONArray("objects")
            assertEquals(1, sent.length())
            assertEquals("other", sent.getJSONObject(0).getString("id"))
        }
    }

    @Test fun unauthorizedResponseStopsBeforeWriting() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(401))
            val api = SyncApi(server.url("/").toString(), "device", OkHttpClient())
            assertThrows(AccessDenied::class.java) {
                api.synchronize("demo", listOf(Change(item.id, item, 123)))
            }
            assertEquals(1, server.requestCount)
        }
    }
}
