# Nexura – Spezifikation

> Selbst gehostetes, schlankes CMS für Artikel, Blogs und Seiten.
> Sicherheit an erster Stelle, pragmatisch und modern, mit Themes, Plugins, Berechtigungen auf Beitragsebene und Import bestehender WordPress-Daten.

Dieses Dokument ist die Arbeitsgrundlage für die Umsetzung. Es beschreibt Ziele, Sicherheitsanforderungen, Architektur, Datenmodell und Meilensteine. Wo eine Entscheidung bewusst offen ist, steht sie unter „Offene Punkte“ – dort bitte nachfragen statt raten.

---

## 1. Ziele und Nicht-Ziele

### Ziele

- **Sicherheit hat Vorrang vor Komfort und Funktionsumfang.** Sichere Voreinstellungen, Deny-by-default, nachweisbar getestete Berechtigungen (siehe Abschnitt 2).
- Artikel (Posts) und Seiten (Pages) erstellen, bearbeiten, planen und veröffentlichen.
- Berechtigungen pro Beitrag: Lesen, Schreiben und Löschen lassen sich einzelnen Benutzern oder Gruppen zuweisen (siehe Abschnitt 6).
- Öffentliche Startseite für nicht angemeldete Besucher, optional eine eigene Startseite für angemeldete Mitglieder.
- Kommentare, moderiert und gegen Spam geschützt (als mitgeliefertes Plugin, siehe Abschnitt 9).
- Blockbasierter Editor (Tiptap) mit einem Funktionsumfang für Redakteure, der dem Gutenberg-*Content-Editor* nahekommt.
- Öffentliche Website wird serverseitig gerendert (schnell, SEO-tauglich, ohne JavaScript lesbar), **mobile-first** gestaltet und nutzt große Bildschirme sinnvoll aus.
- Themes, die vor allem aus Templates, CSS und Konfiguration bestehen. Kopf- und Fußzeile, Seitenleisten und Startseite sind aus Widgets in vom Theme definierten Bereichen aufgebaut; Beiträge und Seiten können eine vom Theme angebotene Layout-Variante wählen (siehe 10.6).
- Erweiterbarkeit über Plugins (zur Build-Zeit).
- Medien liegen in einem privaten S3-kompatiblen Bucket, nicht im Dateisystem des Servers.
- Einmaliger, wiederholbarer Import der WordPress-Kerndaten (ohne Plugin-Daten).
- Betrieb als Docker-Compose-Stack, lauffähig auf ARM64 (Raspberry Pi) und AMD64.
- Einfachheit vor Vollständigkeit: lieber wenige Funktionen sauber als viele halb.

### Nicht-Ziele (für v1)

- Versionierung bzw. Historie von Beiträgen (für später vorgesehen, siehe Abschnitt 20).
- Kompatibilität mit WordPress-Plugins oder -Themes.
- Laufzeitkompatibilität mit dem WordPress-Datenbankschema (das WP-Schema ist nur Importquelle).
- Full Site Editing (freies visuelles Gestalten von Header, Footer und Templates im Browser, frei wählbare Spalten, Abstände oder Stile). Die Struktur gehört dem Theme; anpassbar sind Widgets in Bereichen und Layout-Varianten (siehe 10.6).
- Layout-Editor im Admin (Widgets per Drag & Drop zuordnen). In v1 kommen die Widgets aus den Voreinstellungen des Themes; der Editor folgt als Ausbaustufe (siehe 10.6 und 20).
- Plugins, die zur Laufzeit hochgeladen werden.
- Selbstregistrierung von Benutzern (Konten werden von Admins angelegt bzw. eingeladen).
- Multisite / Mandantenfähigkeit.
- Native Image (GraalVM). Betrieb im JVM-Modus.
- Echtzeit-Kollaboration im Editor.

---

## 2. Sicherheitsprinzipien

Sicherheit ist eine Querschnittsanforderung, kein eigener Meilenstein. Jede Funktion wird von Anfang an mit den folgenden Prinzipien gebaut.

### 2.1 Grundsätze

- **Referenzrahmen:** OWASP ASVS 5.0, Level 2 für das Gesamtsystem; für Authentifizierung, Sitzungen und Zugriffskontrolle werden die Level-3-Anforderungen angestrebt. `docs/security.md` dokumentiert, welche Anforderungen wie umgesetzt und getestet sind.
- **Deny by default:** Jeder REST-Endpunkt, jede Route und jeder Service-Zugriff ist ohne explizite Berechtigung verboten. Ein Architekturtest (ArchUnit) schlägt fehl, wenn ein Endpunkt ohne Berechtigungsannotation existiert.
- **Zentrale Zugriffsprüfung:** Berechtigungen werden an genau einer Stelle ausgewertet (siehe Abschnitt 6) und bei Listenabfragen bereits in der Datenbankabfrage angewendet, nicht nachträglich gefiltert.
- **Sichere Voreinstellungen:** Neue Inhalte sind Entwürfe, neue Kommentare sind `pending`, Registrierung ist aus, 2FA ist für alle Rollen mit Schreibrechten Pflicht.
- **Minimale Rechte überall:** Datenbankbenutzer, S3-Schlüssel, Container, Rollen.
- **Keine ausgehenden Verbindungen** außer explizit erlaubten (SMTP; *seit M6.3:* Turnstile entfällt in v1, siehe 9 und 20; *seit #101:* OpenRouter für KI-Alternativtexte, nur der feste Host `openrouter.ai`, nicht einstellbar, siehe 11). Keine Server-seitigen Abrufe von URLs aus Benutzereingaben (kein oEmbed-Fetch, keine Remote-Bilder), damit keine SSRF möglich ist.
- **Keine Informationspreisgabe:** Keine Stacktraces nach außen, identische Fehlermeldungen bei falschem Benutzer oder falschem Passwort, nicht berechtigte Zugriffe auf geschützte Inhalte liefern 404.

### 2.2 Anwendung

- Eingaben werden validiert (Bean Validation an der API-Grenze, Schema-Validierung für Editor-Dokumente), Ausgaben kontextabhängig kodiert (Qute escaped standardmäßig; `raw` nur für sanitisiertes HTML aus genau einer Stelle).
- HTML aus Fremdquellen (Import, `html`-Block) wird mit dem OWASP Java HTML Sanitizer und einer Allowlist-Policy bereinigt.
- **Content Security Policy** strikt: kein `unsafe-inline`, kein `unsafe-eval`, Skripte und Styles nur von eigener Herkunft (bzw. mit Nonce). Der Renderer erzeugt keine `style`-Attribute und keine Inline-Skripte.
- Weitere Header: HSTS (konfigurierbar), `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy` restriktiv, `Cross-Origin-Opener-Policy: same-origin`, `frame-ancestors 'none'`. *Ergänzt in M8.3:* `Cross-Origin-Resource-Policy: same-origin`, für `/media/` `cross-origin`; kein COEP (würde Embeds blockieren).
- Rate-Limiting in der Anwendung für Login, 2FA, Passwort-Reset, Kommentare und Uploads.
- **Sicherheits-Auditlog** (Tabelle `security_event`): Logins (erfolgreich/fehlgeschlagen), 2FA-Änderungen, Passwortänderungen, Rollen- und Berechtigungsänderungen, Benutzerverwaltung, Einstellungsänderungen, Plugin-/Theme-Aktivierung. Der Anwendungs-Datenbankbenutzer darf in diese Tabelle nur einfügen und lesen, nicht ändern oder löschen.
- Datenschutz: IP-Adressen werden nur gesalzen gehasht gespeichert (Salz rotiert), E-Mail-Adressen von Kommentatoren sind nie öffentlich.

### 2.3 Infrastruktur

- Container laufen als Nicht-Root-Benutzer, mit schreibgeschütztem Root-Dateisystem, `no-new-privileges` und ohne zusätzliche Capabilities.
- PostgreSQL und Garage hängen nur in einem internen Docker-Netzwerk; von außen erreichbar ist ausschließlich die App (und diese nur für den Reverse Proxy).
- Getrennte Datenbankrollen: eine Migrationsrolle (DDL, nur für Flyway) und eine Anwendungsrolle (nur DML, keine Schemaänderungen).
- S3-Zugangsschlüssel nur für den Bucket `media`; der Bucket ist **nicht öffentlich**, alle Medien werden über die App ausgeliefert.
- Geheimnisse (Datenbankpasswörter, S3-Schlüssel, Session- und Hash-Salze, SMTP) nur über Umgebungsvariablen oder Docker Secrets, nie im Repository. Ein Secret-Scan (z. B. gitleaks) läuft in CI.
- Image-Versionen werden fest gepinnt (Digest).

### 2.4 Lieferkette und Prüfung

- Abhängigkeits- und Image-Scans in CI (z. B. OWASP Dependency-Check oder Trivy für Maven, `npm audit` für den Admin, Trivy für Container-Images). Kritische Funde brechen den Build.
- SBOM (CycloneDX) für Backend und Admin.
- Statische Analyse (SonarQube oder vergleichbar).
- Automatischer DAST-Scan (OWASP ZAP Baseline) gegen den laufenden Stack in CI. *Seit M8.3:* aktiver Full Scan der öffentlichen Website mit Seed-Daten; Befunde der Stufe Mittel oder höher brechen den Build (Ausnahmen nur begründet in `.zap/rules.tsv` und `docs/security.md`).
- Berechtigungsmatrix-Tests: Für jeden Endpunkt und jede Rolle wird geprüft, dass erlaubte Zugriffe funktionieren und alle anderen abgewiesen werden.
- Am Ende jedes Meilensteins: Sicherheitsreview gegen die Checkliste in `docs/security.md`.

---

## 3. Technologie-Stack

| Bereich | Technologie |
|---|---|
| Sprache Backend | Java 25 LTS (oder neuer LTS, sofern von Quarkus unterstützt) |
| Backend-Framework | Quarkus (aktuelle stabile 3.x), Quarkus REST, Hibernate ORM mit Panache, Flyway, SmallRye OpenAPI, SmallRye Health, Quarkus Scheduler, Quarkus Mailer |
| Templates (öffentliche Seite) | Qute |
| Datenbank | PostgreSQL (aktuelle stabile Version) |
| Objektspeicher | S3-kompatibel, im Betrieb **Garage**; Zugriff über die Quarkiverse-Extension `quarkus-amazon-s3` |
| Admin-Frontend | Svelte 5 (Runes) mit Vite, ohne SvelteKit; Tailwind CSS 4 und Bits UI (zugängliche, ungestylte Komponenten) |
| Editor | Tiptap (ProseMirror) |
| CSS im Standard-Theme | Tailwind CSS 4 (Standalone-CLI im Maven-Build, kein Node für das Theme nötig) |
| API-Client im Admin | Typen mit `openapi-typescript` aus der eingecheckten `openapi.yaml`, Aufrufe über `openapi-fetch` |
| HTML-Sanitisierung | OWASP Java HTML Sanitizer |
| Bildverarbeitung | libvips-CLI als Kindprozess (Alpine-Paket `vips-tools`, siehe 11 und 22.1) |
| Build | Maven (Multi-Modul), Vite; Integration über Quinoa |
| Tests | JUnit 5, Quarkus Test, Dev Services (Testcontainers), ArchUnit, Vitest im Admin |
| Laufzeit | Docker Compose, Images für `linux/arm64` und `linux/amd64` |

Neue, schwergewichtige Abhängigkeiten bitte vor dem Einbau kurz begründen. Sicherheitsrelevante Funktionen (Hashing, TOTP, Kryptografie) nicht selbst implementieren, sondern etablierte Bibliotheken verwenden.

---

## 4. Architektur

### 4.1 Überblick

```
                     Browser (Besucher, Mitglieder)      Browser (Redaktion)
                                   │                            │
                     Reverse Proxy (TLS, z. B. Cloudflare + Lighttpd)
                                   │                            │
                 ┌─────────────────▼────────────────────────────▼─────────┐
                 │                    nexura-app (Quarkus)            │
                 │  ┌──────────────┐  ┌───────────┐  ┌─────────────────┐  │
                 │  │ Public Site  │  │ REST API  │  │ Admin (SPA,     │  │
                 │  │ (Qute, SSR)  │  │ /api/v1   │  │ /admin)         │  │
                 │  └──────┬───────┘  └─────┬─────┘  └─────────────────┘  │
                 │         └── Zugriffskontrolle · Services · Domain ──┐  │
                 └────────────────────┬────────────────────────────────┼──┘
                    internes Netz     │                                │
                               PostgreSQL                        Garage (S3, privat)

   nexura-importer (Quarkus Command Mode) ──► liest WP-MySQL + uploads/ ──► schreibt PostgreSQL + S3
```

### 4.2 Repository-Struktur (Maven-Multi-Modul)

```
nexura/
├── pom.xml                      # Parent-POM
├── core/                        # Domänenmodell, Entities, Repositories, Services, Zugriffskontrolle, Renderer, Flyway-Migrationen
├── plugin-api/                  # Öffentliche Schnittstellen für Plugins (stabil halten, gut dokumentieren)
├── app/                         # Quarkus-Anwendung: Public Site, REST API, Auslieferung des Admins
├── importer/                    # Quarkus Command Mode: WordPress-Import
├── admin/                       # Svelte-Workspace (Admin-SPA)
├── api/                         # openapi.yaml (eingecheckt) + Generierung des TypeScript-Clients
├── plugins/
│   ├── reading-time/            # Beispiel-Plugin (Build-Time)
│   ├── comments/                # Kommentare (mitgeliefertes Plugin, siehe Abschnitt 9)
│   └── liveblog/                # Liveblog-Einträge (mitgeliefertes Plugin, siehe Abschnitt 12)
├── themes/
│   └── default/                 # Standard-Theme (Tailwind, wird ins App-Image gepackt)
├── deploy/
│   ├── compose.yaml
│   ├── garage.toml.example
│   ├── .env.example
│   └── scripts/                 # Backup, Garage-Initialisierung, Datenbankrollen
└── docs/                        # security.md, themes.md, plugins.md, operations.md
```

- `core` ist eine Bibliothek mit Jandex-Index, damit `app` und `importer` dieselben Entities und Services nutzen.
- Der Admin wird mit Quinoa in den Build von `app` integriert und unter `/admin` ausgeliefert. Ziel: **ein** Deployment-Artefakt.
- Die `openapi.yaml` wird aus der laufenden App exportiert und eingecheckt; der Client wird daraus generiert.
- Basispaket: `de.mwmrs.nexura` (anpassbar).

---

## 5. Datenmodell

Alle Tabellen werden per Flyway angelegt (`core/src/main/resources/db/migration`). Primärschlüssel: `bigint generated always as identity`. Zeitstempel: `timestamptz`. Zusätzliche, nicht strukturierte Felder: `jsonb`. Nach außen (URLs, API) werden keine fortlaufenden IDs für Medien und Tokens verwendet, sondern zufällige UUIDs.

### 5.1 Benutzer und Gruppen

**`app_user`**
`id`, `username` (unique), `email` (unique), `display_name`, `slug` (unique, für Autorenseiten), `password_hash`, `password_scheme` (`argon2id` | `wp_phpass` | `wp_bcrypt` | `wp_md5`), `must_change_password`, `role` (`admin` | `editor` | `author` | `contributor` | `member`), `totp_secret` (verschlüsselt), `totp_enabled`, `active`, `failed_logins`, `locked_until`, `created_at`, `updated_at`, `last_login_at`.
*Ergänzt vor M8:* `photo_media_id` (nullable, Verweis auf `media`): das Autorenfoto, ein **öffentliches** Bild aus der Mediathek. Jedes Redaktionsmitglied setzt sein eigenes auf der Admin-Seite „Mein Profil“ (ohne Re-Auth, das Foto hat keine Wirkung auf Rechte); Admins setzen es in der Benutzerverwaltung (mit Re-Auth). Neu gesetzt werden darf nur ein öffentliches Bild, das die setzende Person in der Mediathek sieht (6.1); ein bereits gesetztes darf bleiben, auch wenn es später geschützt wird – Themes zeigen nur öffentliche Fotos. Die eigene Änderung erhöht `version`, damit ein offenes Admin-Formular kein altes Foto zurückschreibt. Mitglieder haben kein Foto. Der WordPress-Importer übernimmt keine Fotos.

**`recovery_code`**
`id`, `user_id`, `code_hash`, `used_at`.

**`user_group`** / **`user_group_member`**
`user_group`: `id`, `name` (unique), `description`.
`user_group_member`: `group_id`, `user_id`, PK über beide.

**`session`**
`id_hash` (PK, SHA-256 des Session-Tokens), `user_id`, `created_at`, `last_seen_at`, `expires_at`, `ip_hash`, `user_agent`, `mfa_verified`, `reauth_at`, `pending_totp_secret` (verschlüsselt, nur während der 2FA-Einrichtung).

**`trusted_device`** *(ergänzt am 02.12.2026, §13.2)*
`id_hash` (PK, SHA-256 des Geräte-Tokens), `user_id`, `created_at`, `expires_at` (fest ab dem Ankreuzen), `last_used_at`, `user_agent`.

*Ergänzt in M2:* `app_user.totp_key_version` (Version des Schlüssels, mit dem `totp_secret` verschlüsselt ist) und `app_user.totp_last_step` (zuletzt verwendeter TOTP-Zeitschritt; ein Code gilt nur einmal). Token- und Code-Hashes (`id_hash`, `code_hash`, `token_hash`) werden als SHA-256 in Hex gespeichert.

*Ergänzt in M3:* `app_user.version`, `user_group.version` und `term.version` für das optimistische Locking im Admin (§14). Bei `app_user` zählen nur Änderungen über die Benutzerverwaltung, nicht Logins oder Aktionen auf der Konto-Seite; einzige Ausnahme ist die bestätigte Änderung der eigenen E-Mail-Adresse (§13.3), damit ein offenes Admin-Formular die alte Adresse nicht zurückschreibt. `one_time_token.new_email` hält bei `email_change` die neue Adresse bis zur Bestätigung (nur bei diesem Zweck gesetzt).

**`one_time_token`**
`token_hash` (PK), `user_id`, `purpose` (`invite` | `password_reset` | `email_change` | `preview`), `target_id`, `expires_at`, `used_at`.

### 5.2 Inhalte

**`content`**
`id`, `type` (`post` | `page`), `status` (`draft` | `pending` | `scheduled` | `published` | `trash`), `visibility` (`public` | `members` | `restricted`), `acl_inherit` (nur Pages), `title`, `slug`, `excerpt`, `body` (`jsonb`, ProseMirror-Dokument, nullable), `body_legacy_html` (`text`, nullable, siehe 7.3), `author_id`, `parent_id` (nur Pages), `menu_order`, `layout` (nullable, Name einer vom Theme deklarierten Layout-Variante, siehe 10.6), `format` (nullable, nur Posts, siehe unten), `featured_media_id`, `comments_enabled`, `seo` (`jsonb`: title, description, canonical, noindex), `meta` (`jsonb`), `version` (optimistisches Locking), `updated_by`, `published_at`, `created_at`, `updated_at`.
Unique: (`type`, `parent_id`, `slug`) für Pages, (`type`, `slug`) für Posts.
*Ergänzt vor M8:* `format` ist das journalistische Format eines Beitrags aus einer festen Liste im Kern: `breaking` (Eilmeldung), `liveblog`, `video`, `commentary` (Kommentar), `analysis` (Analyse), `opinion` (Meinung), `faq`, `background` (Hintergrund), `interview`, `feature` (Reportage), `fact-check` (Faktencheck). Ohne Format ist ein Beitrag eine normale Meldung ohne Kennzeichnung. Video ist nur eine Kennzeichnung; Beiträge mit dem Format `liveblog` bekommen fortlaufende Einträge, solange das Plugin `liveblog` aktiv ist (*ergänzt nach v1, #118*, siehe 12), sonst ist auch Liveblog nur eine Kennzeichnung. Das Format gilt unabhängig vom Theme; Templates erhalten es in der Einzelansicht und in Beitragslisten (10.5). Der WordPress-Importer bildet keine Formate ab.

**`content_acl`**
`id`, `content_id`, `principal_type` (`user` | `group`), `principal_id`, `permission` (`read` | `write` | `delete`; jede Stufe schließt die niedrigeren ein). Unique: (`content_id`, `principal_type`, `principal_id`).

**`content_autosave`**
`content_id`, `user_id`, `title`, `excerpt`, `body`, `updated_at`. PK über (`content_id`, `user_id`). Genau ein Zwischenstand je Benutzer und Inhalt, **keine Historie**. Wird beim Speichern verworfen.

**`term`** / **`content_term`**
`term`: `id`, `taxonomy` (`category` | `tag`), `name`, `slug`, `description`, `parent_id`. Unique: (`taxonomy`, `slug`).
`content_term`: `content_id`, `term_id`.

**`content_search`** *(ergänzt in M5.2)*
`content_id` (PK), `vector` (`tsvector`, GIN-Index). Wird per Trigger aus Titel, Auszug und Text gepflegt (siehe 8.1). `search_config` hält die Textsuch-Konfiguration, mit der Index und Abfragen arbeiten.

**`media`**
`id`, `public_id` (UUID, unique), `storage_key` (unique), `original_filename`, `mime_type`, `size_bytes`, `sha256` (unique), `width`, `height`, `alt_text`, `caption`, `visibility` (`public` | `protected`), `uploaded_by`, `created_at`, `deleted_at`; *seit #101* `ai_allowed` und `alt_ai` (siehe 11).

**`media_upload`**, **`media_upload_part`** *(ergänzt nach M8, #71)*
Laufende Uploads in Teilen (siehe 11): `id` (wird `public_id`), `user_id`, `filename`, `caption`, `visibility`, `size_bytes`, `mime_type`, `s3_upload_id`, `claim`, `claimed_at`, `media_id` (nach dem Abschluss), `created_at`, `updated_at`; je Teil `part_number` und `etag`.

**`content_media`**
`content_id`, `media_id`. Wird beim Speichern aus dem Dokument abgeleitet (Bilder, Galerien, Beitragsbild, verlinkte Medien). Grundlage für Zugriffsprüfung geschützter Medien und den Verwendungsnachweis.
*Präzisiert in M4.3:* Beim Speichern eines Inhalts wird `content_media` aus `image.mediaId`, `gallery.mediaIds` und dem Beitragsbild neu aufgebaut; der Autosave schreibt keine Verweise. Ein **neuer** Verweis muss ein Medium sein, das der Speichernde in der Mediathek sieht (6.1), sonst 422 (`refers to an unknown medium`); so kann niemand ein geschütztes Medium, das er nicht sehen darf, über einen eigenen Inhalt freischalten. *Geändert nach M8 (#69):* Wer einen Inhalt lesen darf (auch `restricted` über die ACL), darf dessen Medien in eigenen Inhalten verwenden und damit auch veröffentlichen. Vorhandene Verweise bleiben erlaubt, auch wenn ein anderer sie gesetzt hat. Das Beitragsbild (`featuredMediaId` in der API, öffentliche ID) muss ein Bild sein.
*Ergänzt nach M8 (#67):* Auch verlinkte Medien zählen (`/media/{publicId}/…` in Links, Buttons, `html`-Blöcken und importiertem HTML). Ein Link ist nie ein Fehler. Er wird zum Verweis, wenn er schon einer war, das Medium öffentlich ist oder der Speichernde ihn selbst hinzufügt und das Medium in der Mediathek sieht. Ein fremder Link, der schon im gespeicherten Text steht, schaltet also auch dann nichts frei, wenn ein Editor den Inhalt speichert.
*Präzisiert in M4.2:* `media` hat zusätzlich `version` (optimistisches Locking, `ETag`) und `updated_at`. `sha256` ist der Hash der hochgeladenen Bytes und **nicht** eindeutig (siehe 11); `width`/`height` haben nur Bilder. `uploaded_by` wird beim Löschen eines Benutzers auf den Nachfolger übertragen, ohne Nachfolger geleert.

**`plg_comments_comment`** (Tabelle des Plugins `comments`, siehe Abschnitt 9)
`id`, `content_id`, `parent_id`, `user_id` (nullable), `author_name`, `author_email`, `author_url`, `body` (Plaintext), `status` (`pending` | `approved` | `spam` | `trash`), `ip_hash`, `created_at`, `moderated_by`, `moderated_at`.
*Präzisiert in M6.3:* zusätzlich `depth` (0 für Kommentare, eine Ebene tiefer für jede Antwort). `author_name` ist der Anzeigename beim Schreiben (bleibt bei Umbenennung und Löschung des Benutzers erhalten); `author_email` und `author_url` sind nur für importierte Kommentare (M7). Kommentare werden mit dem Inhalt und mit ihrem Elternkommentar gelöscht; beim Löschen eines Benutzers werden `user_id` und `moderated_by` geleert.

**`menu`** / **`menu_item`**
`menu`: `id`, `name`, `location` (vom Theme deklariert).
`menu_item`: `id`, `menu_id`, `parent_id`, `position`, `label`, `target_type` (`content` | `term` | `url`), `target_id`, `url`, `open_in_new_tab`. Einträge, die auf für den Betrachter nicht lesbare Inhalte zeigen, werden nicht angezeigt.

### 5.3 System

**`setting`**: `key` (PK), `value` (`jsonb`), `updated_at`, `updated_by`.
Beispiele: `site.title`, `site.tagline`, `site.icon` (interne Medien-ID des Website-Symbols), `site.timezone`, `site.locale`, `reading.front_page_public` (`posts` | `widgets` | Page-ID), `reading.front_page_members` (`none` | `posts` | `widgets` | Page-ID), `reading.posts_per_page`, `permalink.post_pattern`, `theme.active`, `theme.settings.<theme>`, `security.*`.

**`redirect`**: `id`, `source_path` (unique), `target_path`, `content_id`, `status_code` (301 | 302 | 410), `hits`, `created_at`.

*Ergänzt nach M8 (#70):* Eine Weiterleitung hat genau ein Ziel (410 keines): einen festen Pfad bzw. eine Adresse (`target_path`) oder einen Inhalt (`content_id`, mit dem Inhalt gelöscht).

**`security_event`**: `id`, `occurred_at`, `type`, `user_id`, `ip_hash`, `details` (`jsonb`). Nur INSERT/SELECT für die Anwendungsrolle.

**`import_mapping`**: `source_system`, `source_type`, `source_id`, `target_id`, `imported_at`. PK über die ersten drei Spalten.
*Präzisiert in M7.2:* zusätzlich `linked`: Der Datensatz bestand in Nexura schon vor dem Import (gleicher Benutzername bzw. gleiche E-Mail-Adresse, bei Begriffen gleicher Slug); der Importer verweist auf ihn, ändert ihn aber nie. `target_id` hat keinen Fremdschlüssel; ein Mapping, dessen Ziel in Nexura gelöscht wurde, gilt als fehlend, der Datensatz wird neu angelegt.

### 5.4 Regeln

- Löschen von Inhalten erfolgt als Statuswechsel nach `trash`; endgültiges Löschen nur durch Admins.
- Medien werden weich gelöscht; solange `content_media` auf sie verweist, wird das Löschen abgelehnt.
- Geplante Veröffentlichung: Ein Scheduler setzt minütlich `scheduled` → `published`, wenn `published_at` erreicht ist.
- Parallele Bearbeitung wird über `version` erkannt; ein veralteter Stand wird mit 409 abgelehnt.

---

## 6. Zugriffskontrolle

### 6.1 Rollen (global)

| Rolle | Rechte |
|---|---|
| `admin` | alles, inkl. Benutzer, Gruppen, Einstellungen, Themes, Widgets/Bereiche, Plugins, `html`-Block |
| `editor` | alle Inhalte mit Sichtbarkeit `public` oder `members` lesen, schreiben, löschen und veröffentlichen; Medien, Taxonomien, Menüs, Kommentare verwalten. Für `restricted`-Inhalte nur über die ACL. |
| `author` | eigene Inhalte erstellen, bearbeiten, löschen und veröffentlichen; Medien hochladen |
| `contributor` | eigene Inhalte erstellen und bearbeiten, nur zur Prüfung einreichen (`pending`); löschen nur, solange nicht veröffentlicht |
| `member` | kein Zugang zum Admin; liest `members`-Inhalte und `restricted`-Inhalte mit Leserecht; darf kommentieren; eigenes Konto verwalten |

*Präzisiert in M4.2 (Medien), geändert nach M8 (#69):* Die Mediathek sehen alle ab `contributor`: öffentliche Medien, eigene geschützte und geschützte aus Inhalten, die sie live lesen oder bearbeiten dürfen; `admin` und `editor` sehen alle. Hochladen ab `author`. Alternativtext, Bildunterschrift und Sichtbarkeit ändern `admin` und `editor` bei allen Medien, `author` bei eigenen. Löschen nur `admin` und `editor`.

### 6.2 Sichtbarkeit und ACL

Jeder Inhalt hat eine Sichtbarkeit:

- `public`: für alle lesbar, auch ohne Anmeldung.
- `members`: für alle angemeldeten Benutzer lesbar. *Ergänzt nach M8 (#69):* Standard für neue Inhalte; `nexura.content.default-visibility=public` stellt auf öffentlich um.
- `restricted`: nur für Admins, den Eigentümer und die in `content_acl` eingetragenen Benutzer und Gruppen.

Über `content_acl` wird je Benutzer oder Gruppe eine Rechtestufe vergeben: `read` < `write` < `delete`. Jede Stufe schließt die niedrigeren ein; „Schreiben ohne Lesen“ gibt es nicht. Das gilt für alle Sichtbarkeitsstufen: Auch bei öffentlichen Beiträgen kann man so z. B. einer Gruppe Schreibrechte geben.

**Auswertung (in dieser Reihenfolge):**
1. `admin` darf alles.
2. Der Eigentümer (`author_id`) darf seinen Inhalt lesen, schreiben und löschen, im Rahmen seiner Rolle (Contributor: siehe 6.1).
3. `editor` hat volle Rechte auf `public`- und `members`-Inhalte.
4. ACL-Einträge des Benutzers und aller seiner Gruppen werden vereinigt; es gilt die höchste Stufe. Jeder Eintrag gewährt Lesen.
5. Lesen ohne ACL-Eintrag: `public` für alle, `members` für Angemeldete, `restricted` für niemanden sonst.
6. Alles andere ist verboten.

Die Stufen `write` und `delete` wirken nur für Benutzer mit mindestens der Rolle `contributor`; Mitglieder (`member`) werden bei der Auswertung auf Lesen gekappt (z. B. bei Gruppen mit Mitgliedern und Redakteuren oder nach einem Rollenwechsel). Direkte Einträge mit `write` oder `delete` für Benutzer mit Rolle `member` lehnt die API bereits bei der Vergabe ab.

**Schreiben und Rechteverwaltung** *(präzisiert in M3)*: Für Schreiben und Löschen gelten die Schritte 1 bis 4 mit der jeweiligen Stufe, nur für Rollen ab `contributor`. Ein Editor hat die Rechte, wenn die *effektive* Sichtbarkeit (nach Vererbung) `public` oder `members` ist. Contributor schreiben und löschen nur Inhalte im Status `draft` oder `pending`, auch über die ACL. Veröffentlichen und planen dürfen nur `admin`, `editor` und `author`, jeweils mit Schreibrecht. Sichtbarkeit, ACL, Vererbung und Elternseite ändern nur Admins und der Eigentümer; Editoren und ACL-Einträge können keine Rechte weitergeben. In der API ist ein Inhalt sichtbar, wenn er live und lesbar oder für den Benutzer bearbeitbar ist; fremde Entwürfe sieht also nur, wer sie bearbeiten darf.

**Vererbung bei Seiten:** Ist `acl_inherit` gesetzt, übernimmt eine Seite Sichtbarkeit und ACL ihrer Elternseite (rekursiv). Neu angelegte Unterseiten erben standardmäßig. So lassen sich ganze Bereiche (z. B. ein Mitgliederbereich) mit einer Einstellung schützen.

### 6.3 Durchsetzung

- Die Auswertung liegt in **einem** Service (`AccessControl`) in `core`. Er liefert sowohl Einzelentscheidungen (`canRead(user, content)`) als auch ein Prädikat für Datenbankabfragen, damit Listen, Paginierung und Zählungen korrekt bleiben.
- Gilt überall, wo Inhalte auftauchen: Einzelansicht, Archive, Startseite, Suche, Autorenseiten, Vor/Zurück-Links, Menüs, Kommentare, Term-Zähler, REST-Listen, Vorschau, Medien.
- **Feeds und Sitemap enthalten ausschließlich `public`-Inhalte.**
- Nicht berechtigter Zugriff auf `restricted`-Inhalte liefert 404 (keine Preisgabe der Existenz). `members`-Inhalte leiten nicht angemeldete Besucher zur Anmeldung weiter.
- Antworten mit nicht öffentlichen Inhalten oder für angemeldete Benutzer tragen `Cache-Control: private, no-store`, damit kein Proxy oder CDN sie zwischenspeichert.
- Für jede Rolle und jede Sichtbarkeitsstufe gibt es Tests (Berechtigungsmatrix), inklusive Listen- und Suchabfragen.

---

## 7. Inhaltsmodell und Rendering

### 7.1 Blocktypen (v1)

Der Inhalt eines Beitrags ist ein ProseMirror-JSON-Dokument. Unterstützte Knoten:

**Blöcke:** `paragraph`, `heading` (Ebene 2–6), `bulletList`, `orderedList`, `listItem`, `blockquote`, `codeBlock` (mit Sprache), `horizontalRule`, `image` (`mediaId`, `alt`, `caption`, `align`), `gallery` (Liste von `mediaId`, Spaltenzahl, `align`), *seit #71* `audio` (`mediaId`, `caption`) und `video` (`mediaId`, `caption`, `align`), `embed` (YouTube, Vimeo; Allowlist; *ergänzt in M7.3:* Diagramme von Datawrapper, `datawrapper.dwcdn.net`; optional `height` in Pixeln bei Inhaltsbreite und `title` für Screenreader), `table` (`align`), `columns` / `column` (2–3 Spalten, `align`), `callout` (Variante: info, warning, success), `button` (Text, URL, Variante), `html` (nur Rolle `admin`, wird sanitisiert).

**Ausrichtung (`align`):** `content` (Textbreite, Standard), `wide` (breiter als der Text), `full` (volle Bildschirmbreite). So nutzen Bilder, Galerien, Spalten und Tabellen große Bildschirme, während der Fließtext lesbar bleibt.

**Marks:** `bold`, `italic`, `underline`, `strike`, `code`, `link` (`href`, `target`), `highlight`, `subscript`, `superscript`.

### 7.2 Server-seitiges Rendering

- Ein Java-Renderer durchläuft das Dokument rekursiv. Jeder Blocktyp wird über ein Qute-Partial `blocks/<typ>.html` gerendert; das aktive Theme kann jedes Partial überschreiben.
- Der Renderer erzeugt stabile, dokumentierte CSS-Klassen (`nx-block`, `nx-block-image`, `nx-align-wide`, `nx-callout-warning` …), aber **keine `style`-Attribute** (CSP).
- Marks werden in Java gerendert. Alle Texte werden HTML-escaped; Link-URLs werden validiert (`http`, `https`, `mailto`, relative Pfade). Externe Links erhalten `rel="noopener noreferrer"`.
- Unbekannte Knotentypen werden übersprungen und geloggt.
- Beim Speichern wird das Dokument gegen ein Schema validiert (erlaubte Knoten, Attribute, Verschachtelung, Rolle für `html`). Ungültige Dokumente → 422.
- Embeds werden ohne Drittanbieter-Anfrage gerendert: ein neutraler Platzhalter mit Hinweis, erst nach Klick wird der Player geladen. Es werden keine Vorschaubilder vom Anbieter geladen. *Präzisiert nach M7.3:* Der Klick ist ein Link auf dieselbe Seite mit `?embeds=1`; dann rendert der Server die Player als iframes (ohne Autoplay). So funktioniert das auch in Themes ohne JavaScript; Themes mit Skript laden den Player stattdessen an Ort und Stelle. Die Seite mit `?embeds=1` ist im Render-Cache eine eigene Variante. *Ergänzt nach M7.4:* Der Platzhalter ist kompakt: ein Symbol mit Tooltip; der Hinweis auf die Datenübertragung steht im Tooltip und für Screenreader, sichtbar bleibt eine kurze Zeile „Inhalt von <Anbieter>“ mit einem Symbol-Link zum Anbieter.
- Bilder werden mit `srcset`/`sizes` aus den Bildvarianten gerendert, mit `width`/`height` und `loading="lazy"` (außer dem ersten Bild).
- **Keine eigene Adresse in der Datenbank** (*umgesetzt in M7.1*): Nexura speichert weder Host noch Schema der eigenen Website; absolute Adressen entstehen nur beim Ausliefern aus `nexura.site.base-url`, Medien und Menüeinträge auf Inhalte verweisen über IDs. Gibt jemand eine absolute `http(s)`-Adresse ein, deren Origin gleich `base-url` ist, wird sie beim Speichern auf den relativen Pfad (mit Query und Anker) gekürzt. Das gilt an einer zentralen Stelle für Link-Marks und Button-URLs im Inhalt, Menüeinträge vom Typ `url`, Weiterleitungsziele und `seo.canonical`; der Importer nutzt dieselbe Normalisierung (16.3). Ein Umzug auf eine andere Domain braucht so nur eine geänderte `base-url`. *Präzisiert in M7.1:* Als eigene Adresse gilt derselbe Host (Groß-/Kleinschreibung egal), mit `http` oder `https`, solange beide den Standard-Port nutzen, sonst mit demselben Port; Adressen mit Benutzerangabe (`user@host`) werden nicht gekürzt. Die zentrale Stelle ist `SiteUrls.relativize`.

### 7.3 Importierte Inhalte (Legacy-HTML)

- Der Importer füllt `body_legacy_html` mit sanitisiertem HTML, `body` bleibt leer.
- Das öffentliche Rendering gibt `body_legacy_html` aus, nachdem es beim Speichern und zusätzlich beim Rendern sanitisiert wurde.
- Öffnet ein Redakteur einen solchen Beitrag im Editor, übersetzt Tiptap das HTML in seine Struktur. Beim Speichern wird `body` gesetzt und `body_legacy_html` geleert.

*Entschieden in M7.3:* Der Importer wandelt Inhalte direkt in ein Dokument (`body`) um (16.3); Bilder bekommen so `srcset`, `content_media` entsteht aus dem Dokument, und der Editor bearbeitet sie sofort. `body_legacy_html` füllt er nur noch als Rückfall, wenn das erzeugte Dokument das Schema verletzt (der Bericht nennt das). Für solche Inhalte gilt der Abschnitt oben weiter.

---

## 8. Öffentliche Website

### 8.1 Routen

| Pfad | Inhalt |
|---|---|
| `/` | Startseite. Nicht angemeldete Besucher sehen `reading.front_page_public` (Beitragsliste, Widgets im Bereich `front-page` oder statische Seite). Angemeldete Benutzer sehen `reading.front_page_members`, falls gesetzt, sonst ebenfalls die öffentliche Startseite. |
| Beitrag | gemäß `permalink.post_pattern`: `/{slug}`, `/{yyyy}/{mm}/{slug}` oder `/blog/{slug}` |
| `/{pfad}` | Seiten, hierarchisch (`/ueber-uns/team`) |
| `/category/{slug}`, `/tag/{slug}` | Archive je Kategorie / Schlagwort |
| `/author/{slug}` | Autorenarchiv |
| `/search?q=` | Volltextsuche (PostgreSQL `tsvector`, Sprache aus `site.locale`), nur lesbare Inhalte |
| `/login`, `/logout` | Anmeldung (vom Theme gestaltet), inkl. 2FA-Schritt |
| `/account` | eigenes Konto: E-Mail-Adresse, Passwort, 2FA, aktive Sitzungen; `/account/email/{token}` bestätigt eine neue Adresse |
| `/password-reset`, `/invite/{token}` | Passwort zurücksetzen, Einladung annehmen |
| `/feed` | RSS 2.0 der neuesten öffentlichen Beiträge; zusätzlich `/category/{slug}/feed` |
| `/sitemap.xml`, `/robots.txt`, `/.well-known/security.txt` | automatisch erzeugt |
| `/favicon.ico`, `/apple-touch-icon.png`, `/apple-touch-icon-precomposed.png` | Website-Symbol (Abschnitt 15, Design), mit dem Medientyp des Bildes; 404 ohne Symbol |
| `/media/{publicId}/{variante}` | Medienauslieferung (siehe 11) |
| `/theme-assets/{theme}/{version}/…` | statische Theme-Dateien, lange Cache-Dauer |
| `/preview/{token}` | Vorschau unveröffentlichter Inhalte, Token kurzlebig und an den Benutzer gebunden |

Vor dem Routing wird die Tabelle `redirect` geprüft. *Ergänzt nach M8 (#70):* Führt eine Weiterleitung zu einem Inhalt, entscheidet der Betrachter wie beim Inhalt selbst (6.3): Wer ihn lesen darf, kommt zur aktuellen Adresse. Gäste werden bei `members` zur Anmeldung geleitet und danach zurück zur alten Adresse; die neue erfahren sie nicht. Sonst (nicht lesbar, nicht live, gelöscht) ist es, als gäbe es keine Weiterleitung (dieselbe 404). Ist die aktuelle Adresse selbst Quelle einer Weiterleitung, wird nicht weitergeleitet (keine Schleifen). `hits` zählt nur gefolgte Weiterleitungen. Archive sind paginiert (`/page/{n}`).

*Präzisiert in M3.6:* Das Vorschau-Token stellt `POST /api/v1/contents/{id}/preview-token` aus, nur mit Schreibrecht am Inhalt. Es gilt 30 Minuten und lässt sich in dieser Zeit neu laden; ein neues Token für denselben Inhalt ersetzt das offene. `/preview/{token}` zeigt den Inhalt nur in der Sitzung des Benutzers, für den das Token ausgestellt wurde, und nur solange dieser ihn bearbeiten darf; sonst antwortet die Seite mit 404 wie bei einem fehlenden Inhalt, auch Gästen. Die Vorschau zeigt Titel, Auszug und Text aus dem eigenen Autosave (sonst den gespeicherten Stand) und alle anderen Angaben wie gespeichert. Unveröffentlichte Beiträge erhalten Datum und Permalink, als würden sie jetzt veröffentlicht. Die Antwort ist `private, no-store`, nicht indexierbar (`X-Robots-Tag`, `noindex`) und sendet keinen Referer. Templates erhalten `preview` (wahr).

*Präzisiert in M5.2:* Die Suche umfasst live Beiträge und Seiten, die der Betrachter lesen darf (Bedingung in der Abfrage). Durchsucht werden Titel, Auszug, Textknoten, Button-Texte und Bildunterschriften sowie importiertes HTML (ohne Tags), keine Attribute wie URLs. Sortiert wird nach Relevanz mit der Gewichtung Titel > Auszug > Text, bei Gleichstand neuere zuerst; Seitengröße wie `reading.posts_per_page`, weitere Seiten über `?page=n`. Jeder Treffer zeigt einen Ausschnitt mit markierten Suchbegriffen (`ts_headline`), der als reiner Text an das Template geht. Eingaben werden auf 200 Zeichen gekürzt und mit `websearch_to_tsquery` ausgewertet (Anführungszeichen, `or`, `-`). Die Vektoren stehen in `content_search` (GIN-Index) und werden per Trigger beim Speichern aktualisiert. Die Textsuch-Konfiguration ergibt sich aus der Sprache von `site.locale` (z. B. `german`, ohne passende Konfiguration `simple`); ändert sie sich, baut die Anwendung den Index beim Start neu auf. Suchseiten sind nicht indexierbar (`X-Robots-Tag: noindex`, unabhängig vom Theme).

*Präzisiert in M5.3:* Feeds und Sitemap werden immer für einen anonymen Besucher erzeugt, also nur aus öffentlichen live Inhalten (Bedingung in der Abfrage), und sind für alle Besucher gleich. `/feed` und `/category/{slug}/feed` (RSS 2.0, keine Feeds für Schlagwörter und Autoren) enthalten die neuesten `reading.posts_per_page` Beiträge mit Titel, Adresse, Datum, Autor, Kategorien und dem Auszug (Meta-Description, sonst Anfang des Textes), keinen vollständigen Text; eine unbekannte Kategorie gibt 404, eine leere einen leeren Feed. Feeds senden `X-Robots-Tag: noindex`. `/sitemap.xml` ist eine Datei mit höchstens 50.000 Adressen: Startseite, Beiträge und Seiten (ohne `noindex`, ohne Canonical auf eine andere Adresse, ohne die Seite, die als Startseite dient) mit `lastmod` aus `updated_at`, dazu Kategorie-, Schlagwort- und Autorenarchive mit mindestens einem öffentlichen Beitrag. `/robots.txt` ist fest: `Disallow` für `/admin`, `/api`, `/search`, `/preview`, `/account`, `/login`, `/logout`, `/password-reset` und `/invite`, dazu der Verweis auf die Sitemap. `/.well-known/security.txt` (RFC 9116) entsteht aus `nexura.security-txt.*` (Kontakte als `mailto:`/`https:`, optional `Policy`, `Preferred-Languages`); `Expires` liegt 180 Tage in der Zukunft (einstellbar, höchstens 365) und `Canonical` ist die eigene Adresse. Ohne Kontakt gibt es die Datei nicht (404). Für anonyme Anfragen werden alle vier Dateien öffentlich mit `ETag` gecacht, für Angemeldete gilt wie überall `private, no-store` (6.3). Absolute Adressen entstehen aus `nexura.site.base-url`.

### 8.2 Template-Hierarchie

Das erste vorhandene Template gewinnt:

- Beitrag: `single-layout-{layout}` → `single-post-{slug}` → `single-post` → `single` → `index`
- Seite: `page-layout-{layout}` → `page-{slug}` → `page` → `index`
- Kategorie: `category-{slug}` → `category` → `archive` → `index`
- Schlagwort: `tag-{slug}` → `tag` → `archive` → `index`
- Autor: `author` → `archive` → `index`
- Startseite (öffentlich): `front-page` → `home` → `index`; Startseite (Mitglieder): `front-page-members` → `front-page` → `home` → `index`
- Suche: `search` → `index`
- Konto: `login`, `account`, `password-reset` (Fallback im Standard-Theme)
- Fehler: `404`, `error`

`{layout}` ist die im Inhalt gewählte Layout-Variante (siehe 10.6). Bietet das aktive Theme diese Variante nicht an (z. B. nach einem Theme-Wechsel), wird sie ignoriert.

### 8.3 SEO und Caching

- `<title>`, Meta-Description, Canonical, OpenGraph und Twitter-Card aus `content.seo` mit sinnvollen Fallbacks. Nicht öffentliche Inhalte erhalten `noindex`.
- Öffentliche Seiten für nicht angemeldete Besucher: kurze Browser-Cache-Dauer, längere für geteilte Caches (`s-maxage`), `ETag`. Werte konfigurierbar.
- Alles andere: `Cache-Control: private, no-store` (siehe 6.3).
- *Präzisiert in M5.3:* Jede Seite erhält im Template das Objekt `seo`: Beiträge und Seiten aus `content.seo` (Titel, Beschreibung, Canonical, `noindex`), die Startseite mit Titel und Untertitel der Website, Archive mit Name und Beschreibung, Suche, Fehler- und Konto-Seiten mit `noindex` und ohne Canonical. Canonical und `og:url` sind absolut; die als Startseite gewählte Seite hat `/` als Canonical. Dazu `og:type`, `og:title`, `og:description`, `og:site_name`, `og:locale`, bei Beiträgen `article:published_time` und `article:modified_time`. `og:image` (mit Breite, Höhe, Alternativtext) und `twitter:card=summary_large_image` gibt es nur für ein öffentliches Beitragsbild an einem öffentlichen Inhalt, sonst `summary`. Das Layout verweist mit `<link rel="alternate">` auf den Feed der Website und im Kategorie-Archiv auf den der Kategorie. Kein JSON-LD (kein inline `<script>`, siehe 2.2), kein Standard-Vorschaubild; die Standard-Beschreibung ist `site.tagline`.
- Ein serverseitiger Render-Cache gilt nur für öffentliche Inhalte und anonyme Anfragen und wird beim Speichern bzw. Veröffentlichen gezielt invalidiert.
- *Präzisiert in M5.4:* Der Render-Cache liegt im Speicher der Anwendung. Er hält für nicht angemeldete Besucher Seiten mit Status 200, die nur öffentliche Inhalte zeigen (Einzelansichten, Startseite, Archive mit allen Seiten), sowie Feeds, Sitemap, `robots.txt` und `security.txt` (für alle Besucher gleich, die Header richten sich weiter nach dem Anmeldestatus). Nie im Cache: Suche, Vorschau, Konto-Seiten, Weiterleitungen, 404- und Fehlerseiten, damit beliebige Adressen ihn nicht füllen. Jede Änderung mit Wirkung auf die öffentliche Website (Inhalte einschließlich geplanter Veröffentlichung, Kategorien und Schlagwörter, Menüs, Medien, Benutzer, aktives Theme) leert nach dem Commit den **ganzen** Cache; eine Seite, deren Rendern eine solche Änderung überschneidet, wird verworfen. Fast jede Änderung betrifft ohnehin Startseite, Archive, Widgets oder Menüs, eine Abhängigkeitsverfolgung je Seite lohnt deshalb nicht. Einträge sind nach Anzahl, Größe und Lebensdauer begrenzt (`nexura.site.cache.render.*`); die Lebensdauer begrenzt nur Änderungen außerhalb der Anwendung (Importer, SQL). Im Theme-Entwicklungsmodus ist der Cache aus. Mit mehreren Instanzen leert jede nur ihren eigenen Cache.

---

## 9. Kommentare

Die Kommentarfunktion ist ein mitgeliefertes, standardmäßig aktives Plugin `comments` (Abschnitt 12). Sie ist zugleich das Referenz-Plugin für die Plugin-Schnittstellen. Tabelle, REST-Endpunkte, Einstellungen (`comments.*` als Plugin-Einstellungen), Partials und Admin-Oberfläche gehören zum Plugin. Ist es deaktiviert, werden keine Kommentare angezeigt oder angenommen; Inhalte bleiben unverändert.

*Geändert in M6.3:* Anonyme Kommentare und Turnstile gibt es in v1 nicht (siehe 20).

- Kommentare sind erlaubt; global (`comments.enabled`) und pro Inhalt (`comments_enabled`) abschaltbar. Abgeschaltet heißt: kein Formular, keine neuen Kommentare; freigegebene Kommentare bleiben sichtbar.
- Kommentieren dürfen nur **angemeldete** Benutzer (jede Rolle, auch `member`), die den Inhalt lesen dürfen, und nur bei live Inhalten; das Plugin prüft das über den berechtigungsprüfenden Content-Service. Gäste sehen die freigegebenen Kommentare und einen Link zur Anmeldung.
- Neue Kommentare sind `pending`. Kommentare von Admins und Editoren sind sofort freigegeben, die aller anderen per Einstellung `comments.autoApprove` (Standard: nein). Wer kommentiert hat, sieht die eigenen wartenden Kommentare mit dem Hinweis „Wartet auf Freigabe“; andere sehen sie nicht.
- Spam-Schutz: Rate-Limit pro Benutzer und pro IP-Hash (Standard: 10 bzw. 30 je Stunde), Mindestzeit zwischen Seitenaufruf und Absenden (signierter Zeitstempel im Formular, Standard: 3 s, höchstens 12 h alt), Honeypot-Feld, maximale Länge (Standard: 5000 Zeichen), maximale Anzahl Links (Standard: 2). Ein ausgefülltes Honeypot-Feld und die erste Überschreitung eines Rate-Limits stehen im Auditlog.
- Kommentare sind Plaintext (Zeilenumbrüche normalisiert, Steuer- und Bidi-Steuerzeichen entfernt); beim Rendern werden `http(s)`-URLs verlinkt mit `rel="nofollow ugc noopener"`. Kein HTML, kein Markdown.
- Antworten bis zu einer konfigurierbaren Tiefe (`comments.maxDepth`, Standard: 3 Ebenen einschließlich des ersten Kommentars). Geantwortet werden kann nur auf freigegebene Kommentare desselben Inhalts; Antworten unter nicht sichtbaren Kommentaren werden nicht angezeigt.
- Das Formular ist ein normales HTML-Formular ohne JavaScript (`POST /api/v1/plugins/comments/comments` mit CSRF-Feld, siehe 12); die Antwort leitet mit 303 zurück zur Seite, der Hinweis erscheint einmal beim nächsten Aufruf. Ist die Sitzung abgelaufen, führt das Absenden zur Anmeldung (der Text geht verloren). In der Vorschau gibt es keine Kommentare.
- Moderation im Admin (freigeben, Spam, Papierkorb) für Editoren und Admins sowie für Autoren bei eigenen Beiträgen.
- Optional E-Mail-Benachrichtigung an Moderatoren bei neuen Kommentaren.

*Präzisiert in M6.4:*
- **Moderation** auf der Admin-Seite *Kommentare* des Plugins. Admins und Editoren moderieren die Kommentare zu allen Inhalten, die sie im Admin sehen (live und lesbar oder bearbeitbar, wie die Inhaltsliste), Autoren die zu ihren eigenen Inhalten; Mitwirkende und Mitglieder gar nicht (403). Kommentare außerhalb des eigenen Bereichs sind wie fehlende (404). Jeder Status lässt sich in jeden anderen ändern; `moderated_by` und `moderated_at` halten fest, wer zuletzt geändert hat. Ein Statuswechsel braucht kein `If-Match`, der letzte gilt. Ändert sich, ob ein Kommentar freigegeben ist, leert sich der Render-Cache.
- **Endgültig löschen** dürfen nur Admins und Editoren, und nur Kommentare im Status `spam` oder `trash` (sonst 409); Antworten werden mitgelöscht. Löschungen und Spam-Markierungen stehen im Auditlog (Typ `plugin`, Ereignisse `comment_deleted` und `comment_spam`, ohne Text).
- **Benachrichtigung** über die Einstellung `comments.notify` (Standard: aus): Bei jedem wartenden Kommentar geht eine Klartext-Mail an aktive Admins, an Editoren, die den Inhalt im Admin sehen, und an den Autor des Inhalts, wenn er die Rolle `author` hat; nicht an den Verfasser des Kommentars. Die Mail nennt Inhalt und Verfasser und verlinkt die Moderation, enthält aber nie den Kommentartext. Die Rate-Limits begrenzen die Zahl der Mails.

---

## 10. Themes und Gestaltung

### 10.1 Gestaltungsgrundsätze

- **Mobile-first:** Basisstile für kleine Bildschirme, Erweiterungen über Breakpoints nach oben. Komponenten nutzen wo sinnvoll Container Queries.
- **Große Bildschirme nutzen:** Fließtext bleibt in lesbarer Breite (ca. 65–75 Zeichen); der Platz wird über Layout genutzt (Seitenleisten, mehrspaltige Archive, Blöcke mit `align: wide` und `full`).
- Fließende Typografie (`clamp()`), helles und dunkles Farbschema über `prefers-color-scheme`, umschaltbar per Schalter im Kopf (Themes mit JavaScript; Wahl im `localStorage`), Berücksichtigung von `prefers-reduced-motion`.
- Barrierefreiheit nach WCAG 2.2 AA (Kontraste, Fokus sichtbar, Skip-Link, semantisches HTML, Tastaturbedienung).
- Kein JavaScript für die Grundfunktion der öffentlichen Seite; JavaScript nur zur Verbesserung (z. B. Embed-Klick, Menü-Toggle) und ausschließlich als externe Datei. *Präzisiert nach M7.3:* Das gilt für alle Themes (progressive Verbesserung): Skripte nur als Dateien unter `assets/`, keine Inline-Skripte, keine Skripte von Dritten. Embeds laden ohne Skript über `?embeds=1` (7.2); mit Skript an Ort und Stelle, und Datawrapper-Diagramme passen ihre Höhe an (Nachricht `datawrapper-height`, nur vom Origin `https://datawrapper.dwcdn.net` angenommen, Höhe per CSSOM). Das Beispiel-Theme `magazin` hat dafür ein kleines Skript, `plain` bleibt ohne JavaScript.

### 10.2 Standard-Theme und Tailwind

- Das Standard-Theme wird mit **Tailwind CSS 4** gebaut. Die Standalone-CLI läuft im Maven-Build; das erzeugte, minifizierte CSS bekommt einen Inhalts-Hash im Dateinamen.
- Design-Tokens aus `theme.json` werden als CSS Custom Properties bereitgestellt und in Tailwinds `@theme` verwendet.
- Artikeltexte nutzen das Typography-Plugin (`prose`) mit Anpassungen für die `nx-*`-Blockklassen.
- **Nexura selbst hängt nicht von Tailwind ab.** Andere Themes können beliebiges CSS verwenden, müssen es aber fertig gebaut mitbringen.

### 10.3 Aufbau eines Themes

```
themes/<name>/
├── theme.json            # Metadaten, Design-Tokens, Menü-Orte, Bereiche, Layout-Varianten, Widget-Voreinstellungen, Einstellungs-Schema
├── templates/            # index.html, single.html, page.html, archive.html, single-layout-wide-hero.html, login.html, 404.html …
├── partials/             # header.html, footer.html, pagination.html …
├── blocks/               # optionale Überschreibungen der Block-Partials
├── widgets/              # optionale Überschreibungen der Widget-Partials
└── assets/               # fertig gebautes CSS, Schriften, Bilder, optionales JS
```

**`theme.json` (Beispiel):**

```json
{
  "name": "default",
  "title": "Nexura Default",
  "version": "1.0.0",
  "menuLocations": { "primary": "Hauptmenü", "footer": "Fußzeile" },
  "regions": {
    "header": "Kopfzeile",
    "sidebar": "Seitenleiste",
    "footer": "Fußzeile",
    "front-page": "Startseite",
    "front-page-members": "Startseite (Mitglieder)"
  },
  "layouts": {
    "post": { "wide-hero": "Großes Titelbild", "no-sidebar": "Ohne Seitenleiste" },
    "page": { "landing": "Landingpage (volle Breite)" }
  },
  "defaultWidgets": {
    "header": [
      { "type": "site-branding" },
      { "type": "menu", "settings": { "location": "primary" } }
    ],
    "sidebar": [
      { "type": "search" },
      { "type": "recent-posts", "settings": { "count": 5, "style": "list" } },
      { "type": "categories" }
    ],
    "footer": [{ "type": "menu", "settings": { "location": "footer" } }],
    "front-page": [
      { "type": "featured-post" },
      { "type": "recent-posts", "settings": { "count": 9, "style": "cards" } }
    ]
  },
  "tokens": {
    "color": { "primary": "#1d4ed8", "text": "#111827", "background": "#ffffff" },
    "font": { "body": "system-ui, sans-serif", "heading": "Georgia, serif" }
  },
  "settings": {
    "type": "object",
    "properties": {
      "showAuthorBox": { "type": "boolean", "default": true, "title": "Autorenbox anzeigen" }
    }
  }
}
```

### 10.4 Laden und Ausliefern

- Das Standard-Theme liegt im Classpath der App.
- Weitere Themes liegen in einem gemounteten Verzeichnis (`/data/themes`, für die App schreibgeschützt eingebunden) und werden über einen eigenen Qute-Template-Locator geladen. Themes enthalten keinen Java-Code.
- Theme-Einstellungen werden im Admin aus dem JSON-Schema als Formular erzeugt.
- Mit `nexura.themes.dev-mode=true` werden Templates bei jeder Anfrage neu geladen (nur für die Theme-Entwicklung, in Produktion nicht erlaubt).
- Fonts werden lokal aus den Theme-Assets geladen, nicht von Drittanbietern.
- *Präzisiert in M6.2:* Das Verzeichnis ist über `nexura.themes.dir` einstellbar; jedes Unterverzeichnis mit gültigem Namen und `theme.json` ist ein Theme, eingebaute Themes haben bei gleichem Namen Vorrang, `active` ist reserviert. Gelesen werden nur reguläre Dateien innerhalb des Theme-Verzeichnisses (keine Symlinks nach außen), mit Größengrenzen. Aktivieren dürfen nur Admins mit frischer Re-Authentifizierung; Einstellungen ändern nur Admins (Tabelle `theme`, je Theme, mit `If-Match`). Beides steht im Auditlog. Ist das aktive Theme beim Start fehlerhaft, startet die Anwendung nicht; fehlt es, gilt das Standard-Theme mit Warnung. Das Beispiel-Theme ohne Tailwind liegt in `examples/themes/plain`.

### 10.5 Template-Datenvertrag

Jedes Template erhält dokumentierte Objekte, u. a. `site`, `theme` (Tokens, Einstellungen), `menus` (nach Ort, bereits nach Berechtigung gefiltert), `regions` (je Bereich: ist er belegt?), `layout` (aktive Layout-Variante oder leer), `request`, `viewer` (angemeldet ja/nein, Anzeigename, Rolle – keine sensiblen Daten), sowie je nach Seitentyp `content`, `posts` (mit `pagination`), `term`, `author`, `query`, `comments`. Diese Objekte sind Java-Records mit `@TemplateData` und werden in `docs/themes.md` beschrieben. Templates greifen nie direkt auf Entities zu. *Präzisiert in M4.3:* `content.featuredImage` und die Bilder in `image`- und `gallery`-Blöcken sind Bild-Objekte (`src`, `srcset`, `width`, `height`, `alt`). *Präzisiert in M5.3:* Jede Seite erhält `seo` (siehe 8.3); `site` nennt zusätzlich `ogLocale` und `feedUrl`, `term` bei Kategorien `feedUrl`. *Ergänzt vor M8:* `content` und die Einträge von `posts` enthalten `format` (`code`, `label`, leer ohne Format, siehe 5.2). Autoren (`content.author`, `posts.items[].author`, `author` im Archiv) enthalten `photo` (Bild-Objekt des öffentlichen Autorenfotos, sonst leer, siehe 5.1). *Ergänzt am 04.12.2026 (#101):* Bild-Objekte enthalten `altAi` (boolean): Der Alternativtext ist ein unveränderter KI-Vorschlag. Hat ein Bild-Block einen eigenen Alternativtext, ist `altAi` falsch. Die Darstellung übernimmt das Theme; das Partial `partials/alt-ai.html` (überschreibbar) zeigt ein kleines Symbol mit Tooltip und Text für Screenreader, die Blöcke `image` und `gallery` binden es ein.

Widget-Partials erhalten `widget` (Typ, ID, validierte Einstellungen) und das Datenobjekt ihres Widget-Typs (z. B. `posts` bei `recent-posts`), dazu `site`, `theme` und `viewer`.

### 10.6 Bereiche, Widgets und Layout-Varianten

**Grundidee:** Das Theme bestimmt die Struktur und das HTML. Anpassbar ist, *welche* Widgets in *welchem* Bereich in *welcher* Reihenfolge erscheinen, und welche vom Theme angebotene Layout-Variante ein Inhalt nutzt. Es gibt keinen freien Seitenaufbau, keine frei wählbaren Spalten und kein CSS pro Widget.

**Bereiche (`regions`):**
- Das Theme deklariert seine Bereiche in `theme.json` (analog zu `menuLocations`) und rendert sie im Template mit `{#region 'sidebar' /}`. Ein leerer Bereich gibt nichts aus; mit `regions.sidebar` kann das Template prüfen, ob er belegt ist (z. B. um auf eine einspaltige Darstellung umzuschalten).
- Die Spaltenstruktur (z. B. wo die Seitenleiste auf welcher Bildschirmbreite steht) legt allein das Theme fest.

**Widget-Typen:**
- Ein Widget-Typ besteht aus einer Java-Klasse in `core` (bzw. in einem Plugin), die die Daten liefert, einem Qute-Partial `widgets/<typ>.html`, das das Theme überschreiben kann, und einem JSON-Schema für die Einstellungen.
- Einstellungen werden serverseitig gegen das Schema validiert (ungültig → 422 bzw. Startfehler bei fehlerhaften Theme-Voreinstellungen). Darstellungsoptionen sind Auswahlfelder (z. B. `style`: `list` | `cards` | `hero`), die auf Theme-Klassen abgebildet werden. Freie Farben, Maße oder CSS gibt es nicht; es entstehen keine `style`-Attribute (CSP).
- Widget-Typen in v1: `site-branding` (Logo, Titel, Untertitel), `menu` (Menü-Ort), `search`, `recent-posts` (Anzahl, Kategorie/Schlagwort, Darstellung), `featured-post` (neuester bzw. gewählter Beitrag als Aufmacher), `categories`, `tags`.
- *Präzisiert vor M8 (Nachrichtenportale):* Die Darstellungen `list` | `cards` | `hero` von `recent-posts` kann jedes Theme; weitere deklariert ein Theme in `theme.json` unter `widgetStyles` (z. B. `{"recent-posts": ["focus", "headlines"]}`) und setzt sie in seinem eigenen Partial um. Ein Stil, der weder eingebaut noch deklariert ist, ist ein Startfehler. `recent-posts` kann mit `moreLink` Überschrift und einen „Mehr“-Link auf das Archiv der gewählten Kategorie bzw. des Schlagworts setzen (`widget.moreUrl`). Mit `unique` zeigen `recent-posts` und `featured-post` keine Beiträge, die ein anderes Widget mit `unique` auf derselben Seite schon zeigt; es zählt die Reihenfolge, in der die Templates die Bereiche auswerten (Lesereihenfolge). Widgets ohne `unique` (z. B. Laufband, Seitenleiste) bleiben davon unberührt.
- *Ergänzt am 13.12.2026 (nexura-themes#13):* `recent-posts` und `featured-post` filtern zusätzlich nach `format` (ein oder mehrere Codes aus 5.2, durch Komma getrennt) und `maxAgeHours` (Höchstalter in Stunden), z. B. für einen Meinungsblock oder einen Eil-Banner, der von selbst verschwindet; der Render-Cache verzögert das höchstens um seine Lebensdauer. Mit `settingsFrom` übernimmt eine Widget-Instanz in `theme.json` einzelne Werte (Überschrift, Beitrag, Kategorie, Schlagwort) aus den Theme-Einstellungen, sodass Admins z. B. den Aufmacher unter „Design“ wählen. Leere Werte lassen die Voreinstellung stehen; führen die Werte zu keinem lesbaren Beitrag, gilt ebenfalls die Voreinstellung.
- *Präzisiert vor M8 (Schlagwort-Wolke):* `categories` und `tags` können statt aller Begriffe eine gewichtete Auswahl zeigen: Jeder lesbare Live-Beitrag der letzten `days` Tage zählt `0,5^(Alter / halfLife)`; `limit` behält die schwersten, `order` sortiert nach Name oder Gewicht, `style` `cloud` zeigt sie in fünf Größenstufen (CSS-Klassen, logarithmisch). Ältere Begriffe rücken so nach hinten und fallen nach dem Zeitfenster heraus. Ohne diese Einstellungen bleibt es bei allen Begriffen nach Namen.
- *Präzisiert vor M8 (Social Media):* Social-Media-Links sind ein gewöhnliches Menü am Menü-Ort `social`, den die mitgelieferten Themes anbieten. Das eingebaute Partial `partials/social-links` zeigt die Einträge als Symbole; welches Symbol, ergibt sich allein aus der Adresse (`MenuItemView.icon`: bekannte Netzwerke nach Host, Mastodon auch nach Profilpfad `/@name`, der eigene Feed als RSS, sonst ein allgemeines Link-Symbol). Es gibt kein eigenes Plugin und keine Theme-Einstellung dafür; Adressen prüft wie bei allen Menüs die Allowlist aus 7.2.
- Jede Widget-Instanz hat eine Anzeigebedingung: `all` | `guests` | `members`.
- Widgets mit Inhalten laden diese ausschließlich über die berechtigungsprüfenden Services (siehe 6.3). Sie zeigen also nie Inhalte, die der Betrachter nicht lesen darf. Der Render-Cache (8.3) berücksichtigt Widgets; Änderungen an Inhalten invalidieren auch betroffene Widget-Ausgaben. *Präzisiert in M5.4:* Widgets werden mit der Seite gecacht und mit ihr geleert.

**Layout-Varianten (`layouts`):**
- Das Theme bietet je Inhaltstyp benannte Varianten an (z. B. „Großes Titelbild“, „Ohne Seitenleiste“) und liefert dafür Templates `single-layout-<name>.html` bzw. `page-layout-<name>.html` (siehe 8.2).
- Im Editor wählt man die Variante pro Beitrag oder Seite; gespeichert wird sie in `content.layout`. Ohne Auswahl gilt das Standard-Template.

**v1 – Widgets aus den Theme-Voreinstellungen:**
- Die Belegung der Bereiche kommt aus `defaultWidgets` in `theme.json`. Kopf- und Fußzeile, Seitenleiste und Startseite des Standard-Themes sind von Anfang an so aufgebaut.
- Einstellungen der Widgets lassen sich in v1 nur über das Theme ändern, einzelne Werte über Theme-Einstellungen (`settingsFrom`).

**Ausbaustufe – Layout-Editor im Admin (siehe 20):**
- Tabelle `widget_instance`: `id`, `theme`, `region`, `position`, `type`, `settings` (`jsonb`), `display` (`all` | `guests` | `members`), `state` (`draft` | `published`), `updated_by`, `updated_at`. Die Belegung gilt je Theme; ist für ein Theme nichts gespeichert, gelten seine `defaultWidgets`.
- Admin-Bereich **Design → Bereiche:** Widgets per Drag & Drop zwischen Bereichen verschieben und sortieren, Einstellungsformulare aus dem JSON-Schema erzeugt (wie Theme-Einstellungen). Änderungen bleiben Entwurf, bis sie veröffentlicht werden; die Vorschau zeigt die echte, serverseitig gerenderte Seite mit der Entwurfsbelegung in einem iframe (über ein Vorschau-Token wie bei Inhalten).
- Nur Rolle `admin`. Das Veröffentlichen einer Belegung wird im Auditlog festgehalten.
- Weitere Widget-Typen dann: `text` (Editor-Dokument, gleicher Renderer und gleiche Schema-Validierung wie Beiträge), `html` (nur Admin, sanitisiert), `page-content` (Inhalt einer gewählten Seite).
- Optional: Standard-Layout-Variante je Kategorie.

**Bewusst ausgeschlossen:** Qute-Templates werden nie im Admin bearbeitet oder in der Datenbank gespeichert. Templates können Methoden aufrufen; bearbeitbare Templates wären eine Server-Side-Template-Injection-Lücke. Templates bleiben Dateien im Theme.

---

## 11. Medien

- Speicherung im privaten Bucket unter `media/{uuid}/original.{ext}`; ausgeliefert ausschließlich über die App.
- Upload über die App (Multipart), maximale Dateigröße konfigurierbar.
- **Prüfung beim Upload:**
  - MIME-Typ anhand der Dateisignatur, Allowlist: JPEG, PNG, GIF, WebP, PDF, *seit #71* MP3, M4A, MP4 und WebM (Präzisierung unten). **SVG ist in v1 nicht erlaubt.**
  - Maximale Pixelzahl (Schutz vor Dekompressionsbomben), Bildverarbeitung in einem begrenzten Thread-Pool.
  - Bilder werden neu kodiert (entfernt eingebettete Nutzlasten und EXIF-Metadaten, wendet Ausrichtung an).
  - SHA-256 berechnen, Duplikate erkennen.
- **Sichtbarkeit:** `public` oder `protected`. Medien, die im Editor eines `members`- oder `restricted`-Inhalts hochgeladen werden, sind standardmäßig `protected`. Geschützte Medien werden nur ausgeliefert, wenn der Betrachter mindestens einen verweisenden Inhalt (`content_media`) lesen darf oder Admin/Editor ist; Antworten mit `Cache-Control: private, no-store`.
- **Bildvarianten** bei Bedarf: `/media/{publicId}/w{breite}.{format}`. Erlaubte Breiten aus einer festen Liste (z. B. 320, 640, 960, 1280, 1920). Erzeugte Varianten werden im Bucket abgelegt; öffentliche Varianten mit `Cache-Control: public, max-age=31536000, immutable`.
- PDFs werden mit `Content-Disposition: attachment` und `Content-Security-Policy: sandbox` ausgeliefert.
- *Präzisiert in M4.2:*
  - **Bildverarbeitung** mit der libvips-CLI als Kindprozess (siehe 22.1): Ein- und Ausgabe über Pipes, `ulimit -v` (Standard 512 MiB), Abbruch nach 30 s, unsichere Loader gesperrt (`VIPS_BLOCK_UNTRUSTED`), höchstens `nexura.media.workers` Aufrufe gleichzeitig (Standard 1). Vor dem Dekodieren muss der Loader zur Signatur passen; Pixelgrenze 25 MP, für WebP 12 MP (der WebP-Codec hält das ganze Bild im Speicher). Neu kodiert wird im eigenen Format (JPEG und WebP Q90, PNG und GIF verlustfrei): Orientierung angewendet, nach sRGB umgerechnet, ohne Metadaten und Farbprofil. Von animierten GIFs bleibt nur das erste Bild. Höchstens 10 MiB je Upload.
  - **Duplikate:** Gleicher SHA-256 der hochgeladenen Bytes und für den Hochladenden sichtbar (Rechte siehe 6.1) → das vorhandene Medium wird zurückgegeben (200), nichts wird erneut gespeichert. Sonst entsteht ein eigenes Medium; deshalb ist `sha256` nicht eindeutig. Gelöschte Medien zählen nicht.
  - **Sichtbarkeit beim Upload:** Ohne Angabe `protected`, bei `nexura.content.default-visibility=public` `public` *(geändert nach M8, #69; vorher immer `public`)*. Im Editor folgt der Vorschlag dem Inhalt (M4.4); Autorenfotos werden als `public` vorgeschlagen.
  - **Löschen** ist weich (`deleted_at`), die Datei bleibt im Bucket. Abgelehnt mit 409 (`urn:nexura:problem:media-in-use`), solange `content_media` oder ein Beitragsbild auf das Medium verweist (*ergänzt vor M8:* oder ein Benutzer es als Autorenfoto nutzt; der Verwendungsnachweis nennt die Zahl dieser Benutzer).
  - **Rate-Limit:** 60 Uploads je Benutzer in 10 min, jeder Versuch zählt (429). Abgewiesene Dateien landen mit Grund im Auditlog (`media_rejected`).
  - **Mehrere Dateien** lädt das Admin nacheinander hoch (M4.4): Jede wartende Anfrage hält ihre Datei im `/tmp` des Containers, und Bilder werden ohnehin einzeln verarbeitet.
- *Präzisiert in M4.3:*
  - **Auslieferung** unter `/media/{publicId}/original.{ext}` und `/media/{publicId}/w{breite}.webp`. Öffentliche Medien erhält jeder. Geschützte erhalten Admins, Editoren, der Hochladende und wer einen verweisenden Inhalt (`content_media`) live lesen oder bearbeiten darf; das ist dieselbe Regel wie für Inhalte in der API (6.2), geprüft in der Abfrage. Unbekannte, gelöschte und nicht erlaubte Medien antworten gleich mit einer leeren 404.
  - **Varianten** nur als WebP (Q80, ohne Metadaten), Breiten aus `nexura.media.widths` (Standard 320, 640, 960, 1280, 1920) und nur schmaler als das Original (kein Hochskalieren, sonst 404). Sie entstehen bei der ersten Anfrage im selben vips-Kindprozess wie die Neukodierung und liegen danach im Bucket neben dem Original (`media/{uuid}/w{breite}.webp`). Sind alle Worker belegt, antwortet die App mit 503 und `Retry-After`.
  - **Header:** öffentlich `Cache-Control: public, max-age=31536000, immutable`, geschützt `private, no-store`; immer `ETag`. PDFs zusätzlich mit `Content-Disposition: attachment` (Dateiname nach RFC 6266) und `Content-Security-Policy: sandbox`.
  - **Sichtbarkeitswechsel:** Wird ein öffentliches Medium später geschützt, bleiben bereits zwischengespeicherte Kopien in Browsern und geteilten Caches gültig, weil die Adressen unveränderlich sind. Wer ein Medium zurückziehen muss, lädt es neu hoch und löscht das alte. Geschützte Medien folgen dagegen dem Inhalt sofort in beide Richtungen. Enthält ein nicht öffentlicher Inhalt öffentliche Medien, weist der Editor darauf hin (außer bei erbenden Seiten); umgestellt wird nichts automatisch (#69).
  - **Rendering:** `image` und `gallery` erhalten `src`, `srcset`, `width` und `height` (gegen Layoutsprünge) sowie `loading="lazy"`; `sizes` legt das Partial des Themes fest. Der Alternativtext des Blocks hat Vorrang vor dem des Mediums. Fehlt ein Medium, wird das Bild ausgelassen.
- *Ergänzt am 04.12.2026 (#101), KI-Alternativtexte:* Ein Vision-Model über OpenRouter schlägt fehlende Alternativtexte für Bilder vor (Suche und Barrierefreiheit). Nur Bilder; Audio und Video sind ein eigenes Thema.
  - **Freigabe:** `ai_allowed` („KI-Verarbeitung erlaubt“) erlaubt, das Bild an den KI-Dienst zu senden. Neue Bild-Uploads mit `public` erhalten es, mit `protected` nicht; andere Medien nie. Die Migration setzt es bei allen vorhandenen Medien auf aus, und ein späterer Sichtbarkeitswechsel ändert es nicht. Ändern dürfen nur `admin` und `editor`, für einzelne Medien oder alle Bilder, die dem Filter der Mediathek entsprechen (14). Das Flag ändert weder `version` noch `updated_at`, damit der Importer Medien nicht für bearbeitet hält (16), und nichts, was Gäste sehen.
  - **Anbieter:** nur OpenRouter (`https://openrouter.ai/api/v1/chat/completions`, fest im Code), API-Key als Docker Secret `openrouter_api_key`, die Oberfläche zeigt ihn nie. Das Model steht fest in `nexura.ai.model` (`anbieter/model`, kein `openrouter/auto` oder anderes Routing; ein ungültiges Model verhindert den Start in Produktion), es gibt keinen Standard. Anfragen nur an Endpunkte ohne Datenspeicherung (`provider.zdr`, `data_collection: deny`). Ohne Key oder Model bleibt die Funktion sichtbar, aber Vorschlag und Batch sind deaktiviert, und der Server lehnt Aufrufe ab (409 `urn:nexura:problem:ai-not-configured`). Keine neue Abhängigkeit: JDK-HTTP-Client ohne Weiterleitungen, Zeitlimit (`nexura.ai.timeout`, 60 s), Antwort höchstens 1 MiB.
  - **Gesendet** wird eine verkleinerte WebP-Fassung des gespeicherten (neu kodierten, metadatenfreien) Bildes mit der langen Kante 1024 px, nie das Original, dazu als Kontext die eigene Bildunterschrift sowie Titel und Bildunterschriften der `image`-Blöcke von höchstens fünf Inhalten, die das Bild verwenden; nur Inhalte mit effektiver Sichtbarkeit `public` oder `members`, nie `restricted`, gelöschte nicht. Der Prompt verlangt Deutsch, höchstens 150 Zeichen, kein „Bild von“, Namen und Anlässe nur aus dem Kontext. Die Antwort wird auf eine Zeile ohne Steuerzeichen und Anführungszeichen gebracht, verbotene Anfänge entfernt, höchstens 500 Zeichen.
  - **Einzelvorschlag:** nur `admin`, nur für Bilder mit `ai_allowed`, deren Alternativtext leer ist oder von der KI stammt (erneut erzeugen); ein Text eines Menschen wird nie ersetzt (409 `…ai-has-alt`). Der Vorschlag wird nur angezeigt und erst beim Speichern übernommen; vorher lässt er sich ändern. `alt_ai` setzt nur das unverändert übernommene Ergebnis. Zurücksetzen (Text leeren) nur für `admin`. Fehler des Anbieters: 401 → `…ai-key-invalid`, 402 → `…ai-no-credits` (jeweils 502), 429 → 503 `…ai-rate-limited` mit `Retry-After`, sonst 502 `…ai-failed`.
  - **Lauf im Hintergrund:** nur `admin`. Ein Lauf beschreibt alle Bilder mit `ai_allowed`, nicht gelöscht und ohne Alternativtext, nach aufsteigender ID ab einem Cursor, eine Anfrage nach der anderen mit mindestens `nexura.ai.min-interval` (2 s) Abstand. Höchstens ein Lauf ist offen (`running` oder `paused`, Tabelle `ai_run`); sie hält nur Zustand, Model, Kostenlimit, ausgegebene Kosten, Zähler (gesamt, bearbeitet, gespeichert, ohne Text) und den Cursor, kein Protokoll. Ein Text wird nur gespeichert, wenn das Bild noch keinen hat (Text eines Menschen, auch während des Laufs geschrieben, bleibt), mit `alt_ai`, neuer `version` und `updated_at`, damit der Importer das Medium nicht überschreibt. Das Kostenlimit (`nexura.ai.cost-limit`, 1,00 USD, je Lauf) wird vor jeder Anfrage geprüft; die letzte Anfrage kann es also um ihre eigenen Kosten überschreiten (Ende `limit_reached`). Pausen mit Grund: 401 (`key_invalid`), 402 (`no_credits`), eine Antwort ohne Kosten (`cost_unknown`; der Text wird gespeichert), fünf Fehler in Folge (`errors`), Key oder Model entfernt (`not_configured`), von Hand (`admin`). 429 wartet `Retry-After` ab (ohne Angabe 30 s, höchstens 5 min); einzelne Fehler zählen als „ohne Text“, und der Lauf geht weiter. Fortsetzen macht am Cursor weiter, Abbrechen beendet (`cancelled`), gespeicherte Texte bleiben. Der Lauf hält einen Claim mit Heartbeat. Beim Start übernimmt der Server jeden laufenden Lauf sofort (Nexura läuft als eine Instanz, der Claim gehört also dem vorigen Prozess), danach regelmäßig Läufe, deren Claim seit 15 min nicht erneuert wurde. Gecachte Seiten werden alle 20 gespeicherten Texte und am Ende verworfen. Der Start wird als `ai_run_started` protokolliert.
  - **Protokoll:** Jede Anfrage schreibt eine Zeile in das Log `nexura.ai` mit Medium, Model, Ergebnis, Kosten (`usage.cost` der Antwort, sonst „unknown“) und Tokens sowie Benutzer-ID bzw. Lauf; nicht den Text und keinen Kontext. Start, Pause, Fortsetzen, Abbruch und Ende eines Laufs stehen dort ebenfalls.
  - **Kennzeichnung:** `alt_ai` („Alternativtext von KI“) ist gesetzt, solange der Alternativtext ein unverändert gespeicherter KI-Vorschlag ist; ändert ein Mensch den Text, fällt es weg (Bildunterschrift und Sichtbarkeit zählen nicht). Ohne Alternativtext ist es nie gesetzt. Die Website kennzeichnet solche Bilder (10.5); der Alternativtext eines Bild-Blocks hat Vorrang und trägt keine Kennzeichnung. Weitere Felder am Medium gibt es nicht.
- *Entschieden nach M8 (#71), Audio und Video:*
  - **Formate** allein nach Signatur: MP3 (ID3v2-Kopf oder Layer-III-Frames), MP4 und M4A (`ftyp` mit bekannter Brand), WebM (EBML mit DocType `webm`). QuickTime (`.mov`), Matroska, AVI, Ogg und WAV werden abgewiesen. Der Codec wird nicht geprüft.
  - **Speicherung** unverändert wie PDFs, ohne Maße und ohne Varianten, immer im Bucket; ein Verzeichnis oder Link außerhalb wird zur Laufzeit nie eingebunden. Metadaten (auch Aufnahmeort und Gerät) bleiben in der Datei, das Admin weist beim Upload darauf hin. Kein ffmpeg im Image.
  - **Auslieferung** unter `original.{ext}` mit denselben Regeln und Cache-Headern wie andere Medien; jede Anfrage prüft den Zugriff neu. Ein einzelner `Range` wird mit 206 und höchstens 4 MiB beantwortet (aus dem Speicher, damit ein pausierter Player keinen Thread hält), hinter dem Dateiende mit 416; `If-Range` gilt nur mit dem aktuellen `ETag`. Mehrere Bereiche gelten als keiner. Ohne `Range` wird die ganze Datei gestreamt, höchstens `nexura.media.max-streams` (Standard 8) gleichzeitig, sonst 503 mit `Retry-After`. Immer `Content-Security-Policy: sandbox`.
  - **Blöcke** `audio` und `video` (7.1) zählen wie Bilder als Verweis (`content_media`). Gerendert wird ein `<audio>`- bzw. `<video>`-Element mit `controls` ohne Skript und ohne Fremdanbieter; Audio lädt vor dem Start nichts (`preload="none"`), Video nur die Metadaten. Fehlt das Medium oder hat es eine andere Art, entfällt der Block.
  - **Größe:** bis 10 MiB wie andere Uploads, darüber in Teilen, höchstens `nexura.media.max-av-size` (Standard 1 GiB). Bilder und PDF bleiben bei 10 MiB.
  - **Upload in Teilen** (14): Das Anlegen nennt Dateiname, Größe und Sichtbarkeit und zählt einmal zum Rate-Limit. Jeder Teil hat genau 8 MiB, der letzte den Rest. Teil 1 kommt zuerst und muss die Signatur einer Audio- oder Videodatei tragen; erst dann entsteht der Multipart-Upload im Bucket. Höchstens `nexura.media.upload-parts` (Standard 4) Teile liegen gleichzeitig im Speicher, sonst 503 mit `Retry-After`. Der Abschluss liest die Datei einmal aus dem Bucket (SHA-256, Größe, Signatur) und fügt sie wie jeden Upload ein, auch mit Duplikatprüfung; er lässt sich nach verlorener Antwort oder Absturz wiederholen. Nur wer den Upload angelegt hat, setzt ihn fort (sonst 404).
  - **Offene Uploads:** höchstens 3 je Benutzer (429); eigene, die seit 15 min ruhen, machen dabei Platz. Nach `nexura.media.upload-expiry` (Standard 24 h) ohne Aktivität werden sie samt Teilen verworfen. Nach einem Neuladen der Seite beginnt ein Upload von vorn.

---

## 12. Plugins (Build-Time)

Plugins sind vertrauenswürdiger Code, der zur Build-Zeit eingebunden und vorher geprüft wird. Ein Plugin ist ein Maven-Modul, das `plugin-api` nutzt. Es kann:

- auf Ereignisse reagieren (CDI-Events): `ContentSaved`, `ContentPublished`, `ContentTrashed`, `MediaUploaded`, `UserCreated` (Plugins können eigene Ereignisse veröffentlichen, z. B. `CommentCreated` im Plugin `comments`);
- Inhalte vor dem Rendern verändern (`ContentRenderFilter`, geordnet über `@Priority`);
- Template-Daten ergänzen (`TemplateDataContributor`);
- eigene REST-Endpunkte unter `/api/v1/plugins/{pluginId}/…` bereitstellen – mit denselben Berechtigungsregeln (Architekturtest gilt auch hier);
- eigene Tabellen über Flyway-Migrationen in `db/migration/plugins/{pluginId}` mitbringen (Präfix `plg_{pluginId}_`);
- Einstellungen per JSON-Schema deklarieren;
- eigene Block-Partials (Server-Seite) registrieren. Editor-seitige Erweiterungen (eigene Blöcke im Editor) sind nicht Teil von v1;
- eigene Admin-Seiten mitbringen: eine lazy-geladene Admin-Route (Svelte-Komponente), die zur Build-Zeit ins Admin eingebunden wird, mit Menüeintrag (nach Rolle) und optional einer Kachel für die Übersicht. Die Prüfung der Berechtigungen erfolgt wie immer im Backend;
- öffentliche Formulare über Services der `plugin-api` absichern: CSRF-Token, gehashte Client-IP, Rate-Limit und Sicherheitsereignisse (*seit M6.3* ohne Turnstile, siehe 20). Plugins implementieren diese Bausteine nicht selbst;
- einen Importschritt für den WordPress-Importer bereitstellen (Abschnitt 16);
- eigene Widget-Typen registrieren (`WidgetType`: Datenlieferant, Partial, Einstellungs-Schema; siehe 10.6).

Plugins erhalten keinen direkten Zugriff auf `AccessControl`-Umgehungen; Inhalte laden sie nur über Services, die die Berechtigungen des aktuellen Benutzers anwenden.

Jedes Plugin enthält einen Deskriptor (`META-INF/nexura-plugin.json`: id, Name, Version, Beschreibung). Der Admin listet Plugins und erlaubt Aktivieren/Deaktivieren.

Beispiel-Plugin `reading-time`: berechnet die Lesezeit beim Speichern und stellt sie Templates als `content.readingTime` bereit.

*Präzisiert in M6.1:*
- **Module und Deskriptor:** Ein Plugin ist ein Reactor-Modul unter `plugins/<id>/` mit Jandex-Index; seine Klassen liegen in `de.mwmrs.nexura.plugins.<id ohne Bindestriche>`, danach ordnet die Anwendung jede Bean ihrem Plugin zu. Die ID besteht aus Kleinbuchstaben, Ziffern und einzelnen Bindestrichen (höchstens 32 Zeichen) und beginnt nicht mit einem Wort, das eingebaute Partials benennen (`entry`, `search`, `site` …). Der Deskriptor nennt außerdem `enabledByDefault`, `settings` (dieselbe Schema-Teilmenge wie Widgets und Themes), `migrations`, `contentKeys` und `templateKeys`. Ein ungültiger Deskriptor oder eine Erweiterung, die keinem Plugin gehört, verhindert den Start.
- **Migrationen** liegen unter `db/plugins/<id>/` statt `db/migration/plugins/<id>` (Flyway durchsucht `db/migration` rekursiv, und Quarkus legt die Dateiliste beim Build fest). Der Deskriptor zählt sie auf; jedes Plugin hat eine eigene Flyway-Historie `plg_<id>_schema_history`, auf die die App-Rolle keinen Zugriff hat. Sie laufen beim Start nach den Kern-Migrationen mit der Migrationsrolle, auch für deaktivierte Plugins. Tabellen, Indizes und Sequenzen beginnen mit `plg_<id mit _>_` (geprüft im Konformitätstest jedes Plugins).
- **Aktivieren und Deaktivieren** nur durch Admins mit frischer Re-Authentifizierung; Einstellungsänderungen ohne. Beides steht im Auditlog (`plugin_enabled`, `plugin_disabled`, `plugin_settings_changed`), leert den Render-Cache und den Template-Cache. Ein deaktiviertes Plugin erhält keine Ereignisse; seine Analysen, Filter, Template-Daten und Widgets ruhen; seine Partials sind leer und seine Endpunkte antworten 404. Seine Daten bleiben erhalten.
- **Ereignisse** tragen nur IDs und Codes (`ContentSaved`, `ContentPublished` beim Übergang zu veröffentlicht, auch durch den Zeitplan, `ContentTrashed`, `MediaUploaded`, `UserCreated`). Beobachter tragen den Qualifier `@ForPlugin("<id>")` und laufen nach dem Commit (`TransactionPhase.AFTER_SUCCESS`); beides prüft die Anwendung beim Start. Ein Fehler im Plugin wird protokolliert und ändert nichts an der Speicherung.
- **Daten beim Speichern:** Ein `ContentAnalyzer` berechnet beim Speichern Werte aus Titel, Auszug und Klartext (z. B. die Wortzahl); sie werden in `content.meta` unter der Plugin-ID gespeichert und nie über die API ausgegeben. Inhalte, die gespeichert wurden, während das Plugin deaktiviert war, oder die ein älterer Analyzer berechnet hat, werden im Hintergrund nachberechnet, ohne `version` und `updated_at` zu ändern. Die Vorschau rechnet mit dem Zwischenstand.
- **Template-Daten:** `ContentDataContributor` ergänzt `content.<key>`, `TemplateDataContributor` Objekte auf oberster Ebene; die Schlüssel sind im Deskriptor deklariert, dürfen keine eingebauten Namen verdecken und sind leer, solange das Plugin deaktiviert ist (Themes fragen sie mit `??` ab). Werte werden wie alle Ausgaben escaped. Seiten für Gäste werden mit diesen Daten gecacht.
- **`ContentRenderFilter`** erhält eine Kopie des Dokuments; das Ergebnis durchläuft dieselbe Allowlist wie gespeicherte Inhalte. Importiertes Legacy-HTML wird nicht gefiltert.
- **Block-Partials:** Plugins können die Partials vorhandener Blocktypen ersetzen (`nexura/plugins/<id>/blocks/<typ>.html`; ein Theme hat Vorrang, zwei Plugins für denselben Typ verhindern den Start). Neue Knotentypen gibt es in v1 nicht.
- **Widgets** eines Plugins heißen wie das Plugin oder beginnen mit `<id>-`; ihre Partials liegen in `nexura/plugins/<id>/widgets/`. Eigene Partials heißen ebenso (`partials/<id>…`).
- **Endpunkte** liegen unter `/api/v1/plugins/<id>/<segment>…` (mindestens ein Segment nach der ID, damit die Verwaltung unter `/api/v1/plugins/{id}` frei bleibt) und brauchen wie alle anderen eine Anmeldung. *Entschieden in M6.3:* Es gibt keine anonymen Plugin-Endpunkte.
- **Architektur:** Plugins hängen nur von `plugin-api` ab (und von Quarkus- und Jakarta-APIs), nicht voneinander; ArchUnit prüft das. Sie teilen sich die Datenbankrolle der Anwendung; dass sie Inhalte nicht mit eigenem SQL an `AccessControl` vorbei lesen, sichert das Review.

*Präzisiert in M6.3:*
- **Dienste für Plugins** (von der Anwendung bereitgestellt, per CDI injiziert): `Visitor` (angemeldeter Benutzer mit ID, Anzeigename und Rolle; IP-Hash), `ContentAccess` (Inhalt nach ID, nur live und für den aktuellen Besucher lesbar, mit URL und `comments_enabled`), `SiteSettingsInfo` (Zeitzone, Sprache), `SiteCache` (meldet eine für Gäste sichtbare Änderung; der Render-Cache leert sich nach dem Commit). Formularbausteine in `de.mwmrs.nexura.plugin.security`: `FormSecurity` (CSRF-Token der Sitzung, signierter Zeitstempel je Zweck), `RateLimiter` (feste Zeitfenster im Speicher), `SecurityLog` (Auditlog-Typ `plugin` mit Plugin-ID und Ereignis).
- **Formulare:** Ein Endpunkt mit `@FormPost` nimmt ein normales HTML-Formular (`application/x-www-form-urlencoded`) an; das CSRF-Token kommt dann aus dem Formularfeld `csrf` statt aus dem Header `X-CSRF-Token` (geprüft zentral im CSRF-Filter, falsches Token oder anderer Content-Type: 403). Formulare mit Token werden nur angemeldeten Besuchern gezeigt, deren Seiten nie gecacht werden. Ohne Sitzung leitet ein solcher POST zur Anmeldung zurück zur sendenden Seite.
- **Daten von Plugins** schreibt das Plugin mit eigenem SQL in seine Tabellen, nicht mit JPA-Entities: Plugin-Migrationen laufen erst nach der Schema-Validierung von Hibernate.

*Präzisiert in M6.4:*
- **Admin-Seiten** sind Svelte-Komponenten in `plugins/<id>/admin/<Komponente>.svelte`, die beim Build des Admins eingebunden und erst beim Aufruf geladen werden. Der Deskriptor nennt sie unter `adminPages` mit `path`, `title`, `component`, `roles` (Redaktionsrollen für den Menüeintrag) und optional `tile` (Kachel für die Übersicht). Sie liegen unter `/admin/plugin/<id>/<path>`. `GET /api/v1/auth/me` liefert die Seiten der aktivierten Plugins für die Rolle des Benutzers (`pluginPages`); für deaktivierte Plugins gibt es weder Menüeintrag noch Kachel noch Seite. Plugin-Seiten folgen denselben Regeln wie der Admin (keine `style`-Attribute, kein `{@html}`; geprüft per Test).
- **Dienste** zusätzlich: `EditorialAccess` (Inhalte, wie der aktuelle Besucher sie im Admin sieht, jeder Status, mit Typ, Titel, Status, URL und ob er der Autor ist; für Gäste und Mitglieder nichts) und `StaffNotifier` (Klartext-Mail an die Redaktion eines Inhalts: aktive Admins, Editoren, die ihn im Admin sehen, und sein Autor mit der Rolle `author`; die Anwendung wählt die Empfänger, das Plugin sieht keine Adressen, Links entstehen aus `nexura.site.base-url`).
- Die Entwicklerdoku steht in `docs/plugins.md`.

*Ergänzt nach v1 (#118):*
- **Dienste** zusätzlich: `ContentInfo` und `EditorialInfo` nennen das Format eines Beitrags; `EditorialAccess.writable` liefert einen Inhalt oder die Inhalte eines Formats, die der aktuelle Besucher bearbeiten darf (6.2, ohne Papierkorb). `de.mwmrs.nexura.plugin.text.PlainText` zerlegt Klartext (Kommentare, Liveblog-Einträge) in Absätze, Zeilen und Link-Segmente, die Templates escaped ausgeben.
- **Plugin `liveblog`** (mitgeliefert, standardmäßig aus): Beiträge mit dem Format `liveblog` bekommen Einträge (Zeitpunkt, Autor, Klartext mit erkannten `http(s)`-Links; keine Bilder, keine Embeds). Sie erscheinen serverseitig im Beitrag, neueste oben, mit Anker je Eintrag, und erben dessen Sichtbarkeit. Anlegen, Bearbeiten, Löschen, Beenden und Wiederöffnen verlangen das Schreibrecht am Beitrag, über die Admin-Seite *Liveblog* (fürs Handy) oder die API unter `/api/v1/plugins/liveblog/blogs` (auch mit API-Token, 13.6). Ein beendeter Liveblog nimmt keine neuen Einträge an und ist für Themes gekennzeichnet; Korrekturen bleiben möglich. Jede Änderung meldet sich über `SiteCache`. Template-Daten in `docs/themes.md`.
- *Ergänzt (#127), Liveblog als Ticker:* Einträge haben optional eine Überschrift (bis 200 Zeichen) und ein Label aus einer festen Liste der Plugin-Einstellungen (`labels`, höchstens eines je Eintrag; ein Eintrag behält sein Label, wenn die Liste es nicht mehr enthält). Die neuesten Einträge mit einem hervorgehobenen Label (`highlightLabels`, Anzahl `highlightCount`) stehen automatisch über den Einträgen unter „Das Wichtigste in Kürze“, mit ihrer Überschrift (sonst dem gekürzten Textanfang) und Link zum Eintrag. Der Text versteht ein kleines Markup (`de.mwmrs.nexura.plugin.text.Markup`): `[Text](https://…)`, `**fett**`, `*kursiv*`, Listen mit `- `; nackte Adressen zeigen nur ihren Host. Auch das ergibt nur Segmente, die Templates escaped ausgeben, nie HTML; Klartext behält seine Bedeutung. Die Darstellung eines Eintrags und des Kastens liegt in den Partials `partials/liveblog-entry` und `partials/liveblog-highlights`, die auch der Stream verwendet. Avatare der Autoren sind zurückgestellt.
- **Live-Aktualisierung** per Server-Sent Events unter `/api/v1/plugins/liveblog/streams/{id}`, nur für angemeldete Leser (es bleibt bei: keine anonymen Plugin-Endpunkte; Gäste laden neu). Die Berechtigung wird beim Verbindungsaufbau geprüft wie beim Lesen des Beitrags; Speichern oder Löschen des Beitrags beendet seine Streams, damit die Prüfung beim Wiederverbinden neu läuft. Andere Rechteänderungen (Zugriffsliste, Gruppen, Konten, Sitzungen) wirken spätestens nach der Höchstdauer eines Streams von 30 Minuten. `Last-Event-ID` (Änderungsnummer je Liveblog) liefert verpasste Einträge, Änderungen und Löschungen nach; Einträge und „Das Wichtigste in Kürze“ kommen als serverseitig gerenderte Partials (#127); Heartbeat alle 30 Sekunden; Obergrenzen gleichzeitiger Streams insgesamt und je Benutzer (Plugin-Einstellungen, darüber 429). Keine WebSockets. Die Themes binden die Aktualisierung als Skript unter `assets/` ein; ohne JavaScript bleibt das Neuladen.

---

## 13. Authentifizierung und Sitzungen

### 13.1 Konten

- Keine Selbstregistrierung. Admins legen Benutzer an oder laden per E-Mail ein (Einmal-Link, gültig 48 Stunden).
- Passwortrichtlinie nach NIST SP 800-63B: mindestens 12 Zeichen, maximal 128, keine Zusammensetzungsregeln, Abgleich gegen eine mitgelieferte Liste häufiger bzw. kompromittierter Passwörter.
- Passwort-Hashing mit Argon2id (Parameter konfigurierbar, an die Hardware angepasst).
- Passwort-Reset per E-Mail: Einmal-Token, gültig 30 Minuten, nur gehasht gespeichert. Antworten verraten nicht, ob eine Adresse existiert. Nach dem Reset werden alle Sitzungen des Benutzers beendet.

### 13.2 Zwei-Faktor-Authentifizierung

- TOTP (RFC 6238) über eine etablierte Bibliothek; Secret verschlüsselt gespeichert.
- **Pflicht für alle Rollen außer `member`.** Benutzer ohne eingerichtete 2FA werden nach dem Login zur Einrichtung gezwungen, bevor sie etwas anderes tun können.
- Für `member` optional.
- Zehn Recovery-Codes bei der Einrichtung, nur gehasht gespeichert, je einmal verwendbar. *Präzisiert in M8.4:* je 120 Bit (ASVS V6.5.2); ältere Codes mit 80 Bit bleiben gültig.
- Passkeys (WebAuthn) sind für eine spätere Ausbaustufe vorgesehen.
- *Ergänzt am 02.12.2026:* Im Schritt „Bestätigungscode“ kann man „Diesem Gerät 30 Tage vertrauen“ ankreuzen (`nexura.auth.trusted-device`, 0 schaltet die Funktion ab). Der Browser bekommt dann ein eigenes Cookie (`__Host-nexura-device`, 256 Bit, in der Datenbank nur der Hash, Tabelle `trusted_device`), das bei späteren Anmeldungen **desselben Kontos** nur den zweiten Faktor ersetzt; das Passwort bleibt Pflicht, und sensible Aktionen verlangen weiterhin die Re-Authentifizierung mit Passwort und Code. Die Frist läuft ab dem Ankreuzen und verlängert sich nicht durch Benutzung. Unter `/account` stehen die vertrauenswürdigen Geräte; man kann einzelnen oder allen das Vertrauen entziehen (ohne Re-Authentifizierung, weil das nur einen Abkürzungsweg wegnimmt). Passwortänderung und -Reset, neue oder ausgeschaltete 2FA, das Zurücksetzen der 2FA und das Beenden der Sitzungen durch einen Admin sowie Deaktivieren entziehen allen Geräten das Vertrauen, „überall sonst abmelden“ allen außer dem aktuellen. Abmelden lässt das Gerät vertrauenswürdig.

### 13.3 Sitzungen

- Serverseitige Sitzungen (Tabelle `session`), damit sie einzeln widerrufen werden können. Das Token (256 Bit Zufall) steht nur im Cookie, in der Datenbank liegt sein Hash.
- Cookie: `__Host-`-Präfix, `HttpOnly`, `Secure`, `SameSite=Strict`, `Path=/`.
- Neue Session-ID nach Login und nach 2FA-Bestätigung.
- Leerlauf-Timeout 30 Minuten, absolutes Timeout 12 Stunden (konfigurierbar). *Geändert am 02.12.2026:* Leerlauf-Timeout 60 Minuten (zu häufige Anmeldungen mit 2FA; das absolute Timeout bleibt).
- Sensible Aktionen (Passwort, E-Mail, 2FA, Rollen, Berechtigungen, Benutzerverwaltung) erfordern eine erneute Bestätigung, wenn die letzte älter als 10 Minuten ist.
  *Präzisiert in M3.5:* „Berechtigungen“ meint Rollen, Gruppen und die Benutzerverwaltung. Sichtbarkeit und ACL einzelner Inhalte ändern Admins und Eigentümer im Editor ohne erneute Bestätigung; jede Änderung steht im Auditlog.
  *Präzisiert in M3:* Die eigene E-Mail-Adresse ändert man unter `/account` (mit frischer Re-Auth). Die neue Adresse gilt erst, wenn der an sie geschickte Link (Einmal-Token, 24 Stunden gültig) bestätigt ist; der Link funktioniert auch ohne Anmeldung, ändert beim Öffnen aber noch nichts (Mail-Scanner), sondern erst nach einem Klick auf „Adresse bestätigen“. Die bisherige Adresse bekommt danach einen Hinweis, offene Einladungs-, Reset- und Änderungslinks werden ungültig. Ob ein anderes Konto die Adresse schon verwendet, verrät die Seite nicht: Die Antwort ist dieselbe, nur wird keine Mail verschickt; ist die Adresse beim Bestätigen vergeben, wird sie nicht übernommen. Höchstens ein Link alle zwei Minuten je Konto.
- Unter `/account` sieht man aktive Sitzungen und kann sie beenden („überall abmelden“). *Präzisiert in M8.4:* Andere Sitzungen zu beenden verlangt eine frische Re-Authentifizierung (ASVS V7.5.2); Abmelden sendet `Clear-Site-Data: "cache"`.
- CSRF-Schutz für alle verändernden Anfragen (zusätzlich zu `SameSite=Strict`).

### 13.4 Schutz vor Angriffen

- Login-Drosselung pro Konto und pro IP-Hash mit steigender Wartezeit; temporäre Kontosperre nach wiederholten Fehlversuchen.
- Gleiche Antwortzeit und Meldung für unbekannte Benutzer und falsche Passwörter.
- Fehlgeschlagene Logins werden mit Client-IP in einem festen Format geloggt (Fail2ban-tauglich); in der Datenbank nur der IP-Hash.
- Client-IP aus `CF-Connecting-IP` bzw. `X-Forwarded-For` nur von konfigurierten vertrauenswürdigen Proxies.
- Optional: Admin-Bereich (`/admin`, `/api/v1` außer öffentlichen Endpunkten) auf konfigurierbare IP-Bereiche beschränkbar. *Präzisiert in M8.2:* `nexura.admin.allowed-networks` (`NEXURA_ADMIN_ALLOWED_NETWORKS`, Adressen oder CIDR, leer = keine Beschränkung, ungültig = Startfehler). Außerhalb antworten `/admin` und alle API-Endpunkte mit `@RolesAllowed` mit 404; „öffentlich“ sind die Endpunkte für jeden angemeldeten Benutzer (`@Authenticated`, z. B. `auth/me` und das Kommentarformular), dazu Website, Anmeldung und Konto. Ohne Sitzung antworten die Sicherheitsprüfungen vorher mit 401. Die Client-IP kommt wie überall aus dem Weiterleitungs-Header nur vertrauenswürdiger Proxies. Abweisungen gehen nicht ins Auditlog (Flutung), nur ins Debug-Log.

### 13.5 Importierte Passwörter

Importierte WordPress-Hashes werden beim Login verifiziert und bei Erfolg sofort als Argon2id neu gehasht:
- phpass Portable Hashes (`$P$…`, `$H$…`),
- WordPress ab 6.8 (`$wp…`-Präfix, bcrypt über einen HMAC-SHA384-Vorhash),
- alte unsalted MD5-Hashes.

Die genauen Algorithmen gegen den WordPress-Quellcode (`wp-includes/pluggable.php`, `wp_check_password`) prüfen und mit Testvektoren absichern. *Umgesetzt in M7.1:* geprüft gegen WordPress 7.1 mit Testvektoren aus dessen eigenem Code. Das Verfahren steht in `password_scheme`. Zusätzlich wird reines bcrypt (`$2y$…` ohne `$wp`, von Plugins) unter `wp_bcrypt` geprüft, wie es `wp_check_password` tut. Wie WordPress prüft Nexura das Passwort genau so, wie es eingegeben wurde (ohne Kürzen von Leerzeichen); die Rundenzahl ist begrenzt (phpass höchstens 2^16, bcrypt höchstens Kosten 14). Importierte Konten mit Rollen oberhalb von `member` müssen beim ersten Login das Passwort ändern und 2FA einrichten (`nexura.import.force-password-change`, Standard: an). *Umgesetzt in M7.2:* Der Importer setzt `must_change_password` beim Anlegen und wenn ein noch unberührtes Konto in WordPress eine Redaktionsrolle bekommen hat; in Produktion verweigert `ProductionConfigGuard` den Wert `false`.

### 13.6 API-Tokens

*Ergänzt am 03.12.2026 (#99):* Damit Programme wie n8n Entwürfe anlegen können, gibt es persönliche API-Tokens. Sie ersetzen für `/api/v1/*` Sitzung, CSRF-Token und zweiten Faktor.

- Nur Admins legen Tokens an und widerrufen sie, auf der Seite des Benutzers im Admin und mit frischer Re-Authentifizierung (§13.3). Ein Token hat einen Namen (1–100 Zeichen) und eine Gültigkeit von 1 bis 365 Tagen; es verlängert sich nicht. Das Token (`nx_` plus 256 Bit Zufall, Base64url) wird nur in der Antwort auf das Anlegen gezeigt; die Tabelle `api_token` enthält seinen SHA-256-Hash, Ersteller, Anlage, Ablauf und die letzte Benutzung (höchstens einmal pro Minute geschrieben). Abgelaufene Tokens werden gelöscht.
- Tokens gibt es nur für aktive Konten mit der Rolle `author` oder `contributor`. Sie handeln mit genau den Rechten dieses Kontos; `admin`- und `editor`-Endpunkte bleiben verschlossen, ebenso alles, was eine Sitzung oder Re-Authentifizierung braucht (Abmelden, Konto, Benutzerverwaltung).
- Anfrage: `Authorization: Bearer nx_…`, nur unter `/api/v1/*`; anderswo wird der Header ignoriert. Ein Sitzungs-Cookie hat Vorrang (dann gilt der CSRF-Schutz der Sitzung). Ein unbekanntes, abgelaufenes oder nicht mehr nutzbares Token ergibt 401 statt Gast-Zugriff. Token-Anfragen brauchen kein `X-CSRF-Token`, weil der Browser das Token nicht von sich aus mitschickt; die Origin-Prüfung (§13.3) gilt weiter, Programme ohne `Origin`/`Sec-Fetch-Site` passieren sie. Ist `nexura.admin.allowed-networks` gesetzt (§13.4), gilt die Beschränkung auch für Tokens.
- Widerrufen: einzeln durch einen Admin; alle Tokens eines Kontos, wenn ein Admin seine Sitzungen beendet, seine Rolle ändert oder es deaktiviert; beim Löschen des Kontos verschwinden sie mit. Auditlog: `api_token_created` (Name, Gültigkeit, Ersteller), `api_token_revoked`, `api_tokens_revoked` (Anzahl).

---

## 14. REST API

- Basis: `/api/v1`, JSON, Fehler als Problem Details (RFC 9457) ohne interne Details.
- Listen paginiert (`page`, `size`, Obergrenze für `size`) mit Gesamtzahl; Filter und Sortierung über eine Allowlist von Feldern.
- *Ergänzt am 03.12.2026 (#99):* `GET /api/v1/users/{id}/api-tokens` (Liste ohne Geheimnisse, dazu `allowed`), `POST …/api-tokens` mit `{"name", "days"}` (201 mit `token` und `summary`), `DELETE …/api-tokens/{tokenId}` (204), alle nur für Admins; Anmeldung mit Tokens siehe §13.6.
- Ressourcen des Kerns: `auth` (me, logout; Anmeldung, zweiter Faktor und Re-Auth laufen über die serverseitigen Seiten aus Abschnitt 13, das Admin leitet dorthin mit `?next=/admin/…` weiter), `account` (Passwort, 2FA, Sitzungen), `contents` (inkl. `acl`, `autosave`, `preview-token`), `terms`, `media`, `menus`, `users`, `groups`, `settings`, `themes`, `plugins`, `redirects`, `security-events` (nur lesen, nur Admin), `principals` (Suche nach Benutzern und Gruppen für den Berechtigungsdialog und den Autorenfilter, ab `contributor`, nur Anzeigenamen und Gruppennamen). Kommentare liegen unter `/api/v1/plugins/comments/…`.
- Optimistisches Locking über `ETag`/`If-Match` (aus `version`).
- *Präzisiert in M3:* `terms` lesen alle Rollen ab `contributor`, anlegen, ändern und löschen nur `admin` und `editor`; beim Löschen einer Kategorie rücken ihre Unterkategorien eine Ebene nach oben. `users` und `groups` sind nur für Admins. Jede Änderung dort verlangt eine frische Re-Authentifizierung (§13.3); fehlt sie, antwortet die API mit 403 und dem Problem-Typ `urn:nexura:problem:reauth-required`, und das Admin leitet zu `/account/reauth?next=/admin/…`. Admins können ihre eigene Rolle nicht ändern und sich nicht selbst deaktivieren, löschen oder ihre 2FA zurücksetzen; so bleibt immer ein aktiver Admin. Wer gelöscht wird und noch Inhalte besitzt, braucht einen Nachfolger (`reassignTo`, aktiv, ab `contributor`), der die Inhalte übernimmt; ACL-Einträge gelöschter Benutzer und Gruppen werden entfernt.
- *Präzisiert in M4.4:* `media` liefert zu jedem Medium `url` (Original) und `thumbnailUrl` (schmalste Variante, sonst das Original; nur bei Bildern), damit das Admin keine Adressen bilden muss. `GET /api/v1/media/{id}/usage` (ab `contributor`) nennt die verweisenden Inhalte (`id`, `type`, `status`, `title`, `featured`), soweit der Betrachter sie im Admin sieht, und zählt die übrigen als `hidden`.
- *Ergänzt am 04.12.2026 (#101):* `GET /api/v1/media` filtert zusätzlich mit `aiAllowed`, `altAi`, `altMissing` und `stock` (jeweils `true`/`false`, sonst 422). Medien nennen `aiAllowed`, `altAi` und `permissions.aiAllowed`. `POST /api/v1/media/{id}/alt-suggestion` (nur `admin`) antwortet mit `{"alt"}` und speichert nichts; `PUT /api/v1/media/{id}` übernimmt mit `"altAi": true` einen unveränderten Vorschlag (wirkt nur für Admins bei Bildern mit `aiAllowed`, sonst ignoriert). `auth/me` nennt `ai` mit `key` und `model` (nur ob gesetzt bzw. gültig). `PUT /api/v1/media/ai-allowed` (nur `admin` und `editor`, ohne `If-Match`) mit `{"allowed", "ids"}` (höchstens 500) oder `{"allowed", "all": true}` und denselben Filter-Parametern wie die Liste; wirkt nur auf Bilder, Antwort `{"changed"}`. `/api/v1/ai/alt-text/run` (nur `admin`): `GET` nennt `configured`, `candidates` (Bilder, die ein Lauf beschreiben würde) und `run` (offener oder letzter Lauf, sonst leer); `POST` startet, `POST …/pause`, `…/resume` und `…/cancel` steuern ihn. Jede Antwort ist der neue Stand; ein unpassender Zustand (zweiter Lauf, nichts zu pausieren) ergibt 409 `urn:nexura:problem:ai-run-state`.
- *Ergänzt nach M8 (#71):* Große Audio- und Videodateien (ab `author`): `POST /api/v1/media/uploads` legt an (201 mit `id` und `partSize`), `PUT …/{id}/parts/{n}` sendet einen Teil (`application/octet-stream`, 204), `POST …/{id}/complete` schließt ab (201 neu, 200 vorhanden, 503 solange er läuft), `DELETE …/{id}` bricht ab (204).
- *Präzisiert in M5.1:* `menus` und `redirects` lesen und ändern nur `admin` und `editor`, Änderungen mit `If-Match`. Ein Menü wird als Ganzes gespeichert: `PUT /api/v1/menus/{id}` ersetzt Name, Ort und alle Einträge (Baum, höchstens 200 Einträge und 4 Ebenen), `menu.version` deckt die Einträge mit ab. Ein neuer oder geänderter Ort muss vom aktiven Theme angeboten werden und frei sein; ein unveränderter Ort bleibt gültig (Theme-Wechsel). Zu Inhalten nennt die API Titel, Typ und Status nur, wenn der Betrachter den Inhalt im Admin sieht, sonst `missing`; ein **neuer** Verweis muss ein solcher Inhalt sein (wie bei Medien, 5.2), vorhandene bleiben erlaubt. Links nur nach der Allowlist aus 7.2. `themes/active` nennt zusätzlich die Menü-Orte. Eine Weiterleitung hat als Quelle einen Pfad in ASCII ohne abschließenden Schrägstrich, Parameter oder Anker; Systempfade (`/admin`, `/api`, `/q`, `/theme-assets`, `/media`, `/login`, `/logout`, `/account`, `/password-reset`, `/invite`, `/preview`, `/.well-known`) sind ausgeschlossen, Archive und Feeds nicht. Ziel ist ein Pfad dieser Website oder eine absolute `http(s)`-Adresse; bei 410 gibt es kein Ziel. Ziele, die über andere Weiterleitungen zur Quelle zurückführen, werden abgelehnt. `hits` zählt die Aufrufe und ändert die Version nicht. *Ergänzt nach M8 (#70):* Weiterleitungen zu Inhalten legt nur der Importer an; die API nennt `contentId`, `contentTitle` und als `targetPath` die aktuelle Adresse. Wer den Inhalt im Admin nicht sieht, sieht auch die Weiterleitung nicht (404), weil der alte Pfad meist den Slug enthält. Beim Ändern bleibt der Inhalt mit `contentId` erhalten, ein anderer lässt sich nicht setzen; ohne `contentId` wird das Ziel fest. (Der Kommentar in `V4__menus_redirects.sql`, die Verwaltung komme in M6, ist überholt.)
- *Präzisiert in M6.1:* `plugins` nur für Admins: `GET /api/v1/plugins` listet die installierten Plugins mit Name, Version, Beschreibung, Zustand, Einstellungen und deren Schema; `PUT /api/v1/plugins/{id}` mit `If-Match` speichert `enabled` und `settings` zusammen. Ungültige Einstellungen ergeben 422 mit den Feldern `settings.<name>`; Aktivieren oder Deaktivieren ohne frische Re-Authentifizierung 403 `urn:nexura:problem:reauth-required`.
- *Präzisiert in M6.4:* `auth/me` nennt zusätzlich `pluginPages` (Admin-Seiten aktivierter Plugins für die Rolle, Abschnitt 12). Das Plugin `comments` bietet `GET /api/v1/plugins/comments/moderation?status=pending|approved|spam|trash&page=` (25 je Seite, mit `counts` je Status und `canDelete`), `PUT /api/v1/plugins/comments/moderation/{id}` mit `{"status": …}` und `DELETE /api/v1/plugins/comments/moderation/{id}`; Rechte siehe Abschnitt 9. Ein unbekannter Status ergibt 400 (beim Ändern) bzw. 404 (beim Auflisten).
- *Ergänzt am 04.12.2026:* `GET /api/v1/overview` (Rollen ab `contributor`) liefert die Zahlen der Übersicht (15): Beiträge und Seiten je Status, Medien je Art, Kategorien und Schlagwörter, jeweils nur, was der Betrachter in den Listen des Admins sieht (gezählt mit denselben Bedingungen in der Abfrage). Für `admin` und `editor` zusätzlich belegter Speicher, Bilder ohne Alternativtext und Weiterleitungen; nur für `admin` Konten (aktive je Rolle, deaktivierte, gesperrte, offene Einladungen, Gruppen) und `system` (Version, Commit und Build-Zeit des Servers, Start, Java, PostgreSQL, Schema-Version, Objektspeicher mit Endpunkt, Bucket und Erreichbarkeit, aktives Theme, Plugins). Für andere Rollen fehlen diese Teile.
- *Ergänzt am 13.12.2026:* `GET` und `PUT /api/v1/site-icon` (nur `admin`, ohne `If-Match`: die letzte Änderung gilt) mit `{"mediaId"}`, leer entfernt das Website-Symbol. Erlaubt ist ein öffentliches PNG oder JPEG, 180 bis 1024 Pixel je Seite und quadratisch (höchstens 5 % Abweichung), sonst 422. `GET /api/v1/media/{id}/usage` nennt `siteIcon`; das Bild lässt sich nicht löschen, solange es als Symbol dient.
- Jeder Endpunkt deklariert seine Berechtigung explizit; Objektberechtigungen laufen über `AccessControl`.
- OpenAPI wird von SmallRye erzeugt, als `api/openapi.yaml` exportiert und eingecheckt; die Typen des Admin-Clients werden daraus generiert. In Produktion ist die OpenAPI-/Swagger-UI nicht erreichbar.

---

## 15. Admin (Svelte)

Ausgeliefert unter `/admin`, nur für Rollen ab `contributor`. Oberfläche zunächst auf Deutsch, vorbereitet für weitere Sprachen. Responsiv, aber primär für Desktop und Tablet.

**Bereiche:**
- **Übersicht:** zuletzt bearbeitete Inhalte, Entwürfe, letzte Sicherheitsereignisse (Admin), dazu Kacheln aus Plugins (z. B. wartende Kommentare).
  *Ergänzt am 04.12.2026:* Kacheln mit den Zahlen aus `GET /api/v1/overview` (14), jede Zahl verlinkt auf die gefilterte Liste; „Zuletzt bearbeitet“ (5 Inhalte) und „Meine Entwürfe“ aus der Inhaltsliste; für Admins eine Kachel „System“ (Version, Commit und Build-Zeit des Servers usw.) mit der Angabe, ob die Verwaltung im Tab aus demselben Build stammt (dann gelten für sie dieselben Werte; das öffentliche Admin-Bundle selbst enthält keine Versionsangaben). Die letzten Sicherheitsereignisse folgen mit dem Sicherheitsprotokoll. Liefert der Server inzwischen eine andere Verwaltung aus (Deploy bei offenem Tab), zeigt das Admin allen Rollen „Eine neue Version der Verwaltung ist verfügbar“ mit „Neu laden“; verglichen wird nur der Name der Einstiegsdatei der Admin-Shell, beim Laden und wenn der Tab wieder sichtbar wird.
- **Beiträge / Seiten:** Liste mit Filter (Status, Sichtbarkeit, Autor, Kategorie, Suche), Bulk-Aktionen.
- **Editor:** Tiptap mit Blockmenü („/“-Befehle), schwebender Formatierungsleiste, Drag-Handles, Ausrichtung `content`/`wide`/`full`. Seitenleiste für Status, Veröffentlichungszeitpunkt, Slug, **Sichtbarkeit und Berechtigungen** (Benutzer/Gruppen mit Lesen/Schreiben/Löschen, Vererbung bei Seiten), Layout-Variante (vom aktiven Theme angeboten), Kategorien, Schlagwörter, Beitragsbild, Auszug, SEO-Felder, Kommentare an/aus. Autosave in `content_autosave`, Vorschau in neuem Tab. Hinweis bei Bearbeitungskonflikt (409). *Präzisiert in M3.5:* Bild und Galerie werden bis zur Mediathek (M4) nur angezeigt und beschriftet, eingefügt werden sie mit dem Auswahl-Dialog. Der `html`-Block ist für Nicht-Admins schreibgeschützt; einen Inhalt mit diesem Block speichern nur Admins. Importierte Inhalte (7.3) zeigt der Editor bis zum Importer (M7) ohne Text; ihre übrigen Angaben lassen sich ändern. Die Vorschau zeigt den eigenen Autosave-Stand (sonst den gespeicherten). *Präzisiert in M3.6:* „Vorschau“ sichert zuerst den aktuellen Text als Autosave und öffnet dann `/preview/{token}` (siehe 8.1). Solange ein abweichender Autosave zur Übernahme angeboten wird, ist die Vorschau gesperrt, weil sie diesen Stand zeigen würde.
- **Medien:** Rasteransicht, Upload per Drag & Drop, Alt-Text, Bildunterschrift, Sichtbarkeit, Verwendungsnachweis; Auswahl-Dialog für Editor und Beitragsbild. *Präzisiert in M4.4:* Filter nach Art (Bild, Audio, Video, PDF), Sichtbarkeit und Suche im Query-String. Mehrere Dateien werden nacheinander hochgeladen (Abschnitt 11), jede mit eigener Rückmeldung; nach dem Rate-Limit (429) bricht der Rest ab. *Ergänzt nach M8 (#71):* Audio und Video über 10 MiB gehen in Teilen hoch, mit Fortschritt, automatischer Wiederholung und „Abbrechen“. Der Verwendungsnachweis zeigt Titel und Links nur für Inhalte, die der Betrachter im Admin sieht (live lesbar oder bearbeitbar, wie die Inhaltsliste), höchstens 50, und die übrigen Verweise nur als Anzahl. Bild und Galerie fügt der Editor über den Auswahl-Dialog ein und zeigt sie mit Vorschaubild; die Galerie lässt sich in den Block-Einstellungen ergänzen, umsortieren und kürzen (1 bis 50 Bilder). Der Alternativtext des Blocks bleibt beim Einfügen leer, damit der des Mediums gilt. Im Editor schlägt der Upload `protected` vor, wenn der Inhalt nicht öffentlich ist oder als Seite Sichtbarkeit und Berechtigungen erbt; sonst `public`. *Ergänzt am 04.12.2026 (#101):* Zusätzliche Filter „KI-Verarbeitung“ (erlaubt, nicht erlaubt), „Alternativtext“ (fehlt, von KI) und „Nur Stock-Dateinamen“ (Dateinamen von Bildagenturen wie Unsplash, Pixabay, Pexels). Admins und Editoren wählen Medien aus und erlauben oder verbieten für sie die KI-Verarbeitung, oder für alle Treffer des Filters nach Rückfrage. Der Dialog eines Bildes hat dafür einen Schalter, der sofort speichert, und zeigt „Alternativtext von KI“, solange der Text unverändert ist; das Raster markiert solche Bilder mit „KI-Text“. Admins sehen im Dialog eines Bildes „Alternativtext vorschlagen“ (bei KI-Text „Erneut erzeugen“ und „Zurücksetzen“); ist das nicht möglich, ist der Knopf deaktiviert und nennt den Grund („Kein OpenRouter-API-Key hinterlegt“, „Kein KI-Model konfiguriert“, fehlende Freigabe, Text eines Menschen). Der Vorschlag landet im Feld mit dem Hinweis „Vorschlag der KI“, nach einer Änderung „KI-Vorschlag, bearbeitet“. Admins erreichen aus der Mediathek die Seite „KI-Alternativtexte“ (`/admin/media/ai`): Zahl der wartenden Bilder mit Link auf den passenden Filter, Start (deaktiviert ohne Key, Model oder Kandidaten), Fortschritt, gespeicherte Texte, Fehler, Kosten und Limit, Pausengrund, Pausieren, Fortsetzen und Abbrechen (nach Rückfrage). Solange der Lauf läuft, lädt die Seite alle 5 s neu; er läuft auch ohne geöffnete Seite weiter.
- **Kategorien / Schlagwörter**, **Menüs**, **Weiterleitungen**. *Präzisiert in M5.1:* Menüs und Weiterleitungen nur für Admins und Editoren. Menüeinträge werden mit Schaltflächen angeordnet (nach oben/unten, ein- und ausrücken), ohne Drag & Drop; gespeichert wird das ganze Menü auf einmal, bei einem Konflikt (409) mit Hinweis wie im Editor. Ziele sind Beiträge oder Seiten und Kategorien oder Schlagwörter (jeweils über eine Suche) oder eine Adresse; ein Ziel, das fehlt oder für den Betrachter nicht sichtbar ist, wird markiert. Die Liste der Weiterleitungen zeigt die Aufrufe und lässt sich durchsuchen.
- **Plugin-Seiten**, z. B. **Kommentare** (Moderation) aus dem Plugin `comments`. *Präzisiert in M6.4:* Menüeinträge und Kacheln kommen aus `pluginPages` (Abschnitt 12). Die Moderation zeigt Reiter je Status mit Anzahl, Aktionen je Kommentar und für die Auswahl; endgültiges Löschen mit Bestätigung nur für Admins und Editoren in *Spam* und *Papierkorb*.
- **Benutzer und Gruppen:** anlegen, einladen, Rolle, Gruppenmitgliedschaft, sperren, Sitzungen beenden, 2FA zurücksetzen (mit Re-Auth und Auditlog). *Ergänzt vor M8:* Autorenfoto je Benutzer.
- **Mein Profil** *(ergänzt vor M8)*: im Benutzermenü für alle Redaktionsmitglieder; zeigt Name, Benutzername und Rolle und setzt das eigene Autorenfoto (5.1) aus der Mediathek, sofort gespeichert.
- **Design:** Theme auswählen, Theme-Einstellungen. Bereiche und Widgets folgen mit dem Layout-Editor (siehe 10.6). *Präzisiert in M6.4:* Designs und Plugins stehen in zugeklappten Abschnitten; zugeklappt sind Name, Version und Zustand zu sehen. *Ergänzt am 13.12.2026:* Darüber steht das **Website-Symbol** (Favicon), gewählt aus der Mediathek oder hochgeladen und sofort gespeichert. Es gehört zur Website und bleibt beim Theme-Wechsel; Themes müssen nichts dafür tun.
- **Plugins:** Liste, aktivieren/deaktivieren, Einstellungen. *Präzisiert in M6.1:* nur für Admins; je Plugin Name, Version, Beschreibung, Zustand, Schalter und ein aus dem Schema erzeugtes Einstellungsformular (Ja/Nein, Zahl, Text, Auswahl).
- **Einstellungen:** Allgemein, Lesen (inkl. beider Startseiten), Permalinks, Sicherheit; Plugin-Einstellungen (z. B. Kommentare) unter Plugins.
- **Sicherheitsprotokoll** (nur Admin): Filterbare Ansicht von `security_event`.

Technisch: Svelte 5 mit Runes, eigener kleiner Router (History API) mit Lazy Loading je Bereich, Texte über ein Wörterbuch je Sprache, Bits UI für Menüs, Dialoge und Auswahllisten. Tiptap über seinen framework-unabhängigen Kern in eigenen Svelte-Komponenten (`injectCSS: false`). Keine Inline-Skripte, keine `style`-Attribute und kein `{@html}` in Komponenten (geprüft per Test), Assets werden nicht als `data:`-URIs eingebettet. Die Anmeldung läuft über die serverseitigen Seiten; schreibende API-Aufrufe tragen das CSRF-Token der Sitzung im Header `X-CSRF-Token`. Die Oberfläche blendet Funktionen nach Rolle aus, die eigentliche Prüfung erfolgt immer im Backend.

---

## 16. WordPress-Importer

### 16.1 Aufruf

```
java -jar nexura-importer.jar \
  --wp-jdbc-url=jdbc:mariadb://host:3306/wordpress \
  --wp-user=… --wp-password-file=/run/secrets/wp_db_password \
  --wp-table-prefix=wp_ \
  --wp-uploads-dir=/pfad/zu/wp-content/uploads \
  [--wp-extra-dir=/wp-content/pcloud=/pfad/zu/dateien]… [--wp-replacements-dir=/pfad/zu/umgepacktem] \
  --wp-site-url=https://alte-domain.de \
  [--dry-run] [--media-originals] [--public-ids=12,34] [--only=users,terms,media,content,comments,menus,settings,redirects]
```

*Präzisiert in M7.2:* Das Passwort der WordPress-Datenbank kommt aus `--wp-password-file` oder der Umgebungsvariable `NEXURA_WP_PASSWORD`; `--wp-password` wird abgelehnt. Nur `jdbc:mariadb://`-Adressen ohne Passwort und ohne `allowLocalInfile`; die Verbindung ist schreibgeschützt (`assureReadOnly`), `LOAD DATA LOCAL` ist aus. Das Tabellenpräfix (Standard `wp_`) darf nur Buchstaben, Ziffern und `_` enthalten (höchstens 32 Zeichen), weil es als einziger Wert in SQL-Text eingesetzt wird. `--wp-uploads-dir` und `--wp-site-url` braucht erst der Schritt `media` bzw. `content` (M7.3). `--report-dir` legt fest, wohin der Bericht geschrieben wird (Standard: aktuelles Verzeichnis). Exit-Codes: 0 ohne Fehler, 1 bei einem fehlgeschlagenen Schritt, 2 bei falschem Aufruf.

Ziel-Datenbank und S3-Zugang kommen aus derselben Konfiguration wie die App. Passwörter werden nicht als Kommandozeilenargument übergeben, sondern aus Dateien bzw. Umgebungsvariablen gelesen. Der Importer verbindet sich zur WordPress-Datenbank nur lesend (Empfehlung: eigener Nur-Lese-Benutzer).

### 16.2 Ablauf (in dieser Reihenfolge)

1. **Benutzer:** `wp_users` + Rolle aus `wp_usermeta` (`{prefix}capabilities`, PHP-serialisiert). administrator → admin, editor → editor, author → author, contributor → contributor, subscriber → member. Importierte Konten mit Rolle oberhalb von `member` erhalten `must_change_password` (siehe 13.5).
   *Präzisiert in M7.2:* Bei mehreren bekannten Rollen gilt die höchste; ohne bekannte Rolle (keine, nicht lesbar oder nur Plugin-Rollen) wird das Konto als inaktives `member` angelegt und im Bericht genannt. Ein Nexura-Konto mit gleichem Benutzernamen oder gleicher E-Mail-Adresse (ohne Beachtung der Groß-/Kleinschreibung) wird verknüpft und nicht verändert; gehören beide zu verschiedenen Konten, wird der Benutzer übersprungen. Ein zweiter Lauf aktualisiert Anzeigename, E-Mail-Adresse, Rolle und Hash nur, solange das Konto unberührt ist (vom Importer angelegt, nie angemeldet, Passwort noch aus WordPress, in Nexura nicht geändert laut Auditlog); sonst nennt der Bericht die Abweichungen. Hashes ohne bekanntes Format werden nicht übernommen, das Konto meldet sich dann über „Passwort vergessen“ an. `user_nicename` (percent-dekodiert) wird zum Slug, `user_registered` zu `created_at`. Jedes angelegte Konto erzeugt das Ereignis `user_imported` im Auditlog.
2. **Taxonomien:** `wp_terms`, `wp_term_taxonomy` (nur `category`, `post_tag`), Hierarchie der Kategorien.
   *Präzisiert in M7.2:* Quelle ist `term_taxonomy_id`. Slugs werden percent-dekodiert und, falls danach nicht gültig, wie Titel transliteriert (`gr%c3%b6%c3%9fere` → `groessere`); jeder geänderte Slug steht im Bericht. Ein vorhandener Begriff mit gleicher Taxonomie und gleichem Slug wird verknüpft. Namen werden von HTML-Entities befreit, Beschreibungen als reiner Text übernommen. Eltern werden vor Kindern importiert; ein Kreis wird beim obersten Glied aufgelöst und gemeldet.
3. **Medien:** Attachments aus `wp_posts`, Datei über `_wp_attached_file`, Alt-Text aus `_wp_attachment_image_alt`. Dateien durchlaufen dieselbe Prüfung und Neukodierung wie Uploads (Abschnitt 11). Nur Originale, keine WP-Thumbnails. SVG-Dateien werden nicht importiert, sondern im Bericht aufgeführt. *Geändert nach M8 (#71; vor M7 waren sie ausgenommen):* Audio- und Videodateien (Formate und Grenze aus 11) werden unverändert übernommen. Dateien außerhalb der Mediathek, auf die Inhalte verweisen, kommen aus `--wp-extra-dir=<URL-Präfix>=<Verzeichnis>` (mehrfach möglich); Quelle im Mapping ist ihr Pfad. Umgepackte Dateien (z. B. MOV → MP4) aus `--wp-replacements-dir` ersetzen die Datei mit demselben Pfad auf der alten Website und angehängter Endung (`…/film.mov.mp4`). Was nicht importiert werden kann, nennt der Bericht; im Inhalt steht dann ein Hinweis mit dem Dateinamen, damit keine Adresse der alten Website zurückbleibt.
   *Präzisiert in M7.3:* Die Datei muss nach Auflösen aller Verweise innerhalb von `--wp-uploads-dir` liegen. Medien mit denselben Bytes wie ein vorhandenes Medium werden mit ihm verknüpft, aber nur mit einem öffentlichen oder einem aus diesem Import (nie mit einem fremden geschützten, 4.3). *Geändert nach M8 (#67):* Medien werden `protected` angelegt. Nach dem Inhaltsschritt werden die Medien `public`, auf die (auch als Link) mindestens ein live veröffentlichter Inhalt verweist, der nach Vererbung `public` ist; alle anderen sind `protected`, auch unbenutzte. Der Bericht nennt die Anzahlen und listet geschützte Medien ohne Verwendung, die Mitglieder nicht abrufen können (z. B. nur aus Menü oder Kommentar verlinkt). Ein zweiter Lauf aktualisiert Alt-Text und Beschriftung, solange das Medium in Nexura unverändert ist (`import_mapping.target_version`). *Präzisiert nach M8 (#96):* Haben mehrere Anhänge dieselbe Datei, pflegt der mit der kleinsten ID Alt-Text und Beschriftung; die übrigen gelten als verknüpft und ändern nichts. Schreibt der Importer ein Medium, hält er die neue Version in allen seinen Mappings dieses Mediums fest; unverändert ist es, solange seine Version der höchsten davon entspricht.
   *Präzisiert vor M7:* „Original“ ist die Datei aus `_wp_attached_file`, also die Hauptdatei, die WordPress selbst ausliefert. Das ist bei im WordPress-Editor bearbeiteten Bildern die bearbeitete Fassung (`-e<zeitstempel>`), bei großen Uploads seit WordPress 5.3 die verkleinerte Fassung (`-scaled`). Mit `--media-originals` nimmt der Importer stattdessen das unverkleinerte Original aus `_wp_attachment_metadata.original_image`, sofern es vorhanden ist und unter `nexura.media.max-upload-size` bleibt; sonst bleibt es bei der Hauptdatei, und der Bericht nennt das Medium. Dateien, die auch als Hauptdatei zu groß sind oder die Prüfung nicht bestehen, werden nicht importiert, sondern im Bericht aufgeführt. Größenvarianten (`-<breite>x<höhe>`) werden nie importiert.
4. **Inhalte:** `post` und `page` mit Status publish, draft, pending, private, future. Keine Revisionen, keine Auto-Drafts. Abbildung der Sichtbarkeit:
   - öffentlich → der Standard `nexura.content.default-visibility` (`members`); Beiträge und Seiten, deren WordPress-ID in `--public-ids` steht, → `public` *(geändert nach M8, #68; vorher immer `public`)*,
   - `private` → `restricted` ohne ACL-Einträge (nur Eigentümer und Admins),
   - passwortgeschützt → `restricted`; das WordPress-Beitragspasswort wird nicht übernommen, der Bericht listet diese Beiträge zur manuellen Freigabe. `private` und passwortgeschützte Inhalte bleiben `restricted`, auch wenn sie in `--public-ids` stehen.
   Der Bericht nennt die Anzahl je Stufe, unbekannte IDs und eine Startseite, die Gäste nicht sehen.
   Beitragsbild aus `_thumbnail_id`, Kommentare-Status, Menüreihenfolge und Elternseite übernehmen.
   *Präzisiert in M7.3:* future → `scheduled` (liegt der Zeitpunkt schon zurück: `published`), private → `published` + `restricted`. `published_at` kommt aus `post_date_gmt` (fehlt es, aus `post_date` in der Zeitzone der Website), Entwürfe haben keins. Slugs werden wie bei Begriffen dekodiert und eindeutig gemacht; Änderungen nennt der Bericht. Seiten werden nach Eltern sortiert importiert, eine fehlende Elternseite entfällt. Ist der Autor nicht importiert (übersprungen, gelöscht), gehört der Inhalt dem ersten aktiven Admin; der Bericht nennt ihn. Ein Inhalt gilt als unberührt, solange `updated_by` leer ist (der Importer setzt es nie, jede Speicherung im Editor schon); nur unberührte Inhalte aktualisiert ein zweiter Lauf. Plugin-Daten (z. B. Lesezeit) ergänzt die App beim nächsten Start.
5. **Kommentare:** nur wenn das Plugin `comments` aktiv ist (über dessen Importschritt), sonst nur ein Hinweis im Bericht. Nur normale Kommentare; Pingbacks/Trackbacks verwerfen. Status übernehmen, IP nur gehasht.
   *Präzisiert in M7.4:* Der Importer schreibt die Tabelle des Plugins (`plg_comments_comment`) selbst mit nativem SQL, statt vom Plugin-Modul abzuhängen (das brächte einen HTTP-Server in das Kommandozeilenwerkzeug); er läuft nur, wenn das Plugin in der Tabelle `plugin` aktiv ist und seine Tabelle existiert (die App lief mit ihm), sonst nennt der Bericht den Grund. `comment_approved` 1 → `approved`, 0 → `pending`, `spam`, `trash`; `post-trashed`, Ping- und Trackbacks entfallen, ebenso Kommentare zu nicht importierten Inhalten. Das HTML wird reiner Text (Absätze und Zeilenumbrüche bleiben, Links als „Text (Adresse)“, eigene Adressen als Pfad). Der Autor ist das importierte Konto, sonst ein Gast mit Name, E-Mail-Adresse und Website (`author_email`, `author_url`, nur für importierte Kommentare). Die IP-Adresse wird nicht gespeichert, auch nicht als Hash: Das täglich wechselnde Salz (2.2) machte einen Hash einer alten Adresse wertlos. Antworten tiefer als `maxDepth` des Plugins hängen am tiefsten erlaubten Vorfahren. Ein zweiter Lauf legt nur neue Kommentare an und ändert oder ersetzt keine vorhandenen (sie werden in Nexura moderiert).
6. **Menüs:** `nav_menu`-Terms und `nav_menu_item`-Posts mit ihren Metadaten.
   *Präzisiert in M7.4:* Seiten und Beiträge werden Inhalts-, Kategorien und Schlagwörter Begriffs-, eigene Links URL-Einträge (eigene Adressen als Pfad); ein leerer Titel wird der Titel des Ziels. Einträge, deren Ziel nicht importiert ist, entfallen samt Untereinträgen. Es gelten die Grenzen des Admins (4 Ebenen, tiefere werden angehoben; 200 Einträge). Ein Menü erhält den Ort, den es im aktiven WordPress-Theme hatte (`nav_menu_locations`), wenn das aktive Nexura-Theme einen Ort dieses Namens hat, er frei ist und der Importer das Theme laden kann (eingebautes Theme oder gemountetes Theme-Verzeichnis); sonst weist der Admin ihn zu. Ein Nexura-Menü mit gleichem Namen wird verknüpft und nicht verändert. Ein zweiter Lauf ersetzt die Einträge nur, solange das Menü in Nexura unverändert ist (`menu.version`). Navigationsmenüs des Block-Editors (`wp_navigation`) nennt nur der Bericht.
7. **Einstellungen:** `blogname`, `blogdescription`, `timezone_string`, `posts_per_page`, `show_on_front`, `page_on_front`, `permalink_structure`, `date_format`.
   *Präzisiert in M7.2:* `blogname` → `site.title`, `blogdescription` → `site.tagline`, `timezone_string` → `site.timezone` (ist sie leer, wird ein ganzzahliger `gmt_offset` zu `Etc/GMT∓n`, sonst bleibt die Zeitzone), `posts_per_page` → `reading.posts_per_page` (1–100), `show_on_front`/`page_on_front` → `reading.front_page_public` (`posts` oder die ID der importierten Seite; ist sie nicht importiert, bleibt die Startseite). `permalink_structure` wird nur übernommen, wenn sie genau einem Nexura-Muster entspricht (`/%year%/%monthnum%/%postname%/`, `/%postname%/`, `/blog/%postname%/`); sonst bleibt das Muster, und die alten Adressen werden weitergeleitet (Schritt 8). `date_format` hat kein Gegenstück und steht nur im Bericht.
8. **Weiterleitungen:** Wenn alte URLs nicht dem neuen Permalink-Schema entsprechen, `redirect`-Einträge (301) anlegen.
   *Präzisiert in M7.4:* Eigener Schritt `redirects` nach den Einstellungen. Die alte Adresse wird wie in WordPress gebildet: Beiträge nach `permalink_structure` (`%year%`, `%monthnum%`, `%day%`, `%hour%`, `%minute%`, `%second%`, `%postname%`, `%post_id%`, `%category%`, `%author%`), Seiten aus der Slug-Kette (mit `/index.php` davor, wenn die Struktur so beginnt), Archive aus dem statischen Anfang der Struktur, `category_base`/`tag_base` und Slug (Kategorien mit Eltern); WordPress in einem Unterverzeichnis (`home`) wird berücksichtigt. *Geändert nach M8 (#70):* Eine Weiterleitung bekommen alle veröffentlichten Inhalte, deren Zeitpunkt erreicht ist, unabhängig von der Sichtbarkeit, und importierte Begriffe. Die von Inhalten nennen den Inhalt statt des Pfads (5.3), so verraten sie keinen Slug geschützter Inhalte (8.1); von früheren Läufen angelegte werden umgestellt. Keine Weiterleitung, wenn alte und neue Adresse gleich sind oder die alte Adresse eine Nexura-Adresse ist. Eine vorhandene Weiterleitung mit gleicher Quelle bleibt; eine vom Importer angelegte bekommt beim nächsten Lauf das neue Ziel. Einfache Permalinks (`?p=123`) lassen sich nicht weiterleiten (Weiterleitungen vergleichen nur Pfade).

### 16.3 Inhaltsumwandlung

- Gutenberg-Kommentare entfernen; bekannte Core-Blöcke (`core/image`, `core/gallery`, `core/embed`, `core/columns`, `core/quote`, `core/code`, `core/table`, `core/buttons`) so umschreiben, dass Tiptap sie später korrekt erkennt. `alignwide`/`alignfull` werden auf `align` übertragen.
- Shortcodes: `[caption]` → Bild mit Bildunterschrift, `[gallery ids="…"]` → Galerie, `[embed]` → Embed. Unbekannte Shortcodes bleiben als Text und erscheinen im Bericht.
- URLs auf `wp-content/uploads/…` (inkl. Größenvarianten wie `-300x200.jpg`) werden auf die neuen Medien-URLs umgeschrieben und in `content_media` eingetragen.
- Interne Links auf die alte Domain (und auf `base-url`) werden in relative Pfade umgewandelt (Normalisierung aus 7.2); importierte Inhalte enthalten keine absolute Adresse der alten oder neuen Website.
- Ergebnis wird sanitisiert in `body_legacy_html` gespeichert.

*Entschieden in M7.3 (statt der beiden letzten Punkte):* Gutenberg-Blöcke und klassisches HTML werden in ein Dokument (7.1) umgewandelt:
- paragraph, heading (h1 → Ebene 2), list, quote/pullquote, separator, image (über die ID oder die Adresse, auch Größenvarianten), gallery, embed, columns/column (2–3 Spalten; sonst untereinander), buttons/button (`is-style-outline` → `secondary`), code/preformatted, table und html werden ihre Gegenstücke; group, cover, details und media-text werden ausgepackt.
- Embeds: YouTube, Vimeo und Datawrapper bleiben Embeds (Diagramme mit Höhe und Titel aus der von WordPress gespeicherten oEmbed-Antwort, `_oembed_*`, oder aus dem iframe selbst), alle anderen (auch eingebettete eigene Beiträge) werden ein Absatz mit Link; fremde Anbieter nennt der Bericht. iframes dieser Anbieter in html-Blöcken werden ebenfalls Embeds.
- Dynamische Blöcke (Abfragen, neueste Beiträge, Beitragstitel u. Ä., Social Links, Kommentarformular, Navigation …) entfallen und erscheinen im Bericht; Spacer entfallen still.
- Elemente ohne Gegenstück werden ein `html`-Block, der beim Speichern sanitisiert wird; darin werden Links und Bilder wie im übrigen Inhalt umgeschrieben. Weil nur Admins Inhalte mit `html`-Block speichern dürfen, listet der Bericht diese Inhalte.
- Audio und Video (Blöcke, `<audio>`/`<video>`, Shortcodes, `media-text` mit Video, Embeds und einzelne Zeilen mit der Adresse einer Datei) werden `audio`- und `video`-Blöcke nach der Art des importierten Mediums (#71). Eine eigene Datei, die nicht importiert wurde, wird ein Hinweis „Audio „<datei>“ wurde nicht übernommen.“, eine fremde ein Absatz mit Link und ein Eintrag im Bericht; ein Link auf eine nicht importierte Datei wird Text mit dem Hinweis „(Datei „<datei>“ nicht übernommen)“. Bilder von fremden Servern entfallen und stehen im Bericht.
- Eigene Adressen (`--wp-site-url`, die Optionen `home` und `siteurl`, `base-url`) werden zu Pfaden, auch ausgeschriebene Adressen im Text; Links auf Dateien werden zur Adresse des Mediums (`/media/<id>/original.<ext>`). Eine Domain im Fließtext („famz.example ist …“) ist keine Adresse und bleibt.

### 16.4 Anforderungen

- **Idempotent** über `import_mapping`: erneute Läufe aktualisieren statt zu duplizieren.
- **Transaktional je Schritt.** *Präzisiert in M7.3:* außer dem Medien-Schritt: Er speichert jedes Medium einzeln (erst die Datei im Bucket, dann die Zeile; scheitert die Zeile, wird die Datei entfernt), weil Dateien sich nicht zurückrollen lassen und die Neukodierung außerhalb jeder Transaktion läuft. Ein fehlerhaftes Medium steht im Bericht und hält den Schritt nicht auf. Im Dry-Run läuft auch er in der Gesamttransaktion, schreibt nichts in den Bucket und setzt sie für die Neukodierung aus.
- **`--dry-run`:** liest und wandelt alles um, schreibt nichts.
- **Bericht** auf der Konsole und als `import-report-<zeitstempel>.md` (Anzahlen, Warnungen, fehlende Dateien, unbekannte Shortcodes, passwortgeschützte Beiträge, nicht importierte Dateien). Der Bericht enthält keine Passwort-Hashes oder E-Mail-Adressen.
- Ein kleiner PHP-Unserializer (nur lesend, mit Größen- und Tiefenbegrenzung) wird im Importer implementiert.

*Präzisiert in M7.2:* Schlägt ein Schritt fehl, wird er zurückgerollt und die folgenden Schritte laufen nicht, weil sie auf seinen Mappings aufbauen. Der Dry-Run führt alle Schritte in **einer** Transaktion aus, die am Ende zurückgerollt wird; spätere Schritte sehen die Mappings früherer wie im echten Lauf. Was sich nicht zurückrollen lässt (Auditlog, S3-Uploads in M7.3), geschieht im Dry-Run nicht. Der Bericht nennt Benutzer mit WordPress-ID und Login (Logins mit `@` ohne Login), Fehlermeldungen ohne E-Mail-Adressen. Der Unserializer kennt nur `N`, `b`, `i`, `d`, `s` und `a`; Objekte, Referenzen und Enums lehnt er ab (höchstens 1 MiB, Tiefe 16, 10 000 Elemente). Der Schreibweg ohne Sitzung liegt in `core.importing`, das Lesen und Umwandeln der WordPress-Daten im Modul `importer`.

---

## 17. Betrieb

### 17.1 Docker Compose

- Dienste: `nexura`, `postgres`, `garage`. Internes Netzwerk für Datenbank und Storage; nur `nexura` veröffentlicht einen Port (standardmäßig nur auf `127.0.0.1` für den Reverse Proxy).
- Container-Härtung gemäß 2.3; Healthchecks für alle Dienste.
- Ein Init-Skript legt die Datenbankrollen (Migration, Anwendung) mit minimalen Rechten an.
- Garage: `garage.toml.example` für Single-Node, Skript zur Erstinitialisierung (Layout, Bucket `media`, Schlüssel nur für diesen Bucket). Konfigurationsschlüssel gegen die Doku der gepinnten Version prüfen. S3-Zugriff mit Path-Style-Access und Endpoint-Override.
- Multi-Arch-Images (`linux/arm64`, `linux/amd64`), JVM-Speicher über Umgebungsvariablen begrenzbar.
- Konfiguration ausschließlich über Umgebungsvariablen, `.env` bzw. Docker Secrets; `.env.example` dokumentiert alle Werte ohne echte Geheimnisse.
- Die App läuft hinter einem Reverse Proxy, der TLS terminiert.

### 17.2 Backup

Skript in `deploy/scripts/`: `pg_dump` plus Spiegelung des Buckets, **verschlüsselt** abgelegt (z. B. mit restic). Datenbank und Bucket werden immer gemeinsam gesichert. Wiederherstellung in `docs/operations.md` beschrieben und getestet.

*Präzisiert in M8.1:* `deploy/scripts/backup.sh` schreibt `pg_dump` (Format custom) und eine Kopie des Buckets `media` (rclone) als **einen** restic-Snapshot in ein lokales Verzeichnis (`NEXURA_BACKUP_REPO`); der Dump entsteht vor der Bucket-Kopie, weil Medien nur weich gelöscht werden. Jeder Lauf löscht alte Snapshots nach der Aufbewahrung (täglich, wöchentlich, monatlich) und prüft das Repository. Das Passwort ist das Docker Secret `restic_password`. `secrets/`, `.env`, `garage.toml` und Themes sind nicht im Backup und werden getrennt offline gesichert. `deploy/scripts/restore.sh` ersetzt Datenbank (`pg_restore --clean --create`) und Bucket-Inhalt aus einem Snapshot; die Werkzeuge laufen als gehärtete Einmal-Container des Compose-Profils `backup`. Der CI-Job `stack` prüft Backup und Wiederherstellung nach dem Löschen aller Volumes.

### 17.3 Beobachtbarkeit

SmallRye Health (`/q/health`), strukturierte Logs ohne personenbezogene Daten oder Geheimnisse, optional Metriken über Micrometer. Management-Endpunkte (`/q/*`) sind von außen nicht erreichbar.

---

## 18. Tests und Qualität

- Unit-Tests für Renderer, Schema-Validierung (Editor-Dokumente und Widget-Einstellungen), Template-Auflösung inkl. Layout-Varianten, Sanitizer, Permalink-Auflösung, Zugriffskontrolle, Passwort-Verifikation (WordPress-Testvektoren), TOTP-Ablauf, PHP-Unserializer.
- **Berechtigungsmatrix-Tests** für jede Rolle × jede Sichtbarkeit × jede Operation, inklusive Listen, Suche, Feeds, Sitemap, Medien, Kommentare und Widgets mit Inhaltslisten.
- **Architekturtests** (ArchUnit): jeder Endpunkt mit Berechtigungsannotation; kein Zugriff auf Repositories aus REST-Ressourcen, Templates oder Widget-Typen; keine Entities in API-Antworten.
- Integrationstests mit Quarkus Dev Services (PostgreSQL; S3 über die Dev Services der S3-Extension).
- Importer-Tests gegen eine WordPress-Beispieldatenbank (MariaDB-Testcontainer mit SQL-Fixture) inkl. Uploads-Verzeichnis.
- Sicherheitstests: Header, Cookie-Attribute, CSRF, Rate-Limits, Session-Timeouts, Re-Auth, Upload-Validierung (manipulierte Dateien), Sanitizer gegen bekannte XSS-Payloads.
- CI: Build, Tests, Abhängigkeits- und Image-Scan, Secret-Scan, statische Analyse, ZAP-Scan (seit M8.3 Full Scan).
- Admin: Vitest für Komponenten und Services.
- Jeder Meilenstein endet mit grünem Build (`mvn verify`), aktualisierter Dokumentation und Sicherheitsreview.

---

## 19. Meilensteine

Jeder Meilenstein ist für sich lauffähig. Nach jedem Meilenstein kurz zusammenfassen, was umgesetzt wurde und was offen ist.

*Umgestellt nach M2:* Kommentare sind ein Plugin und gehören zu M6; die Website-Vervollständigung rückt auf M5, der Importer auf M7, damit er Kommentare in das Plugin importieren kann.

**M0 – Gerüst und Sicherheitsbasis**
Maven-Multi-Modul, Quarkus-App startet, Flyway-Basismigration, getrennte Datenbankrollen, Compose-Stack mit gehärteten Containern und internem Netzwerk, Security-Header, CI mit Tests, Scans und Secret-Scan, `docs/security.md` mit ASVS-Checkliste.
*Abnahme:* `docker compose up` startet alle Dienste; nur die App ist erreichbar; `/q/health` liefert UP; CI ist grün.

**M1 – Inhalte, Zugriffskontrolle, öffentliche Website**
Entities und Services für Content, Terms, Users, Groups, Settings; `AccessControl` mit Sichtbarkeit, ACL und Vererbung; Renderer für alle v1-Blocktypen; Standard-Theme (Tailwind, mobile-first) mit Template-Hierarchie inkl. Layout-Varianten; Bereiche und v1-Widget-Typen mit Belegung aus `defaultWidgets` (Kopf- und Fußzeile, Seitenleiste und Startseite darüber aufgebaut, siehe 10.6); öffentliche Startseite; Routen aus 8.1 ohne Konto-Funktionen, Suche und Feeds; Seed-Daten.
*Abnahme:* Inhalte aller Sichtbarkeitsstufen werden korrekt gerendert bzw. verborgen, auch in Widgets; Berechtigungsmatrix-Tests für Lesen sind grün; ein Seed-Beitrag mit Layout-Variante nutzt das passende Template; das Theme funktioniert von Smartphone- bis Desktop-Breite.

**M2 – Authentifizierung und Mitgliederbereich**
Login mit serverseitigen Sitzungen, TOTP-Pflicht, Recovery-Codes, Re-Auth, Passwort-Reset und Einladungen per E-Mail, Konto-Seite, Login-Drosselung, Auditlog; Mitglieder-Startseite; `members`- und `restricted`-Inhalte für angemeldete Benutzer.
*Abnahme:* Alle Abläufe aus Abschnitt 13 sind getestet; Sitzungen lassen sich einzeln beenden; Mitglieder sehen genau die für sie freigegebenen Inhalte.

**M3 – REST API und Admin**
CRUD-Endpunkte für Inhalte (inkl. ACL), Taxonomien, Benutzer und Gruppen; OpenAPI-Export, generierter Client; Admin mit Tiptap-Editor (alle v1-Blöcke, Ausrichtungen), Auswahl der Layout-Variante, Berechtigungsdialog, Autosave, Vorschau, geplante Veröffentlichung, Konflikterkennung.
*Abnahme:* Ein Beitrag lässt sich im Admin anlegen, mit allen Blocktypen bearbeiten, für eine Gruppe freigeben, planen und erscheint pünktlich nur für die Berechtigten. Berechtigungsmatrix-Tests für Schreiben und Löschen sind grün.

**M4 – Medien**
Upload mit Prüfung und Neukodierung, privater Bucket, öffentliche und geschützte Medien, Bildvarianten, Mediathek und Auswahl-Dialog.
*Abnahme:* Bilder erscheinen mit `srcset`; geschützte Medien sind ohne Berechtigung nicht abrufbar; manipulierte Dateien werden abgewiesen.

**M5 – Website-Vervollständigung**
Menüs, Suche, Feeds, Sitemap, robots.txt, security.txt, SEO-Metadaten, Weiterleitungen im Admin, Caching.
*Abnahme:* Feeds und Sitemap enthalten nur öffentliche Inhalte; Lighthouse-Werte des Standard-Themes für SEO und Barrierefreiheit ≥ 90 auf Mobil und Desktop. *Geprüft in M5.4* mit `deploy/scripts/lighthouse.sh` (Ergebnisse in `docs/themes.md`).

**M6 – Plugins, Themes und Kommentare**
`plugin-api` (inkl. `WidgetType`, Admin-Seiten, Sicherheitsbausteine für Formulare), Plugin-Verwaltung, Beispiel-Plugin `reading-time`, Plugin `comments` gemäß Abschnitt 9 inkl. Moderation, Themes aus `/data/themes`, Theme-Einstellungen, Dev-Mode, `docs/themes.md` (inkl. Bereiche, Widgets, Layout-Varianten) und `docs/plugins.md`.
*Abnahme:* Ein zweites Theme (ohne Tailwind, mit eigenen Bereichen und Layout-Varianten) lässt sich aktivieren; Inhalte mit einer Layout-Variante, die das neue Theme nicht kennt, werden mit dem Standard-Template angezeigt; beide Plugins funktionieren und lassen sich deaktivieren, ohne dass Inhalte brechen; der Spam-Schutz für Kommentare greift.

**M7 – WordPress-Importer**
Vollständiger Ablauf aus Abschnitt 16 inkl. Bericht, Dry-Run, Idempotenz und Sichtbarkeitsabbildung; Kommentare über den Importschritt des Plugins `comments`; Login mit importierten Passwörtern; Normalisierung eigener absoluter Adressen beim Speichern (7.2).
*Abnahme:* Import der Beispieldatenbank ohne Fehler (*präzisiert vor M7:* lokal eine Teilmenge einer produktiven WordPress-Seite aus `importer/dev/wp-subset.sh`, die wegen personenbezogener Daten nicht ins Repository gehört; automatische Tests nutzen erfundene Fixtures); zweiter Lauf ohne Duplikate; importierte Benutzer melden sich mit altem Passwort an und werden zu Passwortwechsel bzw. 2FA geführt; alte URLs leiten korrekt weiter; nach dem Import enthält die Datenbank weder die alte Domain noch `base-url`.

*Eingeschoben vor M8 (abgeschlossen):* Erweiterungen für Nachrichtenportale (Format-Kennzeichnung von Beiträgen auch in Listen, Autorenfoto, ~~mehrere Autoren je Beitrag~~ *(gestrichen)*, weitere Darstellungsformen für Widgets, kompakte Schlagwort-Wolke, dazu Social-Media-Links über den Menü-Ort `social`), danach ein Theme für die FamZ. Das Theme `famz` liegt nicht in diesem Repository, sondern in einem eigenen Theme-Repository.

**M8 – Betrieb und abschließende Härtung**
Verschlüsseltes Backup und getestete Wiederherstellung, Multi-Arch-Images, optionale IP-Beschränkung für den Admin, vollständiger ZAP-Scan ohne offene Befunde der Stufe Mittel oder höher, ASVS-Checkliste vollständig.
*Abnahme:* Stack läuft auf einem ARM64-Gerät; Backup und Wiederherstellung sind geprüft; Sicherheitsreview abgeschlossen.
*Präzisiert vor M8:* Aufgeteilt in M8.1 (Backup und Wiederherstellung), M8.2 (IP-Beschränkung für den Admin), M8.3 (ZAP-Scan) und M8.4 (ASVS-Checkliste und Abschlussreview). Das Backup sichert mit restic in ein lokales Verzeichnis (ein Snapshot aus `pg_dump` und Bucket-Spiegel); die Wiederherstellung wird in CI und einmal auf dem Test-System geprüft. Die IP-Beschränkung greift in der App (13.4). Der ZAP-Scan ist ein aktiver Full Scan der öffentlichen Website ohne Anmeldung; Admin und API decken die Tests ab. Die Multi-Arch-Images baut CI weiterhin ohne Registry; die ARM64-Abnahme belegt das Test-System (aarch64). *Präzisiert in M8.4:* Die Checkliste steht Anforderung für Anforderung in `docs/asvs.md` (ASVS 5.0.0; L1 und L2, für V6–V8 auch L3). Begründete Abweichungen: keine TLS zwischen App, PostgreSQL und Garage im internen Netz eines Hosts, kein Virenscanner (Bilder werden neu kodiert, PDFs nur von der Redaktion und mit Sandbox-CSP), keine 2FA-Pflicht für Mitglieder, Admin und Website auf einem Origin.
*Abgeschlossen am 2026-11-27:* Backup und Wiederherstellung auf dem ARM64-Testsystem mit echten Daten geprüft (Daten und Medien vorher und nachher identisch), CI-Job `stack` mit Wiederherstellung nach Löschen aller Volumes und ZAP Full Scan ohne Befund Mittel oder höher grün, ASVS-Checkliste ohne offene Anforderungen (`docs/asvs.md`), Sicherheitsreview im Review-Protokoll von `docs/security.md`.

---

## 20. Spätere Ausbaustufen

- **Versionierung von Beiträgen:** Empfohlen ist **Hibernate Envers** (Quarkus-Extension). Envers schreibt Revisionen in derselben Transaktion in Audit-Tabellen, braucht keine zusätzliche Infrastruktur und erlaubt Vergleichen und Wiederherstellen. Change Data Capture mit **Debezium** ist erst sinnvoll, wenn Änderungen zusätzlich an andere Systeme fließen sollen; es benötigt weitere Dienste (Kafka oder Debezium Server) und ist für die Historie innerhalb von Nexura nicht nötig. v1 bereitet das vor durch `version`, `updated_by` und `updated_at` sowie dadurch, dass Inhalte nur über Services geändert werden.
- **Layout-Editor:** Widgets im Admin per Drag & Drop den Bereichen zuordnen, mit Entwurf, Vorschau und Veröffentlichung; weitere Widget-Typen (`text`, `html`, `page-content`); optional Standard-Layout je Kategorie. Umsetzung mit Drag & Drop im Svelte-Admin und aus dem JSON-Schema erzeugten Formularen, kein Page-Builder-Framework (GrapesJS u. Ä. erzeugen eigenes HTML/CSS und passen nicht zu CSP und serverseitigem Rendering). v1 bereitet das vor durch Bereiche, Widget-Typen mit Schema und `defaultWidgets` (siehe 10.6). Datenmodell und Theme-Format ändern sich dadurch nicht inkompatibel.
- Passkeys (WebAuthn).
- Direkt-Uploads per Presigned URL.
- Editor-Erweiterungen durch Plugins (eigene Blöcke im Admin).
- SVG-Uploads mit strenger Sanitisierung.
- Selbstregistrierung mit Freigabe durch Admins.
- Anonyme Kommentare mit Cloudflare Turnstile (in M6.3 bewusst nicht umgesetzt): bräuchte anonyme Plugin-Endpunkte, ein Formular-Token ohne Sitzung trotz Render-Cache und `challenges.cloudflare.com` in der CSP.
- Datenexport und Kontolöschung für Benutzer (DSGVO-Auskunft).

---

## 21. Konventionen für die Umsetzung

- Code, Bezeichner und Commit-Messages auf Englisch; Benutzeroberfläche und Endnutzer-Dokumentation auf Deutsch.
- Keine Geschäftslogik in REST-Ressourcen oder Templates; Services in `core`.
- DTOs/Records an der API-Grenze, keine Entities nach außen.
- Konfiguration über `@ConfigMapping` mit Präfix `nexura.`; sicherheitsrelevante Einstellungen haben sichere Standardwerte, unsichere Werte werden in Produktion beim Start abgelehnt.
- Keine eigene Kryptografie; etablierte Bibliotheken verwenden.
- Abhängigkeiten sparsam halten; vor neuen Abhängigkeiten kurz begründen.
- Bei Unklarheiten in dieser Spezifikation nachfragen, statt Annahmen stillschweigend zu treffen.

---

## 22. Offene Punkte

1. ~~**Bildverarbeitung:**~~ *Entschieden (M4):* **libvips-CLI als Kindprozess** im App-Image (Alpine-Paket `vips-tools`), Java bleibt bei 21. Verglichen wurden auf Alpine/musl für amd64 und arm64 ImageIO mit TwelveMonkeys (kein WebP-Encoder), zusätzlich webp-imageio (glibc-Bibliothek, braucht ausführbares `/tmp`) und vips-ffm (braucht Java 22+, dekodiert im JVM-Prozess). Den Ausschlag gibt die Isolation: Ein Fehler im Decoder durch eine manipulierte Datei beendet nur den Kindprozess, Speicher und Laufzeit sind vom Betriebssystem begrenzt. libvips kodiert WebP und kann später AVIF. Dev-Modus und Tests rufen dasselbe vips über `docker exec` in einem Container aus der Image-Stufe `runtime-base` auf.
2. ~~**Permalink-Standard:**~~ *Entschieden (M1):* Voreinstellung `/{yyyy}/{mm}/{slug}`. Alle drei Muster aus 8.1 sind umgesetzt; der Importer kann das bestehende WordPress-Schema übernehmen. *Vorschlag, noch zu bestätigen:* Beim Muster `/{slug}` gewinnt bei gleichem Slug die Seite (so umgesetzt).
3. ~~**UI-Bibliothek im Admin:**~~ *Entschieden (M3):* Svelte 5 mit Vite statt Angular, dazu Tailwind CSS 4 und Bits UI. Svelte legt Komponenten-CSS beim Build als Dateien ab und animiert über die Web Animations API; Bits UI positioniert über CSSOM. Damit gilt die strikte CSP ohne Nonce, und `index.html` bleibt statisch (geprüft mit einem Produktions-Build unter der echten CSP). SvelteKit wird nicht verwendet, weil sein statischer Build ein Inline-Bootstrap-Skript erzeugt.
4. ~~**E-Mail-Versand:**~~ *Entschieden (M2):* Quarkus Mailer über SMTP (`NEXURA_MAIL_*`, Passwort als Secret `smtp_password`); in Produktion Pflicht. In der Entwicklung fängt Mailpit alle Mails ab, in Tests der Mock-Mailer. Mails sind reiner Text.
5. **Name:** Das Projekt heißt „Nexura“ (früherer Arbeitstitel „Pagewright“, wegen eines Namensproblems vor dem ersten Check-in geändert). Markenrecherche für „Nexura“ (EUIPO, USPTO, Klassen 9 und 42) vor einer Veröffentlichung.
6. ~~**`comments_enabled`:**~~ *Entschieden (M6):* Die Spalte `content.comments_enabled` bleibt im Kern als generischer Schalter, den der Editor immer anbietet. Ist das Plugin `comments` deaktiviert, hat er keine Wirkung.
7. ~~**KI-Anbindung:**~~ *Entschieden (#101, 04.12.2026):* OpenRouter als einziger Anbieter, über den JDK-HTTP-Client ohne neue Abhängigkeit; fester Host, festes Model aus der Konfiguration, nur Endpunkte ohne Datenspeicherung. Im Kern statt als Plugin, weil das Medium neue Felder bekommt. Erste Anwendung sind Alternativtexte für Bilder (11); Audio und Video (Transkription) sind ein eigenes Thema.
