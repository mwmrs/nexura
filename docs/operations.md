# Betrieb

## Voraussetzungen

- Docker mit Compose v2, Host `linux/amd64` oder `linux/arm64` (z. B. Raspberry Pi 4/5)
- Ein Reverse Proxy, der TLS terminiert und an `127.0.0.1:8080` weiterleitet

## Erster Start

```sh
cd deploy
./scripts/init-secrets.sh      # erzeugt secrets/ (0700) und garage.toml
cp .env.example .env           # Werte prüfen, v. a. NEXURA_SITE_BASE_URL, NEXURA_MAIL_*,
                               # NEXURA_TRUSTED_PROXIES und NEXURA_BOOTSTRAP_ADMIN_EMAIL
# SMTP-Passwort eintragen (die Datei ist schreibgeschützt, deshalb ersetzen):
rm secrets/smtp_password && (umask 077; printf '%s' 'geheim' > secrets/smtp_password) && chmod 444 secrets/smtp_password
docker compose up -d --build --wait
./scripts/garage-init.sh       # Bucket "media" und S3-Schlüssel (nur für diesen Bucket)
```

`init-secrets.sh` und `garage-init.sh` sind idempotent und überschreiben nichts.

Ohne `NEXURA_SITE_BASE_URL` (https), `NEXURA_MAIL_HOST`/`NEXURA_MAIL_FROM` und die Schlüssel in
`secrets/` startet die App in Produktion nicht (`WebConfigGuard`).

### Erster Admin

Es gibt keine Selbstregistrierung. Beim ersten Start mit `NEXURA_BOOTSTRAP_ADMIN_EMAIL` legt die App
ein Admin-Konto für diese Adresse an und schickt eine Einladung (48 Stunden gültig). Über den Link
wird das Passwort festgelegt; bei der ersten Anmeldung folgt die Einrichtung der
Zwei-Faktor-Authentifizierung (Authenticator-App, zehn Recovery-Codes).

- Gibt es bereits einen Admin mit Passwort, passiert nichts. Neustarts verschicken keine weitere
  Mail, solange die Einladung offen ist; nach Ablauf schickt der nächste Start eine neue.
- Die Einladung wird beim Start direkt verschickt. Schlägt das fehl (SMTP falsch eingestellt),
  steht ein Fehler im Log, und der nächste Start versucht es erneut.
- Nach der Einrichtung die Variable wieder entfernen.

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
| `totp_encryption_key` | AES-256-Schlüssel der TOTP-Secrets in der Datenbank |
| `ip_hash_key` | HMAC-Schlüssel für die gehashten IP-Adressen |
| `csrf_key` | HMAC-Schlüssel der CSRF-Tokens |
| `smtp_password` | Passwort des SMTP-Kontos (leer, wenn der Server keine Anmeldung verlangt) |
| `openrouter_api_key` | API-Key für KI-Alternativtexte über OpenRouter (leer: Funktion aus, siehe [KI-Alternativtexte](#ki-alternativtexte)) |
| `restic_password` | Verschlüsselt das Backup-Repository (nur `scripts/backup.sh`, `restore.sh`) |

Die Dateien werden als Docker Secrets eingebunden. Innerhalb der Container sind sie lesbar
(0444, Nicht-Root-UIDs), der Schutz liegt im Host-Verzeichnis `secrets/` (0700).

**Passwörter ändern:** Die Datenbankpasswörter werden nur bei der Initialisierung gesetzt.
Später: `ALTER ROLE … PASSWORD …` als `postgres` ausführen, dann die Datei ersetzen und
`docker compose up -d` ausführen.

**Schlüssel nicht verlieren:** Ohne `totp_encryption_key` lassen sich die gespeicherten
TOTP-Secrets nicht mehr entschlüsseln; alle Konten mit 2FA müssten sie neu einrichten. Den
Schlüssel deshalb zusammen mit dem Datenbank-Backup sichern (siehe
[Backup und Wiederherstellung](#backup-und-wiederherstellung)). `csrf_key` und `ip_hash_key` dürfen
jederzeit neu erzeugt werden (offene Formulare werden ungültig, IP-Hashes sind danach nicht mehr
mit älteren vergleichbar).

## Anmeldung und Sitzungen

| Variable | Standard | Bedeutung |
|---|---|---|
| `NEXURA_SITE_BASE_URL` | – (Pflicht) | Öffentliche Adresse; daraus entstehen die Links in E-Mails |
| `NEXURA_MAIL_HOST`, `NEXURA_MAIL_FROM` | – (Pflicht) | SMTP-Server und Absender |
| `NEXURA_MAIL_PORT`, `NEXURA_MAIL_START_TLS`, `NEXURA_MAIL_TLS`, `NEXURA_MAIL_USERNAME` | `587`, `REQUIRED`, `false`, – | SMTP-Verbindung; für implizites TLS `465`, `DISABLED`, `true` |
| `NEXURA_AUTH_IDLE_TIMEOUT` | `PT60M` | Sitzung endet nach dieser Zeit ohne Anfrage |
| `NEXURA_AUTH_ABSOLUTE_TIMEOUT` | `PT12H` | Sitzung endet spätestens so lange nach der Anmeldung |
| `NEXURA_AUTH_REAUTH_WINDOW` | `PT10M` | so lange gilt eine Passwortbestätigung für sensible Änderungen |
| `NEXURA_AUTH_TRUSTED_DEVICE` | `P30D` | so lange überspringt ein Browser nach „Diesem Gerät vertrauen“ den zweiten Faktor beim Login; `PT0S` schaltet die Funktion ab |
| `NEXURA_AUTH_ARGON2_MEMORY_KIB`, `…_ITERATIONS`, `…_PARALLELISM` | `19456`, `2`, `1` | Argon2id-Parameter (Minimum nach OWASP, niedrigere Werte startet die App nicht) |
| `NEXURA_AUTH_ARGON2_MAX_CONCURRENT` | `2` | gleichzeitige Passwort-Hashes (Schutz vor Überlast) |
| `NEXURA_AUTH_THROTTLE_FREE_ATTEMPTS`, `…_MAX_LOCK` | `3`, `PT15M` | Fehlversuche je Konto bis zur Wartezeit; die Sperre verdoppelt sich ab 1 s bis zum Maximum |
| `NEXURA_AUTH_THROTTLE_IP_LIMIT`, `…_IP_WINDOW` | `20`, `PT10M` | Fehlversuche je IP (IPv6: je /64) und Zeitfenster |

Die `NEXURA_AUTH_*`-Variablen reicht `compose.yaml` nicht automatisch durch; bei Bedarf unter
`environment` des Dienstes `nexura` ergänzen. Auf schneller Hardware dürfen die Argon2-Parameter steigen; bestehende Hashes werden bei der
nächsten Anmeldung neu berechnet. Ein Hash mit den Standardwerten braucht 19 MiB Speicher.

### Client-IP hinter dem Reverse Proxy

Die App verwendet Weiterleitungs-Header nur, wenn die Anfrage von einem Proxy aus
`NEXURA_TRUSTED_PROXIES` kommt. Ein Proxy auf dem Docker-Host erreicht die App über das
Gateway des Netzes `edge`, das `compose.yaml` fest auf `172.31.250.0/24` legt (Gateway
`172.31.250.1`, Standardwert). Kollidiert das Subnetz mit einem vorhandenen Netz, in
`compose.yaml` ein anderes eintragen und `NEXURA_TRUSTED_PROXIES` anpassen. Wird der Port nicht
nur auf `127.0.0.1` veröffentlicht, ausschließlich die Adresse des eigenen Proxys eintragen.

`NEXURA_CLIENT_IP_HEADER` wählt den Header: `x-forwarded-for` (der rechteste nicht vertrauenswürdige
Eintrag zählt) oder `cf-connecting-ip` hinter Cloudflare.

Der Proxy muss `X-Forwarded-Proto` setzen. Läuft er nicht auf Port 443 (z. B.
`https://rohan:8443`), muss er zusätzlich `X-Forwarded-Port` senden: Ohne ihn nimmt die App für
`https` den Port 443 an, und Weiterleitungen (etwa nach der Anmeldung) verlieren den Port. In
Caddy: `reverse_proxy nexura:8080 { header_up X-Forwarded-Port {http.request.port} }`.

### Admin nur aus bestimmten Netzen

`NEXURA_ADMIN_ALLOWED_NETWORKS` beschränkt den Admin-Bereich auf Netze (Adressen oder CIDR, durch
Kommas getrennt, z. B. `192.168.1.0/24, 2001:db8:42::/48`). Von anderen Adressen antworten
`/admin` und alle Redaktions-Endpunkte der API (`@RolesAllowed`) mit 404, als gäbe es sie nicht.
Offen bleiben die öffentliche Website, Anmeldung, Konto-Seite und die API-Endpunkte, die jedes
angemeldete Mitglied nutzt (z. B. das Kommentarformular, `auth/me`). Redaktionsmitglieder können
sich also auch von außen anmelden und kommentieren, sehen dort aber kein Admin. Ohne Wert gibt es
keine Beschränkung; ein ungültiger Eintrag verhindert den Start.

Die Client-IP ist dieselbe wie bei Drosselung und Auditlog: der Weiterleitungs-Header zählt nur von
einem Proxy aus `NEXURA_TRUSTED_PROXIES` (siehe oben). Steht der Proxy selbst im erlaubten Netz,
etwa `172.31.250.1`, und sendet keinen Header, gilt jede Anfrage über ihn als erlaubt. Deshalb nur
die Netze der Redaktion eintragen, nie die des Proxys. Für den Zugriff von unterwegs eignet sich ein
VPN (z. B. WireGuard) mit eigenem Adressbereich. Abgewiesene Aufrufe stehen nicht im Auditlog,
sondern nur mit Pfad im Debug-Log (`de.mwmrs.nexura.app.web.AdminNetworks`).

### Fail2ban

Fehlgeschlagene Anmeldungen erscheinen im Log in festem Format, mit der echten Client-IP (in der
Datenbank steht nur der Hash):

```
2026-10-26T15:51:53.894+01:00 WARN  [ne.au.failure] login failed ip=203.0.113.7 reason=bad_credentials
```

`reason` ist `bad_credentials`, `locked`, `throttled`, `bad_2fa`, `reauth` oder `invalid_input`.
Beispielfilter (`/etc/fail2ban/filter.d/nexura.conf`), mit dem Docker-Log der App als Quelle
(z. B. Log-Treiber `journald`):

```ini
[Definition]
failregex = \[ne\.au\.failure\] login failed ip=<ADDR> reason=
```

Hinter Cloudflare sperrt Fail2ban auf dem Host nur die Verbindung des Proxys; dort die Sperre über
die Cloudflare-API (Aktion `cloudflare`) umsetzen.

## Protokollierung

Die App schreibt Logs nur auf stdout (Docker-Logging-Treiber) und Sicherheitsereignisse in die
Tabelle `security_event` (für die App-Rolle nur anhängbar). Wichtige Kategorien:
`nexura.auth.failure` (fehlgeschlagene Anmeldungen, für Fail2ban) und `nexura.authz.refused` (jede
Abweisung mit 403: Rollen, Rechte, CSRF, Origin; mit Methode, Pfad und Benutzer-ID). Das vollständige
Log-Inventar steht in [asvs.md](asvs.md#protokollierung).

Damit Logs einen Einbruch in den Host überstehen, sollten sie an ein getrenntes System gehen, z. B.
mit dem Logging-Treiber `syslog` an einen zentralen Log-Server oder `journald` mit Weiterleitung.
In `compose.override.yaml`:

```yaml
services:
  nexura:
    logging:
      driver: syslog
      options:
        syslog-address: "tcp+tls://logs.example.org:6514"
        tag: nexura
```

Den Docker-Daemon so konfigurieren, dass lokale Logs rotieren (`max-size`, `max-file`), damit die
Platte nicht vollläuft. Die Zeit des Hosts per NTP synchronisieren (Zeitstempel in Log und Auditlog).

**Alle Sitzungen beenden** (z. B. nach einem Verdacht auf Kompromittierung): Admins beenden die
Sitzungen einzelner Benutzer in der Benutzerverwaltung (das entzieht auch ihren vertrauenswürdigen
Geräten das Vertrauen und widerruft ihre API-Tokens). Für alle Benutzer zugleich:

```sh
docker compose exec -T postgres sh -c 'PGPASSWORD=$(cat /run/secrets/postgres_password) \
  psql -h 127.0.0.1 -U postgres -d nexura -c "DELETE FROM nexura.session; DELETE FROM nexura.trusted_device; DELETE FROM nexura.api_token"'
```

## Ressourcen

`NEXURA_JAVA_OPTS` (Standard `-XX:MaxRAMPercentage=40`) und `NEXURA_MEM_LIMIT`
(Standard `1g`) begrenzen den Speicher der App. Im selben Container läuft die Bildverarbeitung:
Je Upload startet die App zwei kurzlebige vips-Prozesse mit höchstens 512 MiB Adressraum
(`nexura.media.memory-limit-mib`). Gemessen an den Pixelgrenzen (25 MP, WebP 12 MP) brauchen sie
zusammen 100–250 MiB. Der Heap muss deshalb deutlich unter dem Container-Limit bleiben. Wird
der Speicher trotzdem knapp, beendet der Kernel zuerst vips (`oom_score_adj`), nicht die JVM.

PostgreSQL und Garage haben beim Stoppen 60 Sekunden für ein sauberes Herunterfahren
(`stop_grace_period`, Docker-Standard: 10 Sekunden). Die Einstellung gilt erst für neu erstellte
Container, nach einem Update also `docker compose up -d` ausführen.

## Sichtbarkeit

Neue Inhalte sind nur für Angemeldete lesbar (`members`), neue Medien geschützt. Für eine offene
Website stellt `NEXURA_CONTENT_DEFAULT_VISIBILITY=public` beides um; bestehende Inhalte und Medien
ändern sich nicht. Beim Update von einer älteren Version gilt der neue Standard ohne weiteres Zutun.
Geschützte Medien in öffentlichen Beiträgen sehen auch Gäste; sie werden aber nicht
zwischengespeichert und erscheinen nicht als Vorschaubild beim Teilen.

## Medien

Dateien liegen im privaten Garage-Bucket `media` und werden nur über die App ausgeliefert
(ab M4.3). Hochgeladene Bilder kodiert die libvips-CLI im App-Container neu (SPEC §11).

| Einstellung | Standard | Bedeutung |
|---|---|---|
| `NEXURA_MEDIA_MAX_UPLOAD_SIZE` | `10485760` | größter Upload in Bytes; `quarkus.http.limits.max-body-size` (11M) muss mindestens 64 KiB darüber liegen |
| `NEXURA_MEDIA_MAX_AV_SIZE` | `1073741824` | größte Audio- oder Videodatei in Bytes; über `NEXURA_MEDIA_MAX_UPLOAD_SIZE` geht sie in Teilen von 8 MiB hoch, auch das Body-Limit muss einen Teil zulassen |
| `NEXURA_MEDIA_UPLOAD_PARTS` | `4` | Teile, die gleichzeitig angenommen werden; jeder belegt 8 MiB Heap |
| `NEXURA_MEDIA_UPLOAD_EXPIRY` | `PT24H` | unfertige Uploads ohne Aktivität werden danach verworfen |
| `NEXURA_MEDIA_MAX_PIXELS` / `NEXURA_MEDIA_MAX_WEBP_PIXELS` | `25000000` / `12000000` | Pixelgrenze vor dem Dekodieren |
| `NEXURA_MEDIA_WORKERS` | `1` | gleichzeitige Bildverarbeitungen; je Worker Speicher einplanen |
| `NEXURA_MEDIA_TIMEOUT` | `PT30S` | Abbruch einer Bildverarbeitung |
| `NEXURA_MEDIA_MEMORY_LIMIT_MIB` | `512` | Adressraum je vips-Prozess |
| `NEXURA_MEDIA_UPLOAD_LIMIT` / `NEXURA_MEDIA_UPLOAD_WINDOW` | `60` / `PT10M` | Uploads je Benutzer und Zeitfenster |
| `NEXURA_MEDIA_WIDTHS` / `NEXURA_MEDIA_VARIANT_QUALITY` | `320,640,960,1280,1920` / `80` | Breiten und WebP-Qualität der Bildvarianten; sie liegen nach der ersten Anfrage im Bucket (eine Änderung der Qualität gilt nur für neue Varianten) |
| `NEXURA_MEDIA_MAX_STREAMS` | `8` | Audio- und Videodateien, die gleichzeitig als Ganzes (ohne `Range`) gesendet werden; Player fordern Teile an und sind nicht begrenzt |
| `NEXURA_MEDIA_S3_ENDPOINT` | `http://garage:3900` | S3-Endpunkt (Garage, Path-Style) |

Der Abschluss eines Uploads in Teilen liest die Datei einmal aus Garage, um sie zu prüfen. Bricht
ein Proxy die Anfrage vorher ab, fragt das Admin bis zu fünf Minuten lang nach. Unfertige Uploads
belegen Platz in Garage, bis sie verworfen werden.

Die S3-Schlüssel kommen aus den Secrets `s3_access_key` und `s3_secret_key`; ohne sie startet
die App nicht.

Garage reserviert für seine Metadaten-Datenbank Adressraum (`lmdb_map_size` in `garage.toml`,
vorgegeben 64 GiB). Der Kernel des Raspberry Pi bietet nur 39 Bit Adressraum, mit dem Standardwert
von Garage (1 TiB) startet es dort nicht (`OutOfMemory error while trying to open LMDB database`).
Eine vorhandene `garage.toml` aus älteren Ständen bekommt die Zeile von Hand; danach
`docker compose restart garage`.

### Garage ansehen

Ob die App den Bucket mit ihrem Schlüssel erreicht, zeigt Admins die Kachel „System“ der
Übersicht (Zeile „Objektspeicher“). Die Version von Garage steht dort nicht: Sie ist nur über die
Admin-API zu erfahren, und deren Token bekommt die App nicht.

Garage hat keine Anmeldeseite: Port 3900 ist nur die S3-API (im Browser erscheint eine
XML-Fehlermeldung), die Admin-API auf Port 3903 ist nicht veröffentlicht. Für die Verwaltung
dient die Garage-CLI im Container, die ohne weitere Zugangsdaten läuft (in `deploy/`):

```sh
docker compose exec garage /garage status
docker compose exec garage /garage bucket info media    # Größe, Anzahl Objekte, Schlüssel
docker compose exec garage /garage key info nexura-app  # Rechte des App-Schlüssels
```

In der Entwicklung dasselbe mit `docker compose -f deploy/compose.dev.yaml exec garage /garage …`.

Die Objekte selbst listet ein S3-Client mit den Schlüsseln aus `dev-secrets/` bzw. `secrets/`
(`s3_access_key`, `s3_secret_key`; sie dürfen nur den Bucket `media` lesen und schreiben),
Endpoint `http://127.0.0.1:3900`, Region `garage`, Path-Style. Beispiel mit `rclone` in der
Entwicklung, ohne Konfigurationsdatei:

```sh
R=":s3,provider=Other,endpoint='http://127.0.0.1:3900',region=garage,force_path_style=true,access_key_id=$(cat deploy/dev-secrets/s3_access_key),secret_access_key=$(cat deploy/dev-secrets/s3_secret_key):media"
rclone ls "$R"                          # alle Objekte
rclone copy "$R/<storage_key>" /tmp/x   # ein Objekt herunterladen
```

Die Adresse muss im Verbindungstext in Anführungszeichen stehen, sonst bricht `rclone` am
Doppelpunkt ab. Die Objekte heißen `media/<public_id>/original.<ext>` (der Wert von
`media.storage_key`, nicht der hochgeladene Dateiname); daneben liegen die WebP-Varianten
`w<breite>.webp`, die beim ersten Abruf entstehen. Im Produktions-Stack ist der
S3-Port nicht veröffentlicht; dort nur die CLI verwenden oder den Client im Docker-Netz starten.
Objekte nie an der App vorbei ändern oder löschen: `media` und `content_media` in der Datenbank
verweisen darauf.

## KI-Alternativtexte

Ein Vision-Model über [OpenRouter](https://openrouter.ai) schlägt Alternativtexte für Bilder vor
(SPEC §11, #101). Die App verbindet sich dafür nur mit `https://openrouter.ai` (fest im Code) und
nur mit Endpunkten ohne Datenspeicherung (Zero Data Retention). Gesendet werden eine auf 1024 px
verkleinerte WebP-Fassung des Bildes und Titel und Bildunterschriften der öffentlichen und
Mitglieder-Inhalte, die es verwenden, und nur für Bilder mit „KI-Verarbeitung erlaubt“.

| Variable / Secret | Standard | Bedeutung |
|---|---|---|
| `secrets/openrouter_api_key` | leer | API-Key; ohne ihn ist die Funktion aus (sichtbar, aber deaktiviert) |
| `NEXURA_AI_MODEL` | – | festes Model `anbieter/model` mit Bildeingabe, z. B. aus der Modellliste von OpenRouter mit ZDR-Anbietern; ohne Model ist die Funktion aus, `openrouter/auto` und andere Router startet die App nicht |
| `NEXURA_AI_COST_LIMIT` | `1.00` | Höchstbetrag eines Hintergrundlaufs in US-Dollar (OpenRouter-Guthaben) |
| `NEXURA_AI_TIMEOUT`, `NEXURA_AI_MIN_INTERVAL` | `PT60S`, `PT2S` | Zeitlimit je Anfrage, Mindestabstand der Anfragen eines Laufs (nicht in `compose.yaml` durchgereicht) |

Einrichten:

```sh
cd deploy
./scripts/init-secrets.sh   # legt secrets/openrouter_api_key leer an, überschreibt nichts
rm secrets/openrouter_api_key && (umask 077; printf '%s' 'sk-or-v1-…' > secrets/openrouter_api_key) && chmod 444 secrets/openrouter_api_key
# in .env: NEXURA_AI_MODEL=… (optional NEXURA_AI_COST_LIMIT)
docker compose up -d
```

**Bestehende Installationen:** `compose.yaml` bindet das Secret `openrouter_api_key` ein; ohne
die Datei startet der Stack nicht. Vor dem ersten Update auf diese Version einmal
`./scripts/init-secrets.sh` ausführen (legt nur fehlende Dateien an).

Im OpenRouter-Konto zusätzlich die Datenschutz-Einstellungen prüfen und, soweit angeboten, nur
Anbieter ohne Datenspeicherung und ohne Training erlauben; die App verlangt das bei jeder Anfrage
ohnehin (`provider.zdr`), das Konto ist die zweite Sicherung. Einen eigenen Key nur für Nexura
anlegen und dort ein Ausgabenlimit setzen.

**Model wählen:** Es muss Bilder annehmen und bei OpenRouter mindestens einen Anbieter ohne
Datenspeicherung haben. Welche das sind, zeigt die öffentliche Liste
`https://openrouter.ai/api/v1/endpoints/zdr` (Feld `model_id`), ob ein Model Bilder annimmt,
`https://openrouter.ai/api/v1/models` (`architecture.input_modalities`). Fehlt ein ZDR-Anbieter,
antwortet OpenRouter mit 404 („No endpoints found …“), im Admin „Die KI konnte keinen
Alternativtext liefern“. Reasoning-Modelle eignen sich schlecht: Ihr Nachdenken kann die
300 Ausgabe-Tokens aufbrauchen. Erprobt (Stand 04.12.2026): `google/gemini-3.1-flash-lite` (Google als ZDR-Anbieter), etwa
0,00034 USD je Bild, 1000 Bilder also rund 0,35 USD.

Jede Anfrage steht im Log `nexura.ai` (Medium, Model, Kosten, Tokens, wer sie ausgelöst hat; nie
der Text oder der Kontext; bei Fehlern Status und Begründung von OpenRouter). Ein ungültiger Key
(401) oder leeres Guthaben (402) erscheint im Admin als Fehler.

**Lauf im Hintergrund.** Admins starten unter *Medien → KI-Alternativtexte* einen Lauf, der alle
Bilder mit „KI-Verarbeitung erlaubt“ und ohne Alternativtext beschreibt, eine Anfrage nach der
anderen (`NEXURA_AI_MIN_INTERVAL`). Er läuft im Server weiter, auch ohne geöffnete Seite, und nach
einem Neustart sofort an derselben Stelle. Vorhandene Texte ersetzt er nie.

- **Kosten:** `NEXURA_AI_COST_LIMIT` gilt je Lauf. Geprüft wird vor jeder Anfrage; die letzte
  Anfrage kann das Limit also um ihre eigenen Kosten (bei üblichen Modellen Bruchteile eines Cents)
  überschreiten. Danach endet der Lauf mit „Kostenlimit erreicht“; ein neuer Lauf beginnt wieder
  bei null. Das Ausgabenlimit des OpenRouter-Keys ist die zweite Grenze.
- **Pausen:** ungültiger Key (401), kein Guthaben (402), eine Antwort ohne Kostenangabe, fünf
  Fehler in Folge oder entfernter Key/Model halten den Lauf an; die Seite nennt den Grund. Nach der
  Ursache (Key tauschen, Guthaben aufladen) mit „Fortsetzen“ weitermachen. Bei 429 wartet der Lauf
  selbst.
- **Log:** Start, Pause, Fortsetzen, Abbruch und Ende stehen ebenfalls in `nexura.ai`
  (`Alt text run <id> …`), jede Anfrage mit `(run <id>)`; der Start zusätzlich im Auditlog
  (`ai_run_started`).

Lokal: `OPENROUTER_API_KEY=… NEXURA_AI_MODEL=… ./dev.sh` (die Umgebungsvariable füllt die
Eigenschaft `openrouter_api_key`); ohne beides bleibt die Funktion aus.

## Liveblog

Das mitgelieferte Plugin `liveblog` (#118, standardmäßig aus) hängt an Beiträge mit dem Format
*Liveblog* fortlaufende Einträge. Einzelheiten zu Daten, API und Themes stehen in
[plugins.md](plugins.md#liveblog) und [themes.md](themes.md#liveblog).

**Einrichten:** Ein Admin aktiviert es unter *Plugins* (mit erneuter Bestätigung). Die Einstellungen
dort: `maxEntryLength` (Zeichen je Eintrag, Standard 5000), `maxStreams` (gleichzeitige
Live-Verbindungen insgesamt, 200), `maxStreamsPerUser` (je Benutzer, 4), `labels` (Labels zur
Auswahl, durch Komma getrennt), `highlightLabels` (Labels für „Das Wichtigste in Kürze“) und
`highlightCount` (Einträge in diesem Kasten, 5; 0 blendet ihn aus). Dann einen Beitrag mit
dem Format *Liveblog* anlegen und veröffentlichen. Einträge erben seine Sichtbarkeit.

**Posten per Handy:** Die Admin-Seite *Liveblog* (`/admin/plugin/liveblog/post`, auch als Kachel in
der Übersicht) ist für schmale Bildschirme gebaut: Liveblog wählen, optional Überschrift und
Label, Text eingeben, *Senden*. Darunter
die letzten Einträge zum Korrigieren oder Löschen, dazu *Beenden* und *Wieder öffnen*. Alle
Redaktionsrollen dürfen das, aber nur mit Schreibrecht am Beitrag. Absätze entstehen durch
Leerzeilen, Listen durch Zeilen mit `- `; `**fett**`, `*kursiv*` und `[Linktext](https://…)`
funktionieren, nackte Adressen mit `http(s)://` werden zu Links mit dem Namen der Website. Bilder
und Einbettungen gibt es nicht. Einträge mit einem Label wie *Wichtig* erscheinen zusätzlich oben
unter „Das Wichtigste in Kürze“, dort am besten mit Überschrift.

**Posten per API-Token (z. B. n8n):** Ein Admin stellt für ein Konto mit der Rolle Autor oder
Mitwirkender unter *Benutzer → API-Tokens* ein Token aus (SPEC §13.6). Damit:

```sh
# beschreibbare Liveblogs mit ID
curl -s -H "Authorization: Bearer $NEXURA_TOKEN" https://example.org/api/v1/plugins/liveblog/blogs
# Eintrag anlegen (201)
curl -s -X POST -H "Authorization: Bearer $NEXURA_TOKEN" -H 'Content-Type: application/json' \
  -d '{"title": "Die Sitzung beginnt", "label": "Update", "body": "Mehr im [Programm](https://example.org/programm)."}' \
  https://example.org/api/v1/plugins/liveblog/blogs/42/entries
```

In n8n ist das ein Knoten *HTTP Request* mit `POST`, Header `Authorization: Bearer …` und JSON-Body
`{"body": …}` (optional `title` und `label`). Antworten: 404 ohne Schreibrecht, bei falscher ID oder
anderem Format, 409 bei einem beendeten Liveblog, 422 bei leerem oder zu langem Text, zu langer
Überschrift oder unbekanntem Label. Ein `PUT` auf einen Eintrag ersetzt alle drei Felder. Das Token in n8n als Credential ablegen,
nicht im Workflow.

**Admin-Netze:** Mit `NEXURA_ADMIN_ALLOWED_NETWORKS` (siehe oben) gilt die Beschränkung auch für
die Posting-API und die Admin-Seite, für Tokens ebenso. Von unterwegs postet die Redaktion dann
nur über das VPN, und die Adresse des n8n-Servers muss in der Liste stehen. Der Live-Stream für
Leser ist kein Redaktions-Endpunkt und bleibt von überall erreichbar.

**Live-Aktualisierung und Reverse Proxy:** Angemeldete Leser bekommen neue Einträge über
Server-Sent Events (`GET /api/v1/plugins/liveblog/streams/<id>`, `text/event-stream`), Gäste laden
neu. Eine solche Anfrage bleibt bis zu 30 Minuten offen; alle 30 Sekunden sendet die App einen
Kommentar als Heartbeat, danach verbindet der Browser neu und holt Verpasstes nach.

- **Puffern:** Der Proxy darf die Antwort nicht puffern. Caddy leitet `text/event-stream` von
  selbst sofort weiter (auch mit `encode`), dafür ist nichts einzustellen. Bei nginx für diesen
  Pfad `proxy_buffering off;` und `proxy_read_timeout` über 30 Sekunden setzen.
- **Zeitlimits:** Cloudflare trennt Verbindungen nach rund 100 Sekunden ohne Daten; der Heartbeat
  liegt darunter. Eigene Proxy-Timeouts müssen ebenfalls länger als 30 Sekunden sein.
- **HTTP/2:** Über HTTP/1.1 öffnen Browser höchstens sechs Verbindungen je Host, und jeder offene
  Tab mit Liveblog belegt eine. Der Proxy sollte zum Browser HTTP/2 sprechen (Caddy tut das).
- **Neu laden der Proxy-Konfiguration** beendet offene Streams; die Browser verbinden neu.
- **Eine Instanz:** Die Streams liegen im Speicher der App (`LiveblogHub`). Mehrere Instanzen
  hinter einem Load-Balancer würden nur eigene Änderungen live zustellen (wie beim Render-Cache).
- **Ressourcen:** Jeder Stream belegt eine Verbindung und wenig Speicher, aber keinen Thread und
  keine Datenbankverbindung. Ab `maxStreams` bzw. `maxStreamsPerUser` antwortet die App mit 429,
  der Browser gibt auf, und der Leser sieht neue Einträge nach dem Neuladen.

**Rechte und Abmelden:** Die Berechtigung prüft die App beim Aufbau des Streams. Speichern oder
Löschen des Beitrags beendet seine Streams sofort, auch wenn sich dabei Status, Sichtbarkeit oder
Format ändern. Andere Änderungen (Zugriffsliste des Beitrags, Gruppenmitgliedschaft, Rolle,
gesperrtes oder gelöschtes Konto, Abmelden, deaktiviertes Plugin) wirken auf einen offenen Stream erst, wenn er nach
höchstens 30 Minuten neu verbindet ([asvs.md](asvs.md), V8.3.2). Wer einem Leser sofort den Zugang
nehmen muss, speichert danach den Beitrag einmal.

**Render-Cache:** Jede Änderung eines Eintrags leert den Render-Cache für Gäste ganz (siehe
„Caching“). Bei einem viel bespielten Liveblog rendern die nächsten Gastaufrufe also neu.

## Themes

Eigene Themes liegen je in einem Unterverzeichnis von `deploy/themes/` (oder dem Verzeichnis aus
`NEXURA_THEMES_DIR`). Compose bindet es **schreibgeschützt** als `/data/themes` ein; die App
warnt beim Start, wenn es für sie beschreibbar ist. Ein neu kopiertes Theme erscheint im Admin
unter **Design** und lässt sich dort von Admins aktivieren (mit erneuter Bestätigung). Ist das
aktive Theme fehlerhaft, startet die App nicht; das Log nennt die Fehler. Abhilfe: Theme
reparieren oder sein Verzeichnis entfernen, dann nutzt die App das Standard-Theme. Aufbau und
Regeln stehen in [Themes](themes.md).

| Einstellung | Standard | Bedeutung |
|---|---|---|
| `NEXURA_THEMES_DIR` (Compose) | `./themes` | Verzeichnis auf dem Host, eingebunden als `/data/themes` |
| `NEXURA_THEMES_DEV_MODE` | `false` | Theme bei jeder Anfrage neu laden; in Produktion verboten |

## Version und Release

Die Übersicht im Admin zeigt Admins Version, Commit und Build-Zeit des Servers und ob die Verwaltung
im Tab aus demselben Build stammt. Die Version steht in allen `pom.xml` und in `admin/package.json` (ein Test prüft, dass sie
übereinstimmen). Zwischen zwei Releases lautet sie `X.Y.Z-SNAPSHOT`.

Der Commit kommt beim Image-Build als Build-Argument hinein, weil der Build-Kontext kein `.git`
enthält:

```sh
docker build --build-arg NEXURA_COMMIT=$(git rev-parse --short HEAD) -f deploy/Dockerfile -t nexura .
# oder mit Compose:
NEXURA_COMMIT=$(git rev-parse --short HEAD) docker compose build
```

Ohne das Argument zeigt die Übersicht als Commit `dev`. Die CI setzt es selbst (siehe unten).

Ein Release macht `deploy/scripts/release.sh` auf einem sauberen `main`:

```sh
deploy/scripts/release.sh 1.0.0      # Commit „Release 1.0.0“, Tag v1.0.0, danach 1.0.1-SNAPSHOT
git push origin main v1.0.0          # das Skript pusht nicht
```

Als zweites Argument lässt sich die nächste Entwicklungsversion angeben (z. B. `1.1.0-SNAPSHOT`).
Die Versionen von Themes und Plugins (`theme.json`, `nexura-plugin.json`) sind davon unabhängig.

### Image aus der Registry

Der CI-Job `image` veröffentlicht das Image für `linux/amd64` und `linux/arm64` in der privaten
Registry `ghcr.io/mwmrs/nexura`, aber nur in zwei Fällen:

| Auslöser | Tags |
|---|---|
| Release-Tag `vX.Y.Z` (Push des Tags) | `X.Y.Z`, `X.Y`, `sha-<commit>` |
| Manueller Lauf auf `main` (Actions → CI → „Run workflow“) | `sha-<commit>` |

Der wöchentliche Lauf und alle anderen Läufe bauen nur. Gepusht wird erst, wenn Trivy am
amd64-Image keine kritischen Funde meldet. Am Image hängen eine SBOM und eine
Provenance-Attestation (SLSA, `mode=max`):

```sh
docker buildx imagetools inspect ghcr.io/mwmrs/nexura:1.2.3
```

Den Digest zeigt die Zusammenfassung des CI-Laufs. Deployt wird per Digest, nicht per Tag. Tags
lassen sich verschieben, ein Digest nicht.

Auf dem Host einmal anmelden. Nötig ist ein klassisches Personal Access Token, das nur
`read:packages` darf (fein granulierte Tokens unterstützen ghcr.io nicht):

```sh
docker login ghcr.io -u <github-benutzer>    # Token als Passwort eingeben
```

Dann in `deploy/.env` den Digest eintragen und den Dienst neu starten:

```sh
NEXURA_IMAGE=ghcr.io/mwmrs/nexura@sha256:…   # in .env
docker compose pull nexura
docker compose up -d --no-build nexura
```

`--no-build` verhindert, dass Compose das Image lokal neu baut. Wer weiter lokal bauen will, lässt
`NEXURA_IMAGE` auf `nexura:local`.

## Lokale Entwicklung

```sh
./dev.sh            # startet PostgreSQL, Mailpit, Garage und vips, dann Quarkus im Dev-Modus
./dev.sh --reset    # löscht vorher Dev-Datenbank und Medien (Beispieldaten werden neu eingespielt)
./dev.sh --stop     # hält die Container an
```

### Adressen

| Was | Adresse |
|---|---|
| Website | http://localhost:8080 |
| Anmeldung | http://localhost:8080/login |
| Admin | http://localhost:8080/admin (ohne Sitzung weiter zur Anmeldung) |
| Mailpit (alle E-Mails: Einladungen, Passwort-Reset) | http://localhost:8025 |
| PostgreSQL | `127.0.0.1:5432`, Datenbank `nexura` |
| Garage (S3) | http://127.0.0.1:3900, Bucket `media` |

### Benutzer der Beispieldaten

Alle mit dem Passwort **`nexura-dev-passwort`**. Konten oberhalb von `member` richten bei der
ersten Anmeldung 2FA ein (Authenticator-App).

| Benutzername | Name | Rolle |
|---|---|---|
| `admin` | Ada Admin | admin |
| `redaktion` | Erik Redakteur | editor |
| `autorin` | Anna Autorin | author |
| `beitrag` | Ben Beitragender | contributor |
| `mitglied` | Mia Mitglied | member |
| `team` | Tom Team | member (Gruppe „Team“) |

Dazu gibt es Gruppen, Beiträge und Seiten in allen Sichtbarkeiten, Menüs und Weiterleitungen
(`core/src/main/resources/db/seed/R__seed.sql`, Details unter „Beispieldaten“ weiter unten).

### Hintergrund

Ein laufender kompletter Stack (`deploy/compose.yaml`) belegt ebenfalls Port 8080 und wird
von `dev.sh` angehalten. Von Hand geht es so:

```sh
docker compose -f deploy/compose.dev.yaml up -d --build   # PostgreSQL auf 127.0.0.1:5432, Mailpit, Garage, vips
deploy/scripts/garage-init.sh --dev                        # einmalig: Bucket media und Schlüssel
mvn quarkus:dev -pl app -am                                # inkl. Vite-Dev-Server über Quinoa
```

**Medien in der Entwicklung:** Garage lauscht auf `127.0.0.1:3900` (Bucket `media`, Schlüssel
aus `deploy/dev-secrets/`). Die Bildverarbeitung läuft im Container `nexura-dev-vips`, der aus
der Image-Stufe `runtime-base` gebaut wird. Er hat dasselbe vips wie die Produktion, kein Netz
und ein read-only Dateisystem. Quarkus ruft ihn über `docker exec` auf
(`nexura.media.vips-launcher`). Die Tests machen es genauso (`VipsTestResource`,
`GarageTestResource`), Docker und die Docker-CLI müssen also installiert sein.

Im Dev-Modus schreibt Quarkus das OpenAPI-Dokument nach `app/target/openapi/`, nicht nach
`api/`; die eingecheckten Dateien entstehen nur bei `mvn verify`.

`-am` baut `core` und `plugin-api` aus dem Reaktor mit, Änderungen daran werden ebenfalls
live nachgeladen. Ohne `-am` müssen die Module vorher per `mvn install -DskipTests` im lokalen
Repository liegen.

Das Profil `%dev` verwendet die öffentlich bekannten Passwörter aus `deploy/dev-secrets/`.

**Beispieldaten:** In `%dev` (und in Tests) spielt Flyway zusätzlich `db/seed` ein (Benutzer siehe
oben). Das geschieht nur auf einer leeren Datenbank. Um die Beispieldaten neu einzuspielen, die
Datenbank zurücksetzen: `./dev.sh --reset` oder `docker compose -f deploy/compose.dev.yaml down -v`. Die Liste der Migrationsorte wird beim Build
festgelegt; das Produktions-Image enthält `db/seed` daher nie als Migrationsort.

**Beispielbilder:** Beim ersten Start nach frisch eingespielten Beispieldaten lädt der Dev-Modus die
Fotos aus `examples/seed-media/` über die normale Medienverarbeitung (vips, Garage) als `admin` hoch
und hängt sie laut `seed.json` an Beiträge und Seiten (Beitragsbilder, Bild- und Galerieblöcke, ein
geschütztes Bild beim Mitgliederbeitrag). Sobald es Medien gibt, passiert nichts mehr; um die
Bilder neu zu bekommen, ebenfalls `./dev.sh --reset`. Garage muss dafür eingerichtet sein
(`./dev.sh` erledigt das), sonst erscheint nur eine Warnung im Log.

**Theme:** Das Stylesheet des Standard-Themes baut die Tailwind-Standalone-CLI im Maven-Build.
Die CLI wird beim ersten Build heruntergeladen (gepinnte Version, SHA-256 geprüft) und unter
`~/.m2/repository/.cache/nexura/` abgelegt. Nach Änderungen an `themes/default` baut
`mvn -pl themes/default install` neu; siehe [Themes](themes.md).

## security.txt

`/.well-known/security.txt` (RFC 9116) nennt, wohin Sicherheitslücken gemeldet werden. Ohne
Kontakt gibt es die Datei nicht (404, beim Start eine Warnung im Log). Ungültige Werte verhindern
den Start, auch in der Entwicklung.

| Variable | Standard | Bedeutung |
|---|---|---|
| `NEXURA_SECURITY_TXT_CONTACT` | leer | `mailto:`- oder `https:`-Adressen, durch Kommas getrennt |
| `NEXURA_SECURITY_TXT_POLICY` | leer | `https:`-Adresse der Richtlinie zur Meldung von Lücken |
| `NEXURA_SECURITY_TXT_PREFERRED_LANGUAGES` | `de, en` | Sprachen für Meldungen |
| `NEXURA_SECURITY_TXT_EXPIRES_DAYS` | `180` | `Expires` liegt so viele Tage in der Zukunft (1–365); die Datei wird täglich neu datiert |

## Caching

Öffentliche Seiten für nicht angemeldete Besucher dürfen zwischengespeichert werden, alles andere
erhält `Cache-Control: private, no-store`:

| Variable | Standard | Bedeutung |
|---|---|---|
| `NEXURA_SITE_CACHE_MAX_AGE` | `60` | Browser-Cache in Sekunden |
| `NEXURA_SITE_CACHE_SHARED_MAX_AGE` | `300` | Cache in Proxy/CDN (`s-maxage`) in Sekunden |

Feeds (`/feed`, `/category/<slug>/feed`), `/sitemap.xml`, `/robots.txt` und
`/.well-known/security.txt` sind für alle Besucher gleich und werden für nicht angemeldete Besucher mit denselben Werten
öffentlich gecacht.

**Render-Cache:** Zusätzlich hält die Anwendung gerenderte öffentliche Seiten für nicht angemeldete
Besucher und die genannten Dateien im Speicher. Jede Änderung über das Admin (Inhalte, geplante
Veröffentlichung, Kategorien, Schlagwörter, Menüs, Medien, Benutzer) leert ihn sofort ganz.
Suche, 404-Seiten und alles für Angemeldete landen nie im Cache.

| Variable | Standard | Bedeutung |
|---|---|---|
| `NEXURA_SITE_CACHE_RENDER_ENABLED` | `true` | Render-Cache an/aus (im Theme-Entwicklungsmodus immer aus) |
| `NEXURA_SITE_CACHE_RENDER_MAX_ENTRIES` | `2000` | höchstens so viele Seiten |
| `NEXURA_SITE_CACHE_RENDER_MAX_BYTES` | `67108864` | geschätzter Speicher aller Seiten (64 MiB); bei Bedarf `NEXURA_MEM_LIMIT` anpassen |
| `NEXURA_SITE_CACHE_RENDER_TTL` | `300` | Lebensdauer eines Eintrags in Sekunden |

Änderungen an der Datenbank vorbei (Importer, SQL von Hand) sieht der Cache erst nach Ablauf der
Lebensdauer oder nach einem Neustart. Der Cache gilt je Instanz; mehrere Instanzen hinter einem
Load-Balancer erfahren nur von ihren eigenen Änderungen.

Theme-Assets unter `/theme-assets/<theme>/<version>/` werden ein Jahr lang gecacht; die Version
steht in der URL, das Stylesheet hat zusätzlich einen Inhalts-Hash im Dateinamen.

## WordPress-Import

Der Importer (`importer/`) übernimmt eine WordPress-Website in Nexura (SPEC §16). Er nutzt dieselbe
Datenbank- und S3-Konfiguration wie die App, schreibt mit der Rolle `nexura_app` und migriert nie:
Die App muss mit derselben Version mindestens einmal gestartet sein. Er übernimmt Benutzer,
Kategorien und Schlagwörter, Medien, Inhalte, Kommentare, Menüs und Einstellungen und legt
Weiterleitungen von den alten Adressen an (Schritte in dieser Reihenfolge: `users`, `terms`,
`media`, `content`, `comments`, `menus`, `settings`, `redirects`).

Für die WordPress-Datenbank einen eigenen Benutzer anlegen, der nur lesen darf:

```sql
CREATE USER 'nexura_import'@'%' IDENTIFIED BY '…';
GRANT SELECT ON wordpress.* TO 'nexura_import'@'%';
```

Aufruf (das Passwort steht in einer Datei oder in `NEXURA_WP_PASSWORD`, nie auf der Kommandozeile):

```sh
mvn -pl importer -am package -DskipTests
java -jar importer/target/quarkus-app/quarkus-run.jar \
  --wp-jdbc-url=jdbc:mariadb://wp-host:3306/wordpress \
  --wp-user=nexura_import --wp-password-file=/run/secrets/wp_db_password \
  --wp-uploads-dir=/srv/wordpress/wp-content/uploads \
  --wp-site-url=https://alte-domain.example \
  --dry-run --report-dir=/tmp
```

`--wp-uploads-dir` ist das Upload-Verzeichnis von WordPress (nur lesend; ohne den Schritt `media`
nicht nötig). Der Importer braucht dieselben S3-Zugangsdaten wie die App und für die Neukodierung
von Bildern dasselbe libvips (`nexura.media.vips-launcher`). Adressen der alten Website erkennt er
an `--wp-site-url` und den WordPress-Optionen `home`/`siteurl`; sie werden zu Pfaden. Inhalte
werden in Nexura-Dokumente umgewandelt; was keine Entsprechung hat (dynamische Blöcke, fremde
Embeds), nennt der Bericht.

**Audio und Video** (MP3, M4A, MP4, WebM bis `NEXURA_MEDIA_MAX_AV_SIZE`) werden unverändert
übernommen. QuickTime (`.mov`) und DASH-`.m4a` vorher mit `importer/dev/remux-av.sh` umpacken und das
Ergebnis mit `--wp-replacements-dir=<verzeichnis>` angeben; es enthält die Dateien unter ihrem Pfad auf
der alten Website mit angehängter Endung (`wp-content/uploads/2024/05/film.mov.mp4`). **Bilder** im
Format AVIF oder HEIC und JPEG/PNG mit mehr als `NEXURA_MEDIA_MAX_PIXELS` Pixeln wandelt
`importer/dev/convert-images.sh` (ImageMagick mit libheif) in JPEG um, z. B.
`wp-content/uploads/2025/01/foto.heic.jpg`; dafür ins selbe Verzeichnis schreiben. Dateien außerhalb
der Mediathek, auf die Inhalte verweisen, kommen mit
`--wp-extra-dir=/wp-content/pcloud=/srv/pcloud` hinzu (mehrfach möglich); nicht verwiesene nennt nur
der Bericht. Beide Optionen bei jedem Lauf gleich angeben. Metadaten wie der Aufnahmeort bleiben in
den Dateien.

**Sichtbarkeit:** Importierte Inhalte sind nur für Angemeldete lesbar (`members`). Was Gäste sehen
sollen, nennt `--public-ids=12,34` mit den WordPress-IDs der Beiträge und Seiten, z. B. Impressum,
Datenschutz und die statische Startseite; die Option bei jedem Lauf gleich angeben, sonst schützt
der nächste Lauf diese Inhalte wieder. Private und passwortgeschützte Inhalte bleiben immer
`restricted`. Für eine offene Website stellt `NEXURA_CONTENT_DEFAULT_VISIBILITY=public` den Standard
um. Medien sind nur öffentlich, wenn ein veröffentlichter, für Gäste lesbarer Inhalt sie verwendet
oder verlinkt. Der Bericht nennt die Anzahl je Stufe. Einen Inhalt, der in Nexura bearbeitet wurde,
ändert der Importer nicht mehr. Importieren, solange die Instanz nicht aus dem Internet erreichbar
ist: Was einmal öffentlich war, kann in Caches bleiben.

Zuerst mit `--dry-run`: Er liest und wandelt alles um und schreibt nichts außer dem Bericht. Mit
`--only=users,terms` laufen nur die genannten Schritte. Der Bericht (`import-report-<zeit>.md`, auch
auf der Konsole) nennt Anzahlen, verknüpfte und übersprungene Benutzer, geänderte Slugs und nicht
übernommene Einstellungen; er enthält keine E-Mail-Adressen und keine Passwort-Hashes. Exit-Code 1
heißt: Ein Schritt ist fehlgeschlagen und wurde zurückgerollt, die folgenden liefen nicht.

Kommentare übernimmt er nur, wenn das Plugin `comments` aktiv ist und die App einmal mit ihm
gestartet wurde (seine Tabelle legt die App an); sonst nennt der Bericht das, und der Schritt lässt
sich später mit `--only=comments` nachholen. IP-Adressen der Kommentare werden nicht übernommen.
Menüorte setzt er nur, wenn er das aktive Theme laden kann: Eingebaut ist nur `default`, für andere
Themes muss das Theme-Verzeichnis wie bei der App unter `/data/themes` (bzw.
`NEXURA_THEMES_DIR`) eingebunden sein; sonst den Ort im Admin zuweisen. Ein Nexura-Menü mit
gleichem Namen wird nur verknüpft. Weiterleitungen (301) entstehen für veröffentlichte Beiträge und
Seiten jeder Sichtbarkeit sowie für Kategorien und Schlagwörter, deren alte Adresse von der neuen abweicht, z. B. bei
`/index.php/%year%/%monthnum%/%day%/%postname%/`; vorhandene Weiterleitungen bleiben unverändert.
Den Weiterleitungen zu Beiträgen und Seiten folgt nur, wer den Inhalt lesen darf: Bei `members`
kommen Gäste zur Anmeldung und danach ans Ziel, sonst erscheint die 404-Seite.

Ein zweiter Lauf legt nichts doppelt an (`import_mapping`). Konten, die seit dem Import benutzt
wurden, bleiben, wie sie in Nexura gepflegt sind; vorhandene Nexura-Konten mit gleichem
Benutzernamen oder gleicher E-Mail-Adresse werden nur verknüpft. Menüs, die in Nexura geändert
wurden, und moderierte oder gelöschte Kommentare bleiben, wie sie sind. Importierte Redaktionskonten
müssen beim ersten Login ein neues Passwort wählen und 2FA einrichten.

Der Render-Cache der laufenden App sieht die importierten Daten erst nach seiner Lebensdauer
(`NEXURA_SITE_CACHE_RENDER_TTL`) oder nach einem Neustart.

Lokal mit der Testquelle aus `importer/dev/` (siehe dort): Dev-Datenbank und `wp-source` starten,
dann mit `-Dquarkus.profile=dev` aufrufen (Passwort in `deploy/dev-secrets/wp_db_password`).

## Backup und Wiederherstellung

`scripts/backup.sh` sichert Datenbank und Medien **gemeinsam** in einen verschlüsselten
[restic](https://restic.net/)-Snapshot: zuerst ein `pg_dump` der Datenbank `nexura`, dann eine
Kopie des Buckets `media`. Die Reihenfolge ist Absicht. Medien werden nur weich gelöscht, deshalb
liegt jedes Objekt, auf das der Dump verweist, noch im Bucket. Uploads während des Backups ergeben
höchstens Objekte, auf die noch nichts verweist.

Alle Werkzeuge laufen als kurzlebige Container aus dem Compose-Profil `backup` (`backup-db`,
`backup-media`, `backup-restic`, Images per Digest gepinnt, schreibgeschützt, ohne Capabilities;
restic ohne Netz). `docker compose up` startet sie nicht. Sie laufen mit der UID dessen, der das
Skript aufruft, und das Repository gehört ihm.

### Einrichten

```sh
cd deploy
./scripts/init-secrets.sh      # legt secrets/restic_password an (bestehende Dateien bleiben)
./scripts/backup.sh            # erster Lauf legt das Repository an
```

| Variable (Umgebung oder `.env`) | Standard | Bedeutung |
|---|---|---|
| `NEXURA_BACKUP_REPO` | `./backup` | Verzeichnis des Repositorys (relativ zu `deploy/`), z. B. eine eingehängte USB-Platte oder ein NAS |
| `NEXURA_BACKUP_KEEP_DAILY` / `_WEEKLY` / `_MONTHLY` | `7` / `4` / `12` | Aufbewahrung; ältere Snapshots löscht jeder Lauf (`forget --prune`) |

Jeder Lauf prüft am Ende das Repository (`restic check`). Während des Laufs liegen Dump und
Bucket-Kopie unverschlüsselt in einem temporären Verzeichnis `deploy/.backup-stage.*` (0700),
das am Ende gelöscht wird; dort muss Platz für Datenbank und Medien sein.

Täglich per cron (als der Benutzer, dem `deploy/` gehört):

```cron
30 3 * * * cd /opt/nexura/deploy && ./scripts/backup.sh >> /var/log/nexura-backup.log 2>&1
```

Ein Repository auf demselben Datenträger schützt nur vor Bedienfehlern. Gegen Hardwareausfall
gehört es auf ein anderes Gerät (`NEXURA_BACKUP_REPO` auf einen Mount); das ganze Verzeichnis
darf auch kopiert werden (z. B. `rsync`), es ist vollständig verschlüsselt.

### Was nicht im Backup liegt

`secrets/`, `.env`, `garage.toml` und das Theme-Verzeichnis gehören nicht in das Repository: Das
Backup ist mit einem dieser Geheimnisse verschlüsselt, und die Wiederherstellung braucht dieselben
Schlüssel wie die gesicherte Installation. Diese Dateien einmalig (und nach jeder Änderung)
getrennt und offline sichern, z. B. verschlüsselt auf einem Passwortmanager oder USB-Stick.
Unverzichtbar sind `restic_password` (sonst ist kein Backup lesbar) und `totp_encryption_key`
(sonst müssen alle Konten 2FA neu einrichten). Die Datenbankpasswörter dürfen neu erzeugt werden,
weil eine neue Installation die Rollen damit anlegt.

### Wiederherstellen

```sh
./scripts/restore.sh --list                 # Snapshots anzeigen
./scripts/restore.sh --yes                  # neuester Snapshot
./scripts/restore.sh --yes --snapshot 53fb090a
```

Das Skript holt den Snapshot aus dem Repository, stoppt die App, ersetzt die Datenbank
(`pg_restore --clean --create`, mit ihren Rechten; die Rollen bleiben, wie `db-init` sie angelegt
hat) und gleicht den Bucket an (Objekte, die nicht im Snapshot liegen, werden gelöscht). Danach
startet es die App und wartet, bis sie gesund ist. Flyway sieht den gesicherten Stand und führt
nur neuere Migrationen aus.

Auf einem neuen Host:

1. Repository und die offline gesicherten Dateien (`secrets/`, `.env`, `garage.toml`, Themes)
   zurückkopieren.
2. `docker compose up -d --build --wait` und `./scripts/garage-init.sh` (leerer Stack mit Bucket).
3. `./scripts/restore.sh --yes`.

Bricht `pg_restore` ab, bleibt die App gestoppt; nach Behebung der Ursache das Skript erneut
ausführen. Der CI-Job `stack` spielt den Ablauf wöchentlich, für Release-Tags und bei
manuellem Start durch (Backup, Volumes löschen, neu aufsetzen, wiederherstellen, Daten prüfen).
