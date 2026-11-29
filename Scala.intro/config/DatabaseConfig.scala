package config

// The password is deliberately excluded from toString (including nested AppConfig logs).
final case class DatabaseConfig(host: String, port: Int, database: String,
    user: String, password: String, tls: Boolean = false,
    caFile: String = "/app/certs/eu-west-2-bundle.pem"):
  override def toString: String = s"DatabaseConfig($host,$port,$database,<credentials redacted>,tls=$tls)"

object DatabaseConfig:
  def fromEnv(env: Map[String, String], required: Boolean): Either[String, Option[DatabaseConfig]] =
    val keys = Seq("DB_HOST", "DB_PORT", "DB_NAME", "DB_USER", "DB_PASSWORD", "DB_CA_FILE")
    def value(key: String) = env.get(key).map(_.trim).filter(_.nonEmpty)
    def need(key: String) = value(key).toRight(s"Missing required environment variable $key")
    if !required && !keys.exists(env.contains) then Right(None)
    else
      for
        host <- need("DB_HOST")
        _ <- Either.cond(host.matches("[A-Za-z0-9.-]+"), (), "DB_HOST must be a hostname or IPv4 address")
        name <- need("DB_NAME")
        _ <- Either.cond(name.matches("[A-Za-z][A-Za-z0-9_]{0,63}"), (), "DB_NAME must be a simple database name")
        user <- need("DB_USER")
        password <- env.get("DB_PASSWORD").filter(_.trim.nonEmpty).toRight("Missing required environment variable DB_PASSWORD")
        port <- value("DB_PORT").getOrElse("3306").toIntOption.filter(p => p > 0 && p <= 65535).toRight("DB_PORT must be 1-65535")
      yield Some(DatabaseConfig(host, port, name, user, password, tls = required,
        caFile = value("DB_CA_FILE").getOrElse("/app/certs/eu-west-2-bundle.pem")))
