# Nexura

Selbst gehostetes, schlankes CMS für Artikel, Blogs und Seiten – Sicherheit an erster Stelle.
Spezifikation: [SPEC.md](SPEC.md).

**Stand:** Meilenstein M3 (REST API und Admin) fertig: M3.1 (Admin-Gerüst, Anmeldung), M3.2 (Inhalte-API mit ACL, Autosave und geplanter Veröffentlichung), M3.3 (APIs für Kategorien und Schlagwörter, Benutzer und Gruppen), M3.4 (Listen und Verwaltung im Admin), M3.5 (Editor mit allen Blöcken, Berechtigungsdialog, Autosave und Konflikterkennung) und M3.6 (Vorschau). Meilenstein M4 (Medien) fertig: M4.1 (Vergleich der Bildbibliotheken, Entscheidung für die libvips-CLI), M4.2 (Upload mit Prüfung und Neukodierung, privater Bucket, Medien-API), M4.3 (Auslieferung, WebP-Varianten mit `srcset`, geschützte Medien, Beitragsbild) und M4.4 (Mediathek mit Verwendungsnachweis, Auswahl-Dialog für Bild, Galerie und Beitragsbild). Meilenstein M5 (Website-Vervollständigung) fertig: M5.1 (Menüs und Weiterleitungen im Admin), M5.2 (Volltextsuche), M5.3 (Feeds, Sitemap, robots.txt, security.txt, SEO-Metadaten) und M5.4 (Render-Cache, Lighthouse-Prüfung) fertig. Meilenstein M6 (Plugins, Themes und Kommentare) fertig: M6.1 (Plugin-Schnittstellen, Plugin-Verwaltung im Admin, Beispiel-Plugin `reading-time`), M6.2 (Themes aus `/data/themes`, Theme-Einstellungen im Admin, Beispiel-Themes `plain` und `magazin` ohne Tailwind), M6.3 (Plugin `comments`: Kommentare angemeldeter Benutzer mit Antworten, Freigabe und Spam-Schutz) und M6.4 (Moderation, Admin-Seiten für Plugins, Benachrichtigung der Moderatoren, [Plugin-Doku](docs/plugins.md)). Meilenstein M7 (WordPress-Importer) fertig: M7.1 (Login mit importierten WordPress-Passwörtern, eigene absolute Adressen werden beim Speichern zu Pfaden), M7.2 (Importer-Gerüst: Benutzer, Kategorien und Schlagwörter, Einstellungen, Mapping für wiederholte Läufe, Bericht und Probelauf), M7.3 (Medien und Inhalte: Gutenberg-Blöcke werden zu Nexura-Dokumenten, Datawrapper-Diagramme als Embed) und M7.4 (Kommentare, Menüs, Weiterleitungen von den alten Adressen, Abnahme mit einer echten Website). Vor M8 eingeschoben: Erweiterungen für Nachrichtenportale; fertig sind die Format-Kennzeichnung von Beiträgen (Eilmeldung, Kommentar, Analyse u. a.) und das Autorenfoto (Seite „Mein Profil“ im Admin, verlinkt von „Mein Konto“) sowie weitere Widget-Darstellungen (vom Theme deklariert, „Mehr“-Link, Startseite ohne doppelte Beiträge) und eine kompakte Schlagwort-Wolke (häufige und aktuelle Schlagwörter groß, alte fallen heraus); es folgt ein Theme für die FamZ.

## Module

| Verzeichnis | Inhalt |
|---|---|
| `plugin-api/` | Öffentliche Schnittstellen für Build-Time-Plugins |
| `plugins/` | Mitgelieferte Plugins (`reading-time`) |
| `core/` | Domäne, Services, Konfiguration, Flyway-Migrationen; Test-JAR mit gemeinsamer Testinfrastruktur |
| `app/` | Quarkus-Anwendung: öffentliche Website, REST API, Auslieferung des Admins |
| `importer/` | WordPress-Importer (Quarkus Command Mode) |
| `themes/default/` | Standard-Theme (Qute-Templates, Tailwind-Stylesheet im Maven-Build) |
| `admin/` | Admin (Svelte 5 + Vite), per Quinoa unter `/admin` in `app` eingebunden |
| `api/` | Exportierte `openapi.yaml` |
| `deploy/` | Docker Compose, Dockerfile, Skripte |
| `docs/` | [Sicherheit](docs/security.md), [Betrieb](docs/operations.md), [Themes](docs/themes.md) |

## Bauen und testen

Voraussetzungen: Java 25, Maven 3.9, Docker mit CLI (für Testcontainers und die Bildverarbeitung
in Tests). Node wird von Quinoa selbst installiert.

```sh
mvn verify            # Unit-, Integrations-, Architektur- und Admin-Tests
mvn -Psbom package    # zusätzlich CycloneDX-SBOM in target/
```

## Starten

Siehe [docs/operations.md](docs/operations.md).
