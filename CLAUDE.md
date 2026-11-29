# CLAUDE.md

Fiery printing system for Chithira Printers: three **independent** Maven projects in one repo (no parent POM, no
code dependencies — they only talk over the network). See `README.md` for the overview table.

- `fiery-hotfolder/` — Swing desktop app on each front-desk Windows PC (Java 21, no framework, no JSON library: uses its own `fiery/Json`, `fiery/JsonParser`, `hub/JsonWriter`).
- `print-hub/` — Spring Boot 3.5 + Thymeleaf + PostgreSQL web app on one host PC (Windows service).
- `mock-fiery/` — test server imitating a Fiery (API, Hold queue, Print/Delete buttons). Testing only.

Build/test from each folder: `cd <project> && mvn test` / `mvn package`. Never add a root POM or cross-project dependency.

## Conventions (user requirement)
- Descriptive names (no `m`, `ra`, `c`), Javadoc on every class, imports instead of inline qualified names.
- Functions are small, do one thing, and explain themselves through their name: split long methods into well-named
  helpers rather than adding comments. Name every variable for what it holds (`sheetWidthMm`, `pendingReports`),
  never `temp`, `tmp`, `result`, `data`, `value`, `x`; prefer a well-named variable or method over an unexplained expression.
- Every hub service method that changes data calls `AuditService.record(...)` in the same transaction.
- New hub page → add a `PageKey` (Admin grants it in the page-access matrix; defaults seeded by `InitialDataLoader`).
- Hub modules talk via services or domain events in `common.events` (`JobSent`, `JobStatusChanged`, `JobCounted`, `CustomerCreated`); planned modules (billing, inventory, reports, notifications, portal) should listen to these, not be called by `jobs`.
- Desktop settings live in the external `fiery-hotfolder.properties` (template in `AppConfig.writeTemplate`); anything Fiery-specific that is uncertain is a setting, not code.
- Dashboards: printed sheets = blue (`--series-1`), waste = orange (`--series-2`) everywhere; no dual-axis charts; every chart has a table view. Chart.js and Bootstrap are served from webjars (shop LAN may have no internet).

## Decisions already made
- Database PostgreSQL (tests use H2 in PostgreSQL mode, profile `test`); hub runs as a Windows service via WinSW (`print-hub/packaging/windows/`).
- Roles: Admin, Front staff, Printing room, optional Customer. Print-room staff enter AND correct printed/waste counts.
- Imposition: all fields start at 0; Layout defaults to **Piece size** (exact card size); "Fit rows × columns" resizes pieces.
- "Actual size – page size = file size": page = file's own size; sends `PageSize`/`EFPrintSize` (configurable).
- Desktop reports each job to the hub through a disk outbox (`~/.chithira-fiery/outbox`), idempotent on `clientJobUuid`; printing never waits for the hub.
- Hub polls the Fiery every 10 s, checks new jobs ~3 s after report, needs 2 consecutive 404s before "removed"; one job the Fiery can't answer for never stops the others.
- The hub never refuses a job that was really sent: unknown customer → saved without one; no Fiery job id → AWAITING_COUNTS with a warning. Only invalid data gets 400/422.
- Outbox: only a 400/422 carrying the hub's JSON `error` is permanent; 5 server errors in a row on one report → `rejected/`; delivery never holds the lock `add()` needs.
- Desktop API uploads run on virtual threads, at most `send.parallel-uploads` (default 3) at once; driver printing and PostScript conversion stay one at a time. Locks that wait on I/O are `ReentrantLock`, not `synchronized` (no carrier pinning). On a 401 only one upload logs in again (`FieryClient.loginAgainUnlessRenewed`).
- Choosing a customer puts their name first in the instructions; `hub.cash-customers` (default `Cash`) get none.
- `print_job` has `@Version`: concurrent poller/print-room changes fail instead of overwriting (controllers ask to repeat).
- Changing a user's roles/active flag or resetting their password expires their sessions (`SessionRegistry`).
- Prints from other programs (`print-queue.enabled`): the desktop polls `Win32_PrintJob` with one long-running PowerShell
  loop (`printqueue/PrintQueueWatcher`), opens `PrintQueueJobDialog` (file name filled in, choose customer) and in parallel
  finds the job on the Fiery (`FieryJobFinder`: newest unclaimed `GET /jobs` item with a matching title → id + paper).
  Reported as `WINDOWS_QUEUE`; a closed popup reports without customer; no Fiery id → AWAITING_COUNTS. The app's own
  driver prints are skipped via `OwnPrintJobs.remember(jobName)`.

## Gotchas
- JDK PNG metadata reports `HorizontalPixelSize` inverted (px/mm): read the PNG `pHYs` chunk (`AutoSize.storedDpi`).
- Measure a file (`FilePageSize.of`) BEFORE sending: after a successful send it is deleted/moved from the hot folder.
- Phone JPEGs carry an EXIF orientation flag: everything that measures or draws an image goes through `ImageOrientation` (pixel-exact turns).
- Backs for two-sided jobs: `impose.back-flip=AUTO` mirrors left↔right on portrait sheets, top↔bottom + 180° on landscape (long-edge duplex) — confirm with one test sheet.
- MainWindow keeps `handledFiles` (queued / sending / sent-but-not-removable, keyed with modified time) so no file is ever offered twice.
- Windows `.bat` with `EnableDelayedExpansion`: on a line containing `!`, `^` is an escape char even in quotes (write `^^`); keep `&` and `|` out of `rem` lines.
- `jpackage` strips `java.exe` by default; the hub workflow passes `--jlink-options` without `--strip-native-commands` because the service starts `runtime\bin\java.exe`.
- GitHub shows "Run workflow" only for workflow files on `main`; on other branches build via tags (`print-hub-v*`, `fiery-hotfolder-v*`, `mock-fiery-v*`).
- Thymeleaf forbids `@bean` calls inside fragment parameters: compute with `th:with` first.
- zsh: never name a shell variable `path` (it is `$PATH`); `sed` here is BSD (no `\b`).

## To confirm on the real Fiery (not yet verified)
- Finished jobs go to `"state": "archived"` (not deleted) → add to `printhub.fiery.status-map` and treat as done; `"total sheets printed"` could pre-fill counts.
- Duplex attribute is probably `EFDuplex=True` (desktop default is `duplex=true`).
- Custom page-size format for `PageSize`/`EFPrintSize` (standard sizes look like `13x19`).
- `status-path` (`data.item.state`) against a full `GET /live/api/v5/jobs/{id}` reply.
- `GET /jobs` list shape (`data.items`) and, for driver-printed jobs, the title/paper/copies/duplex field names
  (`print-queue.fiery.*-field`); whether the Fiery title equals the Windows document name.

## Known low-priority issues (review 2026-11-23, group C)
Dashboard table links drop Paper/Desktop filters; id-less papers grouped under one name; back image's DPI not checked;
read-only hot-folder files never picked up; PDFs with junk before `%PDF` rejected; mock previews stale when ids are
reused; `poll-seconds` minimum not applied in the `@Scheduled` SpEL; paper sync holds a DB transaction during HTTP.

## Open ideas (not built)
Fiery `archived` handling + counts from the Fiery; "Mark as printed" button; billing (GST invoices), payment reminders,
paper inventory, reports, customer portal (stub packages + feature flags exist); version/build in window titles;
nightly PostgreSQL backup; tests on every push.
