# ADR-0029: Attachments

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Maintainer (decided in chat on 2026-11-30)

## Context

People want to attach photos (a receipt, the broken part, the wanted brand), pictures and
documents (a manual, a PDF) to tasks and shopping items. The repository is a Nextcloud
folder (ADR-0002); format 1.x allows new fields but no new entity types (ADR-0021).

## Decision

1. **Reference in the task.** A task gets the add-wins set field `attachments`. Each element
   is a small JSON object: `id`, `name`, `type` (MIME type), `size` in bytes and `thumb`
   (true if a thumbnail exists). Adding and removing are set operations, so concurrent
   changes merge; undo works (ADR-0019). Older apps ignore the field.
2. **Files.** The file is `attachments/<id>` in the repository, its thumbnail
   `attachments/<id>.thumb.jpg`. Files never change after upload (`If-None-Match: *`). The
   `id` starts with the creation time (milliseconds, base 36), then a random part.
3. **Photos and pictures** are scaled to at most 2048 px on the long side and stored as JPEG
   (quality 85). Re-encoding drops the location and camera metadata; the image is turned
   upright by its orientation tag first. A 256 px JPEG thumbnail is made for each image.
4. **Size limit:** 25 MB per file, after scaling. Larger files are refused with a message.
5. **Upload.** A new attachment waits in a local upload queue. A sync uploads waiting files
   before the segments, so the reference and the file usually arrive together. A reader
   that cannot find a file yet shows "not available yet" and tries again later.
6. **Download on demand.** Thumbnails load when a task with attachments is shown; the full
   file downloads when someone opens it. Downloaded files live in a device cache of at most
   200 MB; the least recently used files go first.
7. **Open.** Android opens the file with the system viewer (content URI through a
   `FileProvider`, read permission only for that file). Desktop opens it with the default
   application.
8. **Sources.** Android: the system camera (asks for the camera permission, which the app
   already declares, in context), the Photo Picker for pictures, and the document picker.
   Desktop: a file chooser and drag and drop onto the task editor; no webcam.
9. **Cleanup.** With "Clean up old sync files" on (ADR-0016), the compacting device deletes
   files in `attachments/` that no task references and whose id is older than 30 days.

## Alternatives considered

| Option | Pros | Cons | Why not chosen |
|---|---|---|---|
| Keep photo originals | Full quality | 3–8 MB per photo, slow sync | Maintainer chose downscaling |
| 100 MB or no limit | Videos, large scans | Large uploads block sync on slow links | Maintainer chose 25 MB |
| Download all on Wi-Fi | Everything offline | Storage use | Maintainer chose on demand |
| Webcam on desktop | Photos on desktop | Needs a native library | Maintainer chose files only |
| Attachment as a new entity type | Clean model | Needs format 2.0 | Breaks older apps (ADR-0021) |
| File content in the operation log | One mechanism | Huge segments and snapshots | Logs must stay small |

## Consequences

- Attachments do not count against segment or snapshot size; only the references do.
- A device may show an attachment before its file is on the server; the UI says so.
- Files of removed attachments stay on the server until cleanup (30 days, setting on).
- Desktop does not turn images by their orientation tag if the platform decoder ignores it;
  the implementation must check this.
