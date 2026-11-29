import config.AppConfig
import guestbook.*
import http.NameServer
import runtime.ServerRuntime
import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.time.{Duration, Instant}

class GuestbookApiTests extends munit.FunSuite:
  // This stub tests the HTTP contract only; MariaDB integration tests cover persistence.
  private class Stub extends GuestbookStore:
    var saved = Vector.empty[GuestbookEntry]
    def sign(name: String, message: String) =
      val entry = GuestbookEntry(saved.size.toLong + 1, name, message, Instant.parse("2026-11-01T12:00:00Z"))
      saved = entry +: saved
      Right(entry)
    def latest(limit: Int) = Right(saved.take(limit))
    def find(id: Long) = Right(saved.find(_.id == id))

  private def withServer(store: GuestbookStore = new Stub)(check: String => Unit): Unit =
    val app = new NameServer(AppConfig("Salah", "127.0.0.1"), guestbook = store)
    val server = new ServerRuntime(app.defaultHandler, "127.0.0.1", 0, () => app.executionContext.shutdown())
    try
      server.start()
      check(s"http://127.0.0.1:${server.boundPort}")
    finally server.stop()

  private def request(base: String, path: String = "/api/guestbook", body: Option[String] = None) =
    val builder = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(6))
    body.foreach(b => builder.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(b)))
    val client = HttpClient.newHttpClient()
    try client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    finally client.close()

  private def error(r: HttpResponse[String], status: Int, code: String) =
    assertEquals(r.statusCode(), status)
    val data = ujson.read(r.body())("error")
    assertEquals(data("code").str, code)
    val id = r.headers().firstValue("X-Request-Id").orElse("")
    assert(id.nonEmpty)
    assertEquals(data("requestId").str, id)
    data

  test("Create trims fields, returns string ID, UTC time and usable Location") {
    withServer() { base =>
      val response = request(base, body = Some(ujson.Obj("name" -> " Salah ", "message" -> " Hello 🎉 ").render()))
      assertEquals(response.statusCode(), 201)
      val data = ujson.read(response.body())
      assertEquals(data("id").str, "1")
      assertEquals(data("name").str, "Salah")
      assertEquals(data("message").str, "Hello 🎉")
      Instant.parse(data("createdAt").str)
      assert(data("createdAt").str.endsWith("Z"))
      val location = response.headers().firstValue("Location").orElseThrow()
      assertEquals(ujson.read(request(base, location).body()), data)
    }
  }

  test("Malformed JSON and both invalid fields return detailed 400 errors") {
    withServer() { base =>
      error(request(base, body = Some("not-json")), 400, "INVALID_JSON")
      for body <- Seq("{}", "null", "[]", "{\"name\":4,\"message\":false}", "{\"name\":\" \",\"message\":\" \"}") do
        val data = error(request(base, body = Some(body)), 400, "VALIDATION_FAILED")
        assertEquals(data("fields").obj.keySet.toSet, Set("name", "message"))
      assertEquals(ujson.read(request(base).body())("entries").arr.size, 0)
    }
  }

  test("Unicode character boundaries are accepted and oversized fields are rejected") {
    withServer() { base =>
      def body(n: Int, m: Int) = Some(ujson.Obj("name" -> ("🎉" * n), "message" -> ("é" * m)).render())
      assertEquals(request(base, body = body(50, 500)).statusCode(), 201)
      val rejected = error(request(base, body = body(51, 501)), 400, "VALIDATION_FAILED")
      assertEquals(rejected("fields").obj.keySet.toSet, Set("name", "message"))
    }
  }

  test("List defaults to 20, caps at 50 and rejects invalid limits") {
    val store = new Stub
    (1 to 25).foreach(i => store.sign("Salah", i.toString))
    withServer(store) { base =>
      val default = ujson.read(request(base).body())("entries").arr
      assertEquals(default.size, 20)
      assertEquals(default.head("id").str, "25")
      assertEquals(ujson.read(request(base, "/api/guestbook?limit=1").body())("entries").arr.size, 1)
      assertEquals(ujson.read(request(base, "/api/guestbook?limit=50").body())("entries").arr.size, 25)
      for limit <- Seq("0", "51", "-1", "1.5", "abc", "99999999999999999", "") do
        val data = error(request(base, s"/api/guestbook?limit=$limit"), 400, "VALIDATION_FAILED")
        assert(data("fields").obj.contains("limit"))
    }
  }

  test("Invalid IDs and missing entries have different errors") {
    withServer() { base =>
      for id <- Seq("abc", "0", "-1", "1.5", "9223372036854775808") do
        error(request(base, s"/api/guestbook/$id"), 400, "INVALID_ENTRY_ID")
      error(request(base, "/api/guestbook/99"), 404, "ENTRY_NOT_FOUND")
    }
  }

  test("Database failure returns generic 500 while health and name remain available") {
    withServer(UnavailableGuestbookStore) { base =>
      for response <- Seq(request(base), request(base, "/api/guestbook/1"),
        request(base, body = Some("{\"name\":\"Salah\",\"message\":\"Hi\"}"))) do
        error(response, 500, "INTERNAL_ERROR")
        assert(!response.body().contains("jdbc"))
      assertEquals(request(base, "/health").statusCode(), 200)
      assertEquals(request(base, "/api/name").statusCode(), 200)
    }
  }
