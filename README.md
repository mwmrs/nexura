# Nexura

Selbst gehostetes, schlankes CMS für Artikel, Blogs und Seiten – Sicherheit an erster Stelle.
Spezifikation: [SPEC.md](SPEC.md).

## Module

| Verzeichnis | Inhalt |
|---|---|
| `plugin-api/` | Öffentliche Schnittstellen für Build-Time-Plugins |
| `plugins/` | Mitgelieferte Plugins (`reading-time`, `comments`, `liveblog`) |
| `core/` | Domäne, Services, Konfiguration, Flyway-Migrationen; Test-JAR mit gemeinsamer Testinfrastruktur |
| `app/` | Quarkus-Anwendung: öffentliche Website, REST API, Auslieferung des Admins |
| `importer/` | WordPress-Importer (Quarkus Command Mode) |
| `themes/default/` | Standard-Theme (Qute-Templates, Tailwind-Stylesheet im Maven-Build) |
| `admin/` | Admin (Svelte 5 + Vite), per Quinoa unter `/admin` in `app` eingebunden |
| `api/` | Exportierte `openapi.yaml` |
| `deploy/` | Docker Compose, Dockerfile, Skripte |
| `docs/` | [Sicherheit](docs/security.md), [ASVS-Checkliste](docs/asvs.md), [Betrieb](docs/operations.md), [Themes](docs/themes.md) |

## Bauen und testen

Voraussetzungen: Java 25, Maven 3.9, Docker mit CLI (für Testcontainers und die Bildverarbeitung
in Tests). Node wird von Quinoa selbst installiert.

```sh
mvn verify            # Unit-, Integrations-, Architektur- und Admin-Tests
mvn -Psbom package    # zusätzlich CycloneDX-SBOM in target/
```

## Starten

Siehe [docs/operations.md](docs/operations.md).

## Sicherheitslücken melden

Bitte vertraulich und nicht als öffentliches Issue, siehe [SECURITY.md](SECURITY.md).

## Lizenz

Copyright (C) 2026 M. Wiemers

Nexura steht unter der [GNU Affero General Public License, Version 3](LICENSE)
(`AGPL-3.0-only`). Wer eine veränderte Fassung über ein Netzwerk anbietet, muss deren Nutzern den
Quelltext zugänglich machen (Abschnitt 13). Nexura kommt ohne jede Gewährleistung.

Nicht unter dieser Lizenz stehen mitgelieferte Inhalte Dritter:

| Inhalt | Lizenz |
|---|---|
| Schriften in `examples/themes/magazin/` | [SIL Open Font License 1.1](examples/themes/magazin/FONTS-LICENSE.txt) |
| Fotos in `examples/seed-media/` | [Unsplash-Lizenz](examples/seed-media/README.md) |
| Liste häufiger Passwörter in `core/` | [MIT](core/src/main/resources/nexura/auth/common-passwords.LICENSE) |
