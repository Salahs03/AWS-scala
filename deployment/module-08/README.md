# Module 8 setup and deployment preparation

Committing these files does not deploy or resume AWS resources. The template creates billable resources if executed, including RDS and an ALB even when DesiredCount is zero. Keep the existing workshop cost pause in place.

## Local database and app

From the repository root, in your Mac terminal:

```sh
export DB_PASSWORD="$(python3 -c 'import secrets; print(secrets.token_hex(24))')"
docker compose -f deployment/module-08/compose.yml up -d --wait
set -a
source deployment/module-08/app.env.example
set +a
scala run Scala.intro --main-class Main --server=false
```

The password stays in your shell rather than a tracked file. Keep it available for the same database volume on later runs; generating a new value does not change the password of an existing database. The database port is bound to localhost only. Open http://localhost:8080/, sign the guestbook, then restart the app and verify the entry remains. Flyway applies the bundled migration on startup.

For automated verification use `bash scripts/test-db.sh`. It creates a separate disposable database on a random local port and cannot erase the Compose database.

Stop the local app with Ctrl+C. Pause the development database while retaining its data:

```sh
docker compose -f deployment/module-08/compose.yml stop
```

Resume with `start`. Only use `down -v` when you deliberately want to delete all local guestbook data.

## AWS deployment order — still pending

1. Complete the Module 6 ECS foundation and Module 7 notes prerequisites. Reuse the existing foundation, queue, notes bucket and service stack. The old EC2 launch template is not updated by these files.
2. Run the tests, build the JAR/container and publish an immutable image through the Module 6 process. Inspect GitHub Actions results before merging. The existing ECR publish job is opt-in through ENABLE_ECR_PUBLISH; it does not update ECS.
3. Confirm both private subnets belong to the selected VPC and use different Availability Zones. Verify that MariaDB 11.4.13 (or another supported 11.4 minor version) and db.t4g.micro are available in your chosen region. The included public RDS CA bundle is for eu-west-2; use the appropriate AWS bundle before deploying elsewhere.
4. Prepare a CloudFormation **change set updating the existing service stack** with `service.json`. Preserve its existing parameters and add PrivateSubnetA, PrivateSubnetB and DatabaseEngineVersion. Supply the new ImageUri and existing NotesBucket/QueueUrl. Do not create a duplicate service/ALB stack. Review replacements, new costs and IAM changes; acknowledge CAPABILITY_IAM before executing.
5. RDS creates an encrypted, private, Single-AZ MariaDB database. Its security group permits port 3306 only from the app security group. RDS manages the password in Secrets Manager. The ECS execution role can read only that database secret; ECS injects username/password at task startup. No passwords belong in Git or task-definition plaintext settings.
6. When deliberately ready for live tests, set DesiredCount to 2. ECS downloads the image, obtains the secret, and starts the application. Hikari opens up to five connections per task and Flyway applies migration V1. Each task verifies the RDS certificate and hostname; the database requires TLS.

The workshop uses the managed master account so Flyway can create the schema. A separate migration account and restricted runtime database user are a later hardening exercise. ECS tasks continue using the Module 6 public subnets for outbound service access; the database uses the private subnets and has no public address.

## Live checks required before completion

- Sign and list entries through the ALB; verify 201, 200, validation 400 and missing-ID 404 responses.
- Confirm entries survive task replacement and can be read from either task.
- Submit Unicode and SQL-looking text; it must be stored literally without changing the schema.
- Confirm CloudWatch migration_applied, db_pool_started, guestbook_signed and request records; never log message text or credentials.
- In a controlled exercise, temporarily remove the database ingress rule. Guestbook requests should fail with generic 500s, while `/health` and unrelated routes keep working. Restore the original rule and verify recovery; do not leave the database exposed publicly.
- Rotate the RDS-managed secret using RDS's supported rotation action, then force a new ECS deployment to obtain fresh credentials. Existing tasks do not automatically reload injected secret values. Verify the new deployment and inspect sanitized startup logs if it fails.

## Costs, pause and cleanup

Scaling ECS to zero only removes task compute charges. RDS and the ALB remain billable. A stopped RDS instance still has storage/backup charges and automatically starts again after seven days. Save settings and plan cleanup for a longer break.

The template takes a final snapshot if the database is deleted or replaced. Snapshots retain data and can incur charges; do not delete them unless the data is no longer needed. Deleting the service stack removes its ECS/ALB resources and database, but does not remove the separate foundation, notes bucket or retained database snapshots. Review these separately in Billing before assuming all charges have stopped.

Official references: [RDS-managed secrets](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/rds-secrets-manager.html), [ECS secret injection](https://docs.aws.amazon.com/AmazonECS/latest/developerguide/secrets-envvar-secrets-manager.html), [stopping RDS](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/USER_StopInstance.html).
