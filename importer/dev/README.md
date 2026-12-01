# Testquelle für den WordPress-Importer

Für die Entwicklung und Abnahme des Importers (M7) dient eine Teilmenge einer echten WordPress-Seite. Sie enthält personenbezogene Daten (E-Mail-Adressen, Passwort-Hashes, Kommentar-IPs) und gehört deshalb **nicht ins Repository**. Automatische Tests verwenden erfundene Fixtures unter `importer/src/test/resources/`.

## Teilmenge erzeugen

```sh
importer/dev/wp-subset.sh <dump.sql> <wp-content/uploads> ~/Workspace/tmp/wp-subset [beiträge=100] [präfix=wp_]
```

Das Skript lädt den Dump in einen MariaDB-Container ohne Netzwerk und behält:

- die neuesten veröffentlichten Beiträge (Standard: 100; Entwürfe, geplante und private Beiträge decken die Fixtures der Tests ab),
- alle Seiten, Menüeinträge (`nav_menu_item`, `wp_navigation`), Benutzer, Taxonomien und Optionen,
- Kommentare zu den behaltenen Inhalten,
- die Medien, die diese Inhalte verwenden (angehängt, Beitragsbild, per ID oder Dateipfad im Inhalt).

Revisionen, Vorlagen, Plugin-Tabellen, Transients und Login-Sitzungen (`session_tokens`) entfernt es. Kopiert werden je Medium die Hauptdatei und, falls vorhanden, `original_image`, aber keine Größenvarianten und, ohne `WITH_AV=1`, keine Audio- oder Videodateien. Im Zielverzeichnis entstehen `subset.sql`, `uploads/`, `SKIPPED.txt` (Audio/Video), `MISSING.txt` (in der Datenbank genannt, aber nicht vorhanden) und `README.txt` mit den Anzahlen.

## Audio und Video umpacken

Nexura nimmt QuickTime (`.mov`) und DASH-`.m4a` nicht an. `remux-av.sh` packt sie ohne Neukodierung um (ffmpeg nötig), das Ergebnis liest der Importer mit `--wp-replacements-dir`:

```sh
importer/dev/remux-av.sh <wp-content/uploads> /wp-content/uploads <ziel>
importer/dev/remux-av.sh <weiteres-verzeichnis> /wp-content/pcloud <ziel>
```

Die Quelle wird nur gelesen. Metadaten wie Aufnahmeort und Gerät bleiben in den Dateien.

## Als Quelle starten

```sh
docker compose -f deploy/compose.dev.yaml --profile wp-import up -d wp-source
```

Der Dienst lädt `subset.sql` beim ersten Start (Verzeichnis aus `NEXURA_WP_SUBSET`, Standard `~/Workspace/tmp/wp-subset`) und ist unter `jdbc:mariadb://127.0.0.1:3306/wordpress` mit dem Nur-Lese-Benutzer `nexura_import` erreichbar (Passwort in `deploy/dev-secrets/wp_db_password`). Nach einer neuen Teilmenge neu laden (die übrigen Dev-Container und ihre Volumes bleiben unberührt):

```sh
docker compose -f deploy/compose.dev.yaml --profile wp-import rm -sf wp-source
docker volume rm nexura-dev_wp-source-data
```
