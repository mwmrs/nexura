# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Nexura is a self-hosted, security-first CMS (Quarkus + Svelte), built milestone by milestone. **[SPEC.md](SPEC.md) is the source of truth.** Read the relevant section before implementing anything. Open decisions are listed in SPEC §22: ask about them instead of guessing. M1–M8 and the news-portal extensions are done, so v1 is complete; later stages are listed in SPEC §20.

## Commands

Requirements: Java 25, Maven 3.9, and Docker with its CLI: Testcontainers needs it for every `@QuarkusTest`, and the media tests call vips through `docker exec`. Quinoa installs Node itself.

```sh
mvn verify                                   # everything: unit, Quarkus, ArchUnit and admin (Vitest) tests
mvn -Psbom package                           # plus CycloneDX SBOM in target/
mvn verify -Dquarkus.quinoa.run-tests=false  # skip the admin tests (Vitest) run by the app build

# single test (with -am, the other modules have no matching test)
mvn -pl app -am test -Dtest=AdminDeliveryTest -Dsurefire.failIfNoSpecifiedTests=false
mvn -pl core test -Dtest=ProductionConfigGuardTest
mvn -pl app -am test -Dtest=BlockRendererTest -Dgolden.update=true -Dsurefire.failIfNoSpecifiedTests=false  # rewrite the renderer golden file

# local dev: Postgres, Mailpit, Garage and vips from compose.dev.yaml (./dev.sh does all of it), then Quarkus dev mode incl. the Vite dev server
docker compose -f deploy/compose.dev.yaml up -d --build
deploy/scripts/garage-init.sh --dev          # once: bucket and key
mvn quarkus:dev -pl app -am                  # -am is required so core/plugin-api come from the reactor

# admin only (in admin/)
npm test        # Vitest
npm run build   # svelte-check + Vite build
npm run gen:api # TypeScript types from ../api/openapi.yaml (also run by test/build)
```

The full stack (`deploy/`) and its secrets are described in [docs/operations.md](docs/operations.md).

## Architecture

The modules (Maven reactor: `plugin-api` → `core` → `themes/default` → `plugins/*` → `app`, `importer`):

- **`core`** is a library with a Jandex index that `app` and `importer` share. It holds the domain, services, `@ConfigMapping` config (`NexuraConfig`, prefix `nexura.`) and **all Flyway migrations** (`core/src/main/resources/db/migration`). It also publishes a **test-jar** with the shared test infrastructure: `PostgresTestResource` and `NexuraArchRules`.
- **`app`** is the Quarkus app: the public site (Qute SSR, root path), the REST API (`/api/v1`) and the admin SPA. The SPA (Svelte 5 + Vite, no SvelteKit; Tailwind, Bits UI, `openapi-fetch` with types generated from `api/openapi.yaml`) lives in `admin/` and is built and served under `/admin` by Quinoa (`quarkus.quinoa.ui-dir=../admin`). The result is one deployable artifact.
- **`importer`** is the WordPress importer (Quarkus command mode). It uses the app's database configuration but never runs migrations (its tests migrate through a `%test`-only `migration` datasource). It reads WordPress over plain JDBC (`importer.wp`) and writes only through `core.importing` (no session; `import_mapping` makes runs idempotent). Each step runs in its own transaction, except `MediaStep` (`ownTransactions()`: one transaction per medium, because the file goes to S3 first and vips must run outside transactions); a dry run runs all steps in one transaction that is rolled back (S3 writes are skipped, the transaction is suspended around vips), so nothing else irreversible (audit log) may happen inside a step: use `StepContext.afterCommit`. Audio and video are stored from the file (`MediaIngest.prepare(Path)`, never read as a whole); files of `--wp-extra-dir` are found by running the converter with `RecordingLinks` and mapped as `attachment` with their path as source ID, and `--wp-replacements-dir` holds remuxed files. Content is converted from Gutenberg/classic HTML into documents by `importer.convert` (`GutenbergParser`, `DocumentBuilder`, jsoup); `body_legacy_html` is only a fallback. Comments go into the comments plugin's table through native SQL in the importer (`steps.PluginComments`, no dependency on the plugin module; `WordPressImportTest` runs the plugin's migration, so keep both in sync), only while the plugin is enabled. Menu locations are set only if the active theme can be loaded in the importer (`nexura-theme-default` is a dependency; others need `nexura.themes.dir`). The last step `redirects` (after `settings`) rebuilds WordPress' old addresses (`WpPermalinks`). Imported content counts as untouched while `updated_by` is null, imported media while their version equals `import_mapping.target_version`. Tests use the invented fixture `importer/src/test/resources/wp/fixture.sql`.
- **`themes/default`** is the default theme as a resource JAR. The theme itself lives in the standard resource layout under `src/main/resources/nexura/themes/default/` (`theme.json`, templates, partials, assets); do not make the module base dir a resource root, Quarkus dev mode ignores `targetPath` and copies `target/` into itself. The Tailwind source is `src/main/tailwind/theme.css`. Its stylesheet is built by the Tailwind standalone CLI through `maven-antrun-plugin` (pinned version and SHA-256 per OS, cached in `~/.m2/repository/.cache/nexura`); `build/Tokens.java` turns the `theme.json` tokens into `@theme` variables. Default block and widget partials live in `core` (`nexura/defaults/`).
- **`plugin-api`** holds the public plugin interfaces. It must not depend on `core`, `app` or `importer`; ArchUnit enforces this.
- **`plugins/<id>`** are the built-in plugins (`reading-time`, `comments`, `liveblog`), Maven modules that depend only on `plugin-api` (plus Quarkus/Jakarta APIs) and on each other not at all (ArchUnit). Each has a Jandex index, `META-INF/nexura-plugin.json`, classes in `de.mwmrs.nexura.plugins.<id without hyphens>` and an `ArchitectureTest` that runs `NexuraArchRules.ALL` and `PluginConformance.check()` (core test-jar). `app` depends on them.

### Things that span several files

Subsystem details live in path-scoped files under `.claude/rules/` that load when you work on matching files: [admin.md](.claude/rules/admin.md) (admin pages, editor, media admin, deep links), [media.md](.claude/rules/media.md), [site.md](.claude/rules/site.md) (preview, menus and redirects, search, feeds/SEO, render cache), [plugins.md](.claude/rules/plugins.md) (infrastructure, plugin services, comments, plugin admin pages), [themes.md](.claude/rules/themes.md) and [auth.md](.claude/rules/auth.md) (authentication, e-mail change, account pages, auth tests). Read the matching file before changing one of these areas. These rules from them apply everywhere:

- Every service write that can change what guests see must fire the CDI event `SiteChanged` (render cache; take `generation()` before rendering).
- Never observe `plugin-api` events in core (`PluginEvents.fire` delivers them per enabled plugin). Plugins persist with native SQL, never JPA entities. Plugin writes that guests can see must call `SiteCache`.
- Preview: never set autosave fields on the managed entity; render a detached copy (`editableCopy`).
- Client IPs come only from `app.web.ClientAddress` and are stored only through `IpHasher`. Password hashing runs outside DB transactions. Mail links are built from `nexura.site.base-url`, never from the request. Security-relevant events go to `SecurityEvents`.
- Media: re-encoding runs outside any transaction; the media type comes only from the magic bytes (`FileSignature`).
- Search snippets are escaped by the template, never `RawString`.

- **Two database roles.** The default datasource connects as `nexura_app` (DML only). A second datasource named `migration` connects as `nexura_migrator` and is used only by Flyway at startup. Migrations run with the placeholder `${appRole}`, and default privileges grant the app role DML on new tables. Append-only tables such as `security_event` explicitly `REVOKE UPDATE, DELETE` from the app role. Schema `nexura`; Hibernate never generates DDL, but `SchemaValidationTest` starts the app with schema validation (as dev mode does), so mappings must match the migrations (e.g. `columnDefinition = "tsvector"`). `ProductionConfigGuard` refuses to start if both roles are the same.
- **Tests run against the real role setup.** `@QuarkusTest` classes use `@WithTestResource(PostgresTestResource.class)`. It starts Postgres with `deploy/scripts/db-init/01-roles.sh`, so permission errors show up in tests. The Postgres image digest there must match `deploy/compose.yaml`.
- **Deny by default.** `quarkus.security.jaxrs.deny-unannotated-endpoints=true`, plus a deny policy on `/api/*`. `NexuraArchRules.ALL` (run by each module's `ArchitectureTest`) fails the build when an endpoint has no `@RolesAllowed`/`@PermitAll`/`@DenyAll`/`@Authenticated`, when a REST resource touches a `*Repository`, when non-core code uses `core..internal..`, or when packages form cycles. New modules must add an `ArchitectureTest` that runs these rules.
- **Strict CSP.** `SecurityHeadersFilter` sets the CSP with no `unsafe-inline`. Templates and the renderer must never emit inline `<script>`, inline `<style>` or `style=` attributes. Themes use JavaScript only as progressive enhancement, as files under `assets/` (default `site.js`, `magazin.js`, plus `color-scheme.js` for the light/dark switch, loaded in `<head>` without `defer`; `plain` has none), never from third parties; embeds load without it via `?embeds=1` (`EmbedConsent`). In the admin, Svelte and Tailwind emit CSS files and Vite never inlines assets (`vite.config.ts`); components must not use `style=` attributes (use classes or `style:` directives, which go through CSSOM) or `{@html}`. `admin/src/csp.test.ts` checks the components, `AdminDeliveryTest` the shipped shell. Only in dev mode (`LaunchMode.DEVELOPMENT`, not configurable) does `/admin/*` get `style-src 'unsafe-inline'`, because the Vite dev server injects CSS for hot reload; Vite's own `/admin/@…` module paths are not rerouted to the shell (`AdminSpaRouting`).
- **Admin and API sessions.** The admin has no login of its own: on 401 it sends the browser to `/login?next=/admin/…`, and members (role `member`) get a no-access page. `GET /api/v1/auth/me` returns the user and the session's CSRF token; every state-changing `/api/*` request must send it as `X-CSRF-Token` (`ApiCsrfFilter`) and passes `OriginFilter`. `/api/v1/*` requires an authenticated session, the rest of `/api/*` is denied; all API responses are `private, no-store`.
- **Config and secrets.** Secrets are read as files from `/run/secrets/<property-name>` (Docker secrets); the file-system config source is enabled in `application.properties`. Never put secrets in properties files. The only exception is the `%dev`/`%test` profile values, which are deliberately public (`deploy/dev-secrets/`). Security-relevant settings default to the safe value; add any new unsafe-in-production value to `ProductionConfigGuard`.
- **Access control.** `core.content.AccessControl` is the only place that decides access to content. `readable`/`writable`/`deletable(viewer, alias)` return HQL conditions that every content query must include; `canRead`/`canWrite`/`canDelete` evaluate the same conditions. Visibility, ACL, inheritance and parent are changed only by admins and the owner (`canManageAccess`). Page ACL inheritance is resolved by the view `content_access_source`. ACL rights are one level (`AclPermission`: read < write < delete); every entry grants read. The public site only shows *live* content (published and `published_at` reached). `AccessControlMatrixTest` checks every viewer kind against an independent oracle for reading, writing and deleting; keep it in sync with SPEC §6.2.
- **Content editing.** `core.editing.ContentEditor` holds all write logic for the `contents` API (validation, status/scheduling, slugs, ACL, autosave); `app.api.ContentApi` only maps HTTP. Changes need `If-Match` with the version from the `ETag` (missing → 428, stale → 409). Its exceptions become Problem Details in `ProblemExceptionMapper` (422 carries `errors: [{field, message}]`). API enums are lower-case through `@JsonValue code()`. Validate updates on a detached copy (`editableCopy`): queries in between would flush half-applied changes and bump the version twice.
- **Admin management.** `core.admin` holds the write logic for `terms` (`TermManager`), `users` (`UserManager`), `groups` (`GroupManager`) and the staff lookup `principals` (`PrincipalDirectory`); nothing else may import it (it depends on `core.auth`, `core.editing` and `core.user`, so putting this logic there would form cycles). The API classes take `Caller` for viewer, session and client and `ApiParams` for `If-Match`/ETag. User and group changes call `AuthService.requireFreshReauth`; `ReauthRequiredMapper` answers `/api/*` with 403 `urn:nexura:problem:reauth-required` and redirects everything else. `app_user.version` has no `@Version` (logins would bump it): `UserManager` increments it itself and locks actor and target rows in ID order; the only other places are `EmailChangeService.confirm` (the admin form sends the address back) and `core.importing.ImportedUsers` (importer updates of untouched accounts). Deleting users or groups must remove their `content_acl` rows (`Acls.removePrincipal`, no foreign key).
- **Public site.** `app.site.SiteResource` only routes; `core.site.SiteService` resolves content, picks the template from the hierarchy (`TemplateResolver`) and renders with `@TemplateData` view records from `core.view` (never entities). `RedirectFilter` (trailing slashes, `redirect` table) and `ThemeAssets` are Vert.x routes before JAX-RS. Restricted content must answer exactly like missing content (404). Tests sign in with `@TestSecurity(user = "<seed username>")`.
- **Templates.** Qute strict rendering is on: test optional values with `??` (e.g. `{#if block.attrs.caption??}`). Theme templates are located at runtime by `ThemeTemplateLocator` (`templates/`, `partials/`, `blocks/`, `widgets/`), so they are not validated at build time; `PublicSiteTest` renders them. Only `core.render` may create `RawString` (ArchUnit).
- **Seed data.** `core/src/main/resources/db/seed/R__seed.sql` runs only in `%dev`/`%test` (Flyway locations are fixed at build time) and only on an empty database. `PublicSiteTest` relies on it. In dev mode only, `app.content.SeedMedia` then uploads the photos from `examples/seed-media/` through `MediaManager` and attaches them with `ContentEditor` as `seed.json` says (only while no media exist; `%dev.seed.media-dir`); tests never see them except `SeedMediaTest` (own profile).
- **Management port.** `/q/*` (health etc.) is served only on the management interface, port 9000 inside the container. Port 8080 returns 404 for it.
- **OpenAPI is checked in.** The build writes `api/openapi.{yaml,json}`, and CI fails if they differ from the committed files. When you change the API, commit the regenerated files, but only after a full `mvn verify`: a test-only run writes them including the test resources.

## Conventions (SPEC §21)

- Code, identifiers and commit messages are in English. The UI and end-user documentation (`docs/`, SPEC) are in German.
- No business logic in REST resources or Qute templates; it belongs in `core` services. The API boundary uses DTOs/records and never exposes entities. Templates never access entities.
- Content access always goes through the central `AccessControl` service, which is applied inside the query (SPEC §6). Never filter lists after loading.
- Keep dependencies few: justify each new one briefly before adding it. The enforcer rejects SNAPSHOT dependencies and requires dependency convergence. CI pins tool images by digest and actions by commit SHA.
- Each milestone ends with a green `mvn verify`, updated docs, and a review against the checklist in [docs/security.md](docs/security.md). Update that file's status tables when you implement a security measure, and the matching rows of the ASVS 5.0 checklist [docs/asvs.md](docs/asvs.md) (its crypto, communication and logging inventories too).

## GitHub issues (`gh`)

`gh` on this machine is signed in with a token that may only read and write issues of `mwmrs/nexura` and `mwmrs/nexura-themes` (no code access, no push). Everything appears under the owner's name.

- Reading is free: `gh issue list`, `gh issue view <number>`.
- Create, comment, edit, close or reopen issues only after explicit approval; show the text or list first. Issue texts are in German.
- Do not close code issues by hand: put `Fixes #<number>` (from the other repository `Fixes mwmrs/<repo>#<number>`) into the commit or PR text, so that the merge closes them. Use it only when all acceptance criteria are met, otherwise `Refs #<number>`.
- Create issues with `gh api -X POST repos/<owner>/<repo>/issues`; `gh issue create` fails because the token has no contents permission.
