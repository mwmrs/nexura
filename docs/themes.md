# Themes

> **Stand M1 (Entwurf).** Beschrieben ist das, was das Standard-Theme heute nutzt. Eigene Themes
> aus `/data/themes`, Theme-Einstellungen im Admin und der Entwicklungsmodus für Theme-Autoren
> folgen mit M7; dann wird dieses Dokument vervollständigt.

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
- `settings` nutzt nur die unterstützte Schema-Teilmenge (siehe unten).

`assets/manifest.json` (optional) nennt das Stylesheet: `{"stylesheet": "css/theme.<hash>.css"}`.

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
| Nicht gefunden | `404` → `index` |
| Fehler | `error` → `index` |

Bietet das aktive Theme die Layout-Variante eines Inhalts nicht an, wird sie ignoriert.

## Daten in Templates

Templates erhalten nur diese Objekte, nie Datenbank-Entities. Alle Inhalte darin hat die
Zugriffskontrolle bereits für den Betrachter gefiltert.

| Name | Inhalt |
|---|---|
| `site` | `title`, `tagline`, `language` (für `<html lang>`), `homeUrl` |
| `theme` | `name`, `version`, `assets` (URL-Präfix), `stylesheet` (URL oder leer), `settings` |
| `viewer` | `authenticated`, `displayName`, `role`. Keine IDs, keine E-Mail-Adressen |
| `request` | `path` |
| `menus` | je Menü-Ort eine Liste von Einträgen: `label`, `url`, `newTab`, `external`, `current`, `children` |
| `regions` | `regions.<bereich>` ist wahr, wenn der Bereich für diesen Betrachter Widgets enthält |
| `layout` | aktive Layout-Variante oder leer |
| `template` | Name des gewählten Templates (z. B. für eine Klasse am `<body>`) |
| `content` | Beitrag oder Seite: `type`, `title`, `slug`, `url`, `excerpt`, `body` (fertiges HTML), `author` (`name`, `url`), `publishedIso`, `publishedLabel`, `categories`, `tags`, `layout`, `seo` (`title`, `description`, `canonical`, `noindex`), `isPublic` |
| `posts` | Beitragsliste: `items` (je `title`, `url`, `excerpt`, `publishedIso`, `publishedLabel`, `author`, `categories`) und `pagination` (`page`, `pageCount`, `total`, `previousUrl`, `nextUrl`) |
| `previous`, `next` | Nachbarbeiträge in der Einzelansicht (oder leer) |
| `term` | Kategorie oder Schlagwort im Archiv: `taxonomy`, `name`, `slug`, `url`, `description` |
| `author` | Autor im Archiv: `name`, `url` |
| `front` | Art der Startseite: `posts`, `widgets` oder die ID der statischen Seite |

Nicht zutreffende Objekte sind vorhanden, aber leer. `{#if content}` ist deshalb immer erlaubt.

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
| `recent-posts` | `title`, `count` (1–24, Standard 5), `category`, `tag` (Slugs), `style` (`list`, `cards`, `hero`) | `posts` |
| `featured-post` | `post` (Slug), `category`, `tag` | `post` |
| `categories`, `tags` | `title`, `showCount` (Standard `true`) | `terms` (mit `count`) |

Ein Widget ohne Daten (z. B. keine lesbaren Beiträge) wird nicht angezeigt. Jedes Widget-Partial
erhält zusätzlich `widget` (`type`, `id`, `settings`), `site`, `theme` und `viewer`.
Die Standard-Partials liegen in Nexura selbst; ein Theme überschreibt sie mit `widgets/<typ>.html`.

## Block-Partials

Jeder Blocktyp des Editors wird über `blocks/<typ>.html` gerendert (z. B. `blocks/callout.html`).
Das Partial erhält `block` mit `type`, `classes` (stabile Klassen wie `nx-block nx-block-callout nx-callout-warning`
oder `nx-align-wide`), `content` (fertiges HTML der Kinder) und `attrs` (geprüfte Attribute).
Optionale Attribute fragt man mit `{#if block.attrs.caption??}` ab.

## Sicherheitsregeln für Themes

- Keine Inline-Skripte, keine `<style>`-Elemente, keine `style`-Attribute: Die Content Security
  Policy blockiert sie. CSS und JavaScript gehören als Dateien nach `assets/`.
- Keine Ressourcen von Drittanbietern (Schriften, Skripte, Bilder); alles liegt im Theme.
- `{…}`-Ausgaben werden escaped; Ausnahmen wie `content.body` erzeugt nur Nexura.

## Standard-Theme bauen

Das Stylesheet des Standard-Themes entsteht im Maven-Build mit der Tailwind-Standalone-CLI.
Node ist dafür nicht nötig. Die Design-Tokens aus `theme.json` werden zu CSS-Variablen in `@theme`
(z. B. `tokens.color.primary` → `--color-primary`). Quelle ist `themes/default/src/main/tailwind/theme.css`; sie liegt bewusst außerhalb von `assets/` und wird nicht ausgeliefert.
Im Repository liegt das Standard-Theme als Maven-Modul unter `themes/default/src/main/resources/nexura/themes/default/`.
Nach Änderungen am CSS oder an den Templates baut `mvn -pl themes/default install` das Stylesheet neu.

## Hinweise zu Adressen

- Beiträge folgen `permalink.post_pattern`: `/{yyyy}/{mm}/{slug}` (Standard), `/{slug}` oder `/blog/{slug}`.
  Beim Muster `/{slug}` teilen sich Seiten und Beiträge die oberste Ebene; bei gleichem Slug gewinnt die Seite.
- Abschließende Schrägstriche werden per 301 entfernt; jede Seite hat genau eine Adresse.
