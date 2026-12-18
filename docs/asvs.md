# ASVS-5.0-Checkliste

Abgleich von Nexura mit dem [OWASP Application Security Verification Standard 5.0.0](https://github.com/OWASP/ASVS/tree/v5.0.0/5.0)
(SPEC §2): **Level 2 für das Gesamtsystem**, für Authentifizierung (V6), Sitzungen (V7) und
Zugriffskontrolle (V8) zusätzlich die Level-3-Anforderungen. In der Liste stehen deshalb alle
Anforderungen der Stufen 1 und 2 und die der Stufe 3 aus V6 bis V8. Eine nicht erfüllte
L3-Anforderung ist eine dokumentierte Abweichung, kein Mangel.

Die Anforderungstexte stehen nicht hier, sondern im ASVS (Link je Kapitel; der Standard steht unter
CC BY-SA 4.0). Die einzelnen Maßnahmen mit Code und Tests beschreibt [security.md](security.md);
diese Liste verweist darauf. Alle Klassen-, Test- und Methodennamen in Backticks wurden beim
Erstellen automatisch gegen das Repository geprüft.

Status: ✅ erfüllt · 🟡 teilweise erfüllt (Rest begründet) · ⚠️ bewusste, begründete Abweichung ·
➖ nicht anwendbar · ⏳ offen

Stand: M8.4, 2026-11-27; ergänzt um den Liveblog (#118) am 2026-12-11 und den Liveblog als Ticker (#127) am 2026-12-18.


## Übersicht

| Kapitel | Anforderungen | ✅ | 🟡 | ⚠️ | ➖ | ⏳ |
|---|---|---|---|---|---|---|
| [V1 Encoding and Sanitization](#v1-encoding-and-sanitization) | 27 | 20 | 0 | 0 | 7 | 0 |
| [V2 Validation and Business Logic](#v2-validation-and-business-logic) | 11 | 11 | 0 | 0 | 0 | 0 |
| [V3 Web Frontend Security](#v3-web-frontend-security) | 19 | 17 | 0 | 1 | 1 | 0 |
| [V4 API and Web Service](#v4-api-and-web-service) | 10 | 4 | 0 | 0 | 6 | 0 |
| [V5 File Handling](#v5-file-handling) | 9 | 7 | 0 | 1 | 1 | 0 |
| [V6 Authentication](#v6-authentication) | 47 | 29 | 3 | 3 | 12 | 0 |
| [V7 Session Management](#v7-session-management) | 19 | 14 | 1 | 2 | 2 | 0 |
| [V8 Authorization](#v8-authorization) | 13 | 9 | 2 | 1 | 1 | 0 |
| [V9 Self-contained Tokens](#v9-self-contained-tokens) | 7 | 0 | 0 | 0 | 7 | 0 |
| [V10 OAuth and OIDC](#v10-oauth-and-oidc) | 29 | 0 | 0 | 0 | 29 | 0 |
| [V11 Cryptography](#v11-cryptography) | 14 | 12 | 0 | 0 | 2 | 0 |
| [V12 Secure Communication](#v12-secure-communication) | 9 | 5 | 0 | 2 | 2 | 0 |
| [V13 Configuration](#v13-configuration) | 13 | 12 | 1 | 0 | 0 | 0 |
| [V14 Data Protection](#v14-data-protection) | 9 | 9 | 0 | 0 | 0 | 0 |
| [V15 Secure Coding and Architecture](#v15-secure-coding-and-architecture) | 13 | 12 | 0 | 0 | 1 | 0 |
| [V16 Security Logging and Error Handling](#v16-security-logging-and-error-handling) | 16 | 15 | 1 | 0 | 0 | 0 |
| [V17 WebRTC](#v17-webrtc) | 7 | 0 | 0 | 0 | 7 | 0 |
| **Summe** | **272** | **176** | **8** | **10** | **78** | **0** |

## Dokumentation, die der ASVS verlangt

Mehrere Anforderungen verlangen eine Dokumentation (z. B. V2.1, V6.1, V11.1, V13.1, V14.1, V15.1,
V16.1). Sie steht hier gesammelt; Einzelheiten verweisen auf SPEC, [operations.md](operations.md)
und [security.md](security.md).

### Eingaben und Grenzen

Alle Prüfungen laufen serverseitig in `core`; das Admin prüft nur zur Bedienung. Fehler sind 422 mit
einer Liste `errors: [{field, message}]`.

| Eingabe | Regeln | Grenzen | Umsetzung |
|---|---|---|---|
| Editor-Dokument | Schema aus erlaubten Knoten, Attributen und Marks (SPEC §7.1); `html`-Block nur für Admins; Link-URLs nach `UrlPolicy` | Tiefe 24, 20 000 Knoten, 100 000 Zeichen Text | `DocumentSchema` |
| Inhalt | Titel, Slug (Muster, eindeutig, reservierte Pfade), Status und Veröffentlichungsdatum gemeinsam, Elternseite lesbar und ohne Zyklus, Layout und Format aus festen Listen | Seitengröße der Listen höchstens 100; Filter und Sortierung nur aus Allowlists | `ContentEditor`, `ContentQuery` |
| Terme, Benutzer, Gruppen | Slug-Muster und Eindeutigkeit, Kategorie-Eltern ohne Zyklus, E-Mail eindeutig ohne Groß-/Kleinschreibung, Anzeigename ohne Steuerzeichen, Rollen aus fester Liste | – | `TermManager`, `UserManager`, `GroupManager` |
| Menüs, Weiterleitungen | Ort muss vom aktiven Theme angeboten werden; Links nach `UrlPolicy`; Quellen ohne Systempfade, keine Schleifen | 200 Einträge, 4 Ebenen je Menü | `MenuService`, `RedirectService` (SPEC §14) |
| Widget- und Theme-Einstellungen | Teilmenge von JSON Schema je Widget bzw. Theme | wie im Schema | `SettingsSchema` |
| Passwörter | NIST SP 800-63B, siehe „Authentifizierung“ | 12 bis 128 Zeichen | `PasswordPolicy` |
| Kommentare (Plugin) | reiner Text, nur Angemeldete, Inhalt lesbar und offen, Zeitstempel und Honeypot | Länge und Anzahl je Stunde als Plugin-Einstellung | `CommentService` |
| Liveblog-Einträge (Plugin, #118, #127) | Text mit kleinem Markup (`Markup`), nur mit Schreibrecht am Beitrag mit Format `liveblog`, neue nur solange nicht beendet; Label nur aus der Liste der Einstellungen (unverändert erlaubt), Überschrift einzeilig normalisiert | Länge als Plugin-Einstellung (`maxEntryLength`, 100–20 000, Standard 5000), Überschrift 200, Label 40 Zeichen (auch als `CHECK` in der Tabelle) | `LiveblogService` |
| Liveblog-Stream (Plugin, #118) | nur Angemeldete mit Leserecht; `after` und `Last-Event-ID` nur als Zahl (ungültig: Wert der Seite) | `maxStreams` insgesamt, `maxStreamsPerUser`, darüber 429; höchstens 30 Minuten je Stream | `LiveblogStreamResource`, `LiveblogHub` |
| HTTP | Body | 11 MiB je Anfrage (Uploads 10 MiB, Upload-Teile 8 MiB) | `quarkus.http.limits.max-body-size` |

Grenzen je Benutzer und global: Anmeldedrosselung je Konto und IP-Hash („Authentifizierung“),
Upload-Rate je Benutzer (`UploadThrottle`), höchstens 3 offene Uploads in Teilen je Benutzer und
4 Teile gleichzeitig im Speicher (`MediaUploads`), ein Bild-Worker für die ganze Installation, höchstens
`max-concurrent` Passwort-Hashes gleichzeitig, Kommentar-Rate je Benutzer, offene Liveblog-Streams
insgesamt und je Benutzer.

### Uploads

| Feature | Typen (nur nach Dateisignatur) | Größe | Weitere Grenzen |
|---|---|---|---|
| Mediathek (Redaktion) | JPEG, PNG, GIF, WebP (neu kodiert zu WebP/JPEG/PNG), PDF, MP3, M4A, MP4, WebM (unverändert) | 10 MiB (`NEXURA_MEDIA_MAX_UPLOAD_SIZE`) | JPEG/PNG/GIF höchstens 25 MP, WebP 12 MP, geprüft vor dem Dekodieren; vips mit 30 s und 512 MiB je Prozess |
| Mediathek, Upload in Teilen | MP3, M4A, MP4, WebM (unverändert; Signatur am ersten Teil und nach dem Zusammenfügen) | 1 GiB (`NEXURA_MEDIA_MAX_AV_SIZE`), je Teil genau 8 MiB | 3 offene je Benutzer, Ablauf nach 24 h |

Keine Archive, kein SVG, keine weiteren Upload-Wege. Dateinamen dienen nur der Anzeige und werden
bereinigt, die Ablage nutzt interne Schlüssel. Einzelheiten in SPEC §11 und
[operations.md](operations.md) („Medien“).

### Authentifizierung

**Anmeldewege** (alle enden in derselben serverseitigen Sitzung, außer API-Tokens):

| Weg | Faktoren | Schutz |
|---|---|---|
| Benutzername oder E-Mail und Passwort | 1 (Mitglieder), mit TOTP 2 (Redaktion: Pflicht) | Drosselung, gleiche Antwort für unbekannte Konten, Argon2id |
| Zweiter Faktor: TOTP oder Recovery-Code | zweiter Faktor | Drosselung (eigene Aktion), Code je Zeitschritt bzw. Code einmal |
| Vertrauenswürdiges Gerät (seit 02.12.2026) | ersetzt den zweiten Faktor beim Login, nicht bei der Re-Auth | nur nach bestätigtem zweitem Faktor und auf Wunsch; Cookie mit 256 Bit (`__Host-`, `HttpOnly`, `Secure`, `SameSite=Strict`), nur der Hash gespeichert, an ein Konto gebunden, feste Frist 30 Tage; Passwort bleibt Pflicht; auf der Konto-Seite widerrufbar, Passwort- und 2FA-Änderungen und Admins entziehen das Vertrauen |
| API-Token (seit 03.12.2026, #99) | 1 (Besitz des Tokens), keine Sitzung | nur `/api/v1/*`, nur für aktive Autoren und Mitwirkende, nur von Admins mit frischer Re-Auth ausgestellt; `nx_` plus 256 Bit, nur der Hash gespeichert, höchstens 365 Tage gültig; einzeln widerrufbar, Sitzungen beenden, Rollenwechsel und Deaktivieren widerrufen alle; Auditlog (SPEC §13.6) |
| Importierte WordPress-Hashes (M7) | wie Passwort | werden bei der ersten Anmeldung durch Argon2id ersetzt; Redaktion muss Passwort wechseln und 2FA einrichten |
| Einladungs-Link | setzt nur das Passwort | 256 Bit, 48 h, einmal; danach normale Anmeldung |
| Reset-Link | setzt nur das Passwort | 256 Bit, 30 min, einmal, höchstens eine Mail je 2 min und Konto; danach normale Anmeldung mit 2FA |

**Abwehr von Credential Stuffing und Brute Force:** je Konto ab dem 4. Fehlversuch steigende
Wartezeit (1 s, verdoppelnd bis 15 min); je IP-Hash (IPv6 je /64) 20 Fehlversuche in 10 min,
getrennt für Passwort, zweiten Faktor, Reset-Anfragen und Tokens; Fehlversuche im festen
Log-Format für Fail2ban ([operations.md](operations.md)). Werte über `NEXURA_AUTH_*` einstellbar.

**Kontextwörter** (nicht als Passwort erlaubt): Benutzername, E-Mail-Adresse und Name der Website,
dazu die Sperrliste mit 46 825 bekannten Passwörtern ab 12 Zeichen.

**Verlust des zweiten Faktors:** Recovery-Code; sonst setzt ein Admin die 2FA nach Prüfung der
Identität im Redaktionsalltag (persönlich oder über einen bekannten Kanal) zurück; die Person
richtet sie bei der nächsten Anmeldung neu ein.

### Sitzungen

| Wert | Standard | Begründung |
|---|---|---|
| Leerlauf | 60 min | Redaktionsarbeit mit Autosave (Anfragen halten die Sitzung aktiv); Lesen langer Beiträge und Pausen ohne erneute Anmeldung mit 2FA (bis 02.12.2026: 30 min); geteilte Rechner melden sich ab |
| Absolut | 12 h | ein Arbeitstag; danach neue Anmeldung mit 2FA |
| Re-Auth | 10 min | für Passwort, E-Mail, 2FA, Sitzungen beenden, Benutzer, Gruppen, Rollen, Plugins |
| Parallele Sitzungen | unbegrenzt | Redaktion arbeitet auf mehreren Geräten; jede Person sieht ihre Sitzungen auf der Konto-Seite mit Gerät und Zeit und kann einzelne oder alle anderen beenden, Admins alle eines Benutzers |

Keine föderierte Anmeldung (SSO). Abgelaufene Sitzungen werden regelmäßig gelöscht.

### Kryptografie

**Inventar:**

| Zweck | Verfahren | Schlüssel bzw. Parameter | Ablage |
|---|---|---|---|
| Passwörter | Argon2id (Bouncy Castle), PHC-Format | m=19456 KiB, t=2, p=1 (Mindestwerte, beim Start erzwungen) | `app_user.password_hash` |
| Importierte Passwörter | Prüfung von phpass, bcrypt, WordPress-bcrypt und altem MD5 (nur Verifikation, `LegacyPasswords`) | – | bis zur ersten Anmeldung |
| TOTP-Secrets | AES-256-GCM, Associated Data: Benutzer-ID und Schlüsselversion | `totp_encryption_key` (Version 1) | Docker Secret |
| TOTP-Codes | HMAC-SHA-1 nach RFC 6238, 6 Ziffern, 30 s | Secret 160 Bit | verschlüsselt in der Datenbank |
| IP-Hashes | HMAC-SHA-256 über UTC-Datum und IP, 128 Bit | `ip_hash_key` | Docker Secret |
| CSRF-Tokens, Formular-Stempel | HMAC-SHA-256 | `csrf_key` | Docker Secret |
| Sitzungen, vertrauenswürdige Geräte, API-Tokens, Reset-, Einladungs-, Änderungs- und Vorschau-Tokens | 256 Bit aus `SecureRandom`, gespeichert als SHA-256 | – | Datenbank (nur Hash) |
| Recovery-Codes | 120 Bit aus `SecureRandom`, gespeichert als SHA-256 | – | Datenbank (nur Hash) |
| Backup | restic (AES-256 im CTR-Modus mit Poly1305-AES, scrypt) | `restic_password` | Docker Secret, offline gesichert |
| Datenbank-Anmeldung | SCRAM-SHA-256 | Rollenpasswörter | Docker Secrets |
| TLS zum Browser | am Reverse Proxy | Zertifikat des Proxys | außerhalb des Stacks |
| SMTP | STARTTLS (Pflicht) bzw. TLS | – | – |

**Schlüssellebenszyklus:** Alle Schlüssel erzeugt `init-secrets.sh` aus `/dev/urandom` (32 Byte),
abgelegt in `deploy/secrets/` (0700), eingebunden als Docker Secrets nur in die Container, die sie
brauchen. Die App prüft beim Start Vorhandensein und Länge (`WebConfigGuard`). Rotation:
`csrf_key` und `ip_hash_key` jederzeit (offene Formulare werden ungültig, IP-Hashes danach nicht mehr
vergleichbar); Datenbankpasswörter per `ALTER ROLE` und Austausch der Datei; `totp_encryption_key`
trägt eine Versionsnummer im Chiffrat, ein Wechsel bedeutet heute die Neueinrichtung der 2FA (eine
Umschlüsselung über eine zweite Version ist vorbereitet, aber nicht umgesetzt); `restic_password`
über `restic key add/remove`. Bei Verdacht auf Kompromittierung alle Schlüssel neu erzeugen, alle
Sitzungen beenden (Tabellen `session`, `trusted_device` und `api_token` leeren) und die Datenbankpasswörter ändern. Vernichtung: Datei
löschen; Backups mit altem `restic_password` bleiben damit lesbar, bis sie aus der Aufbewahrung
fallen. Das Inventar wird bei jeder Änderung an Kryptografie oder Secrets mit aktualisiert
(Review-Checkliste).

### Kommunikation

| Von | Nach | Protokoll | Zweck |
|---|---|---|---|
| Browser | Reverse Proxy | HTTPS (TLS 1.2/1.3) | Website, Admin, API |
| Browser (angemeldet) | Reverse Proxy → App | HTTPS, Server-Sent Events (`text/event-stream`, lange GET-Anfrage mit Sitzungs-Cookie, Heartbeat alle 30 s, höchstens 30 Minuten) | Liveblog-Einträge ohne Neuladen (#118); keine WebSockets |
| Reverse Proxy | App `:8080` (nur `127.0.0.1` bzw. Netz `edge`) | HTTP | Weiterleitung |
| App | PostgreSQL `:5432` (Netz `internal`) | PostgreSQL-Protokoll, SCRAM | Daten (Rollen `nexura_app`, `nexura_migrator`) |
| App | Garage `:3900` (Netz `internal`) | S3 über HTTP, Signatur v4 | Medien (Bucket `media`) |
| App | vips (Kindprozess im Container) | Prozessargumente, Dateien in `/tmp` | Bildverarbeitung |
| App | SMTP-Server | SMTP mit STARTTLS | Einladungen, Resets, Benachrichtigungen |
| App | `openrouter.ai:443` (fester Host im Code, #101) | HTTPS mit Zertifikatsprüfung (JDK), ohne Weiterleitungen, API-Key aus Docker Secret | KI-Alternativtexte; nur Bilder mit Freigabe, verkleinert, nur Endpunkte ohne Datenspeicherung |
| Docker (Healthcheck) | App `:9000` (nur im Container) | HTTP | `/q/health` |
| Browser (nach Klick) | YouTube (nocookie), Vimeo, Datawrapper | HTTPS (iframe) | Embeds; die App selbst ruft diese Dienste nie auf |
| Importer (einmalig) | WordPress-Datenbank, Uploads-Verzeichnis, angegebene weitere Verzeichnisse | JDBC (nur lesend), Dateisystem | Migration (SPEC §16) |
| Backup-Container | PostgreSQL, Garage, lokales Verzeichnis | wie oben | `scripts/backup.sh` |

Benutzer können keine Adressen angeben, die der Server abruft (kein oEmbed, keine Link-Vorschau,
keine Webhooks); auch die Adresse von OpenRouter ist fest. PostgreSQL und Garage haben keinen Zugang zum Internet.

### Datenklassifizierung

| Klasse | Daten | Schutz |
|---|---|---|
| Geheim | Passwörter, TOTP-Secrets, Recovery-Codes, Tokens, Schlüssel, Backup-Passwort | nie im Klartext gespeichert (Hash oder AES-GCM) bzw. nur als Docker Secret; nie in Logs, URLs (außer kurz im Mail-Link) oder API-Antworten; Re-Auth vor Änderung |
| Personenbezogen | E-Mail-Adressen, Namen, Sitzungen und vertrauenswürdige Geräte (Gerät, Zeit), IP-Adressen, Kommentare | E-Mail nur für Admins und die Person selbst; IP-Adressen nur als täglich wechselnder HMAC; in Logs personenbezogen nur die IP bei Fehlanmeldungen (Fail2ban) und die Benutzer-ID bei Abweisungen; Auditlog append-only; Backup verschlüsselt |
| Eingeschränkte Inhalte | Inhalte und Medien mit Sichtbarkeit `members`/`restricted` | `AccessControl` in jeder Abfrage, 404 wie fehlend, `private, no-store`, nie im Render-Cache, Feeds oder Sitemap; geschützte Medien nur über die App |
| An Dritte (#101) | verkleinerte Bilder mit „KI-Verarbeitung erlaubt“, Titel und Bildunterschriften öffentlicher und Mitglieder-Inhalte, die sie verwenden | nur auf ausdrückliche Freigabe je Medium durch Admin oder Editor (Bestand und geschützte Uploads ohne), nie Inhalte mit `restricted`, nur Endpunkte ohne Datenspeicherung (`provider.zdr`), nur Admins lösen Anfragen aus |
| Öffentlich | veröffentlichte öffentliche Inhalte, öffentliche Medien | Integrität über Rechte und optimistisches Locking; Caching erlaubt |

Aufbewahrung: Sitzungen und vertrauenswürdige Geräte bis zum Ablauf, Einmal-Tokens bis zum Ablauf, Auditlog unbegrenzt (append-only),
Backups nach der eingestellten Aufbewahrung.

### Abhängigkeiten

**Fristen:** Dependabot schlägt Updates für Maven, npm, Docker-Images und Actions vor. Kritische
Schwachstellen (CVSS ≥ 9) brechen den Build (Trivy, `npm audit`) und werden sofort behoben;
hohe innerhalb von 14 Tagen, mittlere mit dem nächsten Release, spätestens nach 90 Tagen. Sonstige
Updates werden mindestens monatlich eingespielt. Abhängigkeiten kommen nur aus Maven Central, npm
und den gepinnten Container-Registries; die SBOM liegt jedem CI-Lauf bei. Das veröffentlichte Image
trägt SBOM und Provenance als Attestation und wird per Digest deployt.

**Aufwändige Funktionen** und ihr Schutz: Passwort-Hashing (höchstens `max-concurrent` gleichzeitig,
Drosselung), Bildverarbeitung (ein Worker, Warteschlange mit 503, Zeit- und Speichergrenze), Uploads
(Größe, Rate je Benutzer), Volltextsuche (nur über den Index, Ergebnisse paginiert, nicht im
Render-Cache), KI-Vorschläge (nur Admins, eine Anfrage je Klick, Zeitlimit, Bild über den
Bildverarbeitungs-Worker), KI-Lauf im Hintergrund (nur Admins, höchstens einer offen, eine Anfrage
nach der anderen mit Mindestabstand, Kostenlimit je Lauf vor jeder Anfrage geprüft, 429 mit
`Retry-After`, Pause bei 401/402, fehlenden Kosten und Fehlerserien), Seitenaufbau (Render-Cache für Gäste), Liveblog-Streams (offene Verbindungen insgesamt und je
Benutzer begrenzt, 429 darüber, abgerissene werden beim Heartbeat oder an der Grenze aufgeräumt,
höchstens 30 Minuten; eine Änderung wird einmal je Liveblog geladen, nicht je Stream), Sitemap (höchstens 50 000 Adressen), Importer
(nur von der Kommandozeile).

### Protokollierung

| Ort | Inhalt | Format | Speicherung |
|---|---|---|---|
| Auditlog `security_event` | Anmeldung, Abmeldung, Sperren, zweiter Faktor, Re-Auth, Passwort, E-Mail, Sitzungen, vertrauenswürdige Geräte, API-Tokens, Einladungen, Benutzer, Gruppen, Rechte an Inhalten, Medien, Plugins, Themes, Start eines KI-Laufs, Kommentar-Abwehr | Zeile mit Zeit (`timestamptz`), Typ, Benutzer-ID, IP-Hash, Details (JSON) | PostgreSQL, für die App-Rolle append-only; im Backup |
| Log `nexura.auth.failure` | fehlgeschlagene Anmeldungen | `login failed ip=… reason=…` | stdout des Containers (Fail2ban) |
| Log `nexura.ai` | jede Anfrage an OpenRouter sowie Start, Pause, Fortsetzen, Abbruch und Ende eines Laufs (#101) | `Alt text for medium <id> by <model> (user <id>` bzw. `run <id>): cost …, … tokens` bzw. Fehlerart; `Alt text run <id> …` | stdout; ohne Text und Kontext |
| Log `nexura.authz.refused` | Abweisungen mit 403 (Rollen, Rechte, CSRF der API, Origin) | `refused status=403 method=… path=… user=…` | stdout |
| Anwendungslog | Start, Warnungen, Fehler mit Korrelations-ID | Quarkus-Text mit Zeitzonen-Offset | stdout |
| Logs von PostgreSQL und Garage | eigene Betriebsmeldungen | jeweiliges Format | stdout |

Die App schreibt nur auf stdout und in die Datenbank, nicht in Dateien. Den Rest übernimmt der
Docker-Logging-Treiber; für die Weiterleitung an ein getrenntes System (V16.4.3) eignet sich der
Treiber `journald` oder `syslog` mit einem zentralen Log-Server ([operations.md](operations.md),
„Protokollierung“). In Logs stehen nie Passwörter, Codes, Tokens oder E-Mail-Adressen. Personenbezogen sind nur die IP bei Fehlanmeldungen und die Benutzer-ID bei Abweisungen.


## Checkliste

### V1 Encoding and Sanitization

Anforderungstexte: [V1 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x10-V1-Encoding-and-Sanitization.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V1.1.1 | 2 | ✅ | Eingaben werden einmal vom Framework dekodiert (JAX-RS, Jackson, Formular); danach Validierung (`DocumentSchema`, Bean-Prüfungen in `ContentEditor`), kein erneutes Dekodieren. |
| V1.1.2 | 2 | ✅ | Escaping erst bei der Ausgabe: Qute `text/html` escapt, `BlockRenderer`/`InlineRenderer` escapen Texte, SQL über Parameter. `RawString` nur in `core.render` (ArchUnit). |
| V1.2.1 | 1 | ✅ | Qute escapt kontextgerecht für HTML und Attribute, Header werden nur aus festen Werten gebaut; `BlockRendererTest`, `PublicSiteTest.pagesContainNoInlineScriptsOrStyles`. |
| V1.2.2 | 1 | ✅ | URLs aus Inhalten nur über `UrlPolicy` (http, https, mailto, relativ; `UrlPolicyTest`); Weiterleitungsziele über `SafeRedirect`; Query-Parameter mit `URLEncoder`. |
| V1.2.3 | 1 | ✅ | JSON nur über Jackson; kein dynamisch erzeugtes JavaScript, keine Inline-Skripte (CSP, `PublicSiteTest.pagesContainNoInlineScriptsOrStyles`). |
| V1.2.4 | 1 | ✅ | Hibernate/HQL mit Parametern, native SQL der Plugins und des Importers mit Platzhaltern; `LIKE`-Platzhalter maskiert (`ContentApiTest.listIsPagedAndValidated`). |
| V1.2.5 | 1 | ✅ | Einziger Prozessaufruf ist vips über `ProcessBuilder` mit Argumentliste ohne Shell; Dateien in eigenen temporären Pfaden (`Vips`). |
| V1.2.6 | 2 | ➖ | Kein LDAP. |
| V1.2.7 | 2 | ➖ | Keine XPath-Abfragen. |
| V1.2.8 | 2 | ➖ | Kein LaTeX. |
| V1.2.9 | 2 | ✅ | Benutzereingaben werden nicht als reguläre Ausdrücke verwendet; Suche über PostgreSQL-Volltext (`websearch_to_tsquery`), Filter über Allowlists. |
| V1.3.1 | 1 | ✅ | Editor-Dokumente sind JSON gegen ein Schema (`DocumentSchema`), kein HTML; `html`-Block und Legacy-HTML mit OWASP Java HTML Sanitizer (`HtmlSanitizerTest`). |
| V1.3.2 | 1 | ✅ | Kein `eval` im Admin und in den Themes (CSP ohne `unsafe-eval`); Qute-Templates kommen nur aus dem Theme, nie aus Benutzereingaben. |
| V1.3.3 | 2 | ✅ | Längen- und Zeichengrenzen vor gefährlichen Kontexten: Slugs (Muster), Anzeigenamen ohne Steuerzeichen, Dateinamen (`MediaManager`), Log-Zeilen (`RefusalLog`). |
| V1.3.4 | 2 | ✅ | SVG wird nicht angenommen (Dateisignatur-Allowlist, `FileSignature`; `MediaApiTest`). |
| V1.3.5 | 2 | ✅ | Kein Markdown-Renderer, kein BBCode, kein benutzerdefiniertes CSS; Kommentare sind reiner Text. Liveblog-Einträge (#127) verstehen ein kleines eigenes Markup (`Markup`: Links nur `http(s)` mit Host, fett, kursiv, Listen), das nur Text-Segmente liefert, die Qute escaped; kein HTML, kein `RawString` (`MarkupTest`, `LiveblogTest.titleLabelAndMarkupAppearEscaped`). Theme-Einstellungen gegen `SettingsSchema`. |
| V1.3.6 | 2 | ✅ | Die App ruft keine Adressen aus Benutzereingaben ab (Embeds ohne oEmbed, `EmbedsTest`); einzige ausgehende Verbindungen: PostgreSQL, Garage, SMTP aus der Konfiguration und `openrouter.ai` (Adresse fest im Code, #101). |
| V1.3.7 | 2 | ✅ | Templates nur aus Theme-Dateien (`ThemeTemplateLocator`), nie aus Inhalten oder Einstellungen; Themes werden nicht im Admin bearbeitet. |
| V1.3.8 | 2 | ➖ | Kein JNDI-Lookup mit Benutzerdaten. |
| V1.3.9 | 2 | ➖ | Kein Memcache. |
| V1.3.10 | 2 | ✅ | Formatstrings (`String.format`, Logger `%s`) sind Konstanten; Benutzerdaten nur als Argumente. |
| V1.3.11 | 2 | ✅ | Mails über Quarkus Mailer; Empfänger aus geprüften Adressen, Betreff einzeilig (`AuthMails`), reiner Text. |
| V1.4.1 | 2 | ➖ | Speichersichere Laufzeit (Java, TypeScript); die native Bildverarbeitung läuft isoliert als Kindprozess mit Speicher- und Zeitgrenze (SPEC §11). |
| V1.4.2 | 2 | ✅ | Größen und Zähler als `long` mit Obergrenzen (Upload, Pixel, Seitengröße höchstens 100, Dokumenttiefe/-knoten in `DocumentSchema`). |
| V1.4.3 | 2 | ➖ | Speicherverwaltung durch die JVM. |
| V1.5.1 | 1 | ✅ | Kein Parsen von XML aus Fremdquellen; Feeds und Sitemap werden nur erzeugt (Qute). Der Importer liest WordPress über JDBC, nicht über WXR. |
| V1.5.2 | 2 | ✅ | Jackson ohne Default-Typing; PHP-Unserializer des Importers nur für skalare Typen und Arrays mit Grenzen (`PhpUnserializerTest`); keine Java-Serialisierung. |

### V2 Validation and Business Logic

Anforderungstexte: [V2 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x11-V2-Validation-and-Business-Logic.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V2.1.1 | 1 | ✅ | Regeln je Eingabe in SPEC (§5, §7.1, §14) und unten unter „Eingaben und Grenzen“; technisch in `DocumentSchema`, `SettingsSchema`, `ContentEditor`, `TermManager`, `UserManager`. |
| V2.1.2 | 2 | ✅ | Zusammenhänge sind in SPEC §5–§7 festgelegt (z. B. Elternseite nur lesbar und ohne Zyklus, Kategorie-Eltern nur bei Kategorien, Veröffentlichungsdatum und Status). |
| V2.1.3 | 2 | ✅ | Grenzen je Benutzer und global unter „Eingaben und Grenzen“ (Drosselung, Upload-Größe, Seitengröße, Menüeinträge, Kommentar-Limits). |
| V2.2.1 | 1 | ✅ | Positive Validierung mit Allowlists und Mustern; Fehler als 422 mit Feldliste (`ContentApiTest`, `TermApiTest`, `UserApiTest`). |
| V2.2.2 | 1 | ✅ | Alle Prüfungen in den `core`-Services; das Admin prüft nur zur Bedienung. |
| V2.2.3 | 2 | ✅ | Kombinationen werden gemeinsam geprüft (Status und Datum, Elternseite und Zyklus, Menüorte und Theme); `ContentApiTest`, `MenuApiTest`. |
| V2.3.1 | 1 | ✅ | Anmeldeschritte als Sitzungszustände (`SessionState`, `PendingStepFilter`); Schritte lassen sich nicht überspringen (`LoginFlowTest.staffMustSetUpTwoFactorBeforeAnythingElse`). |
| V2.3.2 | 2 | ✅ | Grenzen wie dokumentiert umgesetzt und getestet (`LoginThrottleTest`, `ContentApiTest.listIsPagedAndValidated`, `CommentsTest`). |
| V2.3.3 | 2 | ✅ | Schreibvorgänge je Service in einer Transaktion; Importer je Schritt (Medien je Medium); Auditlog in eigener Transaktion. |
| V2.3.4 | 2 | ✅ | Optimistisches Locking mit `If-Match` (428/409) für Inhalte, Terme, Benutzer, Gruppen, Menüs; Zeilensperren für Benutzer (`ContentApiTest.createReadAndUpdateWithOptimisticLocking`). |
| V2.4.1 | 2 | ✅ | Drosselung für Anmeldung, zweiten Faktor, Reset und Token (`LoginThrottle`), Rate-Limits für Uploads und Kommentare, Grenzen für Listen und Suche; KI-Lauf mit Mindestabstand und Kostenlimit (#101); offene Liveblog-Streams insgesamt und je Benutzer (#118, `LiveblogStreamTest.aUserHasAtMostTheConfiguredNumberOfStreams`). |

### V3 Web Frontend Security

Anforderungstexte: [V3 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x12-V3-Web-Frontend-Security.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V3.2.1 | 1 | ✅ | Korrekte `Content-Type`-Header, `nosniff` überall, API nur JSON, Medien mit `Content-Disposition` und PDFs, Audio und Video mit `CSP: sandbox` (`MediaDeliveryTest`). |
| V3.2.2 | 1 | ✅ | Admin (Svelte) ohne `{@html}` (`csp.test.ts`); Theme-Skripte setzen nur Text und Attribute. Ausnahme seit #127: Das Liveblog-Skript setzt vom eigenen Server gerenderte, von Qute escapte Partials über ein `<template>`-Element ein (führt keine Skripte aus, CSP ohne Inline-Skripte) und prüft das Wurzelelement (`LiveblogStreamTest`). |
| V3.3.1 | 1 | ✅ | Alle Cookies `Secure` mit `__Host-`-Präfix (`SessionCookies`; `LoginFlowTest.memberSignsInWithPassword`). |
| V3.3.2 | 2 | ✅ | Sitzung, Pre-Session und vertrauenswürdiges Gerät `SameSite=Strict`; Token-Cookie für Mail-Links bewusst `Lax` (begründet in „Offene Punkte aus M2“). |
| V3.3.3 | 2 | ✅ | `__Host-nexura-session`, `__Host-nexura-pre`, `__Host-nexura-token`, `__Host-nexura-device` (`TrustedDeviceTest`); keine weiteren Cookies (Hell/Dunkel in `localStorage`). |
| V3.3.4 | 2 | ✅ | Alle Cookies `HttpOnly`; das Sitzungstoken steht nie im Body oder in der URL. |
| V3.4.1 | 1 | ✅ | HSTS ein Jahr mit `includeSubDomains` auf allen Antworten (`SecurityHeadersTest`); abschaltbar nur, wenn der Proxy es setzt. |
| V3.4.2 | 1 | ✅ | Kein CORS: keine `Access-Control-Allow-Origin`-Header. |
| V3.4.3 | 2 | ✅ | Strikte CSP ohne `unsafe-inline`/`unsafe-eval` auf allen Antworten (`SecurityHeadersTest`, `AdminDeliveryTest`). |
| V3.4.4 | 2 | ✅ | `X-Content-Type-Options: nosniff` auf allen Antworten (`SecurityHeadersTest`). |
| V3.4.5 | 2 | ✅ | `Referrer-Policy: strict-origin-when-cross-origin`, Vorschau `no-referrer` (`SecurityHeadersTest`). |
| V3.4.6 | 2 | ✅ | `frame-ancestors 'none'` auf allen Antworten (`SecurityHeadersTest`). |
| V3.5.1 | 1 | ✅ | Verändernde Anfragen brauchen `Sec-Fetch-Site`/`Origin` der eigenen Website und ein CSRF-Token (`OriginFilter`, `ApiCsrfFilter`; `LoginFlowTest.formsNeedTheirCsrfToken`, `AuthApiTest.logoutNeedsTheCsrfHeader`). |
| V3.5.2 | 1 | ➖ | Der Schutz beruht nicht auf CORS-Preflight (siehe V3.5.1). |
| V3.5.3 | 1 | ✅ | Zustandsänderungen nur per POST, PUT, PATCH, DELETE; GET ist frei von Nebenwirkungen (Mail-Links ändern beim Öffnen nichts, `EmailChangeTest`). |
| V3.5.4 | 2 | ⚠️ | Website und Admin teilen sich bewusst einen Origin (eine Anwendung, SPEC §4). Ausgleich: strikte CSP ohne Inline-Code auf allen Seiten, kein HTML von Gästen, Themes sind vertrauenswürdig, Admin-Antworten `no-store`. |
| V3.5.5 | 2 | ✅ | Einziger `postMessage`-Empfänger (Datawrapper-Höhe) prüft Origin, Quelle und Wertebereich (`MagazinThemeSiteTest`, `magazin.js`). |
| V3.7.1 | 2 | ✅ | Keine Plugins wie Flash oder Java-Applets; aktuelle Browser-Standards, Abhängigkeiten von Trivy und `npm audit` geprüft. |
| V3.7.2 | 2 | ✅ | Automatische Weiterleitungen nur auf lokale Pfade (`SafeRedirect`, `RedirectFilter`). Weiterleitungen auf fremde Domains legen nur Redaktionsmitglieder in der Weiterleitungsverwaltung an (die Tabelle ist die Allowlist). |

### V4 API and Web Service

Anforderungstexte: [V4 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x13-V4-API-and-Web-Service.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V4.1.1 | 1 | ✅ | Jede Antwort mit Body setzt einen passenden `Content-Type` (HTML/XML mit `charset=UTF-8`, JSON als `application/json`/`application/problem+json`, das laut RFC 8259 UTF-8 ist; der Liveblog-Stream als `text/event-stream`, laut HTML-Standard immer UTF-8). |
| V4.1.2 | 2 | ✅ | Umleitung von HTTP auf HTTPS nur am Reverse Proxy für Browser; die App selbst lauscht nur intern (docs/operations.md). |
| V4.1.3 | 2 | ✅ | Weiterleitungs-Header zählen nur von vertrauenswürdigen Proxies (`ClientAddress`, `ClientAddressTest`, `AdminNetworksTest.forwardedHeadersCountOnlyFromTrustedProxies`). |
| V4.2.1 | 2 | ✅ | Netty/Vert.x verarbeitet HTTP/1.1 mit Content-Length/Chunked nach RFC 9112; der Reverse Proxy normalisiert vorgelagert. ZAP-Regeln ohne Befund. |
| V4.3.1 | 2 | ➖ | Kein GraphQL. |
| V4.3.2 | 2 | ➖ | Kein GraphQL. |
| V4.4.1 | 1 | ➖ | Keine WebSockets (Vite-Dev-Server nur im Entwicklungsmodus). Der Liveblog-Stream (#118) ist Server-Sent Events über gewöhnliches HTTPS: eine GET-Anfrage unter `/api/v1/*` mit Sitzungs-Cookie, Origin- und Rollenprüfung wie jede andere ([security.md](security.md#umgesetzte-maßnahmen-118-liveblog)). |
| V4.4.2 | 2 | ➖ | Keine WebSockets. |
| V4.4.3 | 2 | ➖ | Keine WebSockets. |
| V4.4.4 | 2 | ➖ | Keine WebSockets. |

### V5 File Handling

Anforderungstexte: [V5 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x14-V5-File-Handling.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V5.1.1 | 2 | ✅ | Erlaubte Typen, Größen und Pixelgrenzen unter „Uploads“ und in SPEC §11; keine Archive. |
| V5.2.1 | 1 | ✅ | Größe höchstens 10 MiB, Audio und Video in Teilen bis 1 GiB (`MediaUploadApiTest.sizesAndNumbersAreEnforced`), Pixelgrenzen vor dem Dekodieren, ein Worker mit Zeit- und Speichergrenze (`MediaApiTest`). |
| V5.2.2 | 1 | ✅ | Typ allein aus der Dateisignatur (`FileSignature`), Endung wird daraus abgeleitet; Bilder neu kodiert (`MediaApiTest`). |
| V5.2.3 | 2 | ➖ | Archive werden nicht angenommen; Dekompressionsbomben in Bildern begrenzen die Pixelgrenzen vor dem Dekodieren. |
| V5.3.1 | 1 | ✅ | Dateien liegen im privaten Bucket und werden nur über `MediaResource` als Daten ausgeliefert, nie ausgeführt. |
| V5.3.2 | 1 | ✅ | Objekt-Schlüssel werden intern erzeugt; der Dateiname dient nur zur Anzeige. |
| V5.4.1 | 2 | ✅ | Dateinamen werden bereinigt gespeichert; `Content-Disposition` mit eigenem Dateinamen (`MediaResource`). |
| V5.4.2 | 2 | ✅ | Dateiname in `Content-Disposition` nach RFC 6266 kodiert (`filename*=UTF-8''…`), Steuerzeichen entfernt (`MediaDeliveryTest`). |
| V5.4.3 | 2 | ⚠️ | Kein Virenscanner (Entscheidung M8.4). Ausgleich: Bilder werden immer neu kodiert (Content Disarm), PDFs, Audio und Video (unverändert) nur von Redaktionsmitgliedern mit 2FA und mit `CSP: sandbox` (PDFs auch `Content-Disposition`) ausgeliefert; ClamAV wäre auf einem Raspberry Pi zu schwer. |

### V6 Authentication

Anforderungstexte: [V6 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x15-V6-Authentication.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V6.1.1 | 1 | ✅ | Drosselung, Sperre und Sperrliste unter „Authentifizierung“ und in SPEC §13.4. |
| V6.1.2 | 2 | ✅ | Kontextwörter: Benutzername, E-Mail-Adresse und Name der Website (`PasswordPolicy`). |
| V6.1.3 | 2 | ✅ | Alle Anmeldewege unter „Authentifizierung“ dokumentiert. |
| V6.2.1 | 1 | ✅ | Mindestens 12 Zeichen (`PasswordPolicyTest`). |
| V6.2.2 | 1 | ✅ | Passwortänderung auf der Konto-Seite (`AccountTest.passwordChangeFollowsThePolicyAndEndsOtherSessions`). |
| V6.2.3 | 1 | ✅ | Die Änderung verlangt eine frische Re-Authentifizierung mit dem aktuellen Passwort (höchstens 10 Minuten alt) und das neue Passwort zweimal (`AccountTest.sensitiveActionsNeedAFreshConfirmation`). |
| V6.2.4 | 1 | ✅ | Sperrliste mit 46 825 Einträgen ab 12 Zeichen (`PasswordPolicyTest`). |
| V6.2.5 | 1 | ✅ | Keine Zusammensetzungsregeln (`PasswordPolicy`). |
| V6.2.6 | 1 | ✅ | Alle Passwortfelder `type=password` (Templates `partials/auth-*.html`). |
| V6.2.7 | 1 | ✅ | Einfügen und Passwortmanager erlaubt (`autocomplete`-Attribute, kein Blockieren). |
| V6.2.8 | 1 | ✅ | Passwörter werden nur NFC-normalisiert, nie gekürzt oder umgewandelt (`PasswordHasherTest`). |
| V6.2.9 | 2 | ✅ | Bis 128 Zeichen (`PasswordPolicyTest`). |
| V6.2.10 | 2 | ✅ | Kein periodischer Passwortwechsel; Pflichtwechsel nur bei importierten Redaktionskonten (SPEC §13.5). |
| V6.2.11 | 2 | ✅ | Siehe V6.1.2 (`PasswordPolicyTest`). |
| V6.2.12 | 2 | ✅ | Sperrliste aus geleakten Passwörtern (SecLists, aus Leaks abgeleitet), offline ohne Anfrage an Dritte (`PasswordPolicy`). |
| V6.3.1 | 1 | ✅ | Drosselung je Konto und IP-Hash wie dokumentiert (`LoginThrottleTest`, `LoginFlowTest.accountIsLockedAfterRepeatedFailures`, `LoginFlowTest.ipIsThrottledAcrossAccounts`). |
| V6.3.2 | 1 | ✅ | Keine Standardkonten; der erste Admin entsteht über eine Einladung an eine konfigurierte Adresse (`InvitationTest`). Seed-Konten nur in `%dev`/`%test`. |
| V6.3.3 | 2 | ⚠️ | Redaktion (alle Rollen außer `member`) hat 2FA-Pflicht (`LoginFlowTest.staffMustSetUpTwoFactorBeforeAnythingElse`). Ein vertrauenswürdiges Gerät ersetzt den Code beim Login höchstens 30 Tage lang, nur zusammen mit dem Passwort und nie bei der Re-Auth (`TrustedDeviceTest.aTrustedDeviceSkipsOnlyTheSecondFactor`); es ist ein Besitzfaktor, der beim Bestätigen des zweiten Faktors entsteht (Entscheidung 02.12.2026, gegen zu häufige Anmeldungen mit 2FA). API-Tokens (seit 03.12.2026, #99) sind ein einzelner Faktor für Programme: nur für Autoren und Mitwirkende, nur von Admins mit Re-Auth ausgestellt, höchstens 365 Tage, widerrufbar, ohne Zugriff auf Konto, Benutzer und Einstellungen (`ApiTokenTest`); Entscheidung für die Automatisierung der Redaktion (n8n). Mitglieder melden sich mit Passwort an, 2FA freiwillig (Entscheidung M8.4): sie lesen nur freigegebene Inhalte und kommentieren; Passwortrichtlinie, Sperrliste und Drosselung gelten. |
| V6.3.4 | 2 | ✅ | Keine undokumentierten Wege; alle Anmeldungen enden in derselben Sitzungsprüfung (`SessionAuthenticationMechanism`), der einzige weitere Mechanismus sind API-Tokens nur für `/api/v1/*` (`ApiTokenAuthenticationMechanism`, `ApiTokenTest`). |
| V6.3.5 | 3 | ⚠️ | L3: keine Benachrichtigung bei verdächtigen Anmeldeversuchen. Ausgleich: Kontosperre, Auditlog, Fail2ban-taugliches Log. |
| V6.3.6 | 3 | ✅ | E-Mail ist kein Faktor; Mail-Links setzen nur Passwörter (Reset, Einladung) und verlangen danach die normale Anmeldung mit 2FA. |
| V6.3.7 | 3 | 🟡 | L3: Benachrichtigung bei Änderung der E-Mail-Adresse an die alte Adresse (`EmailChangeTest`); bei Passwortänderung und Reset keine Mail. |
| V6.3.8 | 3 | ✅ | Gleiche Antwort und Laufzeit für unbekannte Benutzer und falsche Passwörter (`LoginFlowTest.wrongPasswordAndUnknownUserGetTheSameAnswer`); Reset verrät nichts (`PasswordResetTest`); keine Registrierung. |
| V6.4.1 | 1 | ✅ | Einladungs- und Reset-Links mit 256 Bit, 48 h bzw. 30 min, einmal verwendbar; das Passwort wählt die Person selbst (`InvitationTest`, `PasswordResetTest`). |
| V6.4.2 | 1 | ✅ | Keine Passworthinweise oder Sicherheitsfragen. |
| V6.4.3 | 2 | ✅ | Der Reset setzt nur das Passwort; die Anmeldung danach verlangt weiterhin den zweiten Faktor (`PasswordResetTest`). |
| V6.4.4 | 2 | 🟡 | Verlorene 2FA: Recovery-Codes, sonst setzt ein Admin die 2FA zurück (mit Re-Auth und Auditlog, `UserApiTest.sessionsUnlockAndTwoFactorReset`). Die Identitätsprüfung ist ein organisatorischer Schritt der Redaktion. |
| V6.4.5 | 3 | ➖ | L3: keine ablaufenden Authentifizierungsmittel. |
| V6.4.6 | 3 | ⚠️ | L3: Admins können keinen Passwort-Reset auslösen und kein Passwort setzen; sie können sperren, Sitzungen beenden und 2FA zurücksetzen. Den Reset fordert die Person selbst an. |
| V6.5.1 | 2 | ✅ | TOTP-Codes je Zeitschritt nur einmal (`totp_last_step`), Recovery-Codes einmal (`LoginFlowTest.secondFactorRotatesTheSessionAndCodesCannotBeReused`, `LoginFlowTest.recoveryCodeWorksExactlyOnce`). |
| V6.5.2 | 2 | 🟡 | Neue Recovery-Codes mit 120 Bit, als SHA-256 gespeichert (`RecoveryCodesTest`). Vor M8.4 erzeugte Codes (80 Bit, SHA-256) bleiben gültig, bis sie verwendet oder auf der Konto-Seite neu erzeugt werden. |
| V6.5.3 | 2 | ✅ | TOTP-Secrets und Codes aus `SecureRandom` (`Tokens`). |
| V6.5.4 | 2 | ✅ | Recovery-Codes 120 Bit, TOTP 6 Ziffern (`TotpServiceTest`). |
| V6.5.5 | 2 | ✅ | TOTP 30 s mit ±1 Zeitschritt (`TotpServiceTest`). |
| V6.5.6 | 3 | ✅ | L3: Verlorene Authenticator-Apps: eigene 2FA neu einrichten, Admins setzen 2FA zurück; Recovery-Codes lassen sich neu erzeugen (`AccountTest`). |
| V6.5.7 | 3 | ➖ | L3: keine Biometrie. |
| V6.5.8 | 3 | ✅ | L3: TOTP gegen die Serverzeit (NTP des Hosts), nie gegen eine Zeit vom Client. |
| V6.6.1 | 2 | ➖ | Keine SMS oder Telefonanrufe. |
| V6.6.2 | 2 | ➖ | Keine Out-of-band-Faktoren. |
| V6.6.3 | 2 | ➖ | Keine Out-of-band-Faktoren; Mail-Links haben 256 Bit und werden gedrosselt. |
| V6.6.4 | 3 | ➖ | L3: keine Push-Benachrichtigungen. |
| V6.7.1 | 3 | ➖ | L3: keine kryptografischen Authentifikatoren (Passkeys sind eine spätere Ausbaustufe). |
| V6.7.2 | 3 | ➖ | L3: keine kryptografischen Authentifikatoren. |
| V6.8.1 | 2 | ➖ | Kein Identity Provider. |
| V6.8.2 | 2 | ➖ | Keine signierten Assertions. |
| V6.8.3 | 2 | ➖ | Kein SAML. |
| V6.8.4 | 2 | ➖ | Kein Identity Provider. |

### V7 Session Management

Anforderungstexte: [V7 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x16-V7-Session-Management.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V7.1.1 | 2 | ✅ | 60 min Leerlauf, 12 h absolut, 10 min für Re-Auth, mit Begründung unter „Sitzungen“. |
| V7.1.2 | 2 | ✅ | Parallele Sitzungen unbegrenzt, sichtbar und einzeln beendbar (siehe „Sitzungen“). |
| V7.1.3 | 2 | ➖ | Keine föderierte Anmeldung. |
| V7.2.1 | 1 | ✅ | Sitzungsprüfung nur serverseitig gegen die Tabelle `session` (`SessionService`). |
| V7.2.2 | 1 | ✅ | Referenz-Tokens, je Anmeldung neu erzeugt. Einzige statische Schlüssel sind die API-Tokens für Programme (SPEC §13.6): ablaufend, widerrufbar, nur für Autoren und Mitwirkende, Prüfung serverseitig gegen `api_token` (`ApiTokenTest`). |
| V7.2.3 | 1 | ✅ | 256 Bit aus `SecureRandom`, gespeichert nur als SHA-256 (`SessionService`). |
| V7.2.4 | 1 | ✅ | Neue Sitzungs-ID nach Passwort, zweitem Faktor und 2FA-Einrichtung (`LoginFlowTest.secondFactorRotatesTheSessionAndCodesCannotBeReused`). Re-Auth innerhalb einer Sitzung erneuert nur den Zeitstempel. |
| V7.3.1 | 2 | ✅ | Leerlauf 60 min (`AccountTest.sessionsEndAfterIdleAndAbsoluteTimeout`). |
| V7.3.2 | 2 | ✅ | Absolut 12 h (`AccountTest.sessionsEndAfterIdleAndAbsoluteTimeout`). |
| V7.4.1 | 1 | ⚠️ | Abmelden und Ablauf löschen die Sitzung serverseitig (`LoginFlowTest.logoutEndsTheSession`); danach nimmt die App keine Anfrage mit ihr mehr an. Ausnahme seit #118: Ein schon offener Liveblog-Stream läuft bis zu seinem Ende weiter, höchstens 30 Minuten; Begründung und Ausgleich unter V8.3.2. |
| V7.4.2 | 1 | ⚠️ | Sperren oder Löschen eines Benutzers beendet alle Sitzungen und widerruft seine API-Tokens (`UserManager`, `UserApiTest`, `ApiTokenTest.revokingWorksSinglyAndThroughAccountChanges`). Ausnahme seit #118: Ein schon offener Liveblog-Stream des Benutzers läuft bis zu seinem Ende weiter, höchstens 30 Minuten; Begründung und Ausgleich unter V8.3.2. |
| V7.4.3 | 2 | ✅ | Passwortänderung beendet alle anderen, Reset alle Sitzungen; „überall sonst abmelden“ steht immer zur Verfügung (`AccountTest`, `PasswordResetTest`). Beide entziehen auch vertrauenswürdigen Geräten das Vertrauen (Passwort: allen, „überall sonst“: allen anderen; `TrustedDeviceTest`). |
| V7.4.4 | 2 | ✅ | Abmelden auf der Konto-Seite, die jede Theme-Seite im Kopf verlinkt, und im Benutzermenü des Admins. |
| V7.4.5 | 2 | 🟡 | Admins beenden alle Sitzungen eines Benutzers (`UserApiTest.sessionsUnlockAndTwoFactorReset`); für alle Benutzer zugleich gibt es keine Funktion (Betrieb: Tabellen `session`, `trusted_device` und `api_token` leeren, docs/operations.md). Das Beenden der Sitzungen eines Benutzers widerruft auch seine API-Tokens. |
| V7.5.1 | 2 | ✅ | Frische Re-Auth für Passwort, E-Mail-Adresse und 2FA (`AccountTest.sensitiveActionsNeedAFreshConfirmation`, `EmailChangeTest`). |
| V7.5.2 | 2 | ✅ | Sitzungen sichtbar; andere beenden nur mit frischer Re-Auth (`AccountTest.endingSessionsNeedsAFreshConfirmation`). Vertrauenswürdige Geräte stehen ebenfalls auf der Konto-Seite; ihnen das Vertrauen zu entziehen geht ohne Re-Auth, weil es nur den Abkürzungsweg wegnimmt und keine Sitzung beendet (`TrustedDeviceTest.theAccountPageWithdrawsTheTrustOfOneOrAllDevices`). |
| V7.5.3 | 3 | ✅ | L3: Rollen-, Benutzer- und Gruppenänderungen sowie Plugin-Schalter verlangen frische Re-Auth (`ReauthRequiredMapper`, `UserApiTest`). |
| V7.6.1 | 2 | ➖ | Keine Identity Provider. |
| V7.6.2 | 2 | ✅ | Sitzungen entstehen nur durch aktive Anmeldung; Einladung und Reset melden nicht automatisch an. |

### V8 Authorization

Anforderungstexte: [V8 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x17-V8-Authorization.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V8.1.1 | 1 | ✅ | Rollen und Rechte in SPEC §6 (Rollen, Sichtbarkeit, ACL, Vererbung) und SPEC §14/§15 je Ressource. |
| V8.1.2 | 2 | ✅ | Feldrechte in SPEC §6.2 und §14 (Sichtbarkeit, ACL, Elternseite nur Admins und Eigentümer; Rollen nur Admins; Veröffentlichen ab Autor). |
| V8.1.3 | 3 | ✅ | L3: Einziges Umgebungsmerkmal ist die optionale Netzbeschränkung des Admins (SPEC §13.4, docs/operations.md); Zeitpunkt nur als Veröffentlichungsdatum. |
| V8.1.4 | 3 | ✅ | L3: siehe V8.1.3; dazu Re-Auth-Fenster und 2FA-Pflicht nach Rolle (SPEC §13). |
| V8.2.1 | 1 | ✅ | `@RolesAllowed` je Endpunkt, Deny by default, ArchUnit (`ArchitectureTest`, `ErrorResponseTest.endpointWithoutAccessAnnotationIsDenied`). |
| V8.2.2 | 1 | ✅ | Objektrechte als Abfragebedingung in `AccessControl` (`AccessControlMatrixTest`), auch für Weiterleitungen zu Inhalten (`ContentRedirectTest`). |
| V8.2.3 | 2 | ✅ | Feldrechte in `ContentEditor`/`UserManager`; DTOs statt Entities (ArchUnit `TEMPLATE_DATA_HAS_NO_ENTITIES`), `ContentApiTest`. |
| V8.2.4 | 3 | 🟡 | L3: optionale Netzbeschränkung für Admin und Redaktions-API (`AdminNetworksTest`); keine weiteren adaptiven Merkmale (Gerät, Ort). |
| V8.3.1 | 1 | ✅ | Alle Prüfungen serverseitig in `core`. |
| V8.3.2 | 3 | ⚠️ | L3: Rolle und Sperre werden bei jeder Anfrage aus der Datenbank gelesen (serverseitige Sitzung), Änderungen wirken sofort (`UserApiTest`). Ausnahme seit #118 (Entscheidung 11.12.2026): Ein Liveblog-Stream prüft das Leserecht nur beim Aufbau. Speichern oder Löschen des Beitrags (Status, Sichtbarkeit, Format) beendet seine Streams sofort (`LiveblogContentEvents`); Änderungen der Zugriffsliste des Beitrags, Gruppen-, Rollen- und Kontoänderungen, Abmelden und Abschalten des Plugins wirken erst beim Wiederverbinden, nach höchstens 30 Minuten (`LiveblogHub.MAX_AGE`). Ausgleich: Der Stream liefert nur Einträge dieses einen Beitrags, den der Leser beim Aufbau lesen durfte, nur an Angemeldete; der Betrieb kann den Zugang sofort nehmen, indem er den Beitrag speichert ([operations.md](operations.md#liveblog)). |
| V8.3.3 | 3 | ✅ | L3: Prüfungen immer mit dem anfragenden Benutzer; Plugins nutzen `ContentAccess`/`EditorialAccess` mit dem Besucher. |
| V8.4.1 | 2 | ➖ | Keine Mandantenfähigkeit (eine Website je Installation). |
| V8.4.2 | 3 | 🟡 | L3: Admin mit 2FA-Pflicht, Re-Auth für kritische Änderungen, optionaler Netzbeschränkung und Auditlog; keine Prüfung des Gerätezustands. |

### V9 Self-contained Tokens

Anforderungstexte: [V9 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x18-V9-Self-contained-Tokens.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V9.1.1 | 1 | ➖ | Keine selbsttragenden Tokens (JWT); Sitzungen und Links nutzen zufällige Referenz-Tokens. |
| V9.1.2 | 1 | ➖ | Keine selbsttragenden Tokens (JWT); Sitzungen und Links nutzen zufällige Referenz-Tokens. |
| V9.1.3 | 1 | ➖ | Keine selbsttragenden Tokens (JWT); Sitzungen und Links nutzen zufällige Referenz-Tokens. |
| V9.2.1 | 1 | ➖ | Keine selbsttragenden Tokens (JWT); Sitzungen und Links nutzen zufällige Referenz-Tokens. |
| V9.2.2 | 2 | ➖ | Keine selbsttragenden Tokens (JWT); Sitzungen und Links nutzen zufällige Referenz-Tokens. |
| V9.2.3 | 2 | ➖ | Keine selbsttragenden Tokens (JWT); Sitzungen und Links nutzen zufällige Referenz-Tokens. |
| V9.2.4 | 2 | ➖ | Keine selbsttragenden Tokens (JWT); Sitzungen und Links nutzen zufällige Referenz-Tokens. |

### V10 OAuth and OIDC

Anforderungstexte: [V10 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x19-V10-OAuth-and-OIDC.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V10.1.1 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.1.2 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.2.1 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.2.2 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.3.1 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.3.2 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.3.3 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.3.4 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.4.1 | 1 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.4.2 | 1 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.4.3 | 1 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.4.4 | 1 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.4.5 | 1 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.4.6 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.4.7 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.4.8 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.4.9 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.4.10 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.4.11 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.5.1 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.5.2 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.5.3 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.5.4 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.5.5 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.6.1 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.6.2 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.7.1 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.7.2 | 2 | ➖ | Kein OAuth oder OIDC in v1. |
| V10.7.3 | 2 | ➖ | Kein OAuth oder OIDC in v1. |

### V11 Cryptography

Anforderungstexte: [V11 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x20-V11-Cryptography.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V11.1.1 | 2 | ✅ | Schlüsselverwaltung unter „Kryptografie“ (Erzeugung, Ablage, Rotation, Verlust). |
| V11.1.2 | 2 | ✅ | Kryptografie-Inventar unter „Kryptografie“. |
| V11.2.1 | 2 | ✅ | Nur JDK-Kryptografie (JCA), Bouncy Castle für Argon2id, restic für Backups; keine eigene Kryptografie. |
| V11.2.2 | 2 | ✅ | Passwort-Hashes im PHC-Format mit Parametern (Neuberechnung bei Änderung), TOTP-Chiffrat mit Schlüsselversion (`KeyRing`). |
| V11.2.3 | 2 | ✅ | AES-256-GCM, HMAC-SHA-256 mit 256-Bit-Schlüsseln, Tokens ab 120 Bit. |
| V11.3.1 | 1 | ✅ | Kein ECB, kein RSA-PKCS#1 v1.5. |
| V11.3.2 | 1 | ✅ | Nur AES-GCM (`TotpService`). |
| V11.3.3 | 2 | ✅ | Authentifizierte Verschlüsselung mit Associated Data (`TotpServiceTest.secretsAreEncryptedAndBoundToTheUser`). |
| V11.4.1 | 1 | ✅ | SHA-256 und HMAC-SHA-256; SHA-1 nur, wo RFC 6238 es für TOTP vorgibt (HMAC-SHA-1, als HMAC zulässig). |
| V11.4.2 | 2 | ✅ | Argon2id mit OWASP-Mindestparametern, beim Start erzwungen (`PasswordHasherTest`, `ProductionConfigGuardTest`). Importierte WordPress-Hashes werden bei der ersten Anmeldung ersetzt. |
| V11.4.3 | 2 | ✅ | SHA-256 für Token-Hashes und Integrität. |
| V11.4.4 | 2 | ➖ | Keine aus Passwörtern abgeleiteten Schlüssel in der App (restic nutzt scrypt für das Repository-Passwort). |
| V11.5.1 | 2 | ✅ | Alle Tokens aus `SecureRandom` mit mindestens 120 Bit (`Tokens`). |
| V11.6.1 | 2 | ➖ | Keine Signaturen oder asymmetrischen Schlüssel in der App (TLS am Reverse Proxy). |

### V12 Secure Communication

Anforderungstexte: [V12 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x21-V12-Secure-Communication.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V12.1.1 | 1 | ✅ | TLS terminiert am Reverse Proxy; Empfehlung TLS 1.2/1.3 (Caddy-Standard) in docs/operations.md. |
| V12.1.2 | 2 | ✅ | Cipher-Suites des Reverse Proxys (Caddy-Standard: nur AEAD mit Forward Secrecy). |
| V12.1.3 | 2 | ➖ | Kein mTLS. |
| V12.2.1 | 1 | ✅ | Website nur über HTTPS hinter dem Proxy; HSTS; Mail-Links nur `https` (`WebConfigGuardTest`). |
| V12.2.2 | 1 | ✅ | Öffentliche Zertifikate am Reverse Proxy (z. B. Let's Encrypt über Caddy); Testsystem mit eigener CA ist kein Produktivbetrieb. |
| V12.3.1 | 2 | ⚠️ | SMTP mit STARTTLS (Standard `REQUIRED`); App, PostgreSQL und Garage sprechen unverschlüsselt im internen Docker-Netz (Entscheidung M8.4: ein Host, `internal: true`, kein Internetzugang, nur die drei Dienste). Bei Betrieb über mehrere Hosts ist TLS Pflicht. |
| V12.3.2 | 2 | ✅ | SMTP-TLS mit Zertifikatsprüfung (Quarkus Mailer, kein `trust-all`); OpenRouter über HTTPS mit der Zertifikatsprüfung des JDK-HTTP-Clients (#101). |
| V12.3.3 | 2 | ⚠️ | Siehe V12.3.1 (Garage-S3 intern über HTTP). |
| V12.3.4 | 2 | ➖ | Intern kein TLS (siehe V12.3.1). |

### V13 Configuration

Anforderungstexte: [V13 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x22-V13-Configuration.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V13.1.1 | 2 | ✅ | Kommunikationsbeziehungen unter „Kommunikation“. |
| V13.2.1 | 2 | ✅ | PostgreSQL mit Passwort (SCRAM-SHA-256), Garage mit S3-Schlüssel, SMTP mit Anmeldung, OpenRouter mit API-Key; alle aus Docker Secrets. |
| V13.2.2 | 2 | ✅ | Getrennte Rollen `nexura_app` (nur DML) und `nexura_migrator`, S3-Schlüssel nur für `media`, Container ohne Root und Capabilities (`DatabaseRolesTest`). |
| V13.2.3 | 2 | ✅ | Alle Zugangsdaten werden von `init-secrets.sh` zufällig erzeugt; `ProductionConfigGuard` verhindert gleiche Rollen. |
| V13.2.4 | 2 | ✅ | Ausgehende Ziele sind fest konfiguriert (PostgreSQL, Garage, SMTP) bzw. fest im Code (`openrouter.ai`); keine Abrufe aus Benutzereingaben (V1.3.6). |
| V13.2.5 | 2 | ✅ | PostgreSQL und Garage im internen Netz ohne Internet; Dateien nur aus Bucket, Theme-Verzeichnis (schreibgeschützt) und `/tmp`. |
| V13.3.1 | 2 | 🟡 | Docker Secrets (Dateien unter `/run/secrets`, Host-Verzeichnis 0700) statt eines Key Vaults; Erzeugung durch `init-secrets.sh`, Ablage und Rotation in docs/operations.md. Für eine Selbsthosting-Installation auf einem Host angemessen. |
| V13.3.2 | 2 | ✅ | Jeder Container bekommt nur seine Secrets (`deploy/compose.yaml`). |
| V13.4.1 | 1 | ✅ | Das Image enthält nur das gebaute Quarkus-Paket, kein `.git` (`deploy/Dockerfile`). |
| V13.4.2 | 2 | ✅ | Kein Dev-Modus im Image; `ProductionConfigGuard` verweigert `themes.dev-mode`; Fehlerseiten ohne Stacktrace (`ErrorResponseTest`). |
| V13.4.3 | 2 | ✅ | Keine Verzeichnislisten (Theme-Assets nur einzelne Dateien, `ThemeAssets`). |
| V13.4.4 | 2 | ✅ | TRACE wird nicht unterstützt (ZAP-Regel „Insecure HTTP Method“ ohne Befund). |
| V13.4.5 | 2 | ✅ | OpenAPI und Health nur auf dem internen Management-Port (`HealthTest.managementEndpointsAreNotOnPublicPort`). |

### V14 Data Protection

Anforderungstexte: [V14 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x23-V14-Data-Protection.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V14.1.1 | 2 | ✅ | Datenklassen unter „Datenklassifizierung“. |
| V14.1.2 | 2 | ✅ | Schutzanforderungen je Klasse unter „Datenklassifizierung“. |
| V14.2.1 | 1 | ✅ | Tokens aus Mail-Links verlassen sofort die URL (Cookie); Passwörter und Codes nur im Body. Vorschau-Links tragen ein Token in der URL, das nur in der Sitzung seines Erstellers gilt (`no-referrer`, `no-store`). |
| V14.2.2 | 2 | ✅ | Render-Cache nur für Gäste und öffentliche Inhalte; alles für Angemeldete `private, no-store` (`PublicSiteTest`, `RenderCacheSiteTest`). |
| V14.2.3 | 2 | ✅ | Keine Tracker, keine Drittanbieter-Skripte; Embeds erst nach Klick und über `youtube-nocookie.com`. |
| V14.2.4 | 2 | ✅ | Siehe „Datenklassifizierung“ und „Protokollierung“ (IP-Hashes, keine Adressen in Logs, Aufbewahrung). |
| V14.3.1 | 1 | ✅ | Abmelden löscht das Sitzungscookie und sendet `Clear-Site-Data: "cache"`; kein Browser-Speicher mit Sitzungsdaten (`LoginFlowTest.logoutEndsTheSession`). |
| V14.3.2 | 2 | ✅ | `Cache-Control: private, no-store` für Angemeldete, Admin, API und Konto-Seiten (`AuthApiTest.meDescribesTheUserWithoutCaching`, `PublicSiteTest`). |
| V14.3.3 | 2 | ✅ | Browser-Speicher nur für die Hell/Dunkel-Einstellung (`localStorage`); Cookies nur Tokens. |

### V15 Secure Coding and Architecture

Anforderungstexte: [V15 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x24-V15-Secure-Coding-and-Architecture.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V15.1.1 | 1 | ✅ | Fristen unter „Abhängigkeiten“. |
| V15.1.2 | 2 | ✅ | CycloneDX-SBOM für Backend und Admin (CI-Artefakt), Abhängigkeiten nur aus Maven Central und npm, Enforcer gegen SNAPSHOTs und für Konvergenz; SBOM und Provenance auch als Attestation am veröffentlichten Image. |
| V15.1.3 | 2 | ✅ | Ressourcenintensive Funktionen unter „Abhängigkeiten“ (Abschnitt „Aufwändige Funktionen“). |
| V15.2.1 | 1 | ✅ | Trivy und `npm audit` brechen den Build bei kritischen Funden, ein Image mit kritischen Funden wird nicht veröffentlicht; Dependabot hält Versionen aktuell. |
| V15.2.2 | 2 | ✅ | Grenzen für Argon2 (`max-concurrent`), vips (Worker, Zeit, Speicher), Uploads, Listen, Suche, Render-Cache, Liveblog-Streams (`PasswordHasherTest`, `MediaApiTest`, `LiveblogStreamTest`). |
| V15.2.3 | 2 | ✅ | Seed-Daten, Test-Plugin und Swagger UI sind nicht im Produktions-Image (Flyway-Orte zur Build-Zeit, Testklassen, `swagger-ui.always-include=false`). |
| V15.3.1 | 1 | ✅ | API-Antworten sind DTOs mit den nötigen Feldern; Templates erhalten View-Records (ArchUnit `TEMPLATE_DATA_HAS_NO_ENTITIES`). |
| V15.3.2 | 2 | ✅ | Einziger ausgehender HTTP-Aufruf an Dritte ist OpenRouter (#101): fester Endpunkt, Weiterleitungen aus (`Redirect.NEVER`), Antwort höchstens 1 MiB, Zeitlimit; S3 intern mit festem Endpunkt. |
| V15.3.3 | 2 | ✅ | Eingaben als Records mit festen Feldern (unbekannte JSON-Felder werden nicht gebunden); schreibbare Felder je Rolle in `ContentEditor`/`UserManager`, Eigentümer, Version und Zeitstempel setzt nur der Server. |
| V15.3.4 | 2 | ✅ | Client-IP vom Socket aus, Header nur von vertrauenswürdigen Proxies (`ClientAddressTest`). |
| V15.3.5 | 2 | ✅ | Statisch typisiert (Java); im Admin TypeScript im strikten Modus mit `svelte-check`. |
| V15.3.6 | 2 | ✅ | Admin verarbeitet nur JSON der eigenen API, kein tiefes Mischen fremder Objekte; Theme-Skripte ohne Objekt-Merge. |
| V15.3.7 | 2 | ✅ | JAX-RS trennt Query-, Pfad- und Formularparameter; mehrfach vorkommende Sicherheitsparameter werden abgelehnt (CSRF-Feld, `ApiCsrfFilter`). |

### V16 Security Logging and Error Handling

Anforderungstexte: [V16 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x25-V16-Security-Logging-and-Error-Handling.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V16.1.1 | 2 | ✅ | Log-Inventar unter „Protokollierung“. |
| V16.2.1 | 2 | ✅ | Auditlog mit Zeit, Ereignis, Benutzer, IP-Hash und Details (`SecurityEvents`); Logs mit Zeitstempel und Kategorie. |
| V16.2.2 | 2 | ✅ | Zeitstempel mit Zeitzonen-Offset (Log) bzw. `timestamptz` (Auditlog); Zeit vom Host (NTP). |
| V16.2.3 | 2 | ✅ | Logs nur auf stdout des Containers und in `security_event` (siehe „Protokollierung“). |
| V16.2.4 | 2 | ✅ | Festes Textformat, Fail2ban-Beispiel in docs/operations.md; Auditlog als Tabelle. |
| V16.2.5 | 2 | ✅ | Keine Passwörter, Codes, Tokens oder E-Mail-Adressen in Logs und Auditlog; IP-Adressen nur gehasht gespeichert. Personenbezogen im Text-Log sind nur die IP bei fehlgeschlagener Anmeldung (Fail2ban) und die Benutzer-ID bei Abweisungen. |
| V16.3.1 | 2 | ✅ | Erfolgreiche und fehlgeschlagene Anmeldungen, zweiter Faktor, Re-Auth im Auditlog (`LoginFlowTest`, `AccountTest`). |
| V16.3.2 | 2 | ✅ | Abweisungen mit 403 (Rollenprüfung, Fallback-Sperre für `/api/*`, Inhalts- und Aktionsrechte, CSRF der API, Origin) im Log `nexura.authz.refused` (`RefusalLogTest`; im Testlauf für alle diese Fälle beobachtet); Rechteänderungen im Auditlog. Eingeschränkte Inhalte antworten 404 und werden nicht protokolliert. |
| V16.3.3 | 2 | ✅ | Sicherheitsereignisse laut SPEC §13 im Auditlog; CSRF-Fehler der API und Origin-Fehler als 403 im Log, abgewiesene Uploads und Kommentar-Spam im Auditlog. Abgelaufene Formulare der Konto-Seite (400) werden nicht protokolliert. |
| V16.3.4 | 2 | ✅ | Unerwartete Fehler mit Korrelations-ID im Log (`ProblemExceptionMapper`); Fehler bei S3, vips und Mail werden protokolliert. |
| V16.4.1 | 2 | ✅ | Benutzerdaten in Logzeilen ohne Steuerzeichen (`RefusalLog`); Auditlog-Details als JSON. |
| V16.4.2 | 2 | ✅ | `security_event` ist für die App-Rolle append-only (`DatabaseRolesTest.securityEventIsAppendOnly`); Container-Logs nur für root auf dem Host. |
| V16.4.3 | 2 | 🟡 | Logs gehen an den Docker-Logging-Treiber; die Weiterleitung an ein getrenntes System (syslog, journald, Loki) richtet der Betrieb ein (docs/operations.md, „Protokollierung“). |
| V16.5.1 | 2 | ✅ | Generische Fehlermeldungen ohne interne Details (`ErrorResponseTest`). |
| V16.5.2 | 2 | ✅ | Fällt Garage oder vips aus, antworten Medien mit 503, die Website bleibt erreichbar; Mail-Fehler blockieren keine Abläufe (asynchron). |
| V16.5.3 | 2 | ✅ | Fehler rollen die Transaktion zurück; Rechteprüfungen verweigern im Zweifel (Deny by default, `ErrorResponseTest`). |

### V17 WebRTC

Anforderungstexte: [V17 im ASVS 5.0.0](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x26-V17-WebRTC.md)

| ID | L | Status | Umsetzung, Nachweis oder Begründung |
|---|---|---|---|
| V17.1.1 | 2 | ➖ | Kein WebRTC. |
| V17.2.1 | 2 | ➖ | Kein WebRTC. |
| V17.2.2 | 2 | ➖ | Kein WebRTC. |
| V17.2.3 | 2 | ➖ | Kein WebRTC. |
| V17.2.4 | 2 | ➖ | Kein WebRTC. |
| V17.3.1 | 2 | ➖ | Kein WebRTC. |
| V17.3.2 | 2 | ➖ | Kein WebRTC. |
