---
paths:
  - "**/media/**"
  - "**/*Media*"
  - "**/*Vips*"
  - "**/*ImageProcessor*"
  - "deploy/Dockerfile"
  - "examples/seed-media/**"
---

# Media

Moved from the root CLAUDE.md (loads only when working on matching files).

- **Media.** `core.media` holds the entity, `FileSignature` (type only from the magic bytes), `ImageProcessor`/`Vips` (libvips CLI as a child process: stdin/stdout only, `timeout -s KILL`, `ulimit -v`, untrusted loaders blocked, a semaphore of `nexura.media.workers`), `MediaStorage` (S3 client of quarkus-amazon-s3 against Garage, path-style, `chunked-encoding=false` because Garage rejects the SDK's checksum trailers) and `UploadThrottle`. Checking and re-encoding a file is `MediaIngest.prepare` (shared by `MediaManager` and the importer's `core.importing.ImportedMedia`). The API logic is `core.admin.MediaManager` (rights, duplicates by SHA-256 of the uploaded bytes, soft delete refused while `content_media` or a featured image refers to the medium). Re-encoding runs outside any transaction; the object is stored first and removed again if the row fails. The vips prelude sets its environment inside `sh -c`, so it also applies through `nexura.media.vips-launcher` (`docker exec -i <container>`), which dev mode (`nexura-dev-vips`) and tests (`VipsTestResource`, built from the `runtime-base` stage of `deploy/Dockerfile`, which must stay the first stage) use. Media tests add `@WithTestResource(GarageTestResource.class)` and `VipsTestResource`; other tests only need the `%test` placeholder keys. `ImageDigestsTest` keeps the test images in sync with `deploy/compose.yaml`. Delivery: `app.site.MediaResource` routes `/media/{publicId}/original.{ext}` and `w{width}.webp` to `core.media.MediaDelivery`, which decides access inside the query (public: everyone; protected: admin/editor, uploader, or anyone who may read a live or write any content in `content_media`) and creates missing WebP variants on first request into the bucket. `MediaRules.libraryVisible` (public, own, or in content the viewer may read live or edit) is the one rule for the library (`MediaManager`), delivery and `ContentEditor`, which rebuilds `content_media` from the body and `featuredMediaId` on every save and refuses *new* references the saving user cannot see in the library. Linked media (`DocumentLinks.mediaIds`) are references too but never an error; a link already in the stored text to a protected medium is not upgraded by a later save. Imported media start protected; `ImportedMedia.adjustVisibility` publishes only media of live, effectively public content. `BlockRenderer` loads all images of a document in one query (`MediaImages` → `ImageView`); `ImageView` lives in `core.media` because `core.view` → `core.render` → `core.media` must not form a cycle. New uploads are protected and new content is `members` unless `nexura.content.default-visibility=public` (`Visibility.byDefault`, `MediaVisibility.byDefault`).
