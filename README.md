# Nexura

Selbst gehostetes, schlankes CMS für Artikel, Blogs und Seiten – Sicherheit an erster Stelle.
Spezifikation: [SPEC.md](SPEC.md).

**Stand:** Meilenstein M3 (REST API und Admin) in Arbeit; M3.1 (Admin-Gerüst, Anmeldung), M3.2 (Inhalte-API mit ACL, Autosave und geplanter Veröffentlichung), M3.3 (APIs für Kategorien und Schlagwörter, Benutzer und Gruppen), M3.4 (Listen und Verwaltung im Admin) und M3.5 (Editor mit allen Blöcken, Berechtigungsdialog, Autosave und Konflikterkennung) sind fertig; es folgt M3.6 (Vorschau).

## Module

| Verzeichnis | Inhalt |
|---|---|
| `plugin-api/` | Öffentliche Schnittstellen für Build-Time-Plugins |
| `core/` | Domäne, Services, Konfiguration, Flyway-Migrationen; Test-JAR mit gemeinsamer Testinfrastruktur |
| `app/` | Quarkus-Anwendung: öffentliche Website, REST API, Auslieferung des Admins |
| `importer/` | WordPress-Importer (Quarkus Command Mode) |
| `themes/default/` | Standard-Theme (Qute-Templates, Tailwind-Stylesheet im Maven-Build) |
| `admin/` | Admin (Svelte 5 + Vite), per Quinoa unter `/admin` in `app` eingebunden |
| `api/` | Exportierte `openapi.yaml` |
| `deploy/` | Docker Compose, Dockerfile, Skripte |
| `docs/` | [Sicherheit](docs/security.md), [Betrieb](docs/operations.md), [Themes](docs/themes.md) |

## Bauen und testen

Voraussetzungen: Java 21, Maven 3.9, Docker (für Testcontainers). Node wird von Quinoa
selbst installiert.

```sh
mvn verify            # Unit-, Integrations-, Architektur- und Admin-Tests
mvn -Psbom package    # zusätzlich CycloneDX-SBOM in target/
```

## Starten

Siehe [docs/operations.md](docs/operations.md).
