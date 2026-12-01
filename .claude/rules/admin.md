---
paths:
  - "admin/**"
  - "plugins/*/admin/**"
  - "**/DocumentSchema*"
  - "**/AdminSpaRouting*"
---

# Admin SPA (admin/)

Moved from the root CLAUDE.md (loads only when working on matching files).

- **Admin pages.** Each area is a lazy route in `admin/src/routes.ts` (shared list components get fixed `props`, e.g. `type`) plus a `NAV` entry with its roles. Pages get `router` and `params`; filters live in the query string (`router.query`, `router.setQuery`, `router.hrefWith`). Load data with `Resource` (only the latest load counts), send writes through `send()` from `lib/api/problem.ts` (re-auth redirect, `Problem` with field errors; `ifMatch(version)` for `If-Match`). Texts go into `lib/i18n/de.ts`; server rule texts are English and get German wording in `ruleMessage`. Component tests stub `fetch` with `src/testing/api.ts`.
- **Editor.** `admin/src/lib/editor/` wraps Tiptap's core (`injectCSS: false`, styles in `app.css`). `schema.ts` gives every node exactly the attributes `DocumentSchema` allows, so pasted HTML cannot cause a 422; `schema.test.ts` round-trips core's `render/all-blocks.json` and compares the editor schema with the server's allowlist, so change both together. Node renderers must not emit `style` (the table's `renderHTML` is overridden; `TableView` uses CSSOM). `ContentDraft` (`draft.svelte.ts`) holds the form, the `If-Match` version (raised by ACL changes), autosave and the 409 conflict; a save always sends every field because the API clears omitted ones. Non-admins cannot save or autosave a document with an `html` block, imported content (`legacyBody`) keeps its text untouched until M7. The drag handle is an own small plugin (Tiptap's needs Yjs). Dev mode allows inline styles for `/admin`, so check editor changes against a production build under the real CSP.
- **Media admin.** `admin/src/lib/media/`: `uploadFiles` sends files one after another (each waiting request holds its file in the container's `/tmp`) and stops after a 429; `lookup`/`remember` cache `MediaDetail` by ID for the editor's NodeViews (`schema.ts`, plain DOM, previews from `thumbnailUrl`) and `MediaThumb`. `MediaPicker` keeps its search and page in its own state, not in the query string. Blocks that need the picker get it through `BlockHost` (`RichText` opens it for the insert menu, the "/" menu and `BlockSettings`). Uploads from the editor are proposed as `protected` unless the content is public and does not inherit. Other defaults come from `Me.defaultVisibility`/`defaultMediaVisibility`; author photos are always proposed as public. The editor warns about public media in content that is not public. `MediaDetail.url`/`thumbnailUrl` come from the server (`MediaImages`), so the admin never builds media URLs or knows the widths. `GET /api/v1/media/{id}/usage` lists referring content with `ContentEditor.visible` and only counts the rest (`hidden`). Vitest's FormData rejects jsdom's `File`; tests use `testing/media.ts` (`file()`, `medium()`).
- **Admin deep links.** The JAX-RS root resources would otherwise answer `/admin/...` client routes, so `AdminSpaRouting` reroutes extension-less `/admin/**` paths to `/admin/`.
