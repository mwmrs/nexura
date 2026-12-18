# Themes

> **Stand M6.4.** Eigene Themes aus `/data/themes`, Theme-Einstellungen im Admin, der
> Entwicklungsmodus und die Partials der Plugins sind beschrieben. Wie man Plugins schreibt, steht
> in [plugins.md](plugins.md).

Ein Theme bestimmt Struktur und HTML der öffentlichen Website. Es enthält **keinen Java-Code**,
nur Qute-Templates, eine `theme.json` und fertig gebaute Assets. Nexura selbst hängt nicht von
Tailwind ab; nur das Standard-Theme wird damit gebaut.

## Aufbau

```
themes/<name>/
├── theme.json      Metadaten, Menü-Orte, Bereiche, Layout-Varianten, Widget-Voreinstellungen, Tokens, Einstellungs-Schema
├── templates/      Seiten-Templates (index.html, single.html, page.html, archive.html, 404.html …)
├── partials/       eigene Partials, eingebunden mit {#include partials/<name> /}
├── blocks/         optional: Überschreibungen der Block-Partials
├── widgets/        optional: Überschreibungen der Widget-Partials
└── assets/         fertiges CSS, JavaScript, Schriften, Bilder; ausgeliefert unter /theme-assets/<name>/<version>/
```

`templates/index.html` ist Pflicht. Ohne sie startet die Anwendung nicht.

## theme.json

Das vollständige Beispiel steht in SPEC §10.3 und in [theme.json des Standard-Themes](../themes/default/src/main/resources/nexura/themes/default/theme.json).
Beim Start wird die Datei vollständig geprüft. Jeder Fehler verhindert den Start, und die Meldung
nennt alle gefundenen Probleme:

- `name` entspricht dem Verzeichnisnamen, `version` ist gesetzt (sie wird Teil der Asset-URLs).
- Namen von Menü-Orten, Bereichen und Layout-Varianten bestehen aus Kleinbuchstaben, Ziffern und Bindestrichen.
- Zu jeder Layout-Variante gibt es das Template `single-layout-<name>.html` (Beiträge) bzw. `page-layout-<name>.html` (Seiten).
- `defaultWidgets` nennt nur deklarierte Bereiche und bekannte Widget-Typen. Die Einstellungen passen zum Schema des Typs, `display` ist `all`, `guests` oder `members`.
- `settingsFrom` je Widget (optional) übernimmt Werte aus den Theme-Einstellungen, siehe „Werte aus den Theme-Einstellungen“ unter „Bereiche und Widgets“.
- `widgetStyles` (optional) nennt je Widget-Typ die zusätzlichen Darstellungen des Themes, z. B. `{"recent-posts": ["focus", "headlines"]}` (Kleinbuchstaben, Ziffern, Bindestriche). Ein `style` in `defaultWidgets` muss eingebaut oder hier deklariert sein.
- `settings` nutzt nur die unterstützte Schema-Teilmenge (siehe unten).

`assets/manifest.json` (optional) nennt das Stylesheet: `{"stylesheet": "css/theme.<hash>.css"}`.
Templates erreichen es als `theme.stylesheet`; auch die eingebauten Konto-Seiten binden es ein.

## Eigene Themes installieren

Neben dem eingebauten Standard-Theme lädt Nexura Themes aus dem Verzeichnis `nexura.themes.dir`
(Voreinstellung `/data/themes`). Jedes Unterverzeichnis mit gültigem Namen (Kleinbuchstaben,
Ziffern, Bindestriche) und einer `theme.json` ist ein Theme; der Verzeichnisname muss `name` in
der `theme.json` entsprechen. Ein Theme mit dem Namen eines eingebauten Themes (`default`) wird
ignoriert, der Name `active` ist reserviert.

Im Compose-Stack ist das Verzeichnis `deploy/themes/` (oder `NEXURA_THEMES_DIR`) **schreibgeschützt**
nach `/data/themes` eingebunden. Ein neues Theme wird dort hineinkopiert und erscheint danach im
Admin unter **Design**, ohne Neustart.

- **Aktivieren:** nur Admins, mit erneuter Bestätigung (Re-Auth). Fehlerhafte Themes zeigt der
  Admin mit allen Fehlern an; sie lassen sich nicht aktivieren. Das Aktivieren steht im Auditlog
  (`theme_activated`) und leert den Render-Cache.
- **Beim Start:** Ist das aktive Theme fehlerhaft (z. B. nach einem Update mit kaputter
  `theme.json`), startet Nexura nicht und nennt alle Fehler. Fehlt das Verzeichnis des aktiven
  Themes ganz, nutzt Nexura das Standard-Theme und schreibt eine Warnung ins Log.
- **Was beim Wechsel bleibt:** Inhalte behalten ihre Layout-Variante. Kennt das neue Theme sie
  nicht, wird das Standard-Template genutzt (z. B. `single.html`); der Editor zeigt die Variante
  mit dem Zusatz „vom Theme nicht angeboten“. Menüs hängen am Menü-Ort; Orte, die das neue Theme nicht kennt,
  werden nicht angezeigt. Themes sollten deshalb die Orte `primary` und `footer` anbieten.
- **Dateien:** Nexura liest nur reguläre Dateien innerhalb des Theme-Verzeichnisses. Symbolische
  Links, die aus dem Theme herausführen, gelten als nicht vorhanden. Templates und JSON-Dateien
  dürfen höchstens 1 MiB groß sein, Assets höchstens 16 MiB.
- Asset-URLs enthalten die Version aus `theme.json` und werden ein Jahr gecacht. Nach Änderungen
  an Assets muss die Version steigen.

### Beispiel: Theme ohne Tailwind

[`examples/themes/plain`](../examples/themes/plain) ist ein vollständiges Theme ohne Build-Schritt:
handgeschriebenes CSS, kein JavaScript (Embeds laden nach Klick über `?embeds=1`), eigene Bereiche (`masthead`, `aside`, `colophon`,
`front-page`, `front-page-members`), eigene Layout-Varianten (`full-width` für Beiträge, `narrow`
für Seiten) und zwei Einstellungen. Im Dev-Modus und in den Tests ist `examples/themes` das
Theme-Verzeichnis; für einen Compose-Stack kopiert man es nach `deploy/themes/plain`.

### Beispiel: Magazin-Theme

[`examples/themes/magazin`](../examples/themes/magazin) zeigt ein Nachrichtenmagazin, ebenfalls
ohne Build-Schritt; JavaScript nur in `assets/js/magazin.js` für Embeds (an Ort und Stelle laden,
Diagrammhöhe anpassen) und in `assets/js/color-scheme.js` für den Hell/Dunkel-Schalter:

- **Bereiche:** `ticker` (Laufband über dem Kopf), `header` (Titel, Hauptmenü, Suche), `lead`
  (Aufmacher über den Spalten der Startseite, nur bei der Startseite `widgets`), `front-page`,
  `front-page-members`, `sidebar` und `footer` (dunkler Fußbereich).
- **Startseite:** `featured-post` als großer Aufmacher mit Text über dem Bild, daneben
  `recent-posts` mit `style` `hero` als vier Kacheln; darunter „Im Fokus“ (`focus`) und die
  neuesten Beiträge (`cards`). Alle diese Widgets haben `unique`, deshalb erscheint kein Beitrag
  doppelt, auch wenn `featured-post` einen bestimmten Beitrag nennt. In der Seitenleiste zeigt
  „Vereinsleben“ eine Kategorie als Schlagzeilen mit Link zum Archiv (`moreLink`), darunter die
  20 schwersten Schlagwörter des letzten halben Jahres als Wolke.
- **Darstellungen:** `list` (kleines Bild neben Titel und Datum), `cards` (erster Beitrag groß,
  die übrigen im Raster) und `hero` (Kacheln mit Text über dem Bild), dazu die eigenen
  (`widgetStyles`) `focus` (ein großer Beitrag, daneben Schlagzeilen) und `headlines` (nur Titel
  und Datum). Im Bereich `ticker` zeigt das CSS nur die Titel als Laufschrift; bei
  `prefers-reduced-motion` steht sie still und lässt sich seitlich scrollen.
- **Beiträge:** Brotkrümelnavigation (Start, erste Kategorie, Titel), Kategorie-Labels,
  Schlagwörter, Links zum vorigen und nächsten Beitrag. Layout-Variante `full-width` für Beiträge
  und Seiten.
- **Einstellungen:** `accent` (`red`, `blue`, `green`, `orange`) und `showExcerpts`. Hell und dunkel
  folgen `prefers-color-scheme` oder dem Schalter im Kopf (siehe unten); Text- und Label-Farben erreichen in beiden Schemata mindestens 4,5:1.
- **Schriften:** Oxygen und Encode Sans Condensed liegen als WOFF2 in `assets/fonts`
  (SIL Open Font License, Text in `FONTS-LICENSE.txt` im Theme-Verzeichnis).

Ohne Hauptmenü-JavaScript scrollt das Menü auf schmalen Bildschirmen seitlich, Untermenüs stehen
dort direkt neben ihrem Eintrag; ab 64rem öffnen sie bei Hover und Fokus.

## Theme-Einstellungen

`settings` in der `theme.json` beschreibt die Einstellungen mit derselben JSON-Schema-Teilmenge
wie bei Widgets und Plugins (Typen `boolean`, `integer`, `string`; `default`, `minimum`, `maximum`,
`enum`, `maxLength`, `required`, `title`). Der Admin erzeugt daraus unter **Design** ein Formular;
gespeichert werden die Werte je Theme (Tabelle `theme`), auch für Themes, die gerade nicht aktiv
sind. Templates lesen sie als `theme.settings.<name>`, mit Voreinstellungen für fehlende Werte.

Passen gespeicherte Werte nach einem Theme-Update nicht mehr zum Schema, gelten die
Voreinstellungen (mit Warnung im Log). Darstellungsoptionen werden auf Klassen abgebildet, nie auf
`style`-Attribute, z. B. in `plain`: `<body class="plain accent-{theme.settings.accent}">`.

## Entwicklungsmodus

Mit `nexura.themes.dev-mode=true` lädt Nexura das aktive Theme samt Einstellungen bei jeder
Anfrage neu, der Render-Cache ist aus, und Assets werden mit `Cache-Control: no-store`
ausgeliefert. Ist das Theme schon beim Start fehlerhaft, startet Nexura auch hier nicht; geht es
erst im laufenden Betrieb kaputt, antworten Seiten mit einem schlichten Fehler 500 (die Ursache
steht im Log), bis es repariert ist. In Produktion lehnt `ProductionConfigGuard` den Modus ab.

Für die Arbeit an einem eigenen Theme genügt es, im Quarkus-Dev-Modus
(`mvn quarkus:dev -pl app -am`) `-Dnexura.themes.dir=<verzeichnis> -Dnexura.themes.dev-mode=true`
zu setzen und das Theme im Admin zu aktivieren.

## Template-Hierarchie

Das erste vorhandene Template gewinnt (SPEC §8.2):

| Seitentyp | Reihenfolge |
|---|---|
| Beitrag | `single-layout-{layout}` → `single-post-{slug}` → `single-post` → `single` → `index` |
| Seite | `page-layout-{layout}` → `page-{slug}` → `page` → `index` |
| Kategorie | `category-{slug}` → `category` → `archive` → `index` |
| Schlagwort | `tag-{slug}` → `tag` → `archive` → `index` |
| Autor | `author` → `archive` → `index` |
| Startseite | `front-page` → `home` → `index`; für Mitglieder zuerst `front-page-members` |
| Suche (`/search?q=`) | `search` → `index` |
| Nicht gefunden | `404` → `index` |
| Fehler | `error` → `index` |
| Anmeldung (inkl. 2FA) | `login` → eingebautes Template |
| Konto | `account` → eingebautes Template |
| Passwort zurücksetzen, Einladung | `password-reset` → eingebautes Template |

Bietet das aktive Theme die Layout-Variante eines Inhalts nicht an, wird sie ignoriert.
Fehlen einem Theme die Konto-Templates, verwendet Nexura schlichte eingebaute Fassungen, die nur
das Stylesheet des Themes einbinden (siehe [Konto-Seiten](#konto-seiten)).

## Daten in Templates

Templates erhalten nur diese Objekte, nie Datenbank-Entities. Alle Inhalte darin hat die
Zugriffskontrolle bereits für den Betrachter gefiltert.

| Name | Inhalt |
|---|---|
| `site` | `title`, `tagline`, `language` (für `<html lang>`), `homeUrl`, `ogLocale` (für `og:locale`, z. B. `de_DE`), `feedUrl` (RSS-Feed aller öffentlichen Beiträge) |
| `seo` | Metadaten der Seite für `<head>` mit allen Fallbacks: `title`, `description` (oder leer), `canonical` (absolute Adresse, leer bei Suche und Fehlerseiten), `noindex`, `type` (`article` oder `website`), `image` (Vorschaubild mit `url`, `width`, `height`, `alt`; nur bei öffentlichen Medien an öffentlichen Inhalten, sonst leer), `publishedIso` und `modifiedIso` (nur bei Beiträgen). Jede Seite hat es; Suche, 404, Fehler- und Konto-Seiten sind `noindex` |
| `theme` | `name`, `version`, `assets` (URL-Präfix), `stylesheet` (URL oder leer), `settings` |
| `viewer` | `authenticated`, `displayName`, `role`. Keine IDs, keine E-Mail-Adressen |
| `request` | `path` |
| `menus` | je Menü-Ort eine Liste von Einträgen: `label`, `url`, `newTab`, `external`, `current`, `children`, `icon` (Netzwerk der Adresse, siehe [Social-Media-Links](#social-media-links)) |
| `regions` | `regions.<bereich>` ist wahr, wenn der Bereich für diesen Betrachter Widgets enthält |
| `layout` | aktive Layout-Variante oder leer |
| `template` | Name des gewählten Templates (z. B. für eine Klasse am `<body>`) |
| `content` | Beitrag oder Seite: `type`, `title`, `slug`, `url`, `excerpt`, `body` (fertiges HTML), `featuredImage` (Beitragsbild als Bild-Objekt, sonst leer), `author` (`name`, `url`, `photo`, siehe unten), `publishedIso`, `publishedLabel`, `categories`, `tags`, `layout`, `format` (siehe unten), `seo` (wie oben), `isPublic`; dazu Werte aus Plugins, siehe [Daten aus Plugins](#daten-aus-plugins) |
| `posts` | Beitragsliste: `items` (je `title`, `url`, `excerpt`, `publishedIso`, `publishedLabel`, `author`, `categories`, `featuredImage` (Beitragsbild als Bild-Objekt, sonst leer), `format`) und `pagination` (`page`, `pageCount`, `total`, `previousUrl`, `nextUrl`) |
| `previous`, `next` | Nachbarbeiträge in der Einzelansicht (oder leer), mit denselben Feldern wie die Einträge von `posts` |
| `term` | Kategorie oder Schlagwort im Archiv: `taxonomy`, `name`, `slug`, `url`, `description`, `feedUrl` (RSS-Feed der Kategorie, bei Schlagwörtern leer) |
| `author` | Autor im Archiv: `name`, `url`, `photo` |
| `front` | Art der Startseite: `posts`, `widgets` oder die ID der statischen Seite |
| `search` | nur auf der Suchseite: `query` (der gesuchte Text, leer ohne Suche), `hits` (je `title`, `url`, `type` (`post` oder `page`), `publishedIso` und `publishedLabel` (bei Seiten leer), `snippet`) und `pagination` wie bei `posts`. `snippet` ist eine Liste von Textteilen (`text`, `match`); gefundene Begriffe haben `match` gesetzt, z. B. `{#for part in hit.snippet}{#if part.match}<mark>{part.text}</mark>{#else}{part.text}{/if}{/for}`. Zusätzlich stehen die Treffer als `posts` bereit, damit Themes ohne `search`-Template sie mit `index` als Liste zeigen |
| `auth` | nur in den Konto-Templates, siehe [Konto-Seiten](#konto-seiten) |
| `preview` | wahr in der Vorschau (`/preview/{token}`) mit dem Zwischenstand aus dem Editor, sonst falsch. Das Standard-Theme zeigt dann einen Hinweis oben auf der Seite |

Nicht zutreffende Objekte sind vorhanden, aber leer. `{#if content}` ist deshalb immer erlaubt.

**Format eines Beitrags.** `format` ist bei Beiträgen mit Format ein Objekt mit `code` und `label`,
sonst leer (normale Meldung, alle Seiten). Die Redaktion wählt es im Editor aus einer festen Liste:

| `code` | `label` |
|---|---|
| `breaking` | Eilmeldung |
| `liveblog` | Liveblog |
| `video` | Video |
| `commentary` | Kommentar |
| `analysis` | Analyse |
| `opinion` | Meinung |
| `faq` | FAQ |
| `background` | Hintergrund |
| `interview` | Interview |
| `feature` | Reportage |
| `fact-check` | Faktencheck |

`code` eignet sich als CSS-Klasse, `label` als sichtbarer Text, zum Beispiel
`{#if post.format}<span class="format-badge format-{post.format.code}">{post.format.label}</span>{/if}`.
Die Standard-Widgets `recent-posts` und `featured-post` geben das Format als
`<span class="nx-format nx-format-<code>">` aus.

**Autorenfoto.** Jeder Autor (`content.author`, `posts.items[].author`, `author` im Archiv) hat
`photo`: das Autorenfoto als Bild-Objekt (`src`, `srcset`, `width`, `height`, `alt`) oder leer.
Es ist immer ein öffentliches Bild; geschützte Fotos kommen nie bei Templates an. Da der Name
daneben steht, bekommt das Foto ein leeres `alt`. Die Fotos sind nicht zwingend quadratisch, also
mit `aspect-ratio: 1` und `object-fit: cover` zuschneiden, zum Beispiel:
`{#if post.author.photo}<img class="author-photo" src="{post.author.photo.src}" srcset="{post.author.photo.srcset}" sizes="2rem" width="{post.author.photo.width}" height="{post.author.photo.height}" alt="" loading="lazy">{/if}`.
Die mitgelieferten Themes haben dafür das Partial `partials/author-photo` (Parameter `photo`, `size`
`small` oder `large`).

### Daten aus Plugins

Plugins ergänzen `content` um eigene Werte (z. B. `content.readingTime` aus dem Plugin
`reading-time`, die Lesezeit in Minuten) und Templates um eigene Objekte. Solange ein Plugin
deaktiviert ist oder für eine Seite nichts liefert, sind diese Werte leer. Themes fragen sie
deshalb immer mit `??` ab: `{#if content.readingTime??}{content.readingTime} Min.{/if}`. So
bricht kein Template, wenn das Plugin fehlt oder abgeschaltet wird. Die Werte gibt es nur an `content` in der
Einzelansicht, nicht an den Einträgen von `posts`.

Partials, die nach einem Plugin heißen (`partials/<plugin-id>…`, `widgets/<plugin-id>…`), bringt
das Plugin mit; ein Theme kann sie mit einer gleichnamigen Datei überschreiben. Ist das Plugin
deaktiviert, sind sie leer, auch die Fassung des Themes. Plugins können außerdem die
Block-Partials vorhandener Blocktypen ersetzen; ein Theme mit eigenem `blocks/<typ>.html` hat
Vorrang.

### Kommentare

Das mitgelieferte Plugin `comments` liefert in der Einzelansicht von Beiträgen und Seiten das
Objekt `comments` und das Partial `partials/comments`. Themes binden es nach dem Artikel ein:

```html
{#include partials/comments /}
```

Das Partial ist leer, wenn das Plugin deaktiviert ist, in der Vorschau und wenn es nichts zu
zeigen gibt (keine Kommentare und Kommentare geschlossen). Die drei mitgelieferten Themes binden
es in `single*` und `page*` ein (nicht in der Landing-Variante des Standard-Themes). Wer eine
eigene Darstellung will, überschreibt `partials/comments`, `partials/comments-item` (ein Kommentar
mit Antworten, rekursiv) oder `partials/comments-form` im Theme.

| Feld | Inhalt |
|---|---|
| `comments.count` | Anzahl der angezeigten Kommentare |
| `comments.items` | Kommentare der obersten Ebene: `id`, `anchor` (`comment-<id>`), `authorName`, `createdIso`, `createdLabel`, `paragraphs` (Absätze aus Zeilen aus Segmenten mit `text` und, bei Links, `href`), `pending` (nur bei eigenen wartenden Kommentaren), `own`, `canReply`, `replyDraft`, `replies` |
| `comments.open` | ob Kommentare angenommen werden |
| `comments.loginUrl` | für Gäste, solange Kommentare offen sind: Anmeldung mit Rückkehr zu `#comments` |
| `comments.form` | für Angemeldete, solange Kommentare offen sind: `action`, `contentId`, `csrf`, `stamp`, `maxLength`, `draft` |
| `comments.notice` | Ergebnis des letzten Absendens (`kind`: `success`/`error`, `message`), einmalig |

Das Formular ist ein normales `POST` ohne JavaScript und muss die Felder `csrf`, `stamp`,
`content`, `body`, bei Antworten `parent`, und das versteckte Honeypot-Feld `website` senden.
Links in Kommentaren gibt das Partial mit `rel="nofollow ugc noopener"` aus. Die Klassen für
eigenes CSS beginnen mit `nx-comment` (`nx-comments`, `nx-comment-list`, `nx-comment`,
`is-pending`, `is-own`, `nx-comment-meta`, `nx-comment-badge`, `nx-comment-text`,
`nx-comment-reply`, `nx-comment-replies`, `nx-comment-form`, `nx-comment-hint`); Hinweise nutzen
`nx-alert`. Das Standard-Theme baut diese Klassen mit Tailwind, die Plugin-Partials selbst
enthalten keine Tailwind-Klassen.

### Liveblog

Das mitgelieferte Plugin `liveblog` (standardmäßig aus) liefert in der Einzelansicht von Beiträgen
mit dem Format `liveblog` das Objekt `liveblog` und das Partial `partials/liveblog`. Themes binden
es direkt nach dem Inhalt des Artikels ein:

```html
{#include partials/liveblog /}
```

Das Partial ist leer, wenn das Plugin deaktiviert ist, in der Vorschau und bei Beiträgen ohne das
Format. Die drei mitgelieferten Themes binden es nach `entry-content` ein. Es besteht aus drei
Teilen, die ein Theme einzeln überschreiben kann:

| Partial | Inhalt | Daten |
|---|---|---|
| `partials/liveblog` | Rahmen: Überschrift, „Beendet“, Kasten, Liste, Leer-Hinweis, Attribute für den Stream | `liveblog` (dann mit `{#if liveblog??}` prüfen) |
| `partials/liveblog-highlights` | „Das Wichtigste in Kürze“ | nur `highlights` |
| `partials/liveblog-entry` | ein Eintrag (`<li>`) | nur `entry` |

Der Stream sendet `liveblog-entry` und `liveblog-highlights` gerendert (siehe unten). Diese beiden
dürfen deshalb nichts anderes von der Seite verwenden als ihre Daten, und das Wurzelelement muss
bleiben: `<li id="{entry.anchor}">` bzw. ein Element mit der Klasse `nx-liveblog-highlights`, das
ohne Einträge `hidden` ist.

| Feld | Inhalt |
|---|---|
| `liveblog.closed` | ob der Liveblog beendet ist (keine neuen Einträge) |
| `liveblog.count` | Anzahl der Einträge |
| `liveblog.highlights` | „Das Wichtigste in Kürze“, neueste zuerst: `anchor` und `text` (Überschrift, sonst der gekürzte Textanfang) |
| `liveblog.entries` | Einträge, neueste zuerst: `id`, `anchor` (`eintrag-<id>`), `authorName`, `createdIso` (ISO-8601 mit Offset), `timeLabel` (Uhrzeit, z. B. `14:32`), `dateLabel` (Datum), `edited` (nachträglich geändert), `title` und `label` (beide optional, mit `??` prüfen), `highlighted` (Label kommt in den Kasten), `blocks` (Absätze oder Listen: `list`, `lines` aus Segmenten mit `text`, `strong`, `em` und, bei Links, `href`) |
| `liveblog.stream` | nur für Angemeldete und solange der Liveblog offen ist: `url` (Adresse des Streams) und `after` (letzte Änderungsnummer, die die Seite zeigt) |

Einträge sind Text mit kleinem Markup, das Nexura in Segmente zerlegt; ein Absatz gibt seine Zeilen
mit `<br>` aus, eine Liste jede Zeile als `<li>`, Links mit `rel="noopener"`. Die Zeitangaben sind
absolut (Zeitzone und Sprache der Website), weil Seiten für Gäste im Render-Cache liegen; relative
Zeiten („Vor 5 Minuten“) setzt erst das Skript des Themes. Die Klassen für eigenes CSS:
`nx-liveblog` (mit `is-closed`), `nx-liveblog-header`, `nx-liveblog-title`, `nx-liveblog-status`
(„Beendet“), `nx-liveblog-highlights`, `nx-liveblog-highlights-title`, `nx-liveblog-entries`,
`nx-liveblog-entry` (mit `is-highlighted`), `nx-liveblog-meta`, `nx-liveblog-label` (mit
`is-highlighted`), `nx-liveblog-time`, `nx-liveblog-date`, `nx-liveblog-edited`,
`nx-liveblog-entry-title`, `nx-liveblog-text`, `nx-liveblog-author`, `nx-liveblog-empty`; die
Skripte der mitgelieferten Themes ergänzen `is-collapsible`/`is-collapsed` am Text und den Knopf
`nx-liveblog-more` („Mehr anzeigen“). Statusmarke, Kasten, Liste und Leer-Hinweis stehen immer im
HTML und werden mit `hidden` umgeschaltet; eigenes CSS darf `hidden` nicht mit `display`
überstimmen.

**Live-Aktualisierung.** Angemeldete Leser bekommen neue, geänderte und gelöschte Einträge ohne
Neuladen; Gäste laden neu (es gibt keine anonymen Plugin-Endpunkte). Das Partial setzt dafür am
`<section>` die Attribute `data-liveblog-stream` (`liveblog.stream.url`) und
`data-liveblog-after` (`liveblog.stream.after`), die Liste bekommt `aria-live="polite"`. Das
Skript des Themes öffnet `new EventSource(url + '?after=' + after)` (Server-Sent Events, gleiche
Herkunft, Sitzungs-Cookie). Der Stream sendet:

| Ereignis | `data` (JSON) | Bedeutung |
|---|---|---|
| `entry` | `id`, `anchor`, `createdIso`, `html` (das gerenderte `partials/liveblog-entry` des aktiven Themes) | neu oder geändert: den Eintrag mit derselben `id` ersetzen, sonst nach der Zeit einsortieren (neueste oben) |
| `delete` | `id`, `anchor` | Eintrag entfernen; unbekannte IDs ignorieren |
| `highlights` | `html` (das gerenderte `partials/liveblog-highlights`) | nach jeder Runde von Änderungen: den Kasten ersetzen; ohne `id` |
| `closed` | `{}` | Liveblog beendet: Kennzeichnung zeigen, `EventSource` schließen; der Server beendet den Stream |

`entry` und `delete` tragen die Änderungsnummer als `id`. Bricht die Verbindung ab, verbindet der
Browser neu und schickt `Last-Event-ID`; der Server liefert alles danach, auch Änderungen und
Löschungen. Weil jedes `entry` den ganzen Zustand trägt, schadet ein doppelt empfangenes Ereignis
nicht. Alle 30 Sekunden kommt ein Kommentar (Heartbeat), nach 30 Minuten beendet der Server den
Stream, und der Browser verbindet neu. Antwortet der Server mit 401, 404 oder 429 (zu viele
Verbindungen), gibt `EventSource` auf; die Seite bleibt beim Stand des Ladens.

Das HTML kommt vom eigenen Server und ist von Qute escaped wie auf der Seite. Das Skript setzt es
über ein `<template>`-Element ein (`template.innerHTML`, dann `content.firstElementChild`), das
keine Skripte ausführt, und prüft das Wurzelelement (`id` bzw. Klasse) vor dem Einsetzen; andere
Daten des Streams nie als HTML einsetzen. Das Standard-Theme (`assets/js/site.js`) und `magazin`
(`assets/js/magazin.js`) zeigen es vor, zusammen mit relativen Zeiten und „Mehr anzeigen“; `plain`
hat kein JavaScript.

Das Standard-Theme gibt die Metadaten im Partial `partials/meta` aus (Description, `robots`,
Canonical, OpenGraph, Twitter-Card, `article:*`); sein Layout bindet es ein, wenn ein Template
keinen eigenen `{#meta}`-Block setzt, und verweist mit `<link rel="alternate">` auf die Feeds.
JSON-LD gibt es nicht, weil die CSP kein inline `<script>` erlaubt. Feeds, Sitemap, `robots.txt`
und `security.txt` erzeugt Nexura selbst; Themes haben darauf keinen Einfluss.

Alle Ausgaben mit `{…}` werden HTML-escaped. `content.body` ist bereits sicheres HTML aus dem
Renderer und wird unverändert ausgegeben.

## Bereiche und Widgets

Ein Bereich wird mit `{#region 'sidebar' /}` ausgegeben. Ist er leer, entsteht keine Ausgabe.
Mit `{#if regions.sidebar}` kann das Template zum Beispiel auf eine einspaltige Darstellung umschalten.

Widget-Typen in v1:

| Typ | Einstellungen | Daten im Partial |
|---|---|---|
| `site-branding` | `showTagline` (Standard `true`) | – (nutzt `site`) |
| `menu` | `location` (Pflicht, ein Menü-Ort des Themes) | `items` |
| `search` | `label` | – |
| `recent-posts` | `title`, `count` (1–24, Standard 5), `offset` (0–24, Standard 0: so viele der neuesten Beiträge überspringen), `category`, `tag` (Slugs), `format`, `maxAgeHours` (siehe unten), `style` (`list`, `cards`, `hero` oder eine Darstellung aus `widgetStyles`), `moreLink` (Link zum Archiv von `category`/`tag`), `unique` (siehe unten) | `posts` (Einträge wie bei `posts.items`) |
| `featured-post` | `post` (Slug), `category`, `tag`, `format`, `maxAgeHours`, `unique` | `post` (wie ein Eintrag von `posts.items`) |
| `categories`, `tags` | `title`, `showCount` (Standard `true`), `limit` (0–200, 0 = alle), `days` (nur Beiträge der letzten Tage, 0 = alle), `halfLife` (Halbwertszeit in Tagen, 0 = keine), `order` (`name`, `weight`), `style` (`list`, `cloud`) | `terms` (mit `count` und `level`) |

Ein Widget ohne Daten (z. B. keine lesbaren Beiträge) wird nicht angezeigt. Jedes Widget-Partial
erhält zusätzlich `widget` (`type`, `id`, `settings`, `moreUrl`), `site`, `theme` und `viewer`.
`widget.moreUrl` ist nur bei `moreLink` mit Kategorie oder Schlagwort gesetzt; im Partial prüft man
es mit `{#if widget.moreUrl??}`.

**Darstellungen:** Das Standard-Partial von `recent-posts` kennt `list`, `cards` und `hero`;
andere Namen zeigt es wie `list`. Eigene Darstellungen deklariert das Theme in `widgetStyles` und
setzt sie in seinem `widgets/recent-posts.html` um, das Partial bekommt dazu die Klasse
`nx-style-<name>`.

**Schlagwort-Wolke:** Ohne weitere Einstellungen zeigen `categories` und `tags` alle Begriffe
mit lesbaren Beiträgen alphabetisch. Mit `limit`, `days` und `halfLife` werden sie gewichtet:
Jeder lesbare Beitrag im Zeitfenster zählt `0,5^(Alter in Tagen / halfLife)`, ein heutiger also 1,
einer im Alter der Halbwertszeit ½. Häufige Schlagwörter werden schwer, solche mit nur alten
Beiträgen rücken nach hinten und fallen nach `days` Tagen ganz heraus. `limit` behält die
schwersten, `order` `weight` sortiert nach Gewicht statt nach Namen. `count` zählt dann nur die
Beiträge im Zeitfenster. `term.level` (1–5, logarithmisch zwischen dem leichtesten und dem
schwersten gezeigten Begriff) gibt die Größe an; das Standard-Partial setzt bei `style` `cloud` die
Klassen `nx-term-level-1` bis `nx-term-level-5`, nie ein `style`-Attribut. Die Alterung schreitet
ohne Änderung an Inhalten voran; im Render-Cache bleibt eine Seite höchstens so lange wie seine
Lebensdauer (`nexura.site.cache.render.*`). Vorschlag für ein Nachrichtenportal: `limit` 20,
`days` 180, `halfLife` 30, `order` `weight`, `style` `cloud`, `showCount` `false` (so im Magazin-Theme).

**Format und Alter:** `format` beschränkt auf Beiträge mit einem der genannten Formate, mehrere
durch Komma getrennt, z. B. `commentary,opinion,analysis` für einen Meinungsblock. Die Codes
stehen oben bei `format`; ein unbekannter ist ein Startfehler. `maxAgeHours` (0–8760, Standard 0:
unbegrenzt) zeigt nur Beiträge, die höchstens so viele Stunden alt sind. Ein Eil-Banner ist damit
`recent-posts` mit `"format": "breaking", "maxAgeHours": 12, "count": 1`; ohne passenden Beitrag
entfällt das Widget. Läuft das Alter ab, ändert sich kein Inhalt, also leert sich auch der
Render-Cache nicht: Gäste sehen den Beitrag höchstens so viel länger, wie Seiten im Render-Cache
und in vorgelagerten Caches leben (Standard je 5 Minuten).

**Werte aus den Theme-Einstellungen:** Mit `settingsFrom` bestimmt ein Admin unter „Design“, was
ein Widget zeigt, ohne dass sich `theme.json` ändert:

```json
{ "type": "featured-post", "settings": { "unique": true },
  "settingsFrom": { "post": "leadPost", "tag": "leadTopic" } }
```

Links steht die Einstellung des Widgets, rechts die des Themes. Möglich sind bei `recent-posts`
`title`, `category` und `tag`, bei `featured-post` `post`, `category` und `tag`; die
Theme-Einstellung ist ein `string` mit einem `maxLength`, das nicht über dem des Widgets liegt
(Slugs 200, `title` 100). Alles andere ist ein Startfehler. Ist die Einstellung leer, gilt der Wert aus
`settings`. Findet das Widget mit den übernommenen Werten nichts (vertippter Slug, Thema ohne
lesbare Beiträge), zeigt es, was es ohne sie zeigen würde. Wie überall sehen Besucher nur
Beiträge, die sie lesen dürfen: Einen Beitrag auszuwählen gibt ihn nicht frei. Sind `category`
und `tag` beide gesetzt, gilt `category`.

**Keine Dopplungen:** Widgets mit `unique` lassen Beiträge weg, die ein anderes Widget mit
`unique` auf derselben Seite schon gezeigt hat. Maßgeblich ist die Reihenfolge, in der die
Templates die Bereiche zuerst anfassen (auch `{#if regions.x}` zählt), innerhalb eines Bereichs
die Reihenfolge in `theme.json`. Aufmacher und Startseiten-Blöcke bekommen deshalb `unique`,
Laufband und Seitenleiste nicht: Sie werden im Layout vor dem Hauptinhalt ausgewertet und würden
sonst die neuesten Beiträge für sich beanspruchen.
Die Standard-Partials liegen in Nexura selbst; ein Theme überschreibt sie mit `widgets/<typ>.html`.

## Konto-Seiten

Die Templates `login`, `account` und `password-reset` zeigen je nach Schritt verschiedene Formulare.
Die Formulare selbst liegen als Partials in Nexura und lassen sich wie Widget-Partials im Theme
überschreiben; ein Theme-Template bettet sie meist nur in sein Layout ein:

```html
{#include partials/layout sidebar=false wide=false}
{#title}Anmelden – {site.title}{/title}
{#main}{#include partials/auth-login /}{/main}
{/include}
```

Konto-Seiten sind immer `noindex` (`seo.noindex`).

| Partial | Template | Schritte (`auth.step`) |
|---|---|---|
| `auth-login` | `login` | `password`, `2fa`, `2fa-setup`, `recovery-codes`, `password-change` |
| `auth-account` | `account` | `overview`, `reauth`, `2fa-setup`, `recovery-codes`, `email-confirm`, `email-done`, `email-invalid` |
| `auth-reset` | `password-reset` | `request`, `sent`, `new`, `invite`, `done`, `invalid` |

Gemeinsame Teile: `auth-messages` (Fehler- und Erfolgsmeldung), `auth-new-password` (neues
Passwort mit Wiederholung), `auth-totp-setup` (QR-Code und Schlüssel), `auth-recovery-codes`,
`auth-cancel` (Abbrechen und abmelden).

`auth` enthält:

| Feld | Inhalt |
|---|---|
| `step` | der Schritt (siehe oben) |
| `csrf` | Wert für das versteckte Feld `csrf`, das **jedes** Formular mitsenden muss |
| `error`, `notice` | Meldung für den Benutzer oder leer |
| `next` | Ziel nach dem Schritt (bereits geprüfter lokaler Pfad), als verstecktes Feld `next` |
| `login` | vorbelegter Benutzername bzw. Name in der Einladung |
| `totpSecret`, `totpQr` | Schlüssel und QR-Code (fertiges SVG) bei der 2FA-Einrichtung |
| `recoveryCodes` | Liste der Recovery-Codes, nur unmittelbar nach dem Erzeugen |
| `account` | auf der Konto-Seite: `displayName`, `username`, `email`, `role`, `totpEnabled`, `totpRequired`, `recoveryCodesLeft`, `reauthFresh` |
| `sessions` | auf der Konto-Seite: aktive Sitzungen mit `id`, `current`, `device`, `createdAt`, `lastSeenAt` |
| `devices` | auf der Konto-Seite: vertrauenswürdige Geräte mit `id`, `current`, `device`, `createdAt`, `expiresAt`, `lastUsedAt` (leer, wenn noch nie verwendet) |
| `trustDays` | im Schritt `2fa`: so viele Tage darf man dem Gerät vertrauen (Checkbox `trust`); 0, wenn die Funktion abgeschaltet ist |

Wer die Partials überschreibt, muss die Formularziele, Feldnamen (`login`, `password`, `repeat`,
`code`, `trust`, `email`, `id`, `next`, `csrf`) und die `autocomplete`-Angaben beibehalten. Konto-Seiten
werden nie zwischengespeichert. Die Kopfzeile kann mit `viewer.authenticated` zwischen
„Anmelden“ (`/login`) und „Mein Konto“ (`/account`) umschalten; Abmelden ist ein Formular mit
`POST /logout` und dem `csrf`-Feld.

## Block-Partials

Jeder Blocktyp des Editors wird über `blocks/<typ>.html` gerendert (z. B. `blocks/callout.html`).
Das Partial erhält `block` mit `type`, `classes` (stabile Klassen wie `nx-block nx-block-callout nx-callout-warning`
oder `nx-align-wide`), `content` (fertiges HTML der Kinder) und `attrs` (geprüfte Attribute).
Optionale Attribute fragt man mit `{#if block.attrs.caption??}` ab.

Bilder (`image`, `gallery` und `content.featuredImage`) kommen als Bild-Objekt mit `src`, `srcset`,
`width`, `height`, `alt` und `altAi`. `altAi` ist wahr, wenn der Alternativtext ein unveränderter
KI-Vorschlag ist (SPEC §11); dann soll das Theme das Bild dezent kennzeichnen, etwa mit
`{#if image.altAi}{#include partials/alt-ai /}{/if}` in der `figure`. Das mitgelieferte Partial
`partials/alt-ai.html` zeigt ein kleines Symbol (Klasse `nx-alt-ai`, `position: relative` an der
`figure` hilft beim Platzieren) mit Tooltip und Text für Screenreader (`nx-sr-only`); Themes können
es überschreiben. Die Blöcke `image` und `gallery` binden es selbst ein, das Beitragsbild das Theme. `srcset` enthält die WebP-Varianten (320, 640, 960, 1280 und 1920 px,
nur schmaler als das Original) und das Original; `src` ist die größte Variante bis 1280 px.
`blocks/image.html` erhält es als `block.attrs.image`, `blocks/gallery.html` als Liste
`block.attrs.images` mit `count` und `columns`; ausrichtbare Blöcke haben `block.attrs.align`
(`content`, `wide`, `full`). Das Attribut `sizes` legt das Partial fest, weil nur das Theme
die Spaltenbreiten kennt. Ein gelöschtes Medium fehlt in der Ausgabe; eine Galerie ohne Bilder
entfällt.

Audio und Video (`blocks/audio.html`, `blocks/video.html`) erhalten `block.attrs.audio` bzw.
`block.attrs.video` mit `src` und `mimeType`, dazu optional `block.attrs.caption`; Video hat außerdem
`block.attrs.align`. Maße sind nicht bekannt: Das Theme reserviert den Platz per CSS, zum Beispiel mit
`aspect-ratio: auto 16 / 9`. Ein fehlendes Medium fehlt auch in der Ausgabe. Die Elemente dürfen keine
`autoplay`-Wiedergabe starten; Audio sollte `preload="none"` behalten.

Embeds (`blocks/embed.html`) erhalten `block.attrs.embed` mit `providerName`, `kind` (`video` oder
`chart`, dazu `chart` als Wahrheitswert), `playerUrl` (mit Autoplay, für das Laden per Skript),
`frameUrl` (ohne Autoplay), `watchUrl` und `anchor` (eindeutige ID), außerdem `block.attrs.load`.
Ohne `load` zeigt das Partial einen kompakten Platzhalter: einen Symbol-Link „Video abspielen“
bzw. „Diagramm anzeigen“ (`nx-embed-play`, SVG `nx-embed-icon`) auf dieselbe Seite mit
`?embeds=1#<anchor>`, dessen Tooltip (`title`) und Screenreader-Text (`nx-sr-only`) auf die
Datenübertragung an den Anbieter hinweisen, darunter die kurze Zeile „Inhalt von <Anbieter>“
(`nx-embed-notice`) mit dem Symbol-Link „Auf <Anbieter> ansehen“ (`nx-embed-link`). Die SVGs haben
`width`/`height`-Attribute, bleiben also auch ohne passendes CSS klein. Mit `load` (nach dem Klick)
rendert das Partial das iframe (`nx-embed-frame`) direkt. So laden Embeds auch in Themes ohne
JavaScript erst nach dem Klick. Ein Theme mit Skript kann den Klick abfangen und den Player an Ort
und Stelle einsetzen (das Standard-Theme tut das mit `data-nx-embed-src`). Diagramme können
`block.attrs.height` (Pixel bei Inhaltsbreite) und `block.attrs.title` haben; das Partial gibt die
Höhe als `height`-Attribut des iframes bzw. als `data-nx-embed-height` aus. Ein Theme darf deshalb
für iframes mit `height` keine CSS-Höhe setzen (sie überschriebe das Attribut). Datawrapper meldet
die tatsächliche Höhe per `postMessage` (`datawrapper-height`); ein Theme-Skript prüft den Origin
`https://datawrapper.dwcdn.net` und setzt die Höhe per CSSOM (`frame.style.height`). Datawrapper
kennt nur die Systemeinstellung, nicht den Hell/Dunkel-Schalter der Seite. Die Skripte der
mitgelieferten Themes hängen deshalb die Render-Flags `dark=true|false` (passend zu
`data-color-scheme`) und `transparent=true` an die Diagramm-URL und laden das Diagramm beim
Umschalten neu; das Diagramm liegt dann ohne eigenen Hintergrund auf der Fläche des Themes. Vorlage:
`assets/js/magazin.js`.

## Social-Media-Links

Die Themes `default`, `magazin`, `plain` und FamZ bieten den Menü-Ort `social` („Social Media“) an.
Redaktion und Admins legen dafür im Admin unter „Menüs“ ein Menü mit Links an (Beschriftung z. B.
„FamZ auf Instagram“) und weisen ihm den Ort zu. Das Theme zeigt die Links als Symbole:
`default` und `magazin`/FamZ im Kopf (magazin und FamZ erst ab 80rem Breite) und in der
Fußleiste, `plain` in der Fußzeile.

Das Symbol ergibt sich aus der Adresse (`icon` am Menüeintrag): `instagram`, `facebook`, `youtube`,
`mastodon` (jeder Server: Host mit „mastodon“ oder Profilpfad `/@name`), `bluesky`, `x` (auch
twitter.com), `tiktok`, `linkedin`, `whatsapp` (nur Kanäle, `whatsapp.com/channel/…`), `threads`,
`substack`, `rss` (eigener Feed, `/feed` bzw. `…/feed`); alles andere ist `link` mit einem
allgemeinen Link-Symbol. Die Beschriftung wird zum zugänglichen Namen (`aria-label`, `title`).
Externe Links tragen `rel="me noopener noreferrer"`, sodass z. B. Mastodon die Website als
bestätigt anzeigen kann.

Ein eigenes Theme übernimmt das mit zwei Zeilen:

- In `theme.json` unter `menuLocations` den Ort `"social": "Social Media"` eintragen.
- Im Layout `{#include partials/social-links /}` an die gewünschte Stelle setzen. Das eingebaute
  Partial gibt ohne Menü nichts aus und erzeugt eine Liste `ul.nx-social` mit Links
  `a.nx-social-link.nx-social-<icon>` und Inline-SVG (`fill="currentColor"`, 20 × 20); Größe und
  Farbe setzt das CSS des Themes. Ein Theme kann `partials/social-links.html` auch selbst
  mitbringen und damit ersetzen.

Die Markensymbole stammen aus Simple Icons (CC0 1.0).

## Website-Symbol (Favicon)

Das Symbol für Browser-Tab und iOS-Startbildschirm gehört zur Website, nicht zum Theme. Admins
setzen es unter **Design → Website-Symbol**. Nexura liefert es unter `/favicon.ico`,
`/apple-touch-icon.png` und `/apple-touch-icon-precomposed.png` aus; diese Adressen fragen Browser
und iOS von selbst an. Themes brauchen deshalb kein `<link rel="icon">`. Setzt ein Theme trotzdem
eines, zeigen Browser das Symbol des Themes statt des eingestellten.

## Hell/Dunkel-Schalter

Die Themes `default`, `magazin` und FamZ haben im Kopf einen Schalter zwischen hellem und dunklem
Farbschema; `plain` folgt ohne JavaScript nur der Systemeinstellung. Ein eigenes Theme übernimmt
ihn so:

- `assets/js/color-scheme.js` (aus einem der Themes kopieren) im `<head>` **ohne** `defer`
  einbinden. Das Skript setzt vor dem ersten Zeichnen `data-color-scheme="light|dark"` auf `<html>`:
  die gespeicherte Wahl (`localStorage`, Schlüssel `nexura-color-scheme`), sonst die
  Systemeinstellung, der es dann auch bei Änderungen folgt. Kein Cookie, der Server merkt nichts
  davon; der Seiten-Cache bleibt unberührt.
- Im Kopf einen `<button type="button" class="nx-color-scheme-toggle" hidden aria-pressed="false">`
  mit Beschriftung (`aria-label`, `title`) und den Symbolen `.nx-icon-moon`/`.nx-icon-sun`. Das
  Skript zeigt ihn an, hält `aria-pressed` (gedrückt = dunkel) aktuell und schaltet beim Klick um.
  Ohne Skript bleibt er verborgen; das CSS muss `.nx-color-scheme-toggle[hidden]` verstecken, falls
  es `display` für den Knopf setzt.
- Im CSS stehen die dunklen Werte zweimal: in
  `@media (prefers-color-scheme: dark) { :root:not([data-color-scheme="light"]) { … } }` (System,
  auch ohne Skript) und in `:root[data-color-scheme="dark"] { … }` (Schalter). Dazu
  `:root[data-color-scheme="light|dark"] { color-scheme: light|dark; }`, damit auch Formularfelder
  und Bildlaufleisten mitwechseln. Das Standard-Theme definiert dafür Tailwinds Variante `dark:`
  neu (`@custom-variant dark`).
- Die Konto-Seiten brauchen eigene Templates `login`, `account` und `password-reset` im Layout
  (siehe [Konto-Seiten](#konto-seiten)). Die eingebauten Ersatz-Templates haben einen eigenen
  `<head>` ohne das Skript; dort gälte wieder die Systemeinstellung.

## Sicherheitsregeln für Themes

- JavaScript nur als progressive Verbesserung: Die Seite muss ohne Skript vollständig funktionieren,
  Skripte liegen als Dateien unter `assets/` und laden nichts von Dritten.
- Keine Inline-Skripte, keine `<style>`-Elemente, keine `style`-Attribute: Die Content Security
  Policy blockiert sie. CSS und JavaScript gehören als Dateien nach `assets/`.
- Keine Ressourcen von Drittanbietern (Schriften, Skripte, Bilder); alles liegt im Theme.
- `{…}`-Ausgaben werden escaped; Ausnahmen wie `content.body` erzeugt nur Nexura.
- Themes enthalten keinen Java-Code. Templates werden nie im Admin bearbeitet oder in der
  Datenbank gespeichert (SPEC §10.6); wer in das Theme-Verzeichnis schreiben kann, bestimmt das
  HTML der Website. Das Verzeichnis gehört deshalb schreibgeschützt eingebunden; Nexura warnt
  beim Start, wenn es für die Anwendung beschreibbar ist.

## Standard-Theme bauen

Das Stylesheet des Standard-Themes entsteht im Maven-Build mit der Tailwind-Standalone-CLI.
Node ist dafür nicht nötig. Die Design-Tokens aus `theme.json` werden zu CSS-Variablen in `@theme`
(z. B. `tokens.color.primary` → `--color-primary`). Quelle ist `themes/default/src/main/tailwind/theme.css`; sie liegt bewusst außerhalb von `assets/` und wird nicht ausgeliefert.
Im Repository liegt das Standard-Theme als Maven-Modul unter `themes/default/src/main/resources/nexura/themes/default/`.
Nach Änderungen am CSS oder an den Templates baut `mvn -pl themes/default install` das Stylesheet neu.

## Qualitätsprüfung (Lighthouse)

`deploy/scripts/lighthouse.sh [basis-url]` prüft das Theme mit Lighthouse (Chromium in einem
Container, Docker genügt) gegen eine laufende Nexura mit Beispieldaten (`./dev.sh`): Startseite,
ein Beitrag, eine Seite, Kategorie-, Schlagwort- und Autorenarchiv sowie die Suche, jeweils mobil
und Desktop. Berichte liegen danach in `target/lighthouse/`. Das Skript endet mit Fehler, wenn
Barrierefreiheit oder SEO unter 90 liegen; die Suche ist absichtlich `noindex`, bei ihr zählt nur
die Barrierefreiheit. Fehlerseiten (404) bewertet Lighthouse nicht.

Stand 2026-11-05 (Lighthouse 13.5.0, Dev-Modus, Standard-Theme):

| Seite | Barrierefreiheit | SEO | Best Practices | Leistung |
|---|---|---|---|---|
| alle außer Suche, mobil und Desktop | 100 | 100 | 96 | 97–100 |
| Suche, mobil und Desktop | 100 | 54 (`noindex`, gewollt) | 96 | 97–100 |

Die 96 bei Best Practices kamen von `/favicon.ico` (404). Seit dem 13.12.2026 liefert Nexura dort das
Website-Symbol aus (siehe unten); ohne gesetztes Symbol bleibt es beim 404.
Eigene Themes sollten mit demselben Skript geprüft werden; Links im Fließtext brauchen neben der
Farbe eine Unterstreichung (WCAG 1.4.1).

## Hinweise zu Adressen

- Beiträge folgen `permalink.post_pattern`: `/{yyyy}/{mm}/{slug}` (Standard), `/{slug}` oder `/blog/{slug}`.
  Beim Muster `/{slug}` teilen sich Seiten und Beiträge die oberste Ebene; bei gleichem Slug gewinnt die Seite.
- Abschließende Schrägstriche werden per 301 entfernt; jede Seite hat genau eine Adresse.
