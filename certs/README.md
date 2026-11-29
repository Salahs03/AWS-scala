# Public RDS certificate bundle

`eu-west-2-bundle.pem` contains public Amazon RDS certificate authorities, not a private key or database credential. It is included in the container so the MariaDB driver can verify the database certificate and hostname.

Source: https://truststore.pki.rds.amazonaws.com/eu-west-2/eu-west-2-bundle.pem
Downloaded: 2026-11-29.

Refresh from the official AWS trust store when AWS updates the bundle, and rerun connection tests before deploying. For another region, use its AWS regional bundle and configure DB_CA_FILE accordingly. Do not disable certificate verification to work around a connection error.
