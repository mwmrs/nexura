---
paths:
  - "themes/**"
  - "examples/themes/**"
  - "**/theme/**"
  - "**/*Theme*"
---

# Themes

Moved from the root CLAUDE.md (loads only when working on matching files).

- **Themes.** `core.theme.ThemeCatalog` lists the built-in themes (classpath, `BUILT_IN` wins) and the folders below `nexura.themes.dir` (`/data/themes`, mounted read-only; `%dev`/`%test`: `../examples/themes`, which holds the example themes `plain` and `magazin` without Tailwind; each has a site test like `PlainThemeSiteTest`, and `ThemeValidationTest`/`ThemeApiTest` list all theme names). `ThemeFiles.directory` reads only regular files whose real path stays inside the theme folder, with size limits. `ThemeRegistry` holds the active theme (`setting theme.active`) with its settings from table `theme` (validated against the theme's `SettingsSchema`, defaults on mismatch); after `ThemesChanged` it drops the theme after commit, reloads lazily without a second `SiteChanged`, and `activate()` (startup, tests) announces. An invalid active theme stops the start, a missing one falls back to `default`. Management: `core.admin.ThemeManager`/`ThemeApi` (`GET /api/v1/themes`, `PUT /themes/active` with fresh re-auth, `PUT /themes/{name}/settings` with `If-Match`; theme name `active` is reserved), admin page `ThemeList` ("Design"). Tests switch themes with `testing/Themes` and must `reset()` afterwards.
