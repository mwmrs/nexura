# Plugins

> **Stand M6.4.** Beschrieben sind die Plugin-Schnittstellen (`plugin-api`), Deskriptor,
> Migrationen, Formulare, Admin-Seiten und die beiden mitgelieferten Plugins `reading-time` und
> `comments`. Die Grundlage ist SPEC §12.

Ein Plugin erweitert Nexura um Java-Code: Es reagiert auf Ereignisse, ergänzt Daten in Templates,
bringt Partials, Widgets, REST-Endpunkte, eigene Tabellen und Admin-Seiten mit. Plugins werden
**mit Nexura gebaut**. Es gibt kein Nachladen zur Laufzeit; ein Plugin ist ein Maven-Modul im
Reactor, von dem `app` abhängt. Im Admin lassen sich Plugins aktivieren, deaktivieren und
einstellen (*Plugins*, nur Admins).

## Aufbau eines Plugin-Moduls

```
plugins/<id>/
├── pom.xml                                   hängt nur von nexura-plugin-api (und Quarkus-/Jakarta-APIs) ab
├── admin/                                    optional: Admin-Seiten (Svelte), mit dem Admin gebaut
│   ├── <Komponente>.svelte
│   └── <Komponente>.test.ts                  optional: Vitest-Tests, laufen mit den Admin-Tests
└── src/
    ├── main/java/de/mwmrs/nexura/plugins/<id ohne Bindestriche>/
    ├── main/resources/
    │   ├── META-INF/nexura-plugin.json       Deskriptor
    │   ├── db/plugins/<id>/V1__….sql         optional: Migrationen
    │   └── nexura/plugins/<id>/              optional: partials/, widgets/, blocks/
    └── test/java/…/ArchitectureTest.java     Pflicht
```

Die ID besteht aus Kleinbuchstaben, Ziffern und einzelnen Bindestrichen (höchstens 32 Zeichen).
Sie darf nicht mit einem Wort beginnen, das eingebaute Partials benennen (`entry`, `search`,
`site`, `plugin` …). Alle Klassen liegen im Paket `de.mwmrs.nexura.plugins.<id ohne Bindestriche>`;
daran ordnet Nexura jede Bean ihrem Plugin zu. Eine Erweiterung außerhalb eines Plugin-Pakets
verhindert den Start.

Das Modul braucht einen Jandex-Index (`jandex-maven-plugin`, wie in `plugins/reading-time`) und
einen Eintrag in `app/pom.xml`. Der `ArchitectureTest` jedes Plugins führt
`NexuraArchRules.ALL` und `PluginConformance.check()` aus der Test-JAR von `core` aus.

## Deskriptor

`META-INF/nexura-plugin.json`:

```json
{
  "id": "comments",
  "name": "Kommentare",
  "version": "1.0.0",
  "description": "Kurzer Text für die Plugin-Liste.",
  "enabledByDefault": true,
  "settings": { "type": "object", "properties": { … }, "additionalProperties": false },
  "migrations": ["V1__comments.sql"],
  "contentKeys": [],
  "templateKeys": ["comments"],
  "adminPages": [
    { "path": "moderation", "title": "Kommentare", "component": "Moderation",
      "roles": ["admin", "editor", "author"], "tile": "ModerationTile" }
  ]
}
```

| Feld | Bedeutung |
|---|---|
| `id`, `name`, `version` | Pflicht |
| `description` | optional, höchstens 500 Zeichen |
| `enabledByDefault` | Zustand bei der ersten Installation (Standard: `false`) |
| `settings` | Einstellungen als JSON-Schema-Teilmenge (wie bei Themes und Widgets: `boolean`, `integer` und `string` mit `default`, `minimum`/`maximum`, `enum`, `maxLength`, `title`, `description`). Der Admin erzeugt daraus das Formular. |
| `migrations` | SQL-Dateien in `db/plugins/<id>/`, in dieser Reihenfolge |
| `contentKeys` | Schlüssel, die ein `ContentDataContributor` an `content` hängt |
| `templateKeys` | Objekte, die ein `TemplateDataContributor` auf oberster Ebene liefert |
| `adminPages` | Seiten im Admin (siehe [Admin-Seiten](#admin-seiten)) |

Unbekannte Felder und ungültige Werte verhindern den Start. Eingebaute Template-Namen
(`content`, `site`, `posts` …) dürfen nicht verdeckt werden.

## Erweiterungspunkte

Alle Erweiterungen sind CDI-Beans (`@ApplicationScoped`) im Paket des Plugins.

| Schnittstelle | Zweck |
|---|---|
| `ContentAnalyzer` | `analyze(ContentSnapshot)` berechnet beim Speichern Werte aus Titel, Auszug und Klartext. Sie landen in `content.meta[<id>]` und erscheinen nie in der API. Wird `version()` erhöht, rechnet Nexura die Werte im Hintergrund neu. |
| `ContentDataContributor` | `contribute(ContentRef)` liefert `content.<key>` für die Einzelansicht (nur Schlüssel aus `contentKeys`). |
| `TemplateDataContributor` | `contribute(PageContext)` liefert Objekte auf oberster Ebene (nur `templateKeys`). Seiten für Gäste werden gecacht: Was vom Besucher abhängt, nur liefern, wenn `page.viewer().signedIn()`. |
| `ContentRenderFilter` | `filter(ContentRef, document)` verändert eine Kopie des Dokuments vor dem Rendern; das Ergebnis durchläuft dieselbe Allowlist wie gespeicherte Inhalte. Reihenfolge über `@Priority`. |
| `WidgetType` | eigene Widgets: `id()` (wie das Plugin oder `<id>-…`), `dataName()`, `data(WidgetRequest, settings)`, `settingsSchema()`. Partial in `nexura/plugins/<id>/widgets/<widget-id>.html`. |
| Ereignisse | `ContentSaved`, `ContentPublished`, `ContentTrashed`, `MediaUploaded`, `UserCreated` (Paket `event`). Beobachter tragen `@ForPlugin("<id>")` und laufen mit `@Observes(during = TransactionPhase.AFTER_SUCCESS)`; beides prüft Nexura beim Start. Die Ereignisse tragen nur IDs und Codes. |

Ein Plugin kann außerdem eigene CDI-Ereignisse feuern (z. B. `CommentCreated` im Plugin
`comments`) und die Partials vorhandener Blocktypen ersetzen
(`nexura/plugins/<id>/blocks/<typ>.html`). Neue Blocktypen gibt es in v1 nicht.

Fehler in einem Plugin werden protokolliert und brechen weder das Speichern noch eine Seite.

## Dienste für Plugins

Plugins bekommen diese Dienste per Konstruktor-Injektion. Inhalte lesen sie **nur** über
`ContentAccess` bzw. `EditorialAccess`, nie mit eigenem SQL; die Berechtigungen (SPEC §6) gelten
dabei immer für den aktuellen Besucher.

| Dienst | Zweck |
|---|---|
| `PluginSettings` | `of("<id>")`: die geprüften Einstellungen mit Standardwerten |
| `Visitor` | `user()` (ID, Anzeigename, Rolle; leer für Gäste) und `ipHash()` (gesalzener Tageshash, nie die IP selbst) |
| `content.ContentAccess` | `readable(id)`: ein live Inhalt, den der Besucher lesen darf, mit Titel, URL und `commentsEnabled`. Fehlende, nicht lesbare und nicht live Inhalte sind gleich (leer). |
| `content.EditorialAccess` | für Admin-Seiten: `visibleIds()` (alles, was der Besucher im Admin sieht, jeder Status), `ownIds()` (davon die eigenen) und `describe(ids)` (Typ, Titel, Status, URL, eigener Inhalt). Gäste und Mitglieder sehen nichts. |
| `SiteSettingsInfo` | Zeitzone und Sprache der Website |
| `SiteCache` | `changed(reason)`: meldet eine Änderung, die Gäste sehen (z. B. ein freigegebener Kommentar). Der Render-Cache leert sich nach dem Commit. **Jede** solche Änderung muss gemeldet werden. |
| `notify.StaffNotifier` | `notifyStaff(contentId, subject, text, adminPath, exceptUserId)`: Klartext-Mail an die Redaktion eines Inhalts. Nexura wählt die Empfänger (aktive Admins, Editoren, die den Inhalt im Admin sehen, und dessen Autor mit der Rolle `author`); das Plugin sieht keine Adressen. Der Text darf nichts enthalten, was die Empfänger nicht lesen dürften. |
| `security.FormSecurity` | CSRF-Token der Sitzung und signierte Zeitstempel für Formulare (`issueStamp`, `stampAge`) |
| `security.RateLimiter` | `attempt(bucket, key, limit, window)`: feste Zeitfenster im Speicher |
| `security.SecurityLog` | `record("<id>", event, details)`: Auditlog-Typ `plugin`. Ereignisnamen `[a-z][a-z0-9_]*`, Details ohne Inhalte und personenbezogene Daten. |

## Daten und Migrationen

Plugins schreiben ihre Tabellen mit **nativem SQL**, nicht mit JPA-Entities: Ihre Migrationen
laufen erst nach der Schema-Prüfung von Hibernate. Die Migrationen liegen in `db/plugins/<id>/`,
stehen im Deskriptor und laufen beim Start mit der Migrationsrolle in einer eigenen Historie
`plg_<id>_schema_history`, auch für deaktivierte Plugins. Tabellen, Indizes und Sequenzen
beginnen mit `plg_<id mit _>_` (geprüft von `PluginConformance`). Auf die Tabellen des Kerns darf
nur per Fremdschlüssel verwiesen werden (z. B. `content(id) ON DELETE CASCADE`).

## Endpunkte und Formulare

REST-Endpunkte liegen unter `/api/v1/plugins/<id>/<segment>…` (mindestens ein Segment nach der
ID) und brauchen wie alle Endpunkte eine Berechtigungsannotation (`@RolesAllowed`,
`@Authenticated` …; ArchUnit prüft das) und eine Anmeldung. Anonyme Plugin-Endpunkte gibt es
nicht. Solange das Plugin deaktiviert ist, antworten sie mit 404. Ist der Admin auf bestimmte Netze
beschränkt (`NEXURA_ADMIN_ALLOWED_NETWORKS`, siehe `docs/operations.md`), antworten Endpunkte mit
`@RolesAllowed` außerhalb davon ebenfalls mit 404. Endpunkte, die Mitglieder von überall nutzen
sollen (etwa ein Formular der Website), tragen deshalb `@Authenticated` und prüfen weitere Rechte
selbst. Zustandsändernde Aufrufe aus dem
Admin senden das CSRF-Token im Header `X-CSRF-Token`; das erledigt der API-Client des Admins.

Öffentliche Formulare der Website sind normale HTML-Formulare ohne JavaScript. Der Endpunkt
trägt `@FormPost` und `@Consumes(APPLICATION_FORM_URLENCODED)`; Nexura prüft dann das Token im
Formularfeld `csrf` und die Herkunft. Formulare mit Token dürfen nur angemeldeten Besuchern
gezeigt werden, deren Seiten nie gecacht werden. Ohne Sitzung führt ein solches `POST` zur
Anmeldung. Für Spam-Schutz stehen signierte Zeitstempel (`FormSecurity`), Rate-Limits und das
Auditlog bereit; Plugins bauen diese Bausteine nicht selbst. Nach dem Absenden leitet der
Endpunkt mit 303 zurück; Hinweise gehören auf den Server, nicht in die URL.

## Partials und Template-Daten

Partials des Plugins liegen unter `nexura/plugins/<id>/partials/` und heißen wie das Plugin oder
`<id>-…`. Ein Theme kann sie mit einer gleichnamigen Datei überschreiben (siehe
[themes.md](themes.md#daten-aus-plugins)). Ist das Plugin deaktiviert, sind seine Partials leer
und seine Template-Daten fehlen; Themes fragen sie deshalb mit `??` ab. Partials enthalten keine
Inline-Styles, keine Inline-Skripte und keine Tailwind-Klassen (eigene Klassen mit Präfix, z. B.
`nx-comment`). Ausgaben werden escaped; `RawString` dürfen Plugins nicht erzeugen.

## Admin-Seiten

Ein Plugin bringt Admin-Seiten als Svelte-Komponenten in `plugins/<id>/admin/` mit. Sie werden
beim Build in den Admin eingebunden (`import.meta.glob`) und erst beim Aufruf geladen. Jede Seite
steht im Deskriptor unter `adminPages`:

| Feld | Bedeutung |
|---|---|
| `path` | Segment der Adresse: die Seite liegt unter `/admin/plugin/<id>/<path>` |
| `title` | Text des Menüeintrags |
| `component` | Dateiname ohne `.svelte` (PascalCase) |
| `roles` | Redaktionsrollen, die den Menüeintrag sehen (`admin`, `editor`, `author`, `contributor`) |
| `tile` | optional: Komponente, die auf der Übersicht als Kachel erscheint |

Der Admin erhält die Seiten der aktivierten Plugins für die Rolle des Benutzers aus
`GET /api/v1/auth/me` (`pluginPages`). Ist das Plugin deaktiviert, verschwinden Menüeintrag,
Kachel und Seite (404-Seite des Admins). Die Rollen entscheiden nur über die Anzeige: **Jeder
Endpunkt prüft die Berechtigung selbst.**

Eine Seite erhält die Prop `router` (Query-String-Filter mit `router.query`, `router.hrefWith`,
`router.setQuery`). Sie nutzt die Bausteine des Admins über den Alias `$admin`:

```svelte
<script lang="ts">
  import { api } from '$admin/api/client';
  import { send } from '$admin/api/problem';
  import { Resource } from '$admin/resource.svelte';
  import type { Router } from '$admin/router.svelte';
  import Alert from '$admin/ui/Alert.svelte';

  let { router }: { router: Router } = $props();
</script>
```

Die Typen der Plugin-Endpunkte stehen wie alle anderen in `api/openapi.yaml`, `api.GET(…)` ist
also typisiert. Texte bringt das Plugin selbst mit (deutsch, z. B. in einer `.ts`-Datei neben der
Komponente); für allgemeine Texte gibt es `t()` aus `$admin/i18n`.

Es gelten dieselben Regeln wie im Admin: keine `style=`-Attribute (Klassen oder `style:`-Direktiven
verwenden), kein `{@html}`, `<script lang="ts">`. `admin/src/csp.test.ts` prüft auch die
Plugin-Seiten, `svelte-check` prüft ihre Typen, Tailwind erkennt ihre Klassen. Tests
(`*.test.ts` in `admin/`) laufen mit `npm test` bzw. `mvn verify`; den `fetch`-Stub gibt es in
`admin/src/testing/api.ts`. Ein Vitest-Test prüft, dass jede im Deskriptor genannte Komponente
existiert. Formatieren mit `npm run format` in `admin/`.

## Aktivieren, deaktivieren, einstellen

Nur Admins verwalten Plugins. Aktivieren und Deaktivieren verlangen eine frische
Re-Authentifizierung; Einstellungen werden gegen das Schema geprüft. Alles steht im Auditlog
(`plugin_enabled`, `plugin_disabled`, `plugin_settings_changed`) und leert Render- und
Template-Cache.

Ein deaktiviertes Plugin ist **inert**: keine Ereignisse, keine Analysen, Filter, Template-Daten
und Widgets, leere Partials, Endpunkte mit 404, keine Admin-Seiten. Seine Daten und Migrationen
bleiben erhalten; Inhalte brechen nicht.

## Mitgelieferte Plugins

### `reading-time`

Das kleinste Beispiel: Ein `ContentAnalyzer` speichert beim Speichern die Wortzahl, ein
`ContentDataContributor` rechnet sie mit der Einstellung `wordsPerMinute` in Minuten um und
stellt sie als `content.readingTime` bereit.

### `comments`

Das Referenz-Plugin für alle Schnittstellen (SPEC §9):

- **Website:** Partials `partials/comments*` mit Formular für angemeldete Leser (`@FormPost`,
  Zeitstempel, Honeypot, Rate-Limits je Benutzer und IP-Hash), Antworten bis `maxDepth`,
  wartende Kommentare sieht nur, wer sie geschrieben hat. Felder für Themes:
  [themes.md](themes.md#kommentare).
- **Moderation:** Admin-Seite *Kommentare* (`/admin/plugin/comments/moderation`) mit Reitern
  *Wartend*, *Freigegeben*, *Spam* und *Papierkorb*, Aktionen je Kommentar und für die Auswahl,
  sowie eine Kachel mit der Zahl wartender Kommentare. Admins und Editoren moderieren die
  Kommentare zu allen Inhalten, die sie im Admin sehen, Autoren die zu ihren eigenen. Endgültig
  löschen (mit allen Antworten) dürfen nur Admins und Editoren, und nur aus Spam und Papierkorb.
  API: `GET /api/v1/plugins/comments/moderation?status=&page=`, `PUT …/moderation/{id}` mit
  `{"status": …}` (ohne `If-Match`: der letzte Statuswechsel gilt), `DELETE …/moderation/{id}`.
  Spam-Markierungen und Löschungen stehen im Auditlog.
- **Benachrichtigung:** Mit der Einstellung *Moderatoren benachrichtigen* (`notify`, Standard: aus)
  geht bei jedem wartenden Kommentar eine Mail über `StaffNotifier` an die Redaktion des Inhalts.
  Sie nennt Inhalt und Verfasser und verlinkt die Moderation, enthält aber nie den
  Kommentartext.
- **Tests:** `CommentsTest`, `CommentModerationTest` (Rollen, Statuswechsel, Löschen,
  Benachrichtigung) und `Moderation.test.ts`.

### `liveblog`

Fortlaufende Einträge zu Beiträgen mit dem Format `liveblog` (SPEC §5.2, §12). Standardmäßig aus.

- **Website:** Partial `partials/liveblog` nach dem Inhalt: „Das Wichtigste in Kürze“
  (`partials/liveblog-highlights`), dann die Einträge, neueste oben (`partials/liveblog-entry`:
  Label, Zeit, Überschrift, Text, Autor), Anker je Eintrag, Kennzeichnung „Beendet“. Felder für
  Themes: [themes.md](themes.md#liveblog).
- **Labels und „Das Wichtigste in Kürze“ (#127):** Die Einstellungen `labels` (Auswahl beim Posten,
  durch Komma getrennt, Standard `Eilmeldung, Wichtig, Update`) und `highlightLabels`
  (`Eilmeldung, Wichtig`) sind Textfelder, weil Einstellungen nur flache Felder kennen; Labels
  über 40 Zeichen und doppelte fallen weg. Hervorgehobene Labels sind auch dann wählbar, wenn
  `labels` sie nicht nennt. Die neuesten `highlightCount` (Standard 5, 0 = aus) Einträge mit einem
  hervorgehobenen Label stehen oben im Kasten, mit Überschrift oder dem auf 120 Zeichen gekürzten
  Textanfang.
- **Posten:** Admin-Seite *Liveblog* (`/admin/plugin/liveblog/post`, aufs Handy ausgelegt) für
  alle Redaktionsrollen: Liveblog wählen, Text eingeben, senden; die letzten Einträge bearbeiten
  oder löschen; den Liveblog beenden und wieder öffnen. Alles verlangt das Schreibrecht am
  Beitrag (SPEC §6.2), sonst 404. Ein beendeter Liveblog nimmt keine neuen Einträge an (409),
  Korrekturen bleiben möglich.
- **API** (auch mit API-Token, SPEC §13.6, z. B. für n8n): `GET /api/v1/plugins/liveblog/blogs`,
  `GET …/blogs/{id}` (mit `labels` und `highlightLabels`), `POST …/blogs/{id}/entries` mit
  `{"body": …, "title": …, "label": …}` (201; `title` und `label` optional),
  `PUT …/entries/{entryId}` mit denselben Feldern (fehlende Überschrift oder fehlendes Label werden
  entfernt), `DELETE …/entries/{entryId}`, `PUT …/blogs/{id}/closed` mit `{"closed": true|false}`.
  Ohne `If-Match`: Die letzte Korrektur gilt. Leerer oder zu langer Text (Einstellung
  `maxEntryLength`), eine Überschrift über 200 Zeichen oder ein nicht angebotenes Label ergibt 422.
- **Live:** `GET /api/v1/plugins/liveblog/streams/{id}?after=` (Server-Sent Events, nur für
  Angemeldete, die den Beitrag lesen dürfen; sonst 401 bzw. 404). Neue, geänderte und gelöschte
  Einträge kommen als `entry` (mit dem gerenderten Partial) bzw. `delete`, danach
  „Das Wichtigste in Kürze“ als `highlights`, das Beenden als `closed`; `Last-Event-ID` holt
  Verpasstes nach. Grenzen: `maxStreams` gleichzeitig (Standard 200) und `maxStreamsPerUser` (4), darüber 429.
  Heartbeat alle 30 s, nach 30 Minuten verbindet der Browser neu. Speichern (Status,
  Sichtbarkeit, Vererbung, Format) oder Löschen des Beitrags beendet seine Streams, damit die
  Rechte beim Wiederverbinden neu geprüft werden; andere Rechteänderungen (Zugriffsliste des
  Beitrags, Gruppen, Konten, Sitzungen) wirken spätestens nach diesen 30 Minuten. Geschlossene
  Verbindungen zählen nicht mit (beim Erreichen einer Grenze wird aufgeräumt). Die Streams liegen
  im Speicher einer Instanz (`LiveblogHub`). Ereignisse für Themes:
  [themes.md](themes.md#liveblog).
- **Text:** normalisiert wie Kommentare (`plugin.text.PlainText`), dazu ein kleines Markup
  (`plugin.text.Markup`): Absätze durch Leerzeilen, Listen mit `- `, `**fett**`, `*kursiv*`,
  Links als `[Text](https://…)`; nackte `http(s)`-Adressen werden zu Links mit ihrem Host als
  Text. Sternchen zählen nur an Wortgrenzen (`Bürger*innen` bleibt), `\` hebt Markup auf. Andere
  Adressen als `http(s)` bleiben Text, alles wird beim Ausgeben escaped. Keine Bilder, keine Embeds.
- **Render-Cache:** Jede Änderung meldet sich über `SiteCache`; das leert den ganzen Cache für
  Gäste (SPEC §8.3). Bei einem viel bespielten Liveblog heißt das: nach jedem Eintrag rendern die
  nächsten Gastaufrufe neu.
- **Daten:** `plg_liveblog_blog` (Zustand und Änderungszähler je Liveblog) und
  `plg_liveblog_entry` (mit `title` und `label` seit `V2__ticker.sql`). Jede Änderung sperrt die Zeile des Liveblogs und nimmt die nächste Nummer;
  gelöschte Einträge bleiben ohne Text, Überschrift und Label als Markierung stehen. Löschen, Beenden und Wiederöffnen
  stehen im Auditlog.
- **Tests:** `LiveblogTest`, `LiveblogStreamTest`, `MarkupTest` und `Liveblog.test.ts`.

## Checkliste für ein neues Plugin

1. Modul `plugins/<id>/` mit Jandex-Index, Deskriptor und `ArchitectureTest`; in `app/pom.xml`
   eintragen.
2. Nur `plugin-api`, Quarkus- und Jakarta-APIs verwenden; keine Abhängigkeit zu anderen Plugins.
3. Inhalte nur über `ContentAccess`/`EditorialAccess` lesen, Rechte in jedem Endpunkt prüfen.
4. Für Gäste sichtbare Änderungen mit `SiteCache.changed` melden.
5. Formulare mit `@FormPost` und den Sicherheitsbausteinen absichern; nichts aus der URL rendern.
6. Partials und Admin-Seiten ohne Inline-Styles und -Skripte.
7. Nach API-Änderungen `mvn verify` laufen lassen und `api/openapi.{yaml,json}` committen.
