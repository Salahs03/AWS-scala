import config.DatabaseConfig

class DatabaseConfigTests extends munit.FunSuite:
  private val env = Map("DB_HOST" -> "localhost", "DB_NAME" -> "guestbook", "DB_USER" -> "test", "DB_PASSWORD" -> "test-only")
  test("Local DB is optional; partial settings fail and AWS requires all credentials") {
    assertEquals(DatabaseConfig.fromEnv(Map.empty, false), Right(None))
    assert(DatabaseConfig.fromEnv(Map("DB_HOST" -> "localhost"), false).isLeft)
    for key <- Seq("DB_HOST", "DB_NAME", "DB_USER", "DB_PASSWORD") do
      assert(DatabaseConfig.fromEnv(env - key, true).isLeft)
  }
  test("AWS requires verified TLS and credentials are redacted") {
    val db = DatabaseConfig.fromEnv(env, true).toOption.flatten.get
    assert(db.tls)
    assertEquals(db.port, 3306)
    assert(!db.toString.contains("test-only"))
  }
  test("Reject invalid ports and JDBC URL injection") {
    for port <- Seq("0", "65536", "abc") do
      assert(DatabaseConfig.fromEnv(env + ("DB_PORT" -> port), false).isLeft)
    assert(DatabaseConfig.fromEnv(env + ("DB_HOST" -> "host/db?sslMode=disable"), true).isLeft)
    assert(DatabaseConfig.fromEnv(env + ("DB_NAME" -> "db?password=x"), true).isLeft)
  }
