package guestbook

import config.DatabaseConfig
import com.zaxxer.hikari.{HikariConfig, HikariDataSource}
import org.flywaydb.core.Flyway
import java.sql.{Connection, ResultSet, SQLException, Statement}
import java.time.{Instant, LocalDateTime, ZoneOffset}
import java.time.temporal.ChronoUnit
import scala.util.Using
import scala.util.control.NonFatal

final class JdbcGuestbookStore private (private val pool: HikariDataSource)
    extends GuestbookStore with AutoCloseable:
  private val logger = org.slf4j.LoggerFactory.getLogger("Guestbook")
  override def close(): Unit = pool.close()

  private def query[A](name: String)(run: Connection => A): Either[DatabaseFailure.type, A] =
    val started = System.nanoTime()
    try Right(Using.resource(pool.getConnection)(run))
    catch
      case error: SQLException =>
        logger.atError().addKeyValue("event", "db_failure").addKeyValue("query", name)
          .addKeyValue("sqlState", error.getSQLState).addKeyValue("errorCode", error.getErrorCode)
          .log("Database operation failed")
        Left(DatabaseFailure)
      case NonFatal(_) =>
        logger.atError().addKeyValue("event", "db_failure").addKeyValue("query", name)
          .log("Database operation failed")
        Left(DatabaseFailure)
    finally
      val ms = (System.nanoTime() - started) / 1000000L
      if ms > 200 then logger.atWarn().addKeyValue("event", "slow_query")
        .addKeyValue("query", name).addKeyValue("durationMs", ms).log("Slow database operation")

  private def entry(rs: ResultSet): GuestbookEntry =
    GuestbookEntry(rs.getLong("id"), rs.getString("name"), rs.getString("message"),
      rs.getObject("created_at", classOf[LocalDateTime]).toInstant(ZoneOffset.UTC))

  def sign(name: String, message: String): Either[DatabaseFailure.type, GuestbookEntry] =
    query("insert_entry") { connection =>
      Using.Manager { use =>
        val statement = use(connection.prepareStatement(
          "INSERT INTO guestbook_entries (name, message, created_at) VALUES (?, ?, ?)", Statement.RETURN_GENERATED_KEYS))
        statement.setQueryTimeout(3)
        val now = Instant.now().truncatedTo(ChronoUnit.MILLIS)
        statement.setString(1, name)
        statement.setString(2, message)
        statement.setObject(3, LocalDateTime.ofInstant(now, ZoneOffset.UTC))
        statement.executeUpdate()
        val keys = use(statement.getGeneratedKeys)
        if !keys.next() then throw new SQLException("No generated key")
        GuestbookEntry(keys.getLong(1), name, message, now)
      }.get
    }

  def latest(limit: Int): Either[DatabaseFailure.type, Seq[GuestbookEntry]] =
    require(limit >= 1 && limit <= 50)
    query("list_entries") { connection =>
      Using.Manager { use =>
        val statement = use(connection.prepareStatement(
          "SELECT id, name, message, created_at FROM guestbook_entries ORDER BY created_at DESC, id DESC LIMIT ?"))
        statement.setQueryTimeout(3)
        statement.setInt(1, limit)
        val rs = use(statement.executeQuery())
        val entries = Vector.newBuilder[GuestbookEntry]
        while rs.next() do entries += entry(rs)
        entries.result()
      }.get
    }

  def find(id: Long): Either[DatabaseFailure.type, Option[GuestbookEntry]] = query("find_entry") { connection =>
    Using.Manager { use =>
      val statement = use(connection.prepareStatement("SELECT id, name, message, created_at FROM guestbook_entries WHERE id = ?"))
      statement.setQueryTimeout(3)
      statement.setLong(1, id)
      val rs = use(statement.executeQuery())
      if rs.next() then Some(entry(rs)) else None
    }.get
  }

object JdbcGuestbookStore:
  def open(db: DatabaseConfig): JdbcGuestbookStore =
    val logger = org.slf4j.LoggerFactory.getLogger("Guestbook")
    val settings = new HikariConfig()
    settings.setJdbcUrl(s"jdbc:mariadb://${db.host}:${db.port}/${db.database}")
    settings.setUsername(db.user)
    settings.setPassword(db.password)
    settings.setMaximumPoolSize(5)
    settings.setMinimumIdle(1)
    settings.setConnectionTimeout(3000)
    settings.setValidationTimeout(1000)
    // Fail at migration time with a sanitized startup error, rather than logging credentials.
    settings.setInitializationFailTimeout(-1)
    settings.addDataSourceProperty("connectTimeout", "3000")
    settings.addDataSourceProperty("socketTimeout", "3000")
    settings.addDataSourceProperty("sslMode", if db.tls then "verify-full" else "disable")
    if db.tls then settings.addDataSourceProperty("serverSslCert", db.caFile)
    val pool = new HikariDataSource(settings)
    try
      val result = Flyway.configure().dataSource(pool).locations("classpath:db/migration")
        .cleanDisabled(true).load().migrate()
      logger.atInfo().addKeyValue("event", "migration_applied")
        .addKeyValue("version", result.targetSchemaVersion).addKeyValue("count", result.migrationsExecuted)
        .log("Database schema verified")
      logger.atInfo().addKeyValue("event", "db_pool_started").addKeyValue("host", db.host)
        .addKeyValue("database", db.database).addKeyValue("poolSize", 5).log("Database pool ready")
      new JdbcGuestbookStore(pool)
    catch
      case NonFatal(_) =>
        pool.close()
        throw new IllegalStateException("Database startup failed; check connectivity, credentials and migrations")
