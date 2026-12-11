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
