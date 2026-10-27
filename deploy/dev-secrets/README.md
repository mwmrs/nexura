Fixed, publicly known passwords for local development only (`compose.dev.yaml`,
`%dev` profile). Never use them anywhere else. Production secrets are generated
by `scripts/init-secrets.sh` into `deploy/secrets/`, which is not versioned.

Seed users (`%dev`/`%test` only, see `core/src/main/resources/db/seed/R__seed.sql`):
`admin`, `redaktion`, `autorin`, `beitrag`, `mitglied`, `team`, all with the password
`nexura-dev-passwort`. Staff accounts set up 2FA on first login.
