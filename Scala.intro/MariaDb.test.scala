import config.DatabaseConfig
import guestbook.JdbcGuestbookStore
import java.sql.DriverManager
import scala.util.Using

class MariaDbTests extends munit.FunSuite:
  private val enabled = sys.env.get("RUN_DB_TESTS").contains("true")
  test("MariaDB: migration, Unicode, prepared SQL, stable order, persistence and pool closure") {
    assume(enabled, "Run scripts/test-db.sh to include real MariaDB integration coverage")
    val db = DatabaseConfig.fromEnv(sys.env, false).toOption.flatten.getOrElse(fail("Missing test DB settings"))
    def connection = DriverManager.getConnection(s"jdbc:mariadb://${db.host}:${db.port}/${db.database}?sslMode=disable", db.user, db.password)
    val first = JdbcGuestbookStore.open(db)
    var savedId = 0L
    val injection = "'); DROP TABLE guestbook_entries; -- 🎉"
    try
      Using.resource(connection)(c => Using.resource(c.createStatement())(_.executeUpdate("DELETE FROM guestbook_entries")))
      val saved = first.sign("Salah 🎉", injection).toOption.getOrElse(fail("Insert failed"))
      savedId = saved.id
      assertEquals(first.find(savedId), Right(Some(saved)))
      assert(first.sign("🎉" * 50, "é" * 500).isRight)
      assert(first.sign("x" * 51, "too long").isLeft)
      assert(first.sign("", "blank name").isLeft)
      // Force a timestamp tie to prove deterministic secondary sorting by id.
      Using.resource(connection)(c => Using.resource(c.createStatement())(_.executeUpdate("UPDATE guestbook_entries SET created_at = '2026-11-01 12:00:00.123'")))
      val entries = first.latest(50).toOption.get
      assertEquals(entries.map(_.id), entries.map(_.id).sorted.reverse)
      assert(entries.forall(_.createdAt.toString == "2026-11-01T12:00:00.123Z"))
    finally first.close()
    assert(first.latest(20).isLeft)
    // Reopen the pool and rerun Flyway: data survives and migration is not duplicated.
    val second = JdbcGuestbookStore.open(db)
    try
      assertEquals(second.find(savedId).toOption.flatten.get.message, injection)
      assertEquals(second.latest(50).toOption.get.size, 2)
      Using.resource(connection) { c =>
        Using.resource(c.createStatement()) { statement =>
          Using.resource(statement.executeQuery("SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1 AND version = '1'")) { rs =>
            assert(rs.next())
            assertEquals(rs.getInt(1), 1)
          }
        }
      }
    finally second.close()
  }
