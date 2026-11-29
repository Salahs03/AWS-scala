# Module 8: RDS MariaDB guestbook

## Success criteria

- Save guestbook entries in MariaDB and retrieve them after restarting the app.
- Validate names, messages and IDs with clear HTTP responses.
- Use Flyway migrations, prepared SQL and a small Hikari connection pool.
- Keep RDS private and supply credentials through Secrets Manager.
- Test persistence, failures and recovery before marking the cloud exercise complete.

## What the files do

- `config/DatabaseConfig.scala`: validates connection settings and requires TLS in AWS mode.
- `guestbook/GuestbookStore.scala`: defines the entry model and storage operations.
- `guestbook/JdbcGuestbookStore.scala`: performs parameterised queries and manages reusable database connections.
- `resources/db/migration/V1__create_guestbook_entries.sql`: creates the table and sorting index once, using Flyway.
- `http/NameServer.scala` and `http/Responses.scala`: validate requests and return the guestbook contract.
- `resources/index.html` and `app.js`: provide the form and display entries safely as text.
- `GuestbookApi.test.scala`, `DatabaseConfig.test.scala` and `MariaDb.test.scala`: test HTTP behaviour, configuration and real database persistence.
- `deployment/module-08/`: local MariaDB settings and a reviewed-before-use AWS template.

## API contract

| Request | Expected response |
|---|---|
| POST `/api/guestbook` with `{"name":"Salah","message":"Hello"}` | 201 with saved entry and a Location header |
| GET `/api/guestbook` | 200 with `entries`, newest first; default limit 20 |
| GET `/api/guestbook?limit=5` | 200; limit must be between 1 and 50 |
| GET `/api/guestbook/{id}` | 200 with one entry, or 404 ENTRY_NOT_FOUND |
| Invalid JSON | 400 INVALID_JSON |
| Invalid fields or limit | 400 VALIDATION_FAILED with field errors |
| Invalid entry ID | 400 INVALID_ENTRY_ID |
| Database operation fails | 500 INTERNAL_ERROR with request ID, without database details |

Names are trimmed and must contain 1–50 Unicode code points; messages 1–500. IDs are positive integer strings in JSON, avoiding JavaScript integer precision loss. Timestamps are UTC ISO strings with millisecond precision. Sorting uses timestamp then ID descending for consistent ties.

This guestbook is append-only: repeating a successful POST creates another entry. It does not provide authentication, editing or deletion. Use non-sensitive sample messages in the HTTP workshop demo.

## Verification

```sh
bash scripts/check.sh
bash scripts/test-db.sh
```

The first command runs unit/API tests and builds the JAR. Without RUN_DB_TESTS=true, the real MariaDB test is explicitly skipped. The second command starts its own disposable MariaDB 11.4 container, runs all tests and the build, and removes only that test container. It requires a working Docker engine and Python 3. Do not point the integration test at a real database: it clears its test table.

GitHub Actions runs the real MariaDB test through a service container, then builds and smoke-tests the app container. A successful local compile alone does not prove database integration.

## Behaviour and status

Local mode without DB settings keeps the earlier workshop features working; guestbook requests return a generic 500 until MariaDB is configured. It does not pretend to persist entries in memory. A configured database that cannot be reached or migrated prevents startup. If the database fails after startup, guestbook requests fail while `/health` and unrelated routes remain available.

Logs record migration status, pool size, query failures and slow queries without names, message text or passwords. Request logs identify each HTTP request; database failure records contain the operation, SQL state and error code.

This is a code checkpoint. AWS deployment, live RDS connectivity, credential rotation and outage exercises remain pending. Keep AWS resources paused. Follow [deployment instructions](../deployment/module-08/README.md) only when deliberately resuming. Add a `w08` completion tag after the live success criteria pass.
