# Nexura Admin

Admin-Oberfläche von Nexura (SPEC §15): Svelte 5 mit Vite, Tailwind CSS 4 und Bits UI. Quinoa baut
sie im Maven-Build von `app` und liefert sie unter `/admin` aus.

```sh
npm install
npm run gen:api   # Typen aus ../api/openapi.yaml (läuft auch vor test und build)
npm test          # Vitest
npm run build     # svelte-check und Produktions-Build nach dist/
```

Zur Entwicklung startet `mvn quarkus:dev -pl app -am` den Vite-Dev-Server mit. Die Anmeldung
läuft über die Seiten der App (`/login?next=/admin/`); das Admin hat kein eigenes Login.

Die CSP erlaubt keine Inline-Styles und -Skripte. In Komponenten deshalb keine `style`-Attribute
(stattdessen Klassen oder `style:`-Direktiven) und kein `{@html}`; `src/csp.test.ts` prüft das.
