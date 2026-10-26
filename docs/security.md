# Sicherheit

Referenzrahmen: **OWASP ASVS 5.0** – Level 2 für das Gesamtsystem, Level 3 angestrebt für
Authentifizierung (V6), Sitzungen (V7) und Zugriffskontrolle (V8). Siehe SPEC §2.

Dieses Dokument ist die Checkliste für das Sicherheitsreview am Ende jedes Meilensteins.
Je Kapitel steht, welche Maßnahmen umgesetzt sind, wo sie liegen und wie sie getestet werden.

> **Hinweis zur Granularität:** Die Tabellen sind nach ASVS-5.0-Kapiteln gegliedert. Die
> einzelnen Anforderungs-IDs (z. B. `V3.x.y`) werden beim jeweiligen Meilenstein-Review gegen
> den offiziellen ASVS-5.0.0-Text eingetragen, nicht aus dem Gedächtnis.

Status: ✅ umgesetzt und getestet · 🟡 teilweise / vorbereitet · ⏳ geplant (Meilenstein) · ➖ nicht anwendbar

## Übersicht nach Kapiteln

| Kapitel | Ziel | Status | Meilenstein |
|---|---|---|---|
| V1 Encoding and Sanitization | L2 | 🟡 | M1 (Renderer), M3 (Editor), M5 (Import) |
| V2 Validation and Business Logic | L2 | ⏳ | M1/M3 |
| V3 Web Frontend Security | L2 | 🟡 | M0, M6 |
| V4 API and Web Service | L2 | 🟡 | M0, M3 |
| V5 File Handling | L2 | ⏳ | M4 |
| V6 Authentication | L3 | ⏳ | M2 |
| V7 Session Management | L3 | ⏳ | M2 |
| V8 Authorization | L3 | 🟡 | M0 (Deny by default), M1–M3 |
| V9 Self-contained Tokens | – | ➖ | keine JWTs; Tokens sind zufällig und serverseitig gehasht |
| V10 OAuth and OIDC | – | ➖ | nicht Teil von v1 |
| V11 Cryptography | L2 | ⏳ | M2 (Argon2id, TOTP-Secret-Verschlüsselung) |
| V12 Secure Communication | L2 | 🟡 | M0 (HSTS), TLS am Reverse Proxy |
| V13 Configuration | L2 | 🟡 | M0, M8 |
| V14 Data Protection | L2 | 🟡 | M0, M2, M6 |
| V15 Secure Coding and Architecture | L2 | 🟡 | M0 |
| V16 Security Logging and Error Handling | L2 | 🟡 | M0, M2 |
| V17 WebRTC | – | ➖ | nicht verwendet |

## Umgesetzte Maßnahmen (M0)

### V3 Web Frontend Security

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Strikte CSP ohne `unsafe-inline`/`unsafe-eval`, `frame-ancestors 'none'`, `object-src 'none'`, `base-uri 'self'` (nötig für Angulars `<base href>`) | [SecurityHeadersFilter](../app/src/main/java/de/mwmrs/nexura/app/web/SecurityHeadersFilter.java) – gilt für alle Antworten inkl. statischer Dateien und Fehlerseiten | `SecurityHeadersTest` |
| `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy` restriktiv, `Cross-Origin-Opener-Policy: same-origin`, `X-Frame-Options: DENY` | dito | `SecurityHeadersTest` |
| Admin-Build ohne Inline-Skripte/-Styles (kein `inlineCritical`, keine Inline-Fonts), Subresource Integrity | `admin/angular.json` | `AdminDeliveryTest` |
| Kein `Server`-Header | `SecurityHeadersFilter` | `SecurityHeadersTest` |

### V4 API and Web Service

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Fehler als Problem Details (RFC 9457) ohne interne Details/Stacktraces | [ProblemExceptionMapper](../app/src/main/java/de/mwmrs/nexura/app/web/ProblemExceptionMapper.java); unerwartete Fehler mit Korrelations-ID nur im Log | `ErrorResponseTest` |
| OpenAPI/Swagger-UI in Produktion nicht erreichbar | Management-Interface (Port 9000, nicht veröffentlicht), `swagger-ui.always-include=false` | `HealthTest.managementEndpointsAreNotOnPublicPort` |

### V8 Authorization

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Deny by default für JAX-RS: Endpunkte ohne Berechtigungsannotation werden abgewiesen | `quarkus.security.jaxrs.deny-unannotated-endpoints=true` | `ErrorResponseTest.endpointWithoutAccessAnnotationIsDenied` |
| Fallback-Policy `deny` für `/api/*` | `quarkus.http.auth.permission.api-fallback` | `SecurityHeadersTest` (`/api/v1/x` → 403) |
| Architekturtest: jeder Endpunkt deklariert `@RolesAllowed`/`@PermitAll`/`@DenyAll`/`@Authenticated` | [NexuraArchRules](../core/src/test/java/de/mwmrs/nexura/core/testing/NexuraArchRules.java) | `ArchitectureTest` (app, importer), `ArchitectureRulesDetectViolationsTest` |

### V12 Secure Communication

| Maßnahme | Umsetzung | Test |
|---|---|---|
| HSTS (konfigurierbar über `nexura.security.hsts.*`, Standard an, 1 Jahr, `includeSubDomains`) | `SecurityHeadersFilter` | `SecurityHeadersTest` |
| Forwarded-Header nur von vertrauenswürdigen Proxies | `quarkus.http.proxy.trusted-proxies` ← `NEXURA_TRUSTED_PROXIES` | ⏳ Test mit Client-IP-Ermittlung in M2 |
| TLS-Terminierung | Reverse Proxy (außerhalb des Stacks) | – |

### V13 Configuration

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Unsichere Werte in Produktion verhindern den Start | [ProductionConfigGuard](../core/src/main/java/de/mwmrs/nexura/core/config/ProductionConfigGuard.java): `themes.dev-mode`, App mit Migrationsrolle | `ProductionConfigGuardTest`, manuell: Container mit `NEXURA_THEMES_DEV_MODE=true` startet nicht |
| Geheimnisse nur über Docker Secrets / Umgebung, nie im Repository | `smallrye-config-source-file-system` liest `/run/secrets`; `deploy/secrets/` ist in `.gitignore`; `scripts/init-secrets.sh` | gitleaks in CI |
| Getrennte Datenbankrollen: `nexura_migrator` (DDL, nur Flyway) und `nexura_app` (nur DML) | [01-roles.sh](../deploy/scripts/db-init/01-roles.sh), [V1__baseline.sql](../core/src/main/resources/db/migration/V1__baseline.sql), zwei Datasources | `DatabaseRolesTest` (läuft gegen das echte Init-Skript) |
| `PUBLIC`-Rechte auf Datenbank und Schema `public` entzogen | `01-roles.sh` | `DatabaseRolesTest.applicationRoleCannotChangeSchema` |
| Container: Nicht-Root, `read_only`, `no-new-privileges`, `cap_drop: ALL` | `deploy/compose.yaml` (Ausnahme: Einmal-Container `volume-init` mit nur `CHOWN`, ohne Netzwerk) | CI-Job `stack` |
| PostgreSQL und Garage nur im internen Netz (`internal: true`); App nur auf `127.0.0.1` | `deploy/compose.yaml` | CI-Job `stack` (Port-Prüfung) |
| `/q/*` (Health, OpenAPI) nur auf dem internen Management-Port | `quarkus.management.*` | `HealthTest`, CI-Job `stack` |
| Images per Digest gepinnt, Actions per Commit-SHA, Scanner als gepinnte Container | `deploy/*`, `.github/workflows/ci.yml` | Review |
| S3-Schlüssel nur für Bucket `media` (RW, keine Owner-Rechte, keine Bucket-Erstellung); Bucket nicht öffentlich | [garage-init.sh](../deploy/scripts/garage-init.sh) | manuell (`garage bucket info media`) |

### V14 Data Protection

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Admin nicht indexierbar | `<meta name="robots" content="noindex, nofollow">` | – |
| Keine personenbezogenen Daten in Logs | Log-Format ohne Request-Daten; Fehler nur mit Korrelations-ID nach außen | Review |

### V15 Secure Coding and Architecture

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Modulgrenzen: Plugins nur gegen `plugin-api`; `core..internal..` nur aus `core`; keine Paketzyklen | `NexuraArchRules` | `ArchitectureTest` |
| REST-Ressourcen greifen nicht auf Repositories zu | `NexuraArchRules` | `ArchitectureTest` |
| Abhängigkeitsprüfung: Trivy auf gebaute JARs und `package-lock.json`, `npm audit`, Trivy auf das Image; kritische Funde brechen den Build | CI-Jobs `build`, `image` | CI |
| SBOM (CycloneDX) für Backend und Admin | Maven-Profil `sbom`, `@cyclonedx/cyclonedx-npm` | CI-Artefakt `sbom` |
| Keine SNAPSHOT-Fremdabhängigkeiten, Java/Maven-Mindestversion | Maven Enforcer | Build |

### V16 Security Logging and Error Handling

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Tabelle `security_event` append-only für die Anwendungsrolle (kein UPDATE/DELETE/TRUNCATE) | `V1__baseline.sql` | `DatabaseRolesTest.securityEventIsAppendOnly` |
| Generische Fehlermeldungen nach außen | `ProblemExceptionMapper` | `ErrorResponseTest` |

## DAST (OWASP ZAP Baseline)

Lauf gegen den Compose-Stack im CI-Job `stack`. Stand M0: **0 FAIL, 2 WARN** (lokal geprüft am 2026-10-26).
In M0 brechen nur FAIL-Regeln den Build (`-I`); ab M8 sollen auch Befunde der Stufe Mittel den Build brechen.

| Regel | Befund | Bewertung |
|---|---|---|
| 10049 Storable and Cacheable Content | Startseite ohne `Cache-Control` | Gewollt offen: Caching-Konzept (öffentlich kurz + `s-maxage`, sonst `private, no-store`) folgt in M1/M6 (SPEC §6.3, §8.3) |
| 90004 Cross-Origin-Embedder-Policy fehlt | kein COEP-Header | Offen, Entscheidung in M6: `require-corp` würde Embeds nach Klick (YouTube/Vimeo) blockieren; `credentialless` prüfen |

## Offene Punkte aus M0

- **CSP-Nonce für den Admin (M3):** Angular Material/CDK fügen Komponenten-Styles zur Laufzeit als `<style>`-Elemente ein; mit `style-src 'self'` würden sie blockiert. Lösung ohne Aufweichung der CSP: pro Anfrage ein Nonce erzeugen, im CSP-Header setzen und als `ngCspNonce`-Attribut in die ausgelieferte `index.html` schreiben. Dazu muss `index.html` von der App (statt statisch von Quinoa) ausgeliefert werden.
- **Fehlerseiten der öffentlichen Website (M1):** Derzeit liefern alle Fehler Problem Details (JSON). Für HTML-Anfragen der öffentlichen Seite folgen die Theme-Templates `404`/`error`.
- **Cache-Control (M1/M6):** siehe ZAP-Regel 10049.
- **Client-IP hinter Proxy (M2):** `CF-Connecting-IP` nur von konfigurierten Proxies; Test mit gefälschten Headern. Achtung: Ein Proxy auf dem Docker-Host erreicht die App über den veröffentlichten Port, die App sieht daher das Gateway des `edge`-Netzes (z. B. `172.18.0.1`) und nicht `127.0.0.1`. Der Standardwert `127.0.0.1` vertraut damit niemandem (sicher, aber alle Clients erscheinen mit der Gateway-IP). In M2 festlegen: Subnetz von `edge` fest vergeben und dessen Gateway als Standard eintragen.
- **Dev-Passwörter:** `deploy/dev-secrets/` enthält bewusst öffentlich bekannte Passwörter nur für `compose.dev.yaml`; gitleaks-Allowlist ist auf diesen Pfad beschränkt.

## Review-Protokoll

| Meilenstein | Datum | Ergebnis |
|---|---|---|
| M0 | 2026-10-26 | Maßnahmen oben umgesetzt und getestet; offene Punkte siehe oben. CI-Lauf auf GitHub steht noch aus (Repository noch nicht gepusht). |
