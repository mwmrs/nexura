# Sicherheit

Referenzrahmen: **OWASP ASVS 5.0** – Level 2 für das Gesamtsystem, Level 3 angestrebt für
Authentifizierung (V6), Sitzungen (V7) und Zugriffskontrolle (V8). Siehe SPEC §2.

Dieses Dokument ist die Checkliste für das Sicherheitsreview am Ende jedes Meilensteins.
Je Kapitel steht, welche Maßnahmen umgesetzt sind, wo sie liegen und wie sie getestet werden.

> **Hinweis zur Granularität:** Die Tabellen sind nach ASVS-5.0-Kapiteln gegliedert. Die
> einzelnen Anforderungs-IDs (z. B. `V3.x.y`) werden beim jeweiligen Meilenstein-Review gegen
> den offiziellen ASVS-5.0.0-Text eingetragen, nicht aus dem Gedächtnis.

Status: ✅ umgesetzt und getestet · 🟡 teilweise / vorbereitet · ⏳ geplant (Meilenstein) · ➖ nicht anwendbar

Die Prüfung Anforderung für Anforderung (ASVS 5.0.0, L2 und L3 für V6–V8) steht in der
[ASVS-Checkliste](asvs.md) (M8.4); der Status je Kapitel folgt aus ihren Zählungen (⚠️ = begründete Abweichung).

## Übersicht nach Kapiteln

| Kapitel | Ziel | Status | Meilenstein |
|---|---|---|---|
| V1 Encoding and Sanitization | L2 | ✅ | M1 (Renderer, Sanitizer ✅), M3 (Editor ✅), M7 (Import: Quelle, Unserializer, Texte ✅ M7.2; Inhalte M7.3) · ASVS-Abgleich M8.4: 20 ✅, 7 ➖ |
| V2 Validation and Business Logic | L2 | ✅ | M1 (Dokument- und Einstellungs-Schema), M3 (Inhalte-API ✅, Taxonomien, Benutzer, Gruppen ✅, weitere Ressourcen), M5 (Menüs, Weiterleitungen ✅, Suche ✅) · ASVS-Abgleich M8.4: 11 ✅ |
| V3 Web Frontend Security | L2 | ✅ | M0, M1 (öffentliche Seite), M5, M6 (Kommentar-Plugin ✅) · ASVS-Abgleich M8.4: 17 ✅, 1 ⚠️, 1 ➖ |
| V4 API and Web Service | L2 | ✅ | M0, M3, #118 (Liveblog-Stream per SSE ✅, keine WebSockets) · ASVS-Abgleich M8.4: 4 ✅, 6 ➖ |
| V5 File Handling | L2 | ✅ | M4 (Upload-Prüfung und Neukodierung, Auslieferung, Mediathek) · ASVS-Abgleich M8.4: 7 ✅, 1 ⚠️, 1 ➖ |
| V6 Authentication | L3 | 🟡 | M2 ✅ (Passwort, TOTP, Recovery-Codes, Reset, Einladung), M7.1 ✅ (importierte Hashes), M7.2 ✅ (importierte Konten), vertrauenswürdige Geräte ✅ (12/2026), später Passkeys · ASVS-Abgleich M8.4: 29 ✅, 3 🟡, 3 ⚠️, 12 ➖ |
| V7 Session Management | L3 | 🟡 | M2 · ASVS-Abgleich M8.4: 16 ✅, 1 🟡, 2 ➖; seit #118: 14 ✅, 1 🟡, 2 ⚠️ (V7.4.1, V7.4.2), 2 ➖ |
| V8 Authorization | L3 | 🟡 | M0 (Deny by default), M1 (Lesen ✅), M2 (angemeldete Benutzer ✅), M3 (Schreiben, Löschen ✅; Benutzer, Gruppen, Taxonomien ✅), M5 (Menüs, Weiterleitungen ✅, Suche ✅), M6 (Plugin-Verwaltung und -Endpunkte ✅, Theme-Verwaltung ✅, Kommentare ✅, Moderation ✅, Plugin-Admin-Seiten ✅), #118 (Liveblog ✅) · ASVS-Abgleich M8.4: 10 ✅, 2 🟡, 1 ➖; seit #118: 9 ✅, 2 🟡, 1 ⚠️ (V8.3.2), 1 ➖ |
| V9 Self-contained Tokens | – | ➖ | keine JWTs; Tokens sind zufällig und serverseitig gehasht · ASVS-Abgleich M8.4: 0 ✅, 7 ➖ |
| V10 OAuth and OIDC | – | ➖ | nicht Teil von v1 · ASVS-Abgleich M8.4: 0 ✅, 29 ➖ |
| V11 Cryptography | L2 | ✅ | M2 (Argon2id, AES-GCM für TOTP-Secrets, HMAC, keine eigene Kryptografie) · ASVS-Abgleich M8.4: 12 ✅, 2 ➖ |
| V12 Secure Communication | L2 | ✅ | M0 (HSTS), TLS am Reverse Proxy · ASVS-Abgleich M8.4: 5 ✅, 2 ⚠️, 2 ➖ |
| V13 Configuration | L2 | 🟡 | M0, M8 (Backup ✅ M8.1, Admin-Netze ✅ M8.2) · ASVS-Abgleich M8.4: 12 ✅, 1 🟡 |
| V14 Data Protection | L2 | ✅ | M0, M2 (IP-Hashes ✅), M5, M6 (Kommentar-Plugin ✅), M7.4 (Import ohne Kommentar-IPs ✅) · ASVS-Abgleich M8.4: 9 ✅ |
| V15 Secure Coding and Architecture | L2 | ✅ | M0, M6 (Plugin-Grenzen ✅) · ASVS-Abgleich M8.4: 12 ✅, 1 ➖ |
| V16 Security Logging and Error Handling | L2 | 🟡 | M0, M2 (Auditlog für Authentifizierung ✅), M3 (Rechteänderungen an Inhalten ✅, Benutzer- und Gruppenänderungen ✅, E-Mail-Änderung ✅; Einstellungsänderungen), M4 (abgewiesene Uploads, gelöschte Medien ✅), M6 (Plugin-Änderungen ✅, Theme-Wechsel und -Einstellungen ✅, Spam-Abwehr bei Kommentaren ✅, Moderation ✅) · ASVS-Abgleich M8.4: 15 ✅, 1 🟡 |
| V17 WebRTC | – | ➖ | nicht verwendet · ASVS-Abgleich M8.4: 0 ✅, 7 ➖ |

## Umgesetzte Maßnahmen (M0)

### V3 Web Frontend Security

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Strikte CSP ohne `unsafe-inline`/`unsafe-eval`, `frame-ancestors 'none'`, `object-src 'none'`, `base-uri 'self'` | [SecurityHeadersFilter](../app/src/main/java/de/mwmrs/nexura/app/web/SecurityHeadersFilter.java) – gilt für alle Antworten inkl. statischer Dateien und Fehlerseiten | `SecurityHeadersTest` |
| `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy` restriktiv, `Cross-Origin-Opener-Policy: same-origin`, `X-Frame-Options: DENY`; seit M8.3 `Cross-Origin-Resource-Policy: same-origin` (Medien `cross-origin`) | dito | `SecurityHeadersTest` |
| Admin-Build ohne Inline-Skripte/-Styles: Svelte und Tailwind erzeugen CSS-Dateien, keine `data:`-Assets, keine `style`-Attribute und kein `{@html}` in Komponenten | [vite.config.ts](../admin/vite.config.ts) | `AdminDeliveryTest`, [csp.test.ts](../admin/src/csp.test.ts) |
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
| Fallback-Policy `deny` für `/api/*` | `quarkus.http.auth.permission.api-fallback` | `SecurityHeadersTest` (`/api/v1/x` → 401 für Anonyme) |
| Architekturtest: jeder Endpunkt deklariert `@RolesAllowed`/`@PermitAll`/`@DenyAll`/`@Authenticated` | [NexuraArchRules](../core/src/test/java/de/mwmrs/nexura/core/testing/NexuraArchRules.java) | `ArchitectureTest` (app, importer), `ArchitectureRulesDetectViolationsTest` |

### V12 Secure Communication

| Maßnahme | Umsetzung | Test |
|---|---|---|
| HSTS (konfigurierbar über `nexura.security.hsts.*`, Standard an, 1 Jahr, `includeSubDomains`) | `SecurityHeadersFilter` | `SecurityHeadersTest` |
| Forwarded-Header nur von vertrauenswürdigen Proxies | `quarkus.http.proxy.trusted-proxies` ← `NEXURA_TRUSTED_PROXIES`; Client-IP für Sicherheitszwecke über `ClientAddress` (siehe M2) | `ClientAddressTest` |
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
| Keine personenbezogenen Daten in Logs (Ausnahmen: Client-IP bei fehlgeschlagener Anmeldung für Fail2ban, Benutzer-ID bei Abweisungen seit M8.4) | Log-Format ohne Request-Daten; Fehler nur mit Korrelations-ID nach außen | Review |

### V15 Secure Coding and Architecture

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Modulgrenzen: Plugins nur gegen `plugin-api`; `core..internal..` nur aus `core`; keine Paketzyklen | `NexuraArchRules` | `ArchitectureTest` |
| REST-Ressourcen greifen nicht auf Repositories zu | `NexuraArchRules` | `ArchitectureTest` |
| Abhängigkeitsprüfung: Trivy auf gebaute JARs und `package-lock.json`, `npm audit`, Trivy auf das Image; kritische Funde brechen den Build, das Image wird erst danach veröffentlicht | CI-Jobs `build`, `image` | CI |
| SBOM (CycloneDX) für Backend und Admin | Maven-Profil `sbom`, `@cyclonedx/cyclonedx-npm` | CI-Artefakt `sbom` |
| Veröffentlichtes Image (`ghcr.io`, privat) mit SBOM- und Provenance-Attestation (SLSA, `mode=max`), nur für Release-Tags und manuelle Läufe auf `main`; Deployment per Digest | CI-Job `image`, [Betrieb](operations.md) | CI (`docker buildx imagetools inspect`) |
| Keine SNAPSHOT-Fremdabhängigkeiten, Java/Maven-Mindestversion | Maven Enforcer | Build |

### V16 Security Logging and Error Handling

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Tabelle `security_event` append-only für die Anwendungsrolle (kein UPDATE/DELETE/TRUNCATE) | `V1__baseline.sql` | `DatabaseRolesTest.securityEventIsAppendOnly` |
| Generische Fehlermeldungen nach außen | `ProblemExceptionMapper` | `ErrorResponseTest` |

## Umgesetzte Maßnahmen (M1)

### V1 Encoding and Sanitization

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Editor-Dokumente werden serverseitig gerendert; Texte escaped, Marks in Java, Blöcke über Qute-Partials (Variante `text/html`, also escapende Ausgabe) | [BlockRenderer](../core/src/main/java/de/mwmrs/nexura/core/render/BlockRenderer.java), `InlineRenderer` | `BlockRendererTest` (Golden File, alle Blocktypen), `InlineRendererTest` |
| Link- und Button-URLs nur `http`, `https`, `mailto`, relativ; externe Links mit `rel="noopener noreferrer"` | [UrlPolicy](../core/src/main/java/de/mwmrs/nexura/core/html/UrlPolicy.java) | `UrlPolicyTest` (u. a. `javascript:` mit Steuerzeichen, protokollrelativ) |
| Attribute werden beim Rendern erneut geprüft (Verteidigung in der Tiefe gegen Dokumente, die die Validierung umgangen haben); unbekannte Knoten werden übersprungen | `BlockRenderer` | `BlockRendererTest.invalidStoredAttributesAreNeutralizedWhenRendering` |
| `html`-Block und Legacy-HTML mit OWASP Java HTML Sanitizer (Allowlist ohne Skripte, Event-Handler, `style`, iframes, Formulare; Links mit `rel`); Legacy-HTML zusätzlich beim Rendern | [HtmlSanitizer](../core/src/main/java/de/mwmrs/nexura/core/render/HtmlSanitizer.java) | `HtmlSanitizerTest` (XSS-Vektoren), `BlockRendererTest.legacyHtmlIsSanitizedWhenRendered` |
| Unescapte Ausgabe (`RawString`) entsteht nur im Paket `render` | `NexuraArchRules.RAW_HTML_ONLY_FROM_RENDERER` | `ArchitectureTest`, `ArchitectureRulesDetectViolationsTest` |
| Embeds nur YouTube/Vimeo (seit M7.3 auch Datawrapper): aus der URL wird nur die ID übernommen, Player-URLs werden aus festen Präfixen gebaut; keine Server-Anfrage an den Anbieter (kein oEmbed, kein SSRF). iframes gibt es erst nach dem Klick: per Skript oder ohne Skript über `?embeds=1`, das nur die Player dieser Seite lädt und im Render-Cache eine eigene Variante ist | [Embeds](../core/src/main/java/de/mwmrs/nexura/core/render/Embeds.java), [EmbedConsent](../core/src/main/java/de/mwmrs/nexura/core/render/EmbedConsent.java) | `EmbedsTest`, `PublicSiteTest.embedsLoadWithoutJavaScriptAfterTheClick`, `RenderCacheSiteTest.loadedEmbedsAreAVariantOfTheirOwn` |
| Theme-Skripte nur als Dateien (progressive Verbesserung). Die Höhenanpassung für Datawrapper nimmt `postMessage` nur vom Origin `https://datawrapper.dwcdn.net` an, nur für eigene iframes (`event.source`), nur Zahlen im Bereich 50–5000, und setzt die Höhe per CSSOM; die Höhe aus dem Inhalt ist ein HTML-Attribut, kein `style` | `site.js`, [magazin.js](../examples/themes/magazin/assets/js/magazin.js), `color-scheme.js` (Hell/Dunkel, nur `localStorage`, kein Cookie), `DocumentSchema` (`height` 50–3000) | `MagazinThemeSiteTest` (nur eigene Skripte, kein Inline-Code), `DocumentSchemaTest` |

### V2 Validation and Business Logic

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Schema für Editor-Dokumente: erlaubte Knoten, Attribute, Marks, Verschachtelung; Grenzen für Tiefe, Knotenzahl und Textlänge; `html`-Block nur für Admins | [DocumentSchema](../core/src/main/java/de/mwmrs/nexura/core/render/DocumentSchema.java), in der API mit 422 (M3.2) | `DocumentSchemaTest` |
| Widget- und Theme-Einstellungen gegen ein Schema (eigene, kleine Teilmenge von JSON Schema; unbekannte Schlüsselwörter machen das Schema ungültig) | [SettingsSchema](../core/src/main/java/de/mwmrs/nexura/core/schema/SettingsSchema.java) | `SettingsSchemaTest` |
| Fehlerhafte `theme.json` (unbekannte Widgets, ungültige Einstellungen, fehlende Templates) verhindert den Start | `ThemeLoader`, `ThemeStartup` | `ThemeValidationTest` |

### V3 Web Frontend Security

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Öffentliche Seiten ohne Inline-Skripte, `<style>`, `style`- oder Event-Handler-Attribute; Theme-Tokens werden beim Build ins CSS geschrieben | Standard-Theme, Renderer | `PublicSiteTest.pagesContainNoInlineScriptsOrStyles`, `BlockRendererTest.outputHasNoInlineScriptsOrStyles` |
| CSP `frame-src` nur `https://www.youtube-nocookie.com`, `https://player.vimeo.com` und (M7.3, Diagramme) `https://datawrapper.dwcdn.net`; der Player wird erst nach Klick per externem Skript eingefügt | `SecurityHeadersFilter`, `themes/default/src/main/resources/nexura/themes/default/assets/js/site.js` | `SecurityHeadersTest`, `PublicSiteTest.allBlockTypesRenderOnThePublicSite` |
| Theme-Assets nur aus `assets/` des aktiven Themes, nur bekannte Dateitypen, keine `..`- oder versteckten Pfadsegmente | [ThemeAssets](../app/src/main/java/de/mwmrs/nexura/app/site/ThemeAssets.java), `ThemeFiles` | `PublicSiteTest.themeAssetsAreServedImmutable`, `PlainThemeSiteTest.assetsComeFromTheInstalledTheme` |
| Installierte Themes (`/data/themes`, schreibgeschützt eingebunden): nur reguläre Dateien, deren echter Pfad im Theme-Verzeichnis liegt (symbolische Links nach außen gelten als fehlend); Größengrenzen für Templates/JSON (1 MiB) und Assets (16 MiB); gültige Verzeichnisnamen, eingebaute Themes haben Vorrang. Warnung beim Start, wenn das Verzeichnis für die App beschreibbar ist (M6.2) | [ThemeFiles](../core/src/main/java/de/mwmrs/nexura/core/theme/ThemeFiles.java), [ThemeCatalog](../core/src/main/java/de/mwmrs/nexura/core/theme/ThemeCatalog.java), `ThemeStartup`, `deploy/compose.yaml` (`:ro`) | `ThemeFilesTest`, `ThemeCatalogTest` |
| Kein offener Redirect über Pfade mit `//` (Normalisierung abschließender und führender Schrägstriche) | [RedirectFilter](../app/src/main/java/de/mwmrs/nexura/app/site/RedirectFilter.java) | `PublicSiteTest.pathsAreNormalized` |
| Tailwind-Binary mit gepinnter Version und SHA-256 je Plattform; Abweichung bricht den Build und löscht die Datei | `themes/default/pom.xml` | manuell geprüft (manipulierte Datei im Cache) |

### V8 Authorization

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Eine zentrale Auswertung der Leserechte (Admin, Eigentümer, ACL von Benutzer und Gruppen, Sichtbarkeit). ACL-Rechte sind eine Stufe `read` < `write` < `delete` (V5); jede Stufe gewährt Lesen, Mitglieder werden auf Lesen gekappt | [AccessControl](../core/src/main/java/de/mwmrs/nexura/core/content/AccessControl.java) | `AccessControlMatrixTest` (jede Betrachterart × Sichtbarkeit × ACL-Art × Vererbung gegen ein unabhängiges Orakel) |
| Berechtigung als Bedingung in der Datenbankabfrage; `canRead` nutzt dieselbe Bedingung, Listen, Zählungen und Paginierung können nicht abweichen | `AccessControl.readable`, `ContentService` | `AccessControlMatrixTest.listsCountsAndPagesMatchCanRead` |
| Vererbung bei Seiten über rekursive View (zyklensicher; Inhalte in einem Zyklus sind für niemanden außer Admin und Eigentümer lesbar); View für die Anwendungsrolle nur lesbar | `V3__content.sql` (`content_access_source`) | `AccessControlMatrixTest`, `DatabaseRolesTest.accessSourceViewIsReadOnly` |
| Nur veröffentlichte Inhalte mit erreichtem Veröffentlichungsdatum erscheinen auf der Website, auch nicht für Admins | `ContentService` | `AccessControlMatrixTest.contentThatIsNotLiveIsNeverFound`, `PublicSiteTest.contentThatIsNotLiveIsNotFound` |
| Eingeschränkte Inhalte liefern eine 404, die byte-gleich mit der eines nicht existierenden Pfads ist; `members`-Inhalte leiten Gäste zur Anmeldung | `ContentService.lookup`, `SiteService` | `PublicSiteTest.restrictedContentLooksExactlyLikeMissingContent`, `membersContentRedirectsGuestsToLogin` |
| Widgets, Menüs und Term-Zähler zeigen nur lesbare Inhalte | Widget-Typen, `MenuService`, `TermService` über `AccessControl` | `PublicSiteTest` (Gast, Mitglied, Gruppe, Editor), `AccessControlMatrixTest` (Term-Zähler) |
| Widget-Typen greifen nicht auf Repositories zu; Template-Daten enthalten keine Entities | `NexuraArchRules.WIDGETS_DO_NOT_USE_REPOSITORIES`, `TEMPLATE_DATA_HAS_NO_ENTITIES` | `ArchitectureTest` |
| Nicht öffentliche Inhalte und alle Antworten für angemeldete Benutzer mit `Cache-Control: private, no-store`; öffentliche Seiten für Gäste mit kurzer Browser-, längerer Shared-Cache-Dauer und `ETag` | [SiteResponses](../app/src/main/java/de/mwmrs/nexura/app/site/SiteResponses.java), `nexura.site.cache.*` | `PublicSiteTest` (Cache-Header je Fall, 304 bei `If-None-Match`) |
| Nicht öffentliche Inhalte erhalten `noindex` | `ViewMapper` (`seo.noindex`) | `PublicSiteTest.membersSeeMembersContentButNotRestricted` |

### V16 Security Logging and Error Handling

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Fehlerseiten der öffentlichen Website aus dem Theme (`404`, `error`); unerwartete Fehler nur mit Korrelations-ID im Log | `SiteService`, `SiteResource.respond` | 404: `PublicSiteTest`; 500: Review |

## Umgesetzte Maßnahmen (M2)

### V6 Authentication

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Passwörter mit Argon2id (Bouncy Castle), PHC-Format, Parameter konfigurierbar, Untergrenze nach OWASP (m=19456, t=2, p=1) beim Start erzwungen; Neuberechnung bei geänderten Parametern | [PasswordHasher](../core/src/main/java/de/mwmrs/nexura/core/auth/PasswordHasher.java), `ProductionConfigGuard` | `PasswordHasherTest` (RFC-9106-Testvektor, Unicode-Normalisierung, manipulierte Hashes), `ProductionConfigGuardTest` |
| Gespeicherte Hashes mit übergroßen Parametern werden nicht berechnet (DoS); höchstens `max-concurrent` Hashes gleichzeitig | `PasswordHasher` | `PasswordHasherTest.rejectsMalformedHashes` |
| Passwortrichtlinie nach NIST SP 800-63B: 12–128 Zeichen (Codepoints, NFC), keine Zusammensetzungsregeln, Sperrliste (46 825 Einträge ab 12 Zeichen aus SecLists, MIT), keine Kontodaten, nicht das bisherige Passwort | [PasswordPolicy](../core/src/main/java/de/mwmrs/nexura/core/auth/PasswordPolicy.java), `AuthService.validateNewPassword` | `PasswordPolicyTest`, `AccountTest.passwordChangeFollowsThePolicyAndEndsOtherSessions` |
| Gleiche Meldung und ein Passwort-Hash (bei unbekannten Benutzern ein Dummy-Hash) für unbekannte Benutzer, falsche Passwörter, gesperrte und inaktive Konten | [AuthService](../core/src/main/java/de/mwmrs/nexura/core/auth/AuthService.java) | `LoginFlowTest.wrongPasswordAndUnknownUserGetTheSameAnswer` (byte-gleiche Seite) |
| Drosselung: je Konto steigende Sperre (ab dem 4. Fehlversuch 1 s, verdoppelnd bis 15 min), je IP-Hash (IPv6 je /64) 20 Fehlversuche in 10 min, getrennt für Passwort, zweiten Faktor, Reset-Anfragen und Token | [LoginThrottle](../core/src/main/java/de/mwmrs/nexura/core/auth/LoginThrottle.java), `AuthService` | `LoginThrottleTest`, `LoginFlowTest.accountIsLockedAfterRepeatedFailures`, `ipIsThrottledAcrossAccounts` |
| TOTP (RFC 6238, java-otp), ±1 Zeitschritt, ein Code nur einmal (`totp_last_step`); 2FA-Pflicht für alle Rollen außer `member` vor jeder anderen Aktion | [TotpService](../core/src/main/java/de/mwmrs/nexura/core/auth/TotpService.java), `SessionState`, `PendingStepFilter` | `TotpServiceTest` (RFC-6238-Vektoren, otpauth-URI), `Base32Test` (RFC 4648), `LoginFlowTest.staffMustSetUpTwoFactorBeforeAnythingElse`, `secondFactorRotatesTheSessionAndCodesCannotBeReused`, `AccountTest.staffCannotSwitchTwoFactorOff` |
| Zehn Recovery-Codes (seit M8.4 120 Bit, ältere mit 80 Bit bleiben gültig), nur einmal angezeigt, nur als SHA-256 gespeichert, je einmal verwendbar | [RecoveryCodes](../core/src/main/java/de/mwmrs/nexura/core/auth/RecoveryCodes.java) | `LoginFlowTest.recoveryCodeWorksExactlyOnce` |
| Passwort-Reset: Einmal-Token (256 Bit, SHA-256, 30 min), Antwort verrät nicht, ob die Adresse existiert, höchstens eine Mail je 2 min und Konto, danach alle Sitzungen beendet und Kontosperre aufgehoben | [PasswordResetService](../core/src/main/java/de/mwmrs/nexura/core/auth/PasswordResetService.java), [OneTimeTokens](../core/src/main/java/de/mwmrs/nexura/core/auth/OneTimeTokens.java) | `PasswordResetTest` |
| Keine Selbstregistrierung; Einladung mit Einmal-Link (48 h); erster Admin über eine idempotente Bootstrap-Einladung | [InvitationService](../core/src/main/java/de/mwmrs/nexura/core/auth/InvitationService.java), `AdminBootstrap` | `InvitationTest` |
| Links in E-Mails nur aus `nexura.site.base-url` (kein Host-Header), in Produktion Pflicht und `https`; Mails als reiner Text, Versand asynchron (keine Kontoauskunft über die Antwortzeit) | [AuthMails](../core/src/main/java/de/mwmrs/nexura/core/auth/AuthMails.java), `WebConfigGuard` | `PasswordResetTest`, `WebConfigGuardTest` |
| Tokens aus Reset- und Einladungslinks verlassen sofort die URL (Cookie, Weiterleitung), landen also nicht in Verlauf, Logs oder Referer | `PasswordResetResource`, `InviteResource` | `PasswordResetTest.resetSetsANewPasswordAndEndsAllSessions` |

### V7 Session Management

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Serverseitige Sitzungen, Token 256 Bit nur im Cookie, in der Datenbank nur SHA-256 | [SessionService](../core/src/main/java/de/mwmrs/nexura/core/auth/SessionService.java) | `LoginFlowTest`, `AccountTest` |
| Cookie `__Host-nexura-session`: `Secure`, `HttpOnly`, `SameSite=Strict`, `Path=/`, ohne `Domain` | [SessionCookies](../app/src/main/java/de/mwmrs/nexura/app/auth/SessionCookies.java) | `LoginFlowTest.memberSignsInWithPassword` |
| Neue Session-ID nach dem Login und nach dem zweiten Faktor bzw. der 2FA-Einrichtung; alte ID ungültig | `SessionService.rotate` | `LoginFlowTest.secondFactorRotatesTheSessionAndCodesCannotBeReused`, `staffMustSetUpTwoFactorBeforeAnythingElse` |
| Leerlauf-Timeout 60 min, absolutes Timeout 12 h (konfigurierbar); abgelaufene Sitzungen werden gelöscht | `SessionService`, `AuthCleanup` | `AccountTest.sessionsEndAfterIdleAndAbsoluteTimeout` |
| Unvollständige Anmeldungen (zweiter Faktor, 2FA-Einrichtung, Pflicht-Passwortwechsel) sind anonym und erreichen nur ihren Schritt; API antwortet 401 | `SessionIdentityProvider`, `PendingStepFilter`, `SessionAuthenticationMechanism` | `LoginFlowTest.staffMustSetUpTwoFactorBeforeAnythingElse` |
| Re-Authentifizierung (Passwort und ggf. TOTP) für Passwort und 2FA, wenn die letzte Bestätigung älter als 10 min ist | `AuthService.reauthenticate`, `ReauthRequiredMapper` (in M3.3 für die API als 403-Problem) | `AccountTest.sensitiveActionsNeedAFreshConfirmation` |
| Konto-Seite mit aktiven Sitzungen; einzelne beenden, „überall sonst abmelden“; nur eigene Sitzungen | `AccountService`, `AccountResource` | `AccountTest.sessionsCanBeEndedOneByOneOrAllAtOnce` |
| Passwortänderung beendet alle anderen Sitzungen, Reset alle | `AuthService.changePassword`, `PasswordResetService` | `AccountTest`, `PasswordResetTest` |
| „Diesem Gerät 30 Tage vertrauen“ (02.12.2026): nur nach bestätigtem zweitem Faktor und auf Wunsch; Cookie `__Host-nexura-device` (256 Bit, `Secure`, `HttpOnly`, `SameSite=Strict`, `Max-Age` 30 Tage), in der Datenbank nur SHA-256; ersetzt beim Login desselben Kontos nur den Code, nie das Passwort und nie die Re-Auth (die Sitzung gilt nicht als frisch bestätigt); feste Frist ohne Verlängerung; Konto-Seite listet die Geräte, Entziehen einzeln oder für alle; Passwortänderung und -Reset, neue oder ausgeschaltete 2FA, Admin-Aktionen (Sitzungen beenden, 2FA zurücksetzen, deaktivieren) entziehen allen Geräten das Vertrauen, „überall sonst abmelden“ allen anderen; Auditlog `device_trusted`, `trusted_devices_revoked`, `login_success` mit `trusted_device` | [TrustedDevices](../core/src/main/java/de/mwmrs/nexura/core/auth/TrustedDevices.java), `AuthService.login`/`secondFactor`, `AccountService`, `UserManager` | `TrustedDeviceTest` |
| API-Tokens (03.12.2026, #99): `Authorization: Bearer nx_…` nur unter `/api/v1/*`, nach dem Sitzungs-Cookie; 256 Bit, nur SHA-256 gespeichert, Gültigkeit 1–365 Tage ohne Verlängerung, nur für aktive Autoren und Mitwirkende (bei jeder Anfrage geprüft); ausgestellt und widerrufen nur von Admins mit frischer Re-Auth, Klartext nur in der Antwort auf das Anlegen; ungültige Tokens ergeben 401 statt Gast-Zugriff; keine Sitzung, daher weder Admin-Endpunkte noch Konto, Abmelden oder Re-Auth; kein CSRF-Header nötig (der Browser schickt das Token nicht von selbst), Origin-Prüfung bleibt; Sitzungen beenden, Rollenwechsel und Deaktivieren widerrufen alle Tokens; Auditlog `api_token_created`, `api_token_revoked`, `api_tokens_revoked` | [ApiTokens](../core/src/main/java/de/mwmrs/nexura/core/auth/ApiTokens.java), [ApiTokenAuthenticationMechanism](../app/src/main/java/de/mwmrs/nexura/app/auth/ApiTokenAuthenticationMechanism.java), `UserManager` | `ApiTokenTest` |
| CSRF: jede verändernde Anfrage braucht `Sec-Fetch-Site: same-origin` bzw. die eigene `Origin` (falls gesendet) und ein HMAC-Token im Formular, an die Sitzung gebunden oder vor der Anmeldung per Double-Submit an ein `__Host-`-Cookie | [OriginFilter](../app/src/main/java/de/mwmrs/nexura/app/auth/OriginFilter.java), [CsrfTokens](../core/src/main/java/de/mwmrs/nexura/core/auth/CsrfTokens.java) | `LoginFlowTest.formsNeedTheirCsrfToken` |
| Konto-Seiten und Antworten mit Cookies: `Cache-Control: private, no-store`; veraltete Cookies werden gelöscht, solche Antworten nie geteilt gecacht | `SiteService.authPage`, `PendingStepFilter.clearStaleCookie` | `LoginFlowTest.logoutEndsTheSession`, `MembersAreaTest` |

### V8 Authorization

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Echte Anmeldung von Mitgliedern: Mitglieder-Startseite, `members`-Inhalte und `restricted`-Inhalte nur mit ACL; Gäste werden zur Anmeldung und zurück geleitet | Sitzungsmechanismus + `AccessControl` (M1) | `MembersAreaTest` |
| `?next=` nur auf lokale Pfade (kein `//`, `/\`, Schema, Steuerzeichen) | [SafeRedirect](../core/src/main/java/de/mwmrs/nexura/core/site/SafeRedirect.java) | `SafeRedirectTest`, `LoginFlowTest.nextOnlyLeadsToLocalPaths` |

### V11 Cryptography

| Maßnahme | Umsetzung | Test |
|---|---|---|
| TOTP-Secrets mit AES-256-GCM, Nutzer-ID und Schlüsselversion als Associated Data (vertauschte oder veränderte Werte schlagen fehl) | `TotpService`, `KeyRing` | `TotpServiceTest.secretsAreEncryptedAndBoundToTheUser` |
| Schlüssel (TOTP, IP-Hash, CSRF) nur aus Docker Secrets, mindestens 32 Byte, in Produktion beim Start geprüft | `KeyRing`, `WebConfigGuard`, `init-secrets.sh` | `WebConfigGuardTest` |
| Zufall nur aus `SecureRandom`; Vergleiche von Tokens und Codes in konstanter Zeit | [Tokens](../core/src/main/java/de/mwmrs/nexura/core/auth/Tokens.java) | Review |

### V14 Data Protection

| Maßnahme | Umsetzung | Test |
|---|---|---|
| IP-Adressen nur als `HMAC-SHA256(ip_hash_key, UTC-Datum ‖ IP)` (128 Bit) gespeichert; das Salz rotiert täglich ohne gespeicherten Zustand; IPv6 je /64 | [IpHasher](../core/src/main/java/de/mwmrs/nexura/core/auth/IpHasher.java) | `IpHasherTest` |
| Client-IP nur aus Headern vertrauenswürdiger Proxies, vom Socket ausgehend (der linke `X-Forwarded-For`-Eintrag ist fälschbar), nur IP-Literale, nie DNS | [ClientAddress](../app/src/main/java/de/mwmrs/nexura/app/web/ClientAddress.java) | `ClientAddressTest` |
| Templates der Website erhalten keine E-Mail-Adressen; die eigene Adresse steht nur auf der eigenen Konto-Seite | `AuthView`, `ViewerView` | Review |

### V16 Security Logging and Error Handling

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Auditlog für Anmeldung, Abmeldung, Sperre, zweiten Faktor, 2FA-Änderungen, Recovery-Codes, Re-Authentifizierung, Passwortänderung und -Reset, Sitzungen, vertrauenswürdige Geräte, API-Tokens, Einladungen, Bootstrap; eigene Transaktion, auch bei Fehlern; ohne Passwörter, Codes, Tokens, E-Mail-Adressen | [SecurityEvents](../core/src/main/java/de/mwmrs/nexura/core/auth/SecurityEvents.java) | `LoginFlowTest`, `AccountTest`, `PasswordResetTest`, `InvitationTest` (Ereignisse je Ablauf) |
| Fehlgeschlagene Anmeldungen im festen Format mit Client-IP (Fail2ban), ohne Benutzername | Logger `nexura.auth.failure` | Review, Beispiel in [Betrieb](operations.md#fail2ban) |

## Umgesetzte Maßnahmen (M3)

### V2 Validation and Business Logic

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Inhalte werden vor dem Speichern vollständig geprüft: Dokument gegen das Block-Schema mit der Rolle der speichernden Person (`html`-Block nur für Admins), Slug (Muster, Eindeutigkeit, reservierte Systempfade bei Seiten der obersten Ebene), Elternseite (nur lesbare Seiten, keine Zyklen), Layout-Name, Format (feste Liste, nur Beiträge; zusätzlich `CHECK` in der Datenbank), SEO-Felder (Canonical nur `http`, `https` oder relativ), Terme, Längen. Fehler als 422 mit Feldliste, ohne interne Details | [ContentEditor](../core/src/main/java/de/mwmrs/nexura/core/editing/ContentEditor.java), [ProblemExceptionMapper](../app/src/main/java/de/mwmrs/nexura/app/web/ProblemExceptionMapper.java) | `ContentApiTest.invalidInputIsRejectedWithFieldErrors`, `ContentApiTest.onlyAdminsMayStoreTheHtmlBlock`, `ContentApiTest.postsHaveAFormatFromTheFixedList` |
| Optimistisches Locking: Änderungen brauchen `If-Match` mit der Version aus dem `ETag` (fehlt → 428, veraltet → 409); ACL-Änderungen erhöhen die Version mit | `ContentApi`, `ContentEditor` | `ContentApiTest.createReadAndUpdateWithOptimisticLocking` |
| Listen nur mit Allowlist für Filter und Sortierung, Seitengröße höchstens 100, Suchbegriffe mit maskierten `LIKE`-Platzhaltern | `ContentApi`, `ContentQuery` | `ContentApiTest.listIsPagedAndValidated` |
| Kategorien und Schlagwörter: Name, Slug (Muster, eindeutig je Taxonomie), Beschreibung; Elternkategorie nur bei Kategorien, ohne Zyklen. Benutzer: Benutzername, E-Mail (eindeutig ohne Groß-/Kleinschreibung), Anzeigename ohne Steuerzeichen, Slug, Rolle. Gruppen: Name eindeutig, Mitglieder müssen existieren. Fehler als 422 mit Feldliste (M3.3) | [core.admin](../core/src/main/java/de/mwmrs/nexura/core/admin/) | `TermApiTest.invalidInputIsRejectedWithFieldErrors`, `TermApiTest.hierarchyIsForCategoriesWithoutCycles`, `UserApiTest.updatesUseOptimisticLockingAndAreAudited`, `GroupApiTest.inputIsValidated` |
| Optimistisches Locking auch für Terme, Benutzer und Gruppen (V8, `If-Match`); bei Benutzern zählen nur Änderungen über die Benutzerverwaltung, Mitgliederänderungen erhöhen die Gruppenversion, entfernte ACL-Einträge die Inhaltsversion (M3.3) | [ApiParams](../app/src/main/java/de/mwmrs/nexura/app/api/ApiParams.java), `UserManager`, `GroupManager`, `TermManager` | `UserApiTest.updatesUseOptimisticLockingAndAreAudited`, `GroupApiTest.membershipGrantsAclAccessAtOnce`, `TermApiTest.updatesUseOptimisticLocking` |

### V8 Authorization

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Schreiben und Löschen entscheidet wie das Lesen allein `AccessControl`, als Abfragebedingung und als Einzelprüfung auf derselben Bedingung: Admin; Eigentümer; Editor bei effektiver Sichtbarkeit `public`/`members`; ACL ab der jeweiligen Stufe (nur Staff-Rollen); Contributor nur bei `draft`/`pending`. Veröffentlichen nur Admin, Editor, Author | [AccessControl](../core/src/main/java/de/mwmrs/nexura/core/content/AccessControl.java) | `AccessControlMatrixTest.canWriteAndCanDeleteMatchRulesForEveryCell` (unabhängiges Orakel), `ContentApiTest.contributorsSubmitForReviewButCannotPublish` |
| Sichtbarkeit, ACL, Vererbung und Elternseite ändern nur Admins und der Eigentümer; Editoren und ACL-Einträge können keine Rechte weitergeben | `AccessControl.canManageAccess`, `ContentEditor` | `ContentApiTest.onlyAdminsAndOwnersChangeAccess` |
| ACL-Einträge `write`/`delete` für Benutzer mit Rolle `member` werden abgelehnt (422); Prinzipale müssen existieren | `ContentEditor.validateAcl` | `ContentApiTest.membersOnlyGetReadAccess` |
| Die API zeigt nur live und lesbare oder bearbeitbare Inhalte, fremde Entwürfe also nur Berechtigten. Fehlendes Leserecht antwortet wie ein fehlender Inhalt (404), fehlendes Recht für die Aktion mit 403 | `ContentEditor` | `AccessControlMatrixTest.adminListMatchesRulesForEveryViewer`, `ContentApiTest.restrictedContentLooksMissing` |
| Inhalte-API nur für Rollen ab `contributor` (`@RolesAllowed`); endgültiges Löschen nur durch Admins und nur aus dem Papierkorb | [ContentApi](../app/src/main/java/de/mwmrs/nexura/app/api/ContentApi.java) | `ContentApiTest.membersHaveNoApiAccessToContent`, `ContentApiTest.trashRestoreAndPermanentDeletion` |
| Geplante Inhalte werden erst durch den Scheduler veröffentlicht und erscheinen dann nur für Berechtigte | [ContentScheduler](../app/src/main/java/de/mwmrs/nexura/app/content/ContentScheduler.java) | `ContentApiTest.scheduledPostAppearsOnTimeOnlyForTheGroup` |
| Benutzer- und Gruppenverwaltung nur für Admins (`@RolesAllowed` und Prüfung im Service); Rolle und Gruppen werden bei jeder Anfrage aus der Datenbank gelesen, Herabstufen und Mitgliedschaften wirken sofort; Deaktivieren beendet alle Sitzungen (M3.3) | [UserApi](../app/src/main/java/de/mwmrs/nexura/app/api/UserApi.java), [GroupApi](../app/src/main/java/de/mwmrs/nexura/app/api/GroupApi.java), [UserManager](../core/src/main/java/de/mwmrs/nexura/core/admin/UserManager.java) | `UserApiTest.onlyAdminsManageUsers`, `UserApiTest.aDemotedAdminLosesAccessAtOnce`, `UserApiTest.deactivationEndsAllSessions`, `GroupApiTest.membershipGrantsAclAccessAtOnce` |
| Admins können die eigene Rolle nicht ändern und sich nicht selbst deaktivieren, löschen oder die 2FA zurücksetzen; die Zeilen von handelndem Admin und Ziel werden in ID-Reihenfolge gesperrt und der handelnde Admin erneut geprüft. So bleibt auch bei gleichzeitigem gegenseitigem Herabstufen ein aktiver Admin. `AppUser` schreibt nur geänderte Spalten (`@DynamicUpdate`), damit Login-Code ohne Zeilensperre keine geänderte Rolle, Deaktivierung oder Adresse zurückschreibt (M3.3) | `UserManager.lock`, `AppUser` | `UserApiTest.adminsCannotLockThemselvesOut`, `UserApiTest.aDemotedAdminLosesAccessAtOnce` |
| Löschen von Benutzern und Gruppen entfernt ihre ACL-Einträge (kein Fremdschlüssel auf `principal_id`); Inhalte gelöschter Benutzer gehen an einen aktiven Nachfolger ab `contributor` (M3.3) | `Acls.removePrincipal`, `UserManager.delete`, `GroupManager.delete` | `UserApiTest.deletingReassignsContentAndRemovesAclEntries`, `GroupApiTest.deletingAGroupRemovesItsAclEntries` |
| Taxonomien verwalten nur Admins und Editoren, lesen alle ab `contributor`; Beitragszähler nur aus lesbaren Live-Beiträgen (M3.3) | [TermManager](../core/src/main/java/de/mwmrs/nexura/core/admin/TermManager.java) | `TermApiTest.editorsManageTermsOthersOnlyRead`, `TermApiTest.countsOnlyIncludeReadableLivePosts` |
| Suche nach Benutzern und Gruppen für den Berechtigungsdialog ab `contributor` nur mit Anzeige- und Gruppennamen, ohne Benutzernamen, E-Mail-Adressen und deaktivierte Konten (M3.3) | [PrincipalDirectory](../core/src/main/java/de/mwmrs/nexura/core/admin/PrincipalDirectory.java) | `GroupApiTest.principalsRevealOnlyNames` |
| Vorschau (M3.6): Token mit 256 Bit, gespeichert nur als SHA-256, 30 min gültig, an Benutzer und Inhalt gebunden. `/preview/{token}` gilt nur in der Sitzung dieses Benutzers und nur, solange er den Inhalt bearbeiten darf (bei jedem Aufruf geprüft); sonst 404 wie bei einem fehlenden Inhalt. Ausstellen nur mit Schreibrecht | [ContentPreviews](../core/src/main/java/de/mwmrs/nexura/core/editing/ContentPreviews.java), `OneTimeTokens.target`, `ContentEditor.previewToken` | `PreviewTest.worksOnlyInTheSessionOfItsUser`, `endsWhenTheTokenExpiresOrIsReplaced`, `endsWhenTheRightToEditIsWithdrawn`, `needsTheRightToEdit` |
| Vorschau nie zwischengespeichert oder indexiert (`private, no-store`, `X-Robots-Tag`, `noindex`) und ohne Referer, weil das Token in der Adresse steht (`SecurityHeadersFilter` überschreibt eine strengere `Referrer-Policy` nicht). Der Autosave wird auf eine abgelöste Kopie gelegt, gelangt also nie in den gespeicherten Inhalt, und nur über den Renderer ausgegeben (M3.6) | `SiteResource.preview`, `SiteService.preview` | `PreviewTest.isNeverCachedIndexedOrReferred`, `showsTheAutosaveWithoutChangingTheStoredContent` |
| Layout-Varianten des aktiven Themes für den Editor ab `contributor`, nur Name, Titel und Layouts (M3.5) | [ThemeApi](../app/src/main/java/de/mwmrs/nexura/app/api/ThemeApi.java) | `ThemeApiTest.staffSeesTheLayoutsAndMenuLocationsOfTheActiveTheme` |

### V7 Session Management

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Benutzer- und Gruppenverwaltung (anlegen, ändern, löschen, einladen, entsperren, Sitzungen beenden, 2FA zurücksetzen, Mitglieder) verlangt eine Re-Authentifizierung, die höchstens 10 min alt ist; die API antwortet sonst mit 403 und `urn:nexura:problem:reauth-required` statt einer Weiterleitung; das Admin leitet zu `/account/reauth?next=/admin/…`, von dort geht es zurück (M3.3) | `AuthService.requireFreshReauth`, [ReauthRequiredMapper](../app/src/main/java/de/mwmrs/nexura/app/site/ReauthRequiredMapper.java) | `UserApiTest.sensitiveChangesNeedAFreshConfirmation` |
| Admins können alle Sitzungen eines Benutzers beenden und die 2FA zurücksetzen (Secret und Recovery-Codes gelöscht, Sitzungen beendet, Staff muss 2FA beim nächsten Login neu einrichten). Eine neue E-Mail-Adresse macht offene Einladungs- und Reset-Links ungültig (M3.3) | `UserManager` | `UserApiTest.sessionsUnlockAndTwoFactorReset`, `UserApiTest.changingTheAddressWithdrawsTheInvitation` |
| Eigene E-Mail-Adresse ändern: nur mit frischer Re-Auth; die neue Adresse gilt erst nach Bestätigung des an sie geschickten Links (256 Bit, nur als SHA-256 gespeichert, 24 h, einmal verwendbar). Der Link wandert sofort aus der URL in das Token-Cookie und ändert beim bloßen Öffnen nichts (Mail-Scanner), erst das Formular mit CSRF-Token. Danach Hinweis an die bisherige Adresse, offene Einladungs-, Reset- und Änderungslinks werden ungültig; die Benutzerversion steigt, damit ein offenes Admin-Formular die alte Adresse nicht zurückschreibt. Eine Änderung durch Admins zieht einen offenen Änderungslink zurück | [EmailChangeService](../core/src/main/java/de/mwmrs/nexura/core/auth/EmailChangeService.java), [AccountResource](../app/src/main/java/de/mwmrs/nexura/app/site/AccountResource.java) | `EmailChangeTest.theNewAddressAppliesOnlyAfterConfirmingTheLinkSentToIt`, `requestingNeedsAFreshConfirmation`, `invalidLinksAreRejected`, `UserApiTest.ownAddressChangesAndTheUserManagementDoNotOverwriteEachOther` |
| Keine Aufzählung von Adressen über die E-Mail-Änderung: Eine Adresse eines anderen Kontos ergibt dieselbe Antwort und dieselbe Wartezeit (es wird ein Token ausgestellt, aber keine Mail verschickt); höchstens ein Link alle zwei Minuten je Konto. Ist die Adresse beim Bestätigen vergeben, wird sie nicht übernommen (409, auch bei einem Wettlauf am Unique-Index) | `EmailChangeService` | `EmailChangeTest.anAddressOfAnotherAccountLooksTheSameButGetsNoMail`, `anAddressTakenBeforeTheConfirmationIsNotApplied`; der Wettlauf am Unique-Index nur per Review geprüft |

### V16 Security Logging and Error Handling

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Auditlog für Änderungen an Sichtbarkeit, Vererbung und Elternseite (`content_access_changed`), an der ACL (`content_acl_changed`) und für endgültiges Löschen (`content_deleted`) | `ContentEditor`, `SecurityEvents` | `ContentApiTest.onlyAdminsAndOwnersChangeAccess`, `ContentApiTest.trashRestoreAndPermanentDeletion` |
| Auditlog der Benutzer- und Gruppenverwaltung mit dem handelnden Admin (`by`): `user_created`, `user_updated` (nur Feldnamen, keine Adressen), `role_changed`, `user_activated`/`user_deactivated`, `user_unlocked`, `sessions_revoked`, `mfa_reset`, `user_deleted`, `group_created`, `group_updated`, `group_members_changed`, `group_deleted` (M3.3) | `UserManager`, `GroupManager`, `SecurityEvents` | `UserApiTest`, `GroupApiTest` (Ereignisse je Ablauf) |
| Auditlog der eigenen E-Mail-Änderung: `email_change_requested`, `email_changed`, ohne Adressen | `EmailChangeService`, `SecurityEvents` | `EmailChangeTest` |

### V3 Web Frontend Security

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Admin unter der strikten CSP ohne Nonce: Svelte-Komponenten-CSS als Datei, Bits UI positioniert über CSSOM, keine `style`-Attribute, kein `{@html}`, keine `data:`-Assets | [vite.config.ts](../admin/vite.config.ts), Komponenten in `admin/src` | [csp.test.ts](../admin/src/csp.test.ts), `AdminDeliveryTest`; einmalig manuell: Produktions-Build in Chromium ohne CSP-Verstöße |
| Admin ohne eigenes Login: Anmeldung, zweiter Faktor und Re-Auth über die serverseitigen Seiten (`?next=/admin/…`); Mitglieder sehen nur „Kein Zugang“, Daten liefert erst die rollengeprüfte API | `admin/src/App.svelte`, `admin/src/lib/api/client.ts` | `App.test.ts`, `AuthApiTest.meNeedsACompleteSession` |
| Admin-Listen und Verwaltung blenden Aktionen nur nach Rolle und den `permissions` der API aus; geprüft wird jede Anfrage im Backend. Schreibende Aufrufe senden die Version als `If-Match`, Bulk-Aktionen laufen als Einzelanfragen mit eigener Version. Fehlt die Re-Auth, leitet das Admin zu `/account/reauth?next=/admin/…` (Ziel über `SafeRedirect`); Filter stehen in der Adresse, die Aktion wird danach wiederholt (M3.4) | `admin/src/lib/api/problem.ts`, `admin/src/lib/bulk.ts`, `admin/src/routes/` | `problem.test.ts`, `bulk.test.ts`, `ContentList.test.ts`, `Users.test.ts`, `Groups.test.ts` |
| Editor: Tiptap ohne eigenes CSS (`injectCSS: false`); keine Knoten-Ausgabe mit `style`-Attributen (Tabellen-`renderHTML` überschrieben, Spaltenbreiten im Editor über CSSOM); Formatierungsleiste und Ziehgriff positionieren über CSSOM. Einfügen von HTML übernimmt nur Knoten und Attribute, die `DocumentSchema` kennt; Links nur mit `http`, `https`, `mailto` oder relativ (wie `UrlPolicy`). Der `html`-Block wird im Editor als Quelltext angezeigt, nie als Markup (M3.5) | [admin/src/lib/editor/](../admin/src/lib/editor/) | `schema.test.ts` (Round-Trip mit `all-blocks.json`, Attribut-Allowlist, Einfügen fremder Attribute, `javascript:`-Links, keine `style`-Attribute); manuell: Produktions-Build unter der echten CSP in Chromium (Formatieren, Links, „/“-Menü, Ziehen, Block-Einstellungen, ACL-Dialog, Speichern) ohne CSP-Verstöße |
| Editor: Speichern sendet immer alle Felder mit `If-Match`; ACL-Änderungen übernehmen die neue Version aus dem `ETag`. Bei 409 wird der eigene Stand als Autosave gesichert und ein Hinweis mit „Neu laden“ gezeigt; ein laufender Autosave wird vor dem Speichern abgewartet, damit er den verworfenen Stand nicht zurückbringt. Sichtbarkeit, Elternseite, Vererbung und ACL nur bei `permissions.manageAccess`, Veröffentlichen nur bei `permissions.publish`; das Backend prüft jede Anfrage (M3.5) | [draft.svelte.ts](../admin/src/lib/editor/draft.svelte.ts), [ContentEditor.svelte](../admin/src/routes/ContentEditor.svelte) | `draft.test.ts`, `ContentEditor.test.ts` |
| Ausnahme nur im Dev-Modus: `/admin/*` erlaubt `style-src 'unsafe-inline'`, weil der Vite-Dev-Server CSS für Hot Reload einfügt. Hängt am `LaunchMode`, ist nicht konfigurierbar und erreicht so weder Tests noch Produktion | `SecurityHeadersFilter.DEV_ADMIN_CONTENT_SECURITY_POLICY` | `SecurityHeadersTest` (`/admin/` mit strikter CSP) |

### V4 API and Web Service

| Maßnahme | Umsetzung | Test |
|---|---|---|
| CSRF für die API: verändernde Anfragen einer Sitzung brauchen deren Token im Header `X-CSRF-Token` (zusätzlich zur Origin-Prüfung); Anfragen mit API-Token haben keine Sitzung und brauchen ihn nicht | [ApiCsrfFilter](../app/src/main/java/de/mwmrs/nexura/app/api/ApiCsrfFilter.java), `OriginFilter` | `AuthApiTest.logoutNeedsTheCsrfHeader` |
| `/api/v1/*` nur mit vollständiger Sitzung oder API-Token (§13.6), übriges `/api/*` gesperrt; jede Ressource deklariert zusätzlich ihre Rollen | `quarkus.http.auth.permission.api-v1`/`api-fallback` | `AuthApiTest.otherApiPathsStayDenied`, `SecurityHeadersTest` |
| API-Antworten nie zwischengespeichert (`Cache-Control: private, no-store`) | [ApiCacheControl](../app/src/main/java/de/mwmrs/nexura/app/api/ApiCacheControl.java) | `AuthApiTest.meDescribesTheUserWithoutCaching`, `ContentApiTest.createReadAndUpdateWithOptimisticLocking` |
| Fehler als Problem Details (RFC 9457) ohne interne Details, auch für Validierung (422 mit Feldliste) | [ProblemExceptionMapper](../app/src/main/java/de/mwmrs/nexura/app/web/ProblemExceptionMapper.java) | `ContentApiTest.invalidInputIsRejectedWithFieldErrors`, `ErrorResponseTest` |

## Umgesetzte Maßnahmen (M4)

### V5 File Handling

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Dateityp nur aus der Dateisignatur (JPEG, PNG, GIF, WebP, PDF, MP3, M4A, MP4, WebM am Dateianfang); Dateiname und Content-Type des Clients werden ignoriert. SVG, HTML, TIFF, QuickTime, Matroska und alles andere wird abgewiesen (422, Feld `file`) (M4.2) | [FileSignature](../core/src/main/java/de/mwmrs/nexura/core/media/FileSignature.java) | `FileSignatureTest`, `MediaApiTest.manipulatedFilesAreRejectedAndRecorded` |
| Bilder werden mit der libvips-CLI in einem eigenen Prozess neu kodiert: EXIF-Orientierung angewendet, Farbprofil (auch CMYK) nach sRGB umgerechnet, ohne jede Metadaten (EXIF, GPS, XMP, ICC); angehängte Daten (Polyglots) fallen weg. Von animierten GIFs bleibt das erste Bild. PDFs werden unverändert gespeichert (M4.2, SPEC §22.1) | [ImageProcessor](../core/src/main/java/de/mwmrs/nexura/core/media/ImageProcessor.java) | `ImageProcessorTest.appliesOrientationAndRemovesMetadata`, `convertsCmykToSrgb`, `keepsAlphaAndOnlyTheFirstFrame`, `dropsAppendedPayloads`, `MediaApiTest.uploadReencodesTheImageIntoThePrivateBucket` |
| Vor dem Dekodieren: Der libvips-Loader muss zur Signatur passen, die Pixelzahl ist begrenzt (25 MP, WebP 12 MP; Dekompressionsbomben). Abgeschnittene oder beschädigte Dateien werden abgewiesen (`fail_on=truncated`) (M4.2) | `ImageProcessor` | `ImageProcessorTest.rejectsDecompressionBombsBeforeDecoding`, `rejectsDamagedFiles`, `limitsWebpSeparately` |
| Isolation der Bildverarbeitung: Kindprozess mit `ulimit -v` (512 MiB), `timeout -s KILL` (30 s), `VIPS_BLOCK_UNTRUSTED=1` (kein SVG-, JPEG-2000- oder anderer unsicherer Loader), ohne Auslagerung auf die Platte, `oom_score_adj=1000`; Ein- und Ausgabe nur über Pipes, Ausgabe begrenzt. Ein Absturz oder Speichermangel beendet vips, nicht die App. Höchstens `nexura.media.workers` Aufrufe gleichzeitig (Standard 1), sonst 503 (M4.2) | [Vips](../core/src/main/java/de/mwmrs/nexura/core/media/Vips.java), `ImageProcessor` | `ImageProcessorTest.killsSlowAndMemoryHungryWork`, `neverReturnsMoreThanTheOutputLimit`, `processesImagesAtTheDefaultLimits` (im Container wie in Produktion: UID 10001, read-only, 64 MB `/tmp`) |
| Größe: Body-Limit 11 MB (413 vor der API), Uploads höchstens 10 MiB (422); in Produktion muss das Body-Limit über dem Upload-Limit liegen (Startprüfung) (M4.2) | `application.properties`, [WebConfigGuard](../app/src/main/java/de/mwmrs/nexura/app/web/WebConfigGuard.java) | `MediaApiTest.sizeLimits`, `WebConfigGuardTest.uploadsMustFitIntoTheBodyLimit` |
| Dateien nur im privaten Bucket unter `media/{uuid}/original.{ext}`; der Speicherschlüssel wird nie aus Benutzereingaben gebildet, der Dateiname dient nur der Anzeige (ohne Pfad, Steuer- und Bidi-Zeichen). Scheitert der Datensatz, wird das Objekt wieder entfernt (M4.2) | [MediaStorage](../core/src/main/java/de/mwmrs/nexura/core/media/MediaStorage.java), [MediaManager](../core/src/main/java/de/mwmrs/nexura/core/admin/MediaManager.java) | `MediaFilenameTest`, `MediaApiTest.uploadReencodesTheImageIntoThePrivateBucket`, `pdfsAreStoredUnchanged` |
| Große Audio- und Videodateien in Teilen: nur der Anlegende setzt den Upload fort (sonst 404, auch für Admins), Rolle bei jedem Aufruf geprüft. Gesamtgröße vorab begrenzt (1 GiB), jeder Teil muss genau 8 MiB (der letzte den Rest) haben; im Bucket entsteht erst etwas, wenn Teil 1 die Signatur einer Audio- oder Videodatei trägt. Nach dem Zusammenfügen werden Größe und Signatur an der fertigen Datei erneut geprüft. Abgewiesenes steht als `media_rejected` im Auditlog (#71) | [MediaUploads](../core/src/main/java/de/mwmrs/nexura/core/admin/MediaUploads.java), [MediaUploadApi](../app/src/main/java/de/mwmrs/nexura/app/api/MediaUploadApi.java) | `MediaUploadApiTest.onlyAudioAndVideoSignaturesAreAccepted`, `sizesAndNumbersAreEnforced`, `othersGuestsAndRequestsWithoutTokenAreRefused`, `theJoinedFileIsCheckedAgain` |
| Grenzen dafür: Anlegen zählt zum Rate-Limit, höchstens 3 offene Uploads je Benutzer, höchstens 4 Teile gleichzeitig im Speicher (503), Ablauf nach 24 h ohne Aktivität. Abschluss, Abbruch und Aufräumen schließen sich gegenseitig aus; ein fertiges Medium wird dabei nie gelöscht (#71) | `MediaUploads`, [UploadCleanup](../app/src/main/java/de/mwmrs/nexura/app/content/UploadCleanup.java), `WebConfigGuard` | `MediaUploadApiTest.unfinishedUploadsAreLimited`, `announcingCountsTowardsTheUploadLimit`, `abortAndExpiryRemoveEverything`, `completingContinuesAfterACrash`, `WebConfigGuardTest.uploadPartsMustFit` |
| Rate-Limit für Uploads: 60 je Benutzer in 10 min, jeder Versuch zählt (429) (M4.2) | [UploadThrottle](../core/src/main/java/de/mwmrs/nexura/core/media/UploadThrottle.java) | `MediaApiTest.uploadsAreRateLimitedPerUser` |
| Auslieferung nur über die App: `/media/{publicId}/original.{ext}` und `w{breite}.webp`; die Endung muss zum gespeicherten Typ passen, Breiten nur aus der festen Liste und schmaler als das Original. `Content-Type` aus dem gespeicherten Typ, `nosniff` (M4.3) | [MediaResource](../app/src/main/java/de/mwmrs/nexura/app/site/MediaResource.java), [MediaDelivery](../core/src/main/java/de/mwmrs/nexura/core/media/MediaDelivery.java) | `MediaDeliveryTest.variantsAreWebpOfTheRequestedWidthAndKeptInTheBucket`, `deletedAndUnknownMediaAnswerWithAnEmpty404` |
| Audio- und Videoblöcke verweisen nur per Medien-UUID (keine freien Adressen) und nur auf ein vorhandenes Medium der passenden Art; sie zählen als Verweis (`content_media`), fremde geschützte Medien lassen sich nicht einfügen (#71) | `DocumentSchema`, `BlockRenderer` | `DocumentSchemaTest`, `BlockRendererTest.audioAndVideoShowOnlyMediaOfTheirKind`, `ContentMediaTest.audioAndVideoBlocksAreReferences` |
| PDFs nur als Download in einer Sandbox: `Content-Disposition: attachment` (Name nach RFC 6266, ohne Steuerzeichen im ASCII-Teil) und `Content-Security-Policy: sandbox`, damit ein präpariertes PDF nicht im Ursprung der Website läuft (M4.3) | `MediaResource` | `MediaDeliveryTest.pdfsAreDownloadedInASandbox`, `downloadNamesKeepUnicodeOnlyInTheEncodedForm` |
| Audio und Video: unverändert gespeichert, ausgeliefert mit festem `Content-Type`, `nosniff` und `Content-Security-Policy: sandbox`. Jede Teilanfrage (`Range`) prüft den Zugriff neu; ohne Zugriff immer 404, auch statt 416, damit die Größe nicht sichtbar wird. Teile höchstens 4 MiB, ganze Dateien höchstens `nexura.media.max-streams` gleichzeitig (#71) | `MediaResource`, [ByteRange](../core/src/main/java/de/mwmrs/nexura/core/media/ByteRange.java) | `MediaDeliveryTest.audioIsDeliveredInParts`, `protectedVideoIsCheckedForEveryPart`, `wholeFilesDoNotExhaustTheStreams`, `ByteRangeTest` |
| Varianten entstehen im selben vips-Kindprozess wie die Neukodierung (gleiche Grenzen, gleicher Semaphore); belegte Worker → 503 mit `Retry-After` (M4.3) | [ImageProcessor](../core/src/main/java/de/mwmrs/nexura/core/media/ImageProcessor.java) | `MediaDeliveryTest.variantsAreWebpOfTheRequestedWidthAndKeptInTheBucket` |

### V8 Authorization

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Neue Inhalte sind `members`, neue Uploads `protected` (Config, Entities, Datenbank-Standard V19; umstellbar mit `nexura.content.default-visibility`, #69) | `Visibility.byDefault`, `MediaVisibility.byDefault` | `ContentMediaTest.newContentAndItsMediaAreHiddenFromGuestsUntilReleased`, `MediaApiTest.uploadsAreProtectedByDefault` |
| Mediathek ab `contributor`; sichtbar sind öffentliche Medien, eigene geschützte und (#69) geschützte aus lesbaren Inhalten, Admins und Editoren sehen alle. Bewusste Folge: Wer ein Medium über einen Inhalt lesen darf, kann es in einem eigenen Inhalt veröffentlichen. Die Regel steht in der Abfrage; ein unsichtbares Medium antwortet wie ein fehlendes (404). Hochladen ab `author`, Ändern durch Admins, Editoren und den hochladenden Author, Löschen nur Admins und Editoren. Ein Duplikat (gleicher SHA-256) wird nur zurückgegeben, wenn es für den Hochladenden sichtbar ist (M4.2) | [MediaApi](../app/src/main/java/de/mwmrs/nexura/app/api/MediaApi.java), `MediaManager` | `MediaApiTest.rolesAndCsrf`, `protectedMediaOfOthersAreInvisibleToAuthors`, `duplicatesReturnTheVisibleMedium` |
| Verlinkte Medien zählen als Verweis (`content_media`): Leser des Inhalts erhalten auch geschützte PDFs. Ein Link schaltet nur frei, was der Speichernde selbst hinzufügt und in der Mediathek sieht; ein fremder Link im gespeicherten Text bleibt wirkungslos, auch wenn ein Editor speichert (#67) | `ContentEditor.media`, [DocumentLinks](../core/src/main/java/de/mwmrs/nexura/core/render/DocumentLinks.java) | `ContentMediaTest.linkedMediaAreReferencesAndOpenToReaders`, `aLinkToSomeoneElsesProtectedMediumUnlocksNothing`, `DocumentLinksTest` |
| Löschen nur weich und nur ohne Verweis aus Inhalten (`content_media`, Beitragsbild): sonst 409 `urn:nexura:problem:media-in-use`; Änderungen mit `If-Match` (M4.2) | `MediaManager.delete` | `MediaApiTest.deleteIsSoftAndRefusedWhileInUse` |
| Geschützte Medien nur für Admins, Editoren, den Hochladenden und Betrachter, die einen verweisenden Inhalt live lesen oder bearbeiten dürfen; die Regel steht in der Abfrage (`AccessControl.readable`/`writable`). Antworten `private, no-store`, öffentliche `immutable`. Unbekannt, gelöscht und verboten antworten gleich (404) (M4.3) | `MediaDelivery` | `MediaDeliveryTest.protectedMediaFollowTheContentThatRefersToThem`, `protectedMediaWithoutReferenceOnlyForTheUploaderAndManagers`, `protectedVariantsAreNeverCached` |
| Verwendungsnachweis (`GET /api/v1/media/{id}/usage`): Titel und Links nur für Inhalte, die der Betrachter im Admin sieht (live lesbar oder bearbeitbar, dieselbe Bedingung wie die Inhaltsliste, in der Abfrage); Verweise aus anderen Inhalten nur als Anzahl, damit ein abgelehntes Löschen erklärbar bleibt, ohne Titel zu verraten. Unsichtbare Medien 404 (M4.4) | `MediaManager.usage`, `ContentEditor.visible` | `MediaApiTest.usageListsVisibleContentAndOnlyCountsTheRest` |
| Kein Freischalten über eigene Inhalte: Ein neuer Verweis (`image`, `gallery`, Beitragsbild) muss ein Medium sein, das der Speichernde in der Mediathek sieht, sonst 422; vorhandene Verweise bleiben (M4.3) | [ContentEditor](../core/src/main/java/de/mwmrs/nexura/core/editing/ContentEditor.java) | `ContentMediaTest.someoneElsesProtectedMediumCannotBeAddedButStaysWhenAlreadyThere` |

### V16 Security Logging and Error Handling

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Auditlog: abgewiesene Uploads mit Grund (`media_rejected`), gelöschte Medien (`media_deleted`) (M4.2) | `MediaManager`, `SecurityEvents` | `MediaApiTest.manipulatedFilesAreRejectedAndRecorded`, `deleteIsSoftAndRefusedWhileInUse` |

## Umgesetzte Maßnahmen (M5)

### V2 Validation and Business Logic

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Weiterleitungen können keine Systempfade übernehmen: weder die Pfade, die `RedirectFilter` überspringt (`/admin`, `/api`, `/q`, `/theme-assets`, `/media`), noch Anmeldung, Konto, Passwort-Reset, Einladung, Vorschau und `/.well-known` (sonst ließe sich `/login` auf eine fremde Seite umleiten oder ein Link aus einer E-Mail brechen). Beide Listen stehen an einer Stelle; Archive und Feeds bleiben umleitbar (alte WordPress-Adressen) (M5.1) | [ReservedPaths](../core/src/main/java/de/mwmrs/nexura/core/site/ReservedPaths.java), [RedirectManager](../core/src/main/java/de/mwmrs/nexura/core/admin/RedirectManager.java), [RedirectFilter](../app/src/main/java/de/mwmrs/nexura/app/site/RedirectFilter.java) | `RedirectApiTest.systemPathsCannotBeClaimed` |
| Quellen von Weiterleitungen nur als Pfad in ASCII ohne `//`, `\`, Punktsegmente, Parameter, Anker und abschließenden Schrägstrich; Escapes werden beim Speichern und Nachschlagen gleich normalisiert. Ziele nur als lokaler Pfad (Regeln von `SafeRedirect`) oder absolute `http(s)`-Adresse, nie `//host`, `javascript:` o. Ä.; keine Ziele, die über andere Weiterleitungen zur Quelle zurückführen (M5.1) | `RedirectManager`, [RedirectPaths](../core/src/main/java/de/mwmrs/nexura/core/redirect/RedirectPaths.java) | `RedirectApiTest.invalidSourcesAreRejected`, `unsafeTargetsAreRejected`, `loopsAreRejected`, `escapesAreStoredAsTheFilterSeesThem` |
| Menüeinträge: Links nur über `UrlPolicy` (`http`, `https`, `mailto`, relativ), höchstens 200 Einträge und 4 Ebenen; die Prüfung bricht beim Überschreiten ab, statt die ganze Eingabe zu durchlaufen. Ein Menü wird als Ganzes mit `If-Match` gespeichert (M5.1) | [MenuManager](../core/src/main/java/de/mwmrs/nexura/core/admin/MenuManager.java) | `MenuApiTest.invalidItemsAreRejectedWithTheirPath`, `depthAndSizeAreLimited`, `theTreeRoundTripsInOrder` |
| Feeds und Sitemap werden mit dem JDK-`XMLStreamWriter` geschrieben, der Text und Attribute maskiert; Zeichen, die XML 1.0 nicht erlaubt, werden entfernt. Kein XML-Parsing, also keine XXE-Angriffsfläche. `security.txt`: Kontakte nur als `mailto:`/`https:`-URI ohne Leer- und Steuerzeichen, `Policy` nur `https:`; ungültige Werte verhindern den Start in jedem Modus (M5.3) | [XmlWriter](../core/src/main/java/de/mwmrs/nexura/core/site/XmlWriter.java), [SecurityTxt](../core/src/main/java/de/mwmrs/nexura/core/site/SecurityTxt.java), `WebConfigGuard` | `XmlWriterTest`, `SecurityTxtTest`, `SiteDocumentsTest` |
| Suche: Eingabe getrimmt und auf 200 Zeichen gekürzt, ausgewertet mit `websearch_to_tsquery` (jede Eingabe ist gültig, kein Fehler, keine Syntax für teure Abfragen); Seitenzahl nur als Zahl, sonst 404. Ausschnitte sind reiner Text in Teilen, das Template escaped sie, es entsteht kein `RawString` (M5.2) | [ContentSearch](../core/src/main/java/de/mwmrs/nexura/core/content/ContentSearch.java), `SiteResource.search` | `SearchTest.emptyStopWordAndOverlongQueriesAnswerWithoutHits`, `decodedLegacyEntitiesAreEscaped`, `resultsArePaginated` |

### V8 Authorization

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Weiterleitungen zu Inhalten entscheidet `AccessControl` bei jedem Aufruf mit dem Betrachter: Gäste kommen bei `members` zur Anmeldung und zurück zur alten Adresse (nie zur neuen), nicht lesbare oder nicht veröffentlichte Inhalte liefern dieselbe 404 wie ein unbekannter Pfad; `private, no-store`. Im Admin sieht die Weiterleitung nur, wer den Inhalt sieht (Bedingung in der Abfrage) (#70) | [RedirectService](../core/src/main/java/de/mwmrs/nexura/core/redirect/RedirectService.java), [RedirectFilter](../app/src/main/java/de/mwmrs/nexura/app/site/RedirectFilter.java), `RedirectManager` | `ContentRedirectTest` |
| Menüs und Weiterleitungen lesen und ändern nur Admins und Editoren (`@RolesAllowed` und Prüfung im Service) (M5.1) | [MenuApi](../app/src/main/java/de/mwmrs/nexura/app/api/MenuApi.java), [RedirectApi](../app/src/main/java/de/mwmrs/nexura/app/api/RedirectApi.java), `MenuManager`, `RedirectManager` | `MenuApiTest.onlyEditorsAndAdminsManageMenus`, `RedirectApiTest.onlyEditorsAndAdminsManageRedirects` |
| Menüeinträge zu Inhalten: Titel, Typ und Status nur für Inhalte, die der Betrachter im Admin sieht (`ContentEditor.visible`, in der Abfrage); andere erscheinen wie gelöschte als „fehlt“. Ein neuer Verweis muss ein solcher Inhalt sein, vorhandene bleiben erlaubt (wie bei Medien) (M5.1) | `MenuManager` | `MenuApiTest.contentTheEditorCannotSeeIsNotShownAndCannotBeAdded` |
| Feeds und Sitemap enthalten nur öffentliche live Inhalte: Sie werden immer für `Viewer.ANONYMOUS` erzeugt, auch wenn ein Angemeldeter sie abruft, mit `AccessControl.readable` in der Abfrage (geerbte Sichtbarkeit von Seiten eingeschlossen). Feeds enthalten nur den Auszug, keinen Text und keine Bilder; sie senden `X-Robots-Tag: noindex`. Archive stehen nur in der Sitemap, wenn sie einen öffentlichen Beitrag haben, Inhalte mit `noindex` oder fremdem Canonical gar nicht (M5.3) | [SiteDocuments](../core/src/main/java/de/mwmrs/nexura/core/site/SiteDocuments.java), `SiteResource` | `AccessControlMatrixTest.feedAndSitemapContainExactlyPublicLiveContent`, `SiteDocumentsTest.feedIsTheSameForSignedInUsers`, `sitemapListsPublicContentAndArchives` |
| `og:image` nur aus öffentlichen, nicht gelöschten Medien an öffentlichen Inhalten (nie in der Vorschau): ein geschütztes Beitragsbild bleibt geschützt und verrät seine Adresse nicht in den Metadaten. Canonical, `og:url`, Feeds und Sitemap verwenden absolute Adressen aus `nexura.site.base-url`, nie aus dem `Host`-Header. `robots.txt` sperrt Admin, API, Suche, Vorschau und Konto-Seiten für Crawler (M5.3) | [MediaImages](../core/src/main/java/de/mwmrs/nexura/core/media/MediaImages.java) (`shareable`), [SiteUrls](../core/src/main/java/de/mwmrs/nexura/core/link/SiteUrls.java), `ViewMapper` | `ContentMediaTest.onlyPublicFeaturedImagesBecomeTheLinkPreview`, `PublicSiteTest.postCarriesSeoMetadata`, `SiteDocumentsTest.robotsTxtKeepsCrawlersOutOfSystemPaths` |
| Render-Cache nur für nicht angemeldete Besucher und nur für Seiten, die `SiteService` als teilbar markiert (ausschließlich öffentliche Inhalte, Status 200); Angemeldete lesen und füllen ihn nie. Suche, Vorschau, Konto-Seiten, Weiterleitungen, 404 und Fehlerseiten werden nie gespeichert, der Schlüsselraum ist damit auf existierende öffentliche Adressen begrenzt; dazu Obergrenzen für Anzahl und Speicher. Jede Änderung leert ihn nach dem Commit; eine Seite, deren Rendern eine Änderung überschneidet, wird verworfen (Generationszähler), damit keine zurückgezogenen Inhalte stehen bleiben (M5.4) | [RenderCache](../core/src/main/java/de/mwmrs/nexura/core/cache/RenderCache.java), [SiteResource](../app/src/main/java/de/mwmrs/nexura/app/site/SiteResource.java), `SiteChanged` in den schreibenden Services | `RenderCacheTest`, `RenderCacheSiteTest` (Treffer, Angemeldete, 404, Suche, Leeren durch Inhalte, Scheduler, Terme, Menüs, Theme, Theme-Einstellungen, Dateien; Medien und Benutzer nur per Review) |
| Suche findet nur live Beiträge und Seiten, die der Betrachter lesen darf: `AccessControl.readable` steht in der Abfrage, Zählung und Seiten stimmen deshalb; Ausschnitte werden erst für die Treffer der Seite berechnet. Suchseiten senden `X-Robots-Tag: noindex` (unabhängig vom Theme), für Angemeldete `private, no-store` (M5.2) | `ContentSearch`, `SiteResource.search` | `AccessControlMatrixTest.searchMatchesCanRead`, `SearchTest.membersContentIsFoundOnlyBySignedInViewers`, `signedInMemberFindsMembersContentWithoutPublicCaching` |

## Umgesetzte Maßnahmen (M6)

### V8 Authorization

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Plugins verwalten nur Admins (`@RolesAllowed` und Prüfung im Service); Aktivieren und Deaktivieren verlangen eine frische Re-Authentifizierung, Einstellungen werden gegen das Schema des Plugins geprüft (422 mit Feldnamen) (M6.1) | [PluginApi](../app/src/main/java/de/mwmrs/nexura/app/api/PluginApi.java), [PluginManager](../core/src/main/java/de/mwmrs/nexura/core/admin/PluginManager.java) | `PluginApiTest.onlyAdminsManagePlugins`, `disablingNeedsAFreshConfirmationAndClosesTheEndpoints`, `settingsAreValidatedAndAudited` |
| Endpunkte von Plugins brauchen wie alle eine Berechtigungsannotation (ArchUnit) und eine Anmeldung (`/api/v1/*`). Sie antworten 404, solange das Plugin deaktiviert ist oder ihr Pfad nicht unter `/api/v1/plugins/<eigene id>/` liegt; das Plugin wird über die Klasse der Ressource bestimmt, nicht über den Pfad (M6.1) | [PluginGateFilter](../app/src/main/java/de/mwmrs/nexura/app/plugin/PluginGateFilter.java), `NexuraArchRules`, `PluginConformance` | `PluginApiTest.disablingNeedsAFreshConfirmationAndClosesTheEndpoints`, `ArchitectureTest` je Plugin |

| Kommentieren dürfen nur angemeldete Benutzer, die den Inhalt lesen dürfen, und nur bei live Inhalten: das Plugin lädt Inhalte über `ContentAccess` (`ContentService.findById` mit `AccessControl` in der Abfrage); fremde, nicht lesbare, nicht live und fehlende Inhalte sind gleich (404). Antworten nur auf freigegebene Kommentare desselben Inhalts. Wartende Kommentare sieht nur, wer sie geschrieben hat; Kommentare stehen nur auf Seiten, die der Betrachter ohnehin lesen darf, nie in der Vorschau (M6.3) | [CommentService](../plugins/comments/src/main/java/de/mwmrs/nexura/plugins/comments/CommentService.java), [CommentsData](../plugins/comments/src/main/java/de/mwmrs/nexura/plugins/comments/CommentsData.java), [PluginContentAccess](../core/src/main/java/de/mwmrs/nexura/core/plugin/PluginContentAccess.java) | `CommentsTest.commentingFollowsTheReadMatrix` (jede Rolle × öffentlich, Mitglieder, eingeschränkt ohne/mit Benutzer-/Gruppen-ACL, eigener Inhalt, Entwurf, geplant, gegen ein eigenes Orakel), `onlyReadersOfLiveContentMayComment`, `memberCommentWaitsForApprovalAndOnlyItsAuthorSeesIt`, `repliesFollowTheThreadRules`, `previewShowsNoComments` |
| Moderation von Kommentaren: Admins und Editoren nur für Inhalte, die sie im Admin sehen, Autoren nur für eigene, Mitwirkende und Mitglieder gar nicht (403); Kommentare außerhalb des Bereichs sind wie fehlende (404). Der Bereich steht in der SQL-Abfrage (`content_id = ANY(…)` aus `EditorialAccess`, das `ContentEditor.visible` in der Abfrage anwendet). Endgültig löschen nur Admins und Editoren und nur aus Spam/Papierkorb (409 sonst) (M6.4) | [CommentModeration](../plugins/comments/src/main/java/de/mwmrs/nexura/plugins/comments/CommentModeration.java), [PluginEditorial](../core/src/main/java/de/mwmrs/nexura/core/admin/PluginEditorial.java) | `CommentModerationTest.moderatorsSeeTheirScopeOnly` (Autor eigener/fremder Inhalt, Editor ohne ACL auf eingeschränktem Inhalt, Admin), `otherRolesAndGuestsAreRefused`, `onlyAdminsAndEditorsDeleteAndOnlySpamOrTrash` |
| Admin-Seiten von Plugins: Menüeintrag, Kachel und Seite nur aus `pluginPages` von `auth/me` (aktivierte Plugins, Rolle des Benutzers); die Endpunkte prüfen die Rechte selbst und antworten bei deaktiviertem Plugin 404 (M6.4) | [PluginStates](../core/src/main/java/de/mwmrs/nexura/core/plugin/PluginStates.java) (`adminPages`), [AuthApi](../app/src/main/java/de/mwmrs/nexura/app/api/AuthApi.java), `PluginPage.svelte` | `CommentModerationTest.disabledPluginHasNoPageAndNoEndpoints`, `admin/src/lib/plugins/pages.test.ts` |
| Liveblog (#118): Einträge anlegen, ändern, löschen und Liveblogs beenden nur mit dem Schreibrecht am Beitrag (`EditorialAccess.writable`, `AccessControl.writable` in der Abfrage) und nur bei Beiträgen mit dem Format `liveblog`; sonst 404 wie ein fehlender Inhalt. Mitglieder 403, Gäste 401. Die Einträge erscheinen nur über `ContentAccess` (live und lesbar), nicht in der Vorschau. API-Tokens wirken wie ihr Benutzer (nur Autoren und Mitwirkende). Löschen, Beenden und Wiederöffnen im Auditlog | [LiveblogService](../plugins/liveblog/src/main/java/de/mwmrs/nexura/plugins/liveblog/LiveblogService.java), [LiveblogData](../plugins/liveblog/src/main/java/de/mwmrs/nexura/plugins/liveblog/LiveblogData.java), [PluginEditorial](../core/src/main/java/de/mwmrs/nexura/core/admin/PluginEditorial.java) | `LiveblogTest` |

### V3 Web Frontend Security

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Kommentare sind Plaintext: normalisiert (Zeilenumbrüche, NFC, ohne Steuer- und Bidi-Steuerzeichen), beim Rendern escaped; Links nur für `http(s)`-Adressen mit Host, mit `rel="nofollow ugc noopener"`, als Text-/Link-Segmente aus Java (kein `RawString`). Partials ohne Inline-Styles und -Skripte (M6.3) | [PlainText](../plugin-api/src/main/java/de/mwmrs/nexura/plugin/text/PlainText.java), [Linkifier](../plugin-api/src/main/java/de/mwmrs/nexura/plugin/text/Linkifier.java), `partials/comments-item.html` | `PlainTextTest`, `LinkifierTest`, `CommentsTest.textIsEscapedAndLinksAreMarkedAsUserContent` |
| Liveblog-Einträge sind normalisierter Text wie Kommentare (`PlainText`) mit kleinem Markup (seit #127, `Markup`: nur Segmente, beim Rendern escaped, Links nur `http(s)` mit Host und `rel="noopener"`), keine Bilder und Embeds; die Admin-Seite zeigt sie als Text (kein `{@html}`) | [PlainText](../plugin-api/src/main/java/de/mwmrs/nexura/plugin/text/PlainText.java), [Markup](../plugin-api/src/main/java/de/mwmrs/nexura/plugin/text/Markup.java), `partials/liveblog-entry.html` | `LiveblogTest.entriesAppearInThePostNewestFirstAsEscapedText`, `titleLabelAndMarkupAppearEscaped`, `MarkupTest`, `Liveblog.test.ts` |
| CSRF für Formulare von Plugins: Endpunkte mit `@FormPost` prüfen das Token der Sitzung im Formularfeld `csrf` (nur `application/x-www-form-urlencoded`, genau ein Feld), alle anderen weiter im Header, und zwar bevor ein Body gelesen wird (nur die Prüfung des Formularfelds läuft nach dem Einlesen des Formulars, `@WithFormRead`); dazu Origin-Prüfung und `SameSite=Strict`. Formulare mit Token bekommen nur Angemeldete, deren Seiten nie gecacht werden; der Hinweis nach dem Absenden liegt auf dem Server, nicht in der URL (M6.3) | [ApiCsrfFilter](../app/src/main/java/de/mwmrs/nexura/app/api/ApiCsrfFilter.java), [FormPost](../plugin-api/src/main/java/de/mwmrs/nexura/plugin/security/FormPost.java) | `CommentsTest.formNeedsTheSessionTokenAndTheSameOrigin`, `withoutSessionTheFormLeadsToTheLogin`, `RenderCacheSiteTest.publishedCommentsEmptyTheCachePendingOnesDoNot` |

### V2 Validation and Business Logic

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Spam-Abwehr bei Kommentaren: Rate-Limit je Benutzer und je IP-Hash (jeder Versuch zählt, vor der Inhaltsprüfung), signierter Zeitstempel im Formular (an Sitzung und Inhalt gebunden, Mindestzeit, höchstens 12 h alt), Honeypot-Feld (stilles Verwerfen), maximale Länge und Anzahl Links. Neue Kommentare sind `pending`, außer von Admins/Editoren oder mit `autoApprove` (M6.3) | `CommentService`, [CsrfTokens](../core/src/main/java/de/mwmrs/nexura/core/auth/CsrfTokens.java) (`stamp`), [PluginRateLimiter](../core/src/main/java/de/mwmrs/nexura/core/plugin/PluginRateLimiter.java) | `CommentsTest.honeypotTooFastAndInvalidTextsAreRejected`, `commentsAreLimitedPerUserAndPerAddress`, `CsrfStampTest`, `PluginRateLimiterTest` |

### V15 Secure Coding and Architecture

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Admin-Seiten von Plugins werden mit dem Admin gebaut (kein Nachladen fremden Codes zur Laufzeit) und unterliegen denselben Regeln: keine `style`-Attribute, kein `{@html}`, Typprüfung mit `svelte-check`, strikte CSP (M6.4) | `admin/vite.config.ts`, `admin/src/lib/plugins/pages.ts` | `admin/src/csp.test.ts` (auch `plugins/*/admin`), `pages.test.ts` (Deskriptor ↔ Komponenten) |
| Plugins hängen nur von `plugin-api` ab, nicht von `core`, `app`, `importer` oder voneinander; `RawString` dürfen sie nicht erzeugen, Template-Daten werden escaped. Ereignisse tragen nur IDs und Codes, Inhalte erhalten sie nur über die Schnittstellen (M6.1) | `NexuraArchRules` (`PLUGINS_USE_ONLY_PLUGIN_API`, `PLUGINS_ARE_ISOLATED`, `RAW_HTML_ONLY_FROM_RENDERER`) | `ArchitectureTest` in `app` und je Plugin |
| Deskriptoren, Erweiterungen und Beobachter werden beim Start geprüft: ungültige IDs und Felder, Beans außerhalb eines Plugin-Pakets, nicht deklarierte oder eingebaute Schlüssel, Widgets mit fremder ID, Beobachter ohne `@ForPlugin` oder vor dem Commit verhindern den Start. Fehler eines Plugins zur Laufzeit werden protokolliert und brechen weder Speichern noch Seiten (M6.1) | [PluginDescriptor](../core/src/main/java/de/mwmrs/nexura/core/plugin/PluginDescriptor.java), [PluginExtensions](../core/src/main/java/de/mwmrs/nexura/core/plugin/PluginExtensions.java), [PluginContent](../core/src/main/java/de/mwmrs/nexura/core/plugin/PluginContent.java), [PluginEvents](../core/src/main/java/de/mwmrs/nexura/core/plugin/PluginEvents.java) | `PluginDescriptorTest`, `PluginExtensionsTest`, `PluginsTest.failingPluginsDoNotBreakTheSave` |
| Render-Filter erhalten eine Kopie des Dokuments; ihr Ergebnis durchläuft die Allowlist des Renderers wie gespeicherte Inhalte (unbekannte Blöcke wie `script` entfallen) (M6.1) | `PluginContent.filter`, `BlockRenderer` | `PluginsTest.renderFilterChangesTheOutputOnly` |
| Migrationen von Plugins laufen mit der Migrationsrolle in einer eigenen Historie; die App-Rolle hat auf diese Historie keinen Zugriff (die Default-Privilegien würden ihr DML geben, es wird entzogen). Tabellennamen tragen das Präfix des Plugins (Konformitätstest) (M6.1) | [PluginMigrations](../core/src/main/java/de/mwmrs/nexura/core/plugin/PluginMigrations.java), `PluginConformance` | `DatabaseRolesTest.applicationRoleCannotTouchMigrationHistory`, `PluginsTest.migrationsRunWithTheirOwnHistory` |

### V16 Security Logging and Error Handling

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Themes verwalten nur Admins (`@RolesAllowed` und Prüfung im Service); das Aktivieren verlangt eine frische Re-Authentifizierung, fehlerhafte Themes werden abgewiesen (422), Einstellungen gegen das Schema des Themes geprüft (422 mit Feldnamen) und mit `If-Match` gespeichert. Das Lesen des aktiven Themes bleibt für alle Redaktionsrollen (M6.2) | [ThemeApi](../app/src/main/java/de/mwmrs/nexura/app/api/ThemeApi.java), [ThemeManager](../core/src/main/java/de/mwmrs/nexura/core/admin/ThemeManager.java) | `ThemeApiTest` |
| Auditlog: Aktivieren eines Themes (`theme_activated` mit altem und neuem Namen) und geänderte Theme-Einstellungen (`theme_settings_changed` mit den Namen, ohne Werte) (M6.2) | `ThemeManager`, `SecurityEvents` | `ThemeApiTest.activatingNeedsAFreshConfirmation`, `settingsAreValidatedAuditedAndRendered` |
| Auditlog: Website-Symbol gesetzt oder entfernt (`site_icon_changed` mit der öffentlichen Medien-ID) (13.12.2026) | `SiteIconManager`, `SecurityEvents` | `SiteIconApiTest.theIconIsDeliveredToEveryoneUnderTheWellKnownAddresses` |
| Auditlog: Aktivieren, Deaktivieren und geänderte Einstellungen eines Plugins (`plugin_enabled`, `plugin_disabled`, `plugin_settings_changed` mit den Namen der geänderten Einstellungen, ohne Werte) (M6.1) | `PluginManager`, `SecurityEvents` | `PluginApiTest.settingsAreValidatedAndAudited`, `disablingNeedsAFreshConfirmationAndClosesTheEndpoints` |
| Auditlog für Plugins: Typ `plugin` mit Plugin-ID, Ereignis (`[a-z][a-z0-9_]{0,39}`), Benutzer und IP-Hash; das Kommentar-Plugin schreibt ausgefüllte Honeypots und die erste Überschreitung eines Rate-Limits je Zeitfenster (ohne Text). Kommentare speichern die IP nur als Hash (M6.3) | [PluginRequestServices](../app/src/main/java/de/mwmrs/nexura/app/plugin/PluginRequestServices.java), `SecurityEvents.recordPlugin` | `CommentsTest.honeypotTooFastAndInvalidTextsAreRejected`, `commentsAreLimitedPerUserAndPerAddress` |
| Auditlog der Moderation: Spam-Markierungen (`comment_spam`) und endgültige Löschungen (`comment_deleted` mit Status und Zahl der Antworten), ohne Kommentartext; `moderated_by`/`moderated_at` am Kommentar (M6.4) | `CommentModeration`, `SecurityLog` | `CommentModerationTest.onlyAdminsAndEditorsDeleteAndOnlySpamOrTrash` |
| Benachrichtigungen von Plugins (`StaffNotifier`): Empfänger wählt die Anwendung (aktive Admins, Editoren mit Sicht auf den Inhalt, Autor mit Rolle `author`, nie der Auslöser), das Plugin sieht keine Adressen; Klartext ohne Kommentartext, Links nur aus `nexura.site.base-url`, Kopfzeilen ohne Zeilenumbrüche; abschaltbar, Standard aus (M6.4) | [PluginNotifier](../core/src/main/java/de/mwmrs/nexura/core/admin/PluginNotifier.java), [CommentNotifications](../plugins/comments/src/main/java/de/mwmrs/nexura/plugins/comments/CommentNotifications.java) | `CommentModerationTest.moderatorsGetAMailForPendingCommentsIfEnabled` |

## Umgesetzte Maßnahmen (M7)

### V6 Authentication

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Aus WordPress importierte Passwort-Hashes (`wp_phpass`: `$P$`/`$H$`, `wp_bcrypt`: `$wp$2y$` mit HMAC-SHA384-Vorhash und reines bcrypt, `wp_md5`) werden beim Login einmal geprüft und sofort durch Argon2id ersetzt. Das Verfahren kommt aus `password_scheme`, nicht aus dem Hash; Rundenzahlen sind begrenzt (phpass höchstens 2^16, bcrypt höchstens Kosten 14), Passwörter über 4096 Bytes passen nie, Vergleiche laufen in konstanter Zeit, eine fehlgeschlagene Prüfung kostet mindestens so viel wie eine Argon2id-Prüfung (sonst verriete die Antwortzeit importierte Konten), die Prüfungen zählen zur Begrenzung gleichzeitiger Hash-Berechnungen. Importierte Konten oberhalb von `member` müssen das Passwort ändern und 2FA einrichten (M7.1) | [LegacyPasswords](../core/src/main/java/de/mwmrs/nexura/core/auth/LegacyPasswords.java), [PasswordHasher](../core/src/main/java/de/mwmrs/nexura/core/auth/PasswordHasher.java), [AuthService](../core/src/main/java/de/mwmrs/nexura/core/auth/AuthService.java) | `LegacyPasswordsTest` (Testvektoren aus dem WordPress-Code, `core/src/test/php/`), `ImportedPasswordTest` |

### V1 Encoding and Sanitization / V2 Validation (Importer, M7.2)

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Die WordPress-Datenbank wird nur gelesen: nur `jdbc:mariadb://` ohne Passwort und ohne `allowLocalInfile` in der Adresse, Verbindung mit `assureReadOnly` und abgeschaltetem `LOAD DATA LOCAL`, nur Prepared Statements. Das Tabellenpräfix, der einzige Wert im SQL-Text, muss `^[A-Za-z0-9_]{1,32}$` erfüllen. Das Passwort kommt nur aus einer Datei oder `NEXURA_WP_PASSWORD`, nie aus einem Argument; `toString` der Optionen enthält es nicht | [WpSource](../importer/src/main/java/de/mwmrs/nexura/importer/wp/WpSource.java), [ImportOptions](../importer/src/main/java/de/mwmrs/nexura/importer/ImportOptions.java) | `ImportOptionsTest`, `WordPressImportTest` (Nur-Lese-Benutzer) |
| PHP-serialisierte Daten liest ein eigener Unserializer ohne Objekte, Referenzen und Enums, mit Grenzen für Größe (1 MiB), Tiefe (16) und Elemente (10 000); unlesbare Rollenangaben gelten als „keine Rolle“ (inaktives Mitglied) | [PhpUnserializer](../importer/src/main/java/de/mwmrs/nexura/importer/wp/PhpUnserializer.java) | `PhpUnserializerTest` |
| Importierte Namen und Beschreibungen werden als Text gespeichert (Entities dekodiert, Tags entfernt) und beim Ausgeben wie alle Texte escaped; Slugs werden auf das Slug-Format gebracht | [WpText](../importer/src/main/java/de/mwmrs/nexura/importer/wp/WpText.java), [TermsStep](../importer/src/main/java/de/mwmrs/nexura/importer/steps/TermsStep.java) | `WpTextTest`, `WpMappingTest` |

### V5 File Handling / V1 Encoding (Importer, M7.3)

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Dateien aus `--wp-uploads-dir`, `--wp-extra-dir` und `--wp-replacements-dir` werden nur gelesen, wenn ihr aufgelöster Pfad (auch über symbolische Links) im jeweiligen Verzeichnis liegt; aus `--wp-extra-dir` nur Dateien, auf die Inhalte verweisen, zunächst geschützt; sie durchlaufen dieselbe Prüfung und Neukodierung wie Uploads (`MediaIngest`: Größe, Signatur, vips außerhalb jeder Transaktion). Audio und Video werden unverändert und ohne Laden in den Speicher übernommen (#71). SVG wird nicht importiert | [MediaStep](../importer/src/main/java/de/mwmrs/nexura/importer/steps/MediaStep.java), [MediaIngest](../core/src/main/java/de/mwmrs/nexura/core/media/MediaIngest.java) | `WordPressImportTest` (`../geheim.txt`, kaputtes JPEG, SVG, MOV, symbolischer Link), `MediaIngestTest`, `ImportOptionsTest.extraDirectories` |
| Importierte Inhalte sind standardmäßig `members` (`nexura.content.default-visibility`); öffentlich nur per `--public-ids`, private und passwortgeschützte bleiben immer `restricted` (#68) | `ContentStep`, `ImportOptions` | `WordPressImportTest.withoutExceptionsEverythingIsForMembers`, `importsMediaAndContent`, `ImportOptionsTest.rejectsInvalidArguments` |
| Gleiche Bytes werden nur mit öffentlichen oder selbst importierten Medien verknüpft, nie mit fremden geschützten. Neue Medien sind `protected`; öffentlich werden nur Medien, auf die ein live veröffentlichter, nach Vererbung öffentlicher Inhalt verweist, auch als Link (#67) | [ImportedMedia](../core/src/main/java/de/mwmrs/nexura/core/importing/ImportedMedia.java) | `WordPressImportTest` |
| Importierte Inhalte werden als Dokument gespeichert und wie die eines Admins gegen das Schema geprüft; Reste ohne Gegenstück werden `html`-Blöcke, die vor dem Speichern `HtmlSanitizer` durchlaufen. Skripte, Formulare und iframes fremder Anbieter entfallen; Link-Ziele müssen `UrlPolicy` erfüllen | [DocumentBuilder](../importer/src/main/java/de/mwmrs/nexura/importer/convert/DocumentBuilder.java), [ImportedContents](../core/src/main/java/de/mwmrs/nexura/core/importing/ImportedContents.java) | `DocumentBuilderTest` |
| Gutenberg-Kommentare werden mit begrenzter Tiefe geparst; ungültiges JSON in Block-Attributen wird ignoriert | [GutenbergParser](../importer/src/main/java/de/mwmrs/nexura/importer/convert/GutenbergParser.java) | `GutenbergParserTest` |

### V14 Data Protection / V5 Validation (Importer, M7.4)

| Maßnahme | Umsetzung | Test |
|---|---|---|
| IP-Adressen importierter Kommentare werden nicht gespeichert (auch nicht gehasht). E-Mail-Adresse und Website gibt es nur bei Gastkommentaren (`author_email`, `author_url`, nur http(s)); der Bericht nennt weder Namen noch E-Mail-Adressen von Kommentierenden | [CommentsStep](../importer/src/main/java/de/mwmrs/nexura/importer/steps/CommentsStep.java), [PluginComments](../importer/src/main/java/de/mwmrs/nexura/importer/steps/PluginComments.java) | `WordPressImportTest.importsCommentsOnceThePluginIsEnabled` |
| Kommentar-HTML wird reiner Text (jsoup; Skripte entfallen) und wie alle Kommentare beim Ausgeben escaped; höchstens 20 000 Zeichen | [CommentText](../importer/src/main/java/de/mwmrs/nexura/importer/convert/CommentText.java) | `CommentTextTest` |
| Menü-Adressen müssen `UrlPolicy` erfüllen; es gelten die Grenzen des Admins | [ImportedMenus](../core/src/main/java/de/mwmrs/nexura/core/importing/ImportedMenus.java) | `WordPressImportTest.importsMenusAndRedirects` |
| Weiterleitungen zu importierten Inhalten nennen den Inhalt, nie seinen Pfad (sonst verriete das Ziel den Slug, #70), nie von Systempfaden, nie auf eine andere Weiterleitung und nie von einer Adresse, die in Nexura eine Seite ist; Quellen werden wie im Admin geprüft (`RedirectPaths.isValidSource`) | [ImportedRedirects](../core/src/main/java/de/mwmrs/nexura/core/importing/ImportedRedirects.java), [RedirectsStep](../importer/src/main/java/de/mwmrs/nexura/importer/steps/RedirectsStep.java) | `WordPressImportTest`, `WpPermalinksTest` |

### V6 Authentication / V14 Data Protection (Importer, M7.2)

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Importierte Konten oberhalb von `member` müssen beim ersten Login das Passwort ändern und 2FA einrichten (`nexura.import.force-password-change`, in Produktion nicht abschaltbar). Konten ohne bekannte Rolle werden inaktiv angelegt. Vorhandene Nexura-Konten mit gleichem Benutzernamen oder gleicher E-Mail-Adresse werden nur verknüpft, nie verändert; ein Argon2id-Hash wird nie durch einen alten WordPress-Hash ersetzt | [ImportedUsers](../core/src/main/java/de/mwmrs/nexura/core/importing/ImportedUsers.java), [ProductionConfigGuard](../core/src/main/java/de/mwmrs/nexura/core/config/ProductionConfigGuard.java) | `WordPressImportTest`, `ProductionConfigGuardTest` |
| Der Bericht enthält keine E-Mail-Adressen und keine Hashes: Benutzer erscheinen mit WordPress-ID und Login (Logins mit `@` ohne Login), Fehlermeldungen werden von Adressen befreit | [ImportReport](../importer/src/main/java/de/mwmrs/nexura/importer/report/ImportReport.java), [Importer](../importer/src/main/java/de/mwmrs/nexura/importer/Importer.java) | `WordPressImportTest` |
| Jedes importierte Konto erzeugt `user_imported` im Auditlog, erst nach dem Commit und nie im Probelauf | [UsersStep](../importer/src/main/java/de/mwmrs/nexura/importer/steps/UsersStep.java) | `WordPressImportTest` |

## Umgesetzte Maßnahmen (vor M8)

### V8 Authorization

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Autorenfoto: Redaktionsmitglieder ändern nur ihr eigenes (`/api/v1/profile/photo`, `@RolesAllowed` ohne `member`, CSRF und Origin wie überall); fremde Fotos setzen nur Admins in der Benutzerverwaltung mit frischer Re-Auth. Die eigene Änderung erhöht die Benutzerversion, ein veraltetes Admin-Formular bekommt 409 | [ProfileApi](../app/src/main/java/de/mwmrs/nexura/app/api/ProfileApi.java), [UserManager](../core/src/main/java/de/mwmrs/nexura/core/admin/UserManager.java) | `ProfileApiTest.membersHaveNoProfileAndChangesNeedTheCsrfToken`, `ProfileApiTest.adminsSetPhotosAndAnOldFormDoesNotWriteBackTheOldOne` |
| Als Autorenfoto neu gesetzt werden nur öffentliche Bilder, die die setzende Person in der Mediathek sieht (`MediaRules.libraryVisible`, 422 sonst); fremde geschützte Medien wirken wie unbekannte. Templates erhalten nur öffentliche Fotos (`MediaImages.publicById`), ein später geschütztes Foto erscheint nicht mehr | `UserManager`, `ViewMapper`, [MediaImages](../core/src/main/java/de/mwmrs/nexura/core/media/MediaImages.java) | `ProfileApiTest.onlyPublicImagesFromTheVisibleLibraryAreAccepted`, `PublicSiteTest.authorPhotosAppearBesideTheName` |
| Medien, die als Autorenfoto dienen, lassen sich nicht löschen (409 `media-in-use`), der Verwendungsnachweis nennt sie | [MediaManager](../core/src/main/java/de/mwmrs/nexura/core/admin/MediaManager.java) | `ProfileApiTest.photosInUseCannotBeDeleted` |
| Website-Symbol (13.12.2026): nur Admins lesen und setzen es (`@RolesAllowed` und Prüfung im Service), nur öffentliche PNG- und JPEG-Bilder. Ausgeliefert wird es für alle Besucher gleich und nur, solange das Bild öffentlich und nicht gelöscht ist (Bedingung in der Abfrage), sonst 404; das benutzte Bild lässt sich nicht löschen | `SiteIconManager`, `MediaDelivery.publicImage`, `MediaManager` | `SiteIconApiTest` |

## Umgesetzte Maßnahmen (M8)

### V13 Configuration / V14 Data Protection (Backup, M8.1)

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Datenbank und Medien werden gemeinsam in einem verschlüsselten restic-Snapshot gesichert (AES-256, Passwort als Docker Secret `restic_password`); Aufbewahrung und `restic check` bei jedem Lauf. Geheimnisse liegen bewusst nicht im Repository | [backup.sh](../deploy/scripts/backup.sh), [restore.sh](../deploy/scripts/restore.sh), Profil `backup` in `deploy/compose.yaml` | CI-Job `stack`: Backup, `down -v`, Wiederherstellung, Prüfung von Datenzeile, Objekt und Rechten der App-Rolle |
| Backup-Container wie die übrigen gehärtet (`read_only`, `cap_drop: ALL`, `no-new-privileges`, Images per Digest); restic ohne Netz; unverschlüsselte Zwischenkopie nur während des Laufs in einem 0700-Verzeichnis | `deploy/compose.yaml`, [backup-common.sh](../deploy/scripts/backup-common.sh) | Review |
| Die Wiederherstellung erhält Rollentrennung und Rechte (`pg_restore --create` mit Datenbank-ACL, Schema-Eigentümer `nexura_migrator`, `REVOKE UPDATE, DELETE` auf `security_event`, Default-Privileges) | `restore.sh` | CI-Job `stack` (`has_table_privilege`), manuell 2026-11-27 lokal |

### V8 Authorization / V13 Configuration (Admin-Netze, M8.2)

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Optional: Admin (`/admin`) und Redaktions-Endpunkte der API (`@RolesAllowed`) nur aus konfigurierten Netzen, sonst 404 (`private, no-store`); Website, Anmeldung, Konto und Endpunkte für alle Angemeldeten bleiben offen. Client-IP aus `ClientAddress` (Header nur von vertrauenswürdigen Proxies), CIDR-Listen ohne DNS, ungültige Einträge verhindern den Start | [AdminNetworks](../app/src/main/java/de/mwmrs/nexura/app/web/AdminNetworks.java), [AdminNetworkFilter](../app/src/main/java/de/mwmrs/nexura/app/api/AdminNetworkFilter.java), [Networks](../app/src/main/java/de/mwmrs/nexura/app/web/Networks.java) | `AdminNetworksTest`, `NetworksTest`, `ClientAddressTest` |

### V6, V7, V14, V16 (ASVS-Abgleich, M8.4)

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Recovery-Codes mit 120 Bit (`XXXX-XXXX-XXXX-XXXX-XXXX-XXXX`): ab 112 Bit genügt SHA-256 ohne langsamen Hash (V6.5.2); bestehende 80-Bit-Codes bleiben bis zur Verwendung oder Neuerzeugung gültig | [RecoveryCodes](../core/src/main/java/de/mwmrs/nexura/core/auth/RecoveryCodes.java) | `RecoveryCodesTest`, `LoginFlowTest.recoveryCodeWorksExactlyOnce` |
| Andere Sitzungen beenden (einzeln oder alle) nur mit frischer Re-Authentifizierung (V7.5.2); die eigene Sitzung beenden (Abmelden) geht immer | [AccountService](../core/src/main/java/de/mwmrs/nexura/core/auth/AccountService.java) | `AccountTest.endingSessionsNeedsAFreshConfirmation` |
| Abmelden sendet `Clear-Site-Data: "cache"` (V14.3.1); Website und Admin legen keine Sitzungsdaten im Browser-Speicher ab | [SessionCookies](../app/src/main/java/de/mwmrs/nexura/app/auth/SessionCookies.java), `LogoutResource`, `AuthApi` | `LoginFlowTest.logoutEndsTheSession`, `AuthApiTest.logoutNeedsTheCsrfHeader` |
| Abweisungen mit 403 (Rollenprüfung, Fallback-Sperre für `/api/*`, Inhalts- und Aktionsrechte, CSRF der API, Origin) erscheinen im Log `nexura.authz.refused` mit Methode, Pfad ohne Query und Benutzer-ID; Steuerzeichen entfernt (V16.3.2, V16.4.1). Abgelaufene Formulare der Konto-Seite antworten 400 und erscheinen nicht | [RefusalLog](../app/src/main/java/de/mwmrs/nexura/app/web/RefusalLog.java) | `RefusalLogTest` |

## Umgesetzte Maßnahmen (#101, KI-Alternativtexte)

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Bilder gehen nur mit Freigabe je Medium an den KI-Dienst (`ai_allowed`); vorhandene Medien und geschützte Uploads starten ohne, ändern dürfen nur Admins und Editoren; der Server prüft das Flag, nicht nur die Oberfläche | [MediaManager](../core/src/main/java/de/mwmrs/nexura/core/admin/MediaManager.java), [AltTexts](../core/src/main/java/de/mwmrs/nexura/core/admin/AltTexts.java) | `MediaApiTest.onlyAdminsAndEditorsAllowAiProcessingAndTheVersionStays`, `AltTextApiTest.onlyAllowedImagesWithoutAPersonsText` |
| Vorschläge nur für Admins (`@RolesAllowed("admin")`, CSRF und Origin wie überall; API-Tokens erreichen den Endpunkt nicht); ohne Key oder gültiges Model lehnt der Server ab | `MediaApi`, [AiSettings](../core/src/main/java/de/mwmrs/nexura/core/ai/AiSettings.java) | `AltTextApiTest.onlyAdminsAsk`, `MediaApiTest.aiSuggestionsNeedAKeyAndAModel` |
| Ausgehende Verbindung nur zum festen Host `openrouter.ai` (nicht konfigurierbar, keine Adressen aus Eingaben), HTTPS mit Zertifikatsprüfung, keine Weiterleitungen, Zeitlimit, Antwort höchstens 1 MiB; API-Key nur als Docker Secret, nie in Antworten oder Logs (`auth/me` nennt nur, ob er gesetzt ist) | [HttpOpenRouterTransport](../core/src/main/java/de/mwmrs/nexura/core/ai/HttpOpenRouterTransport.java), [OpenRouterProtocol](../core/src/main/java/de/mwmrs/nexura/core/ai/OpenRouterProtocol.java) | `OpenRouterProtocolTest`, `AltTextApiTest.meSaysThatAiIsSetUp` |
| Datenminimierung: verkleinertes, neu kodiertes Bild ohne Metadaten (lange Kante 1024 px), nie das Original; Kontext nur aus Inhalten mit `public`/`members`, nie `restricted`; nur Endpunkte ohne Datenspeicherung (`provider.zdr`, `data_collection: deny`); festes Model ohne Routing (Start in Produktion sonst verweigert) | [AltTextContext](../core/src/main/java/de/mwmrs/nexura/core/ai/AltTextContext.java), `ImageProcessor.fit`, [WebConfigGuard](../app/src/main/java/de/mwmrs/nexura/app/web/WebConfigGuard.java) | `AltTextApiTest.theSuggestionCarriesContextButNothingRestricted`, `WebConfigGuardTest.aiModelMustBeFixed` |
| Antworten des Models sind Daten: eine Zeile ohne Steuerzeichen, höchstens 500 Zeichen, im Template escaped; ein Text eines Menschen wird nie ersetzt; KI-Texte sind für Besucher gekennzeichnet | `OpenRouterProtocol.clean`, `partials/alt-ai.html` | `OpenRouterProtocolTest.cleaningKeepsOneShortLine`, `BlockRendererTest.aiWrittenAltTextIsMarkedUnlessTheBlockHasItsOwn` |
| Jede Anfrage mit Model, Kosten und Auslöser im Log `nexura.ai`, ohne Text und Kontext | `AltTexts.log` | Review |
| Lauf im Hintergrund nur für Admins (`@RolesAllowed("admin")` und Prüfung im Dienst), höchstens einer offen (eindeutiger Index), Start im Auditlog (`ai_run_started` mit Model und Limit) | [AiApi](../app/src/main/java/de/mwmrs/nexura/app/api/AiApi.java), [AltTextRuns](../core/src/main/java/de/mwmrs/nexura/core/admin/AltTextRuns.java), `V26__ai_run.sql` | `AltTextRunTest.onlyAdminsControlRuns`, `writesMissingTextsOfAllowedImagesOnly`, `noCreditsPauseAndResumingGoesOn` |
| Kosten begrenzt: Limit je Lauf vor jeder Anfrage geprüft (die letzte kann es um ihre Kosten überschreiten), eine Antwort ohne Kosten pausiert den Lauf statt als kostenlos zu zählen, 401/402 und Fehlerserien pausieren, 429 wartet `Retry-After` ab, Mindestabstand zwischen Anfragen | `AltTextRuns` | `AltTextRunTest.theCostLimitEndsTheRun`, `anAnswerWithoutCostPausesAfterSavingTheText`, `rateLimitsAreWaitedOutAndFailuresCounted` |
| Der Lauf ersetzt nie einen Text: bedingtes Update nur bei leerem Alternativtext, auch wenn ein Mensch ihn während der Anfrage schreibt; neue `version`, damit Editor und Importer die Änderung sehen | `AltTextRuns.save` | `AltTextRunTest.aTextWrittenMeanwhileIsKept` |

## Umgesetzte Maßnahmen (Admin-Übersicht, 04.12.2026)

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Zahlen der Übersicht mit denselben Bedingungen wie die Admin-Listen, in der Abfrage (`ContentEditor.visible`, `MediaRules.libraryVisible`); nicht sichtbare Inhalte und Medien zählen nicht mit | [OverviewStats](../core/src/main/java/de/mwmrs/nexura/core/admin/OverviewStats.java) | `OverviewApiTest.contentIsCountedLikeTheContentList`, `mediaAreCountedLikeTheLibrary` |
| Versionsangaben (Version, Commit, Build-Zeit, Java, PostgreSQL, Schema) und der Objektspeicher (Endpunkt ohne Zugangsdaten und Pfad, Bucket, Erreichbarkeit) nur für Admins in der authentifizierten API, nicht auf der Website, in Headern oder Fehlerseiten (V13.4.6); Konten nur für Admins | [OverviewApi](../app/src/main/java/de/mwmrs/nexura/app/api/OverviewApi.java) | `OverviewApiTest.accountsAndSystemOnlyForAdmins`, `membersAndGuestsGetNothing` |
| Das Admin-Bundle (öffentlich wie seine Shell) enthält keine Version, keinen Commit und keine Build-Zeit. Ob ein Tab die Verwaltung des laufenden Builds zeigt, prüft es über den Namen der Einstiegsdatei der ausgelieferten Shell | [build.ts](../admin/src/lib/build.ts) | `build.test.ts`, `Overview.test.ts` |
| Die Schema-Version liest Flyway über die Migrationsrolle außerhalb der Transaktion; die App-Rolle bekommt keine Rechte an der Flyway-Historie | `OverviewStats.schemaVersion` | `OverviewApiTest.accountsAndSystemOnlyForAdmins` |
| Die Erreichbarkeit des Objektspeichers prüft ein `HeadBucket` mit dem Schlüssel der App (nur dieser Bucket), höchstens 2 Sekunden, ohne offene Datenbankverbindung. Die Garage-Version bräuchte den Admin-Token, den die App deshalb nicht bekommt | `MediaStorage.reachable`, `OverviewStats.endpoint` | `MediaApiTest.theOverviewReportsTheBucketAsReachable`, `OverviewApiTest.accountsAndSystemOnlyForAdmins`, `OverviewStatsTest` |

## Umgesetzte Maßnahmen (#118, Liveblog)

Schreibrechte und Klartext der Einträge stehen oben unter M6 (V8, V3). Hier der Live-Stream
(Server-Sent Events) aus PR b.

| Maßnahme | Umsetzung | Test |
|---|---|---|
| Stream nur für Angemeldete (`@Authenticated`, unter `/api/v1/*`, Gäste 401); es bleibt dabei, dass Plugins keine anonymen Endpunkte haben. Die Adresse des Streams steht nur in Seiten für Angemeldete, die nie im Render-Cache liegen | [LiveblogStreamResource](../plugins/liveblog/src/main/java/de/mwmrs/nexura/plugins/liveblog/LiveblogStreamResource.java), [LiveblogData](../plugins/liveblog/src/main/java/de/mwmrs/nexura/plugins/liveblog/LiveblogData.java) | `LiveblogStreamTest.guestsHaveNoStreamAndSignedInReadersGetItsAddress` |
| Prüfung beim Aufbau wie beim Lesen des Beitrags: `ContentAccess.readable` (live, `AccessControl` in der Abfrage), Typ `post` und Format `liveblog`; nicht lesbar, anderes Format und fehlend antworten gleich (404). Bei deaktiviertem Plugin 404 (`PluginGateFilter`) | `LiveblogStreamResource` | `LiveblogStreamTest.theStreamChecksReadAccessAndTheFormat` |
| Rechteänderungen: Speichern oder Löschen des Beitrags beendet seine Streams (Status, Sichtbarkeit, Format), der Browser verbindet neu und wird neu geprüft. Jeder Stream endet nach höchstens 30 Minuten; die Zugriffsliste des Beitrags, Gruppen, Rollen, Konten, Abmelden und das Abschalten des Plugins wirken spätestens dann (begründete Abweichung, [ASVS V7.4.1, V7.4.2, V8.3.2](asvs.md#v8-authorization)) | [LiveblogContentEvents](../plugins/liveblog/src/main/java/de/mwmrs/nexura/plugins/liveblog/LiveblogContentEvents.java), [LiveblogHub](../plugins/liveblog/src/main/java/de/mwmrs/nexura/plugins/liveblog/LiveblogHub.java) (`MAX_AGE`) | Review |
| Beenden des Liveblogs sendet `closed` und schließt alle seine Streams; ein beendeter Liveblog bietet keinen Stream mehr an | `LiveblogHub.send` | `LiveblogStreamTest.closingSendsClosedAndEndsTheStream` |
| Grenzen gegen Erschöpfung: offene Streams insgesamt (`maxStreams`, Standard 200) und je Benutzer (`maxStreamsPerUser`, 4), darüber 429. Abgerissene Verbindungen werden beim Heartbeat und vor einer Abweisung aufgeräumt. Streams belegen keinen Thread und keine Datenbankverbindung; eine Änderung wird nach dem Commit einmal je Liveblog geladen, nicht je Stream | `LiveblogHub.open`, `sweep`, `deliver` | `LiveblogStreamTest.aUserHasAtMostTheConfiguredNumberOfStreams`, `aReloadDoesNotCountTheStreamTheBrowserLeft` |
| Heartbeat-Kommentar alle 30 Sekunden (Vert.x-Timer, keine neue Abhängigkeit), damit Proxies wie Cloudflare (~100 s) die Verbindung halten | `LiveblogHub.heartbeat` | Review |
| Nachliefern: `after` und `Last-Event-ID` werden nur als Zahl gelesen (sonst gilt der Wert der Seite); geliefert werden nur Änderungen dieses Beitrags mit höherer Nummer, Einträge mit ihrem ganzen Zustand, gelöschte nur als Markierung (ID und Anker, ohne Text) | `LiveblogStreamResource.resumeFrom`, [LiveblogChanges](../plugins/liveblog/src/main/java/de/mwmrs/nexura/plugins/liveblog/LiveblogChanges.java) | `LiveblogStreamTest.newEntriesArriveAndReconnectingReplaysEditsAndDeletions` |
| Ereignisdaten als JSON über Jackson. Seit #127 tragen `entry` und `highlights` die vom Server mit den Partials des aktiven Themes gerenderten, von Qute escapten Einträge bzw. den Kasten (eine Darstellung für Seite und Stream). Die Theme-Skripte setzen sie über ein `<template>`-Element ein (führt keine Skripte aus) und nur, wenn das Wurzelelement passt (`id` des Eintrags bzw. Klasse des Kastens); alles andere nur als Text. Dateien unter `assets/`, keine Inline-Skripte (CSP), `plain` ohne JavaScript | [LiveblogHtml](../plugins/liveblog/src/main/java/de/mwmrs/nexura/plugins/liveblog/LiveblogHtml.java), `assets/js/site.js` (Standard-Theme), `examples/themes/magazin/assets/js/magazin.js` | `LiveblogStreamTest.newEntriesArriveAndReconnectingReplaysEditsAndDeletions`, `highlightedEntriesUpdateTheBoxLive`, `PublicSiteTest.pagesContainNoInlineScriptsOrStyles`, Review |
| Keine WebSockets; der Stream ist eine gewöhnliche GET-Anfrage mit Sitzungs-Cookie (`SameSite=Strict`) und durchläuft dieselben Filter wie jede API-Anfrage (Sitzung, Rollen, Admin-Netze gelten nur für `@RolesAllowed` und betreffen ihn nicht) | `LiveblogStreamResource` | `LiveblogStreamTest` |

## DAST (OWASP ZAP)

Seit M8.3 läuft im CI-Job `stack` ein **aktiver Full Scan** (`zap-full-scan.py`, Spider 3 Minuten,
höchstens 45 Minuten) ohne Anmeldung gegen den Compose-Stack mit den Seed-Daten (Beiträge, Seiten,
Archive, Suche, Feeds, Anmeldung). [.zap/check.sh](../.zap/check.sh) bricht den Build bei jedem Befund
der Stufe **Mittel oder höher** ab, sofern die Regel nicht in [.zap/rules.tsv](../.zap/rules.tsv)
auf `IGNORE` steht. Jedes `IGNORE` braucht eine Begründung in der Tabelle unten. Admin und API
hinter der Anmeldung decken die Tests ab (Berechtigungsmatrix, CSRF, Origin, ArchUnit). Die Jobs
`stack`, `image` und `sonar` laufen wöchentlich (montags 03:17 UTC), für Release-Tags `v*` und bei
manuellem Start, nicht für Pull Requests und nicht bei jedem Push auf `main`.

Stand M8.3 (lokal am 2026-11-27, 6,5 Minuten): **0 Befunde Mittel oder Hoch**, 141 Regeln ohne Befund.

| Regel | Stufe | Befund | Bewertung |
|---|---|---|---|
| 90004 Cross-Origin-Resource-Policy | Niedrig | Header fehlte | Seit M8.3 behoben: `same-origin`, für `/media/` `cross-origin` (öffentliche Bilder in Web-Feedreadern; geschützte Medien brauchen das Strict-Sitzungscookie, das fremde Seiten nicht mitschicken) |
| 90004 Cross-Origin-Embedder-Policy | Niedrig | kein COEP-Header | Bewusst offen (`WARN`): `require-corp` und `credentialless` verlangen auch von eingebetteten fremden Frames COEP-Unterstützung und würden die Embeds nach Klick (YouTube, Vimeo, Datawrapper) blockieren. Die Seite nutzt keine Funktionen, die Cross-Origin-Isolation brauchen (`SharedArrayBuffer`) |
| 10049 Storable and Cacheable Content | Info | | Gewollt: öffentliche Seiten `public, max-age=60, s-maxage=300`, sonst `private, no-store` (M1) |
| 10027 Suspicious Comments, 10109 Modern Web Application, 10111/10112 Authentication/Session Request Identified, 10104 User Agent Fuzzer, 90027 Cookie Slack Detector, 10031 User Controllable HTML Element Attribute | Info | | Nur Hinweise ohne Schwachstelle. 10031 betrifft den Suchbegriff im Suchformular, den Qute escapt |

## Offene Punkte aus M0

- ~~**CSP-Nonce für den Admin (M3)**~~: entfällt. Das Admin ist mit Svelte statt Angular gebaut; Komponenten-CSS kommt als Datei, Bits UI positioniert über CSSOM. Ein Produktions-Build unter der echten CSP zeigte keine Verstöße (SPEC §22, Punkt 3).
- ~~Fehlerseiten der öffentlichen Website (M1)~~: umgesetzt, siehe V16 (M1). REST-Fehler bleiben Problem Details.
- ~~Cache-Control (M1)~~: umgesetzt, siehe V8 (M1); Render-Cache in M5.

## Offene Punkte aus M1

- ~~**Login-Weiterleitung**~~: umgesetzt in M2 (`SafeRedirect`).
- ~~**Bilder und Galerien**~~: umgesetzt in M4.4 (Auswahl-Dialog, Vorschaubilder im Editor).
- ~~**Seiten-Slugs**~~: umgesetzt in M3.2. Reservierte erste Pfadsegmente (`ReservedPaths`) werden beim Routing ignoriert und beim Anlegen von Seiten der obersten Ebene abgelehnt (abgeleitete Slugs weichen aus).
- ~~**ACL-Vergabe**~~: umgesetzt in M3.2 (422, `ContentApiTest.membersOnlyGetReadAccess`).
- ~~**ACL-Prinzipale**~~: umgesetzt in M3.3. `content_acl.principal_id` hat weiterhin keinen Fremdschlüssel; das Löschen von Benutzern und Gruppen entfernt ihre ACL-Einträge (`Acls.removePrincipal`).
- **Fehlerseite bei 500:** nur per Review geprüft (kein Test, da dafür ein Mocking-Framework nötig wäre).
- ~~**Client-IP hinter Proxy**~~: umgesetzt in M2 (`ClientAddress`, festes Subnetz für `edge`, Gateway als Standard für `NEXURA_TRUSTED_PROXIES`).
- **Dev-Passwörter:** `deploy/dev-secrets/` enthält bewusst öffentlich bekannte Passwörter nur für `compose.dev.yaml`; gitleaks-Allowlist ist auf diesen Pfad beschränkt.

## Offene Punkte aus M2

- ~~**Admin und REST-Ressource `auth` (M3)**~~: umgesetzt in M3.1. Das Admin meldet über die serverseitigen Seiten an (`/login?next=/admin/…`), `GET /api/v1/auth/me` liefert Benutzer, Rolle und CSRF-Token, `POST /api/v1/auth/logout` beendet die Sitzung. Schreibende API-Aufrufe brauchen `X-CSRF-Token` (`ApiCsrfFilter`); `/api/v1/*` verlangt eine vollständige Sitzung, der Rest von `/api/*` bleibt gesperrt. Die Rollenprüfung für Admin-Daten folgt mit den Ressourcen ab M3.2 (`@RolesAllowed`); das Admin blendet sich für `member` aus. Die `account`-Funktionen bleiben auf der Konto-Seite.
- ~~**E-Mail-Änderung (M3)**~~: umgesetzt in M3 (`EmailChangeService`, siehe Maßnahmen M3, V7 und V16).
- **Token-Cookie `SameSite=Lax`:** Bewusste Abweichung von §13.3 nur für `__Host-nexura-token` (Reset- und Einladungslinks werden aus Webmail-Oberflächen, also von fremden Websites, geöffnet; Strict-Cookies würden dabei nicht mitgeschickt). Formulare bleiben über das Strict-Pre-Session-Token und die Origin-Prüfung geschützt. Mit `127.0.0.1:8025` (Mailpit) als fremder Site manuell zu prüfen.
- **Strict-Sitzungscookie:** Wer einem Link von einer fremden Website folgt, erscheint beim ersten Aufruf als nicht angemeldet (gewolltes Verhalten von `SameSite=Strict`).
- **Antwortzeit bei bekannten Konten:** Ein falsches Passwort für ein bestehendes Konto schreibt zusätzlich den Fehlzähler (wenige Millisekunden neben dem Hash). Die Drosselung begrenzt, wie viele Messungen ein Angreifer machen kann.
- **IP-Drosselung im Speicher:** Ein Neustart setzt die Zähler zurück; die Kontosperre liegt in der Datenbank.
- **Fehlschlag der Bootstrap-Mail:** nur per Review geprüft (der Mock-Mailer kann keinen SMTP-Fehler erzeugen).
- **Manuelle Prüfung mit einer echten Authenticator-App** (Einrichtung per QR-Code, Anmeldung) steht aus; automatisiert sind RFC-Testvektoren und otpauth-URI.
- ~~**IP-Beschränkung für den Admin-Bereich** (§13.4, optional)~~: umgesetzt in M8.2 (`NEXURA_ADMIN_ALLOWED_NETWORKS`).
- **Passkeys (WebAuthn):** spätere Ausbaustufe.

## Review-Protokoll

| Meilenstein | Datum | Ergebnis |
|---|---|---|
| M0 | 2026-10-26 | Maßnahmen oben umgesetzt und getestet; offene Punkte siehe oben. CI-Lauf auf GitHub steht noch aus (Repository noch nicht gepusht). |
| M1 | 2026-10-26 | Maßnahmen (M1) umgesetzt und getestet, `mvn verify` grün, Docker-Image gebaut. Offene Punkte siehe „Offene Punkte aus M1“. ZAP- und CI-Lauf stehen aus (nicht gepusht). |
| M2 | 2026-10-26 | Maßnahmen (M2) umgesetzt und getestet, `mvn verify` grün. Offene Punkte siehe „Offene Punkte aus M2“; manuelle Prüfungen (Authenticator-App, Webmail-Link) und CI-/ZAP-Lauf stehen aus. |
| M3 | 2026-11-01 | Maßnahmen (M3) umgesetzt und getestet, `mvn verify` grün. Offene Punkte siehe „Offene Punkte aus M3“. Manuell steht aus: Editor und Vorschau als Produktions-Build unter der echten CSP im Browser (Vorschau-Tab, Hinweisleiste); CI-/ZAP-Lauf. |
| M4 | 2026-11-03 | Maßnahmen (M4) umgesetzt und getestet, Merge von M4.2–M4.4 am 2026-11-03 (Zeile in M8.4 aus der Git-Historie nachgetragen). Offene Punkte siehe „Offene Punkte aus M4“; der Produktionspfad von vips wurde manuell im Stack geprüft. |
| M5 | 2026-11-05 | Maßnahmen (M5) umgesetzt und getestet, `mvn verify` grün; Lighthouse für das Standard-Theme mobil und Desktop: Barrierefreiheit und SEO 100 (Suche SEO 54 wegen `noindex`, gewollt). Offene Punkte siehe „Offene Punkte aus M5“. CI-/ZAP-Lauf steht aus. |
| M6 | 2026-11-06 | Maßnahmen (M6) umgesetzt und getestet, Merge von M6.4 am 2026-11-06 (nachgetragen in M8.4). Offene Punkte siehe „Offene Punkte aus M6“. |
| M7 | 2026-11-20 | Maßnahmen (M7) umgesetzt und getestet, Merge von M7.4 am 2026-11-20 (nachgetragen in M8.4); Import der FamZ-Teilmenge auf dem Testsystem am 2026-11-20. Offene Punkte siehe Maßnahmen (M7). |
| M8 | 2026-11-27 | M8.1–M8.4 umgesetzt, `mvn verify` grün je Teilschritt. Backup und Wiederherstellung lokal gegen den Produktions-Stack geprüft (Volumes gelöscht, Daten, Objekt und Rollenrechte zurück); ZAP Full Scan lokal ohne Befund Mittel oder höher; [ASVS-Checkliste](asvs.md) vollständig (272 Anforderungen, keine offenen), dabei behoben: Recovery-Codes 120 Bit, Re-Auth vor dem Beenden von Sitzungen, `Clear-Site-Data`, Log abgewiesener Zugriffe. Begründete Abweichungen: interne Verbindungen ohne TLS, kein Virenscanner, Mitglieder ohne 2FA-Pflicht, Admin und Website auf einem Origin. Am 2026-11-27 auf dem ARM64-Testsystem (aarch64, Stand `b567c7f`) mit den importierten FamZ-Daten geprüft: Backup (90 MiB, 15 s), Wiederherstellung an Ort und Stelle (16 s); Zeilenzahlen, Prüfsummen über Inhalte und Bucket-Objekte sowie die Rechte der App-Rolle vorher und nachher identisch, Website, Feed, Sitemap und Medien antworten. CI-Job `stack` auf `main` grün (Backup/Restore nach Löschen aller Volumes, ZAP Full Scan). **M8 abgeschlossen.** |
| #118 | 2026-12-11 | Liveblog-Plugin in drei PRs (a: Einträge, Admin, API; b: SSE und Theme-Skripte; c: diese Doku) gegen die Checkliste geprüft: Schreibrecht in der Abfrage, Klartext ohne `RawString`, Stream nur für Angemeldete mit Prüfung beim Aufbau, Grenzen, keine Inline-Skripte. Begründete Abweichungen: Zugriffsliste, Gruppen, Rollen, Sperren und Abmelden wirken auf offene Streams erst nach höchstens 30 Minuten ([V7.4.1, V7.4.2, V8.3.2](asvs.md#v8-authorization)). Abweichung vom Issue: Einträge sind Klartext mit erkannten Links wie Kommentare, kein HTML durch den Sanitizer (Entscheidung 11.12.2026). Offene Punkte siehe „Offene Punkte aus #118“. |
| #127 | 2026-12-18 | Liveblog als Ticker in drei PRs (a: Überschrift, Label, Markup, „Das Wichtigste in Kürze“, gerenderte Partials im Stream; b: Darstellung, relative Zeiten, „Mehr anzeigen“; c: Doku, famz-Themes) gegen die Checkliste geprüft: Markup nur als escapte Segmente ohne `RawString`, Links nur `http(s)`, Labels nur aus den Einstellungen, Längen auch als `CHECK`, Stream-HTML nur über `<template>` mit Prüfung des Wurzelelements, keine Inline-Skripte oder -Styles, keine neue Abhängigkeit. `mvn verify` grün je PR. |

## Offene Punkte aus M3

- ~~**`html`-Block und Editoren**~~: umgesetzt in M3.5. Das Dokument wird weiterhin mit der Rolle der speichernden Person geprüft (422 für Nicht-Admins). Der Editor erkennt den Block vorher: Text schreibgeschützt, Speichern und Autosave gesperrt, mit Hinweis.
- **Contributor und Papierkorb:** Contributor können eigene Entwürfe in den Papierkorb legen, sehen sie danach aber nicht mehr und können sie nicht wiederherstellen (ihr Schreibrecht endet außerhalb von `draft`/`pending`).
- ~~**Autosave**~~: umgesetzt in M3.6. Zwischenstände werden wie gespeicherte Dokumente gegen das Schema geprüft und nur in der eigenen Vorschau gerendert, dort über den Renderer.
- **Gleichzeitiges Anlegen mit gleichem Slug:** Die Eindeutigkeit wird vorab geprüft; ein Wettlauf zweier Anfragen endet am Unique-Index mit 500 statt 422. Gilt ebenso für Slugs von Termen, Benutzernamen, E-Mail-Adressen und Gruppennamen (M3.3).
- ~~**Re-Auth für Inhalts-ACL**~~: entschieden in M3.5 (SPEC §13.3). Sichtbarkeit und ACL einzelner Inhalte ändern Admins und Eigentümer ohne erneute Bestätigung; Änderungen stehen im Auditlog (`content_access_changed`, `content_acl_changed`). Re-Auth bleibt für Rollen, Benutzer und Gruppen.
- **Elternseite im Editor:** Die Auswahl zeigt die ersten 100 lesbaren Seiten nach Titel; bei mehr Seiten fehlt eine Suche (eine gewählte Elternseite außerhalb der Liste bleibt erhalten).
- **Importierte Inhalte:** Der Editor zeigt `body_legacy_html` noch nicht und schickt dann keinen `body`; das importierte HTML bleibt unverändert. Übersetzung in Tiptap und Leeren beim Speichern (SPEC §7.3) folgen mit dem Importer (M7).
- **E-Mail-Änderung durch Admins:** Die alte Adresse wird nicht benachrichtigt; offene Einladungs- und Reset-Links verfallen, eine neue Einladung muss der Admin erneut senden.
- **Gelöschte Terme:** Das Löschen erhöht die Version betroffener Inhalte nicht. Wer einen Inhalt mit dem alten Stand speichert, bekommt 422 (unbekannter Term) statt 409.

## Offene Punkte aus M4

- **Sichtbarkeitswechsel öffentlich → geschützt:** Öffentliche Medien werden ein Jahr lang `immutable` ausgeliefert; bereits zwischengespeicherte Kopien bleiben nach dem Wechsel gültig. Abhilfe: neu hochladen, altes Medium löschen (SPEC §11).
- **Varianten auf Anfrage:** Die erste Anfrage einer Variante startet vips, auch für Gäste. Die Zahl der Varianten ist durch die feste Breitenliste begrenzt, und es läuft nur ein Worker; viele neue Bilder auf einmal können kurz 503 liefern, bis die Varianten im Bucket liegen.
- **Inhalte von vor M4.3:** `content_media` entsteht erst beim Speichern. Ein Inhalt, der zuletzt vor M4.3 gespeichert wurde und schon Bilder enthält, gibt geschützte Bilder an Leser nicht frei und schützt sie nicht vor dem Löschen, bis er einmal gespeichert wird. Bilder lassen sich erst seit dem Auswahl-Dialog (M4.4) einfügen, das betrifft also praktisch keine Daten; eine Migration gibt es deshalb nicht.
- **Autosave und geschützte Medien:** Der Autosave schreibt kein `content_media`. Ein neu eingefügtes geschütztes Medium sehen in der Vorschau nur Benutzer, die es ohnehin in der Mediathek sehen; andere Bearbeiter desselben Inhalts sehen es erst nach dem Speichern.
- **Mitbearbeiter und fremde geschützte Medien:** Wer einen Inhalt per ACL bearbeiten darf, erhält dessen geschützte Bilder über `/media/…` (M4.3), sieht sie aber nicht in der Mediathek (Regel aus 6.1). Editor-Vorschau, Galerie-Einstellungen und Beitragsbild zeigen dann „Bild nicht verfügbar“; die Verweise bleiben beim Speichern erhalten, nur entfernen kann man sie wie jedes Bild. Die öffentliche Seite und die Vorschau zeigen das Bild.
- **Gelöschte Medien:** bleiben als Objekt im Bucket; ein endgültiges Entfernen gibt es noch nicht. Schlägt nach einem gescheiterten Datensatz das Entfernen des Objekts fehl, bleibt es verwaist (Warnung im Log).
- **Produktionspfad ohne Launcher:** Tests und Dev-Modus rufen vips über `docker exec` in einem Container aus derselben Image-Stufe auf (UID 10001, read-only, 64 MB `/tmp`). Im laufenden App-Container des Produktions-Stacks wurden am 2026-11-03 manuell dieselben Befehle mit derselben Argumentliste ausgeführt, die die App startet: Drehung und Entfernen der Metadaten, die drei Grenzbilder (25 MP PNG, 24 MP JPEG, 12 MP WebP), gesperrtes SVG, `oom_score_adj=1000` trotz `cap_drop: ALL`, keine Dateien in `/tmp`, Speicherspitze des Containers 507 MiB einschließlich JVM. Nicht automatisiert geprüft ist nur der Aufruf über `ProcessBuilder` aus der JVM selbst (per Review: dieselbe Argumentliste ohne Präfix); ein Upload gegen den gebauten Stack im CI-Job `stack` fehlt, weil er eine Sitzung mit 2FA bräuchte. Trivy (HIGH/CRITICAL, behebbar) findet im Image mit `vips-tools` nichts.
- **`/tmp` bei gleichzeitigen Uploads:** Multipart-Dateien liegen bis zum Ende ihrer Anfrage im 64-MB-tmpfs, auch während sie bis zu 30 s auf den einzigen Worker warten. Mehr als etwa fünf große Uploads gleichzeitig füllen ihn. Das Admin lädt deshalb mehrere Dateien nacheinander hoch (M4.4); wer mehr Worker einsetzt, vergrößert den tmpfs und `NEXURA_MEM_LIMIT` (der tmpfs zählt zum Speicher des Containers).
- **Sichtbarkeit beim Hochladen im Editor:** Für `members`- und `restricted`-Inhalte schlägt der Auswahl-Dialog `protected` vor, ebenso für Seiten, die Sichtbarkeit und Berechtigungen erben (die Quelle kann sich jederzeit ändern). Es bleibt ein Vorschlag: Wer ein Bild bewusst öffentlich hochlädt oder später einen öffentlichen Inhalt einschränkt, muss die Sichtbarkeit des Mediums selbst anpassen.
- **Speicherplatz durch große Uploads:** Es gibt keine Quote; ein Autor kann im Rahmen des Rate-Limits viele Dateien bis 1 GiB hochladen. Autoren sind vertrauenswürdig und haben 2FA, der freie Platz in Garage ist zu überwachen (#71).
- **Speicherbedarf großer Uploads:** Die Datei liegt nie als Ganzes im Speicher; das prüft kein Test der Suite. Am 2026-12-01 einmalig gemessen: 1 GiB in 128 Teilen über die API gegen Garage mit `-Xmx400m` (App und Testclient in einer JVM), ohne Fehler; Teile 88 s, Abschluss 1,9 s. Am selben Tag importierte der Importer mit `-Xmx400m` Dateien bis 1.021 MB; die größte lag danach bytegleich im Bucket (#71).
- **Upload-Zähler im Speicher:** Ein Neustart setzt das Rate-Limit zurück (wie bei der IP-Drosselung).
- **Speicher im Container:** `ulimit -v` gilt je Prozess; die Pipeline besteht aus zwei vips-Prozessen. `mem_limit` 1g und `MaxRAMPercentage=40` lassen dafür Raum; bei mehr Workern `NEXURA_MEM_LIMIT` erhöhen.

## Offene Punkte aus M5

- **Kein Auditlog für Menüs und Weiterleitungen:** Änderungen stehen nicht in `security_event`. Eine Weiterleitung auf eine fremde Adresse ist eine bewusste Funktion für Editoren; sie kann aber keine Systempfade übernehmen (M5.1).
- **Verwaiste Menüeinträge:** `menu_item.target_id` hat keinen Fremdschlüssel. Wird ein Inhalt oder Term gelöscht, bleibt der Eintrag gespeichert, erscheint auf der Website nicht mehr und im Admin als „fehlt“, bis jemand ihn entfernt.
- ~~**Sitemap ohne Render-Cache**~~: umgesetzt in M5.4. Feeds, Sitemap, `robots.txt` und `security.txt` liegen im Render-Cache, für Angemeldete wie für Gäste (der Inhalt ist für alle gleich).
- **Render-Cache und Änderungen an der Anwendung vorbei:** Importer und SQL von Hand lösen kein Leeren aus; bis zum Ablauf der Lebensdauer (Standard 5 Minuten) oder einem Neustart können Gäste den alten Stand sehen, auch einen dort zurückgezogenen Inhalt. Mehrere Instanzen leeren nur ihren eigenen Cache. Neue schreibende Services müssen `SiteChanged` auslösen; das prüft kein Test automatisch (M5.4).
- ~~**Kein Favicon im Standard-Theme**~~: umgesetzt am 13.12.2026 als Website-Symbol unter „Design“; ohne gesetztes Symbol bleibt `/favicon.ico` 404.
- **Sitemap ohne Index:** Die Sitemap ist eine einzige Datei und endet nach 50.000 Adressen (mit Warnung im Log). Ein Sitemap-Index folgt, wenn eine Website so groß wird (M5.3).
- **Metadaten in Audio und Video:** Die Dateien bleiben unverändert, Aufnahmeort und Gerät können also enthalten sein (bei Bildern werden sie entfernt). Entscheidung #71: kein ffmpeg im Image, dafür ein Hinweis beim Upload. Auch der Inhalt jenseits der Signatur wird nicht geprüft.
- **`security.txt` nicht signiert:** RFC 9116 empfiehlt eine OpenPGP-Signatur; die Datei wird täglich neu datiert und ist deshalb unsigniert. `/security.txt` am alten Ort gibt es nicht (M5.3).
- **Belegte Quelle und Schleifenprüfung:** Legt ein Editor eine Weiterleitung mit einer Quelle an, die schon zu einem für ihn unsichtbaren Inhalt führt, sagt die Meldung „ist bereits vergeben“, dass es die Quelle gibt (wie bei belegten Slugs), aber nicht, wohin sie führt. Ebenso verrät die Schleifenprüfung, ob eine bekannte alte Adresse zu einem geratenen Pfad führt. Beides betrifft nur Editoren und Admins (#70).
- **Weiterleitungen mit Nicht-ASCII-Pfaden:** Quellen müssen Umlaute als `%XX` enthalten; das Admin kodiert sie nicht selbst. Der Importer (M7) bringt alte WordPress-Adressen ohnehin kodiert mit.

## Offene Punkte aus M6

- **Plugins teilen die Datenbankrolle:** Ein Plugin könnte mit eigenem SQL Inhalte an `AccessControl` vorbei lesen. Plugins sind vertrauenswürdiger, zur Build-Zeit eingebundener Code (SPEC §12); das prüft nur das Review jedes Plugins (M6.1).
- **Template-Daten im Render-Cache:** Was ein `TemplateDataContributor` für Gäste liefert, wird mit der Seite gecacht. Er darf deshalb nur von der Seite abhängen, nicht von Zeit oder Anfrage (dokumentiert in der Schnittstelle, nicht geprüft) (M6.1).
- **Nachberechnung im Hintergrund:** Bis sie nach dem Aktivieren eines Plugins durchgelaufen ist, fehlen dessen Werte bei älteren Inhalten (z. B. die Lesezeit). Sie läuft in einer Instanz und beginnt nach einem Neustart von vorn für alles, was noch fehlt (M6.1).
- **Zustand im Speicher:** Zustand und Einstellungen der Plugins hält jede Instanz selbst und lädt sie nach eigenen Änderungen neu; mehrere Instanzen sehen Änderungen der anderen erst nach einem Neustart (wie der Render-Cache) (M6.1).
- ~~**Kein berechtigungsprüfender Inhalts-Service in `plugin-api`**~~ *Erledigt in M6.3:* `ContentAccess`.
- **Abschalten wirkt nur an den Erweiterungsstellen:** Deaktiviert ruhen Ereignisse, Analysen, Filter, Template-Daten, Widgets, Partials und Endpunkte unter `/api/v1/plugins/<id>/`. Eigene `@Scheduled`-Methoden, Vert.x-Routen, Request-Filter oder Beobachter anderer Ereignisse (`SiteChanged`, `StartupEvent`) eines Plugins liefen weiter; Plugins dürfen sie nicht verwenden oder müssen selbst `PluginSettings`/den Zustand prüfen. Das sichert das Review (M6.1).
- ~~**Anonyme Plugin-Endpunkte**~~ *Entschieden in M6.3:* Es gibt keine; nur Angemeldete kommentieren, Turnstile entfällt (SPEC §20).
- **Kommentar-Hinweise und Limits im Speicher:** Rate-Limits und der Hinweis nach dem Absenden (samt abgewiesenem Text) liegen in jeder Instanz im Speicher und beginnen nach einem Neustart neu, wie die Login-Drosselung (M6.3).
- **Text geht bei abgelaufener Sitzung verloren:** Ein falsches CSRF-Token (403) oder eine abgelaufene Sitzung (Weiterleitung zur Anmeldung) verwirft den Kommentar; andere Fehler bringen den Text zurück (M6.3).
- **Keine Seitenaufteilung bei Kommentaren:** Unter einem Inhalt erscheinen höchstens 1000 Kommentare (M6.3).
- **Themes sind vertrauenswürdig:** Wer in das Theme-Verzeichnis schreiben kann, bestimmt das HTML der Website und kann über Qute-Ausdrücke alle Template-Daten ausgeben (aber kein `RawString` erzeugen und keinen Java-Code mitbringen). Der Schutz ist das schreibgeschützte Einbinden und die Warnung beim Start; Templates werden nie im Admin bearbeitet (SPEC §10.6) (M6.2).
- **Theme-Wechsel und mehrere Instanzen:** Wie Plugin-Zustand und Render-Cache lädt jede Instanz das aktive Theme nur nach eigenen Änderungen neu (M6.2).
- **Theme-Dateien zur Laufzeit geändert:** Ohne Dev-Modus bleiben gecachte Templates bis zum nächsten Aktivieren oder Neustart; Assets werden ein Jahr unter derselben Versions-URL gecacht. Theme-Autoren müssen die Version erhöhen (dokumentiert in `docs/themes.md`) (M6.2).

## Offene Punkte aus #118

- **Rechte auf offenen Streams:** Änderungen der Zugriffsliste, Gruppen-, Rollen- und Kontoänderungen, Abmelden und das Abschalten des Plugins beenden offene Liveblog-Streams nicht sofort, sondern nach höchstens 30 Minuten. `plugin-api` hat für diese Änderungen keine Ereignisse (`replaceAcl` feuert kein `ContentSaved`); wer den Zugang sofort nehmen muss, speichert den Beitrag ([operations.md](operations.md#liveblog)).
- **Streams im Speicher einer Instanz:** Wie der Render-Cache und die Rate-Limits gelten sie je Instanz; mehrere Instanzen würden nur eigene Änderungen live zustellen. Ein Neustart beendet alle Streams, die Browser verbinden neu.
- **Keine Live-Aktualisierung für Gäste:** Gäste laden neu. Ein anonymer Stream würde den ersten anonymen Plugin-Endpunkt bedeuten (SPEC §12) und bräuchte eigene Grenzen je IP-Hash.
- **429 ohne `Retry-After`:** Ist eine Grenze erreicht, gibt `EventSource` auf; der Leser sieht neue Einträge erst nach dem Neuladen.
- **Render-Cache wird bei jedem Eintrag ganz geleert:** Bei einem viel bespielten Liveblog rendern die nächsten Gastaufrufe jeder Seite neu (Last, keine Sicherheitsfrage).
