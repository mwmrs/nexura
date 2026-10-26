Fixed, publicly known passwords for local development only (`compose.dev.yaml`,
`%dev` profile). Never use them anywhere else. Production secrets are generated
by `scripts/init-secrets.sh` into `deploy/secrets/`, which is not versioned.
