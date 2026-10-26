# Betrieb

## Voraussetzungen

- Docker mit Compose v2, Host `linux/amd64` oder `linux/arm64` (z. B. Raspberry Pi 4/5)
- Ein Reverse Proxy, der TLS terminiert und an `127.0.0.1:8080` weiterleitet

## Erster Start

```sh
cd deploy
./scripts/init-secrets.sh      # erzeugt secrets/ (0700) und garage.toml
cp .env.example .env           # Werte prüfen, v. a. NEXURA_TRUSTED_PROXIES
docker compose up -d --build --wait
./scripts/garage-init.sh       # Bucket "media" und S3-Schlüssel (nur für diesen Bucket)
```

`init-secrets.sh` und `garage-init.sh` sind idempotent und überschreiben nichts.

Beim ersten Start legt `scripts/db-init/01-roles.sh` die Datenbankrollen an
(nur bei leerem Datenverzeichnis). Die App führt danach mit der Migrationsrolle die
Flyway-Migrationen aus und arbeitet selbst ausschließlich mit der Anwendungsrolle.

## Prüfen

```sh
docker compose ps                                    # alle Dienste "healthy"
docker compose exec nexura wget -qO- http://127.0.0.1:9000/q/health
curl -sI http://127.0.0.1:8080/                      # Security-Header
```

Health- und Management-Endpunkte (`/q/*`) sind nur im Container auf Port 9000 erreichbar,
PostgreSQL und Garage nur im internen Docker-Netz.

## Geheimnisse

| Datei in `deploy/secrets/` | Verwendet von |
|---|---|
| `postgres_password` | PostgreSQL-Superuser (nur Administration) |
| `db_migrator_password` | Rolle `nexura_migrator` (Flyway) |
| `db_app_password` | Rolle `nexura_app` (App, Importer) |
| `garage_rpc_secret`, `garage_admin_token` | Garage |
| `s3_access_key`, `s3_secret_key` | S3-Zugang der App (Bucket `media`) |

Die Dateien werden als Docker Secrets eingebunden. Innerhalb der Container sind sie lesbar
(0444, Nicht-Root-UIDs), der Schutz liegt im Host-Verzeichnis `secrets/` (0700).

**Passwörter ändern:** Die Datenbankpasswörter werden nur bei der Initialisierung gesetzt.
Später: `ALTER ROLE … PASSWORD …` als `postgres` ausführen, dann die Datei ersetzen und
`docker compose up -d` ausführen.

## Ressourcen

`NEXURA_JAVA_OPTS` (Standard `-XX:MaxRAMPercentage=75`) und `NEXURA_MEM_LIMIT`
(Standard `768m`) begrenzen den Speicher der App.

## Lokale Entwicklung

```sh
docker compose -f deploy/compose.dev.yaml up -d     # PostgreSQL auf 127.0.0.1:5432
mvn quarkus:dev -pl app -am                          # inkl. Angular-Dev-Server über Quinoa
```

`-am` baut `core` und `plugin-api` aus dem Reaktor mit, Änderungen daran werden ebenfalls
live nachgeladen. Ohne `-am` müssen die Module vorher per `mvn install -DskipTests` im lokalen
Repository liegen.

Das Profil `%dev` verwendet die öffentlich bekannten Passwörter aus `deploy/dev-secrets/`.

**Beispieldaten:** In `%dev` (und in Tests) spielt Flyway zusätzlich `db/seed` ein: Benutzer aller
Rollen (noch ohne Passwort, Login folgt in M2), Gruppen, Beiträge und Seiten in allen
Sichtbarkeiten, Menüs und Weiterleitungen. Das geschieht nur auf einer leeren Datenbank. Um die
Beispieldaten neu einzuspielen, die Datenbank zurücksetzen:
`docker compose -f deploy/compose.dev.yaml down -v`. Die Liste der Migrationsorte wird beim Build
festgelegt; das Produktions-Image enthält `db/seed` daher nie als Migrationsort.

**Theme:** Das Stylesheet des Standard-Themes baut die Tailwind-Standalone-CLI im Maven-Build.
Die CLI wird beim ersten Build heruntergeladen (gepinnte Version, SHA-256 geprüft) und unter
`~/.m2/repository/.cache/nexura/` abgelegt. Nach Änderungen an `themes/default` baut
`mvn -pl themes/default install` neu; siehe [Themes](themes.md).

## Caching

Öffentliche Seiten für nicht angemeldete Besucher dürfen zwischengespeichert werden, alles andere
erhält `Cache-Control: private, no-store`:

| Variable | Standard | Bedeutung |
|---|---|---|
| `NEXURA_SITE_CACHE_MAX_AGE` | `60` | Browser-Cache in Sekunden |
| `NEXURA_SITE_CACHE_SHARED_MAX_AGE` | `300` | Cache in Proxy/CDN (`s-maxage`) in Sekunden |

Theme-Assets unter `/theme-assets/<theme>/<version>/` werden ein Jahr lang gecacht; die Version
steht in der URL, das Stylesheet hat zusätzlich einen Inhalts-Hash im Dateinamen.

## Backup und Wiederherstellung

Folgt mit Meilenstein M8 (verschlüsselt, Datenbank und Bucket gemeinsam).
