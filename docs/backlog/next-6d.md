# Next 6 build issues (batch d)

Written 30 Dec 2026 against `main` @ `2f2c042` (after PR #129). Each item is one issue, one branch `issue-<n>`, one PR to `main`. Do them in any order; none depends on another.

## Duplicate check (30 Dec 2026)
- Previous backlogs are fully built and merged: `next-6.md` (#84 to #89), `next-6b.md` (#98 to #103) and `next-6c.md` (#118 starter reminders, #119 backup preview, #120 reminder time, #121 share the app, #122 Japanese, #123 missing attachment files, merged in PRs #124 to #129). None is repeated here.
- Checked `git log` on `main` (the full history, down to V1) for shipped work. No commit matches any item below.
- Checked the source for each idea before writing it:
  - Mark done then log the service: `RemindersViewModel.markDone` and `ReminderActionHandler` only call `ReminderRepository.markDone`. Nothing opens the Service form afterwards or pre-fills it from the reminder.
  - Settings storage: `AppModule` builds the single `DataStore<Preferences>` with `PreferenceDataStoreFactory.create { ... }` and no corruption handler. A damaged `settings` file would throw on the first read. `ReminderWorker` is already guarded (`guardedReminderRun`), so this item is about the app process, not the worker.
  - Permission and Data safety drift: `ManifestPermissionsTest` checks the permission set, but no test reads `docs/merged-manifest.md` or `docs/data-safety.md`, so those documents can go stale unnoticed.
  - Paywall: `paywall_*` strings list generic Pro features and a PDF sample page. Nothing on the paywall uses the user's own numbers.
  - Store listing: `docs/aso/` has `listing-en-US.md`, `listing-it-IT.md`, `listing-pt-BR.md` and `listing-ja-JP.md`. There is no listing draft for de-DE, fr-FR or es-ES, although those three translations have shipped since V7. `screenshot-captions.md` is en-US only.
  - Large attachments on memory: `AttachmentStore` already catches `IOException`; #123 covered missing files. The remaining gap is item 5 below (the import and attachment-add paths on low memory), checked in `ImportViewModel` (`MAX_BYTES` = 100 MB, read fully into a `ByteArray`).
- Already shipped, so not proposed: starter reminders, backup preview, reminder time, share the app, Japanese, missing-attachment placeholders, vehicle comparison, year summary, widget, shortcuts, snooze actions, History search, backup nudge and backup-before-wipe, generic CSV, in-app review, per-app language, odometer soft warning, theme setting.
- Not proposed because they break the rules: a Quick Settings tile (a new exported component), a calendar write (a new permission), receipt OCR (new dependency and data-safety line), cloud sync or family sharing (running cost), price changes or a subscription (billing).
- The `gh` command is not permitted for the build agent, so the GitHub issue and PR lists could not be queried. **Before starting an item, the implementer searches open and closed issues for the item title and stops with a comment on the issue if it already exists.**

Picked for installs, retention, crash safety, policy and Pro conversion, with no running cost. None of the six changes `ProPromptPolicy`, billing, product IDs, prices or the free limits.

## Rules for every issue below
- Follow `CLAUDE.md` and the studio rules in `docs/README.md`. Run `./gradlew assembleDebug testDebugUnitTest lint` and paste the summary in the PR body.
- **Do not touch:** the Room schema (`AppDatabase` stays at version 1: no new entity, column or migration), the `.wheelfile` backup format and CSV export columns, billing code and product IDs, `versionCode` / `versionName`, `.github/workflows`, secrets, `google-services.json`, signing config, the `AD_ID` permission, GA4 and Crashlytics wiring.
- New user-visible strings go in `values/strings.xml` and every shipped translation (DE, FR, ES, pt-BR, IT and JA). `CopyRulesTest` must pass for every shipped language (banned wording applies to all of them), and the string-key parity tests must stay green. Strings that are new in a language that still needs a native pass keep the `NEEDS NATIVE REVIEW` comment where `CopyRulesTest` requires it.
- No new permissions, no new exported component and no new network use unless the item says so. No free text in analytics params (enums and counts only).
- Free tier limits and ad rules do not change. Never show an ad on a form, import, export or backup screen.
- Never use the banned connectivity word in code, strings, comments, docs or PR text; describe storage instead ("Your data stays on your device").

---

## 1. After Mark done, offer to log the service (retention)

**Problem:** A user taps Mark done on "Oil change due" and the loop ends. The service itself, with its cost and odometer, is never logged unless they remember to add it. Service history is what makes the PDF and the cost reports worth having, and every logged entry is another reason to open the app again.

**Exact behaviour**
- In the Reminders screen, after Mark done on a vehicle reminder (not a document-expiry reminder), show a snackbar "Marked done" with the action **Log service**. It stays for the normal snackbar duration and is never a dialog.
- **Log service** opens the existing Service form for that vehicle, with the title taken from the reminder title and the date set to today. The user still taps Save; nothing is stored until they do. No category is guessed.
- The notification action Mark done (#98) is unchanged: it does not open the app.
- The existing repeat occurrence logic runs exactly as today. Double tap on Mark done changes nothing the second time and shows the snackbar once.
- No new data is stored. The title is passed as a navigation argument (length-capped to the form's existing title limit).
- GA4: `reminder_log_service` with param `action` = `shown`, `opened`. No title in params.

**Acceptance criteria**
- Mark done then **Log service** lands on a pre-filled Service form for the right vehicle; Back returns to Reminders with the reminder still done.
- A document-expiry reminder shows no action.
- Works at 200% font scale and in all shipped languages.

**Tests:** a `RemindersViewModel` test for the event (once per mark, none for documents, none on the second tap), a navigation-argument test for the pre-filled title and cap, a Reminders UI test for the snackbar action.

**Do not touch:** Room entities and DAO signatures, `ReminderRepository.markDone` behaviour, the notification actions, `ReminderEngine` maths, billing, ads.

---

## 2. A damaged settings file must not crash the app (crash safety)

**Problem:** All preferences (Pro prompt state, review state, snoozes, onboarding flags, the cached purchase state and settings) live in one `DataStore<Preferences>` created in `AppModule` without a corruption handler. If that file is truncated (a full disk during a write, a bad restore from system backup), DataStore throws `CorruptionException` on every read and the app fails at launch, on every launch. The user's real data in Room is fine, but the app cannot start.

**Exact behaviour**
- First, check how a corrupt `settings.preferences_pb` behaves today (a unit test with a garbage file) and record what you found in the PR body.
- Create the store with a `ReplaceFileCorruptionHandler` that returns empty preferences, so the app starts with defaults. Record one non-fatal (area `datastore`, reason enum only, no file contents or paths) through the existing `CrashReporter`, once per process.
- Pro entitlements are restored from Google Play by the existing billing refresh, and the cached state is only a cache. Do not change billing code; just confirm in a test that empty preferences read as "not purchased, refresh pending".
- Defaults after a reset: onboarding is treated as done if at least one vehicle exists in Room (a read-only check in the start view-model that already decides the first screen), so a returning user is not sent through onboarding again.
- No user-visible message is needed. Settings return to their defaults.
- GA4: `settings_store_reset` (no params).

**Acceptance criteria**
- With a corrupt settings file, the app reaches Garage with the existing vehicles and entries intact.
- A valid settings file behaves exactly as before and is never replaced.
- The non-fatal is recorded once, not on every read.

**Tests:** a DataStore test with garbage bytes, a truncated protobuf and a valid file; a start-view-model test for "corrupt store plus existing vehicle goes to Garage"; a `CrashReporter` fake test for once-per-process.

**Do not touch:** Room, the backup format, billing code, the preference keys and their names, ad consent storage, the permission set.

---

## 3. Keep the permission and Data safety docs in step with the app (policy)

**Problem:** Play policy depends on `docs/data-safety.md` and `docs/merged-manifest.md` matching what the app really declares. `ManifestPermissionsTest` guards the permission list, but nothing ties those two documents to it. A later change could add a permission or a data type and leave the documents, which the owner copies into Play Console, out of date.

**Exact behaviour**
- Add a unit test `PolicyDocsTest` that reads `docs/merged-manifest.md` and `docs/data-safety.md` from the repository (path from a Gradle test property, with a clear failure message if the file is missing) and checks:
  - every permission the merged debug manifest declares appears in `merged-manifest.md`, and no permission is listed there that the manifest does not declare;
  - `AD_ID` is listed and never marked as removed;
  - `data-safety.md` still names the data types the app collects through GA4 and Crashlytics and states that vehicle logs stay on the device;
  - neither document contains the banned connectivity wording (reuse the `CopyRulesTest` pattern).
- If the documents already disagree with the manifest, fix the documents in the same PR and list each correction in the PR body. Do not change the manifest.
- The test reads the repository files only. No network use and no app code change.

**Acceptance criteria**
- Adding a permission to the manifest without updating `merged-manifest.md` fails the test with a message naming the permission.
- `./gradlew testDebugUnitTest` passes from a clean checkout and in CI.

**Tests:** `PolicyDocsTest` itself, plus a test of the parsing helper on a small in-memory sample that has a missing, an extra and a matching permission.

**Do not touch:** `AndroidManifest.xml`, the permission set, workflows, billing, any production code.

---

## 4. Show the user's own numbers on the Pro screen (Pro conversion)

**Problem:** The paywall lists generic features and a sample PDF page. The strongest argument for Pro is the user's own history: "you have 87 entries and 3 vehicles, and this is what the PDF would contain". The numbers already exist on the device, and showing them costs nothing.

**Exact behaviour**
- On the paywall, above the Pro feature list and only for users who do not own Pro, show one line built from local counts: "Your logs so far: %1$d entries across %2$d vehicles." Counts come from existing repositories (fill-ups, charges, services, expenses; non-archived and archived vehicles). With zero entries, show nothing.
- When the user has at least one service, add a second line: "%1$d services ready for your PDF service history." It sits next to the PDF sample caption.
- Counts use plural resources in every language (Japanese has `other` only).
- Nothing here changes pricing, the buttons, the purchase flow, the order of cards, free limits or prompt timing. It is display only. Pro and Remove ads owners see the screen as today.
- The counts are read once when the screen opens, on a background dispatcher, and are not stored or sent anywhere. GA4 adds nothing new, and the existing paywall events do not get the counts as params.

**Acceptance criteria**
- A user with 87 entries, 3 vehicles and 5 services sees both lines with the right numbers; a new user sees neither.
- The lines wrap at 200% font scale and in all shipped languages, and the Buy buttons stay visible without scrolling past them on a 360 x 640 dp screen.
- `Entitlements` and billing behaviour are unchanged (existing paywall tests stay green).

**Tests:** a pure builder test (0, 1, many; plural forms; archived vehicles counted), a paywall view-model test that the counts load once, a UI test for the lines and for their absence when Pro is owned.

**Do not touch:** billing code, product IDs, prices, `ProPromptPolicy`, `AdsPolicy`, the free caps (2 vehicles, 30 attachments), Room.

---

## 5. Large imports and photos must not run the app out of memory (crash safety)

**Problem:** `ImportViewModel` reads an import file fully into a `ByteArray` (up to the 100 MB `MAX_BYTES`) before parsing, and a photo attachment is decoded and copied on the user's tap. On a low-memory phone, an `OutOfMemoryError` is not an `Exception`, so the existing `catch (e: Exception)` blocks do not stop it and the app is killed in the middle of a user action. Crash-free sessions affect Play ranking and the first impression.

**Exact behaviour**
- First, check which of these paths catch `OutOfMemoryError` today (import read, import parse, photo attach and downscale, PDF report build) and record the result in the PR body.
- Catch `OutOfMemoryError` at the edge of each of those user actions, release references, and show the existing "couldn't read this file" style message (import) or a new "This file is too large to handle on this device." message (attachment, PDF). Nothing partial is saved: an import that fails writes no rows, and an attachment that fails leaves no file and no row.
- Record one non-fatal per action through the existing `CrashReporter` (area enum and reason `out_of_memory`; no file names). Breadcrumbs follow the style of #86.
- Do not lower the 100 MB limit and do not change what is accepted. If an import file can be streamed with the existing parsers without changing their results, the PR may do so; otherwise leave the read as is and only add the safety net.
- GA4: `low_memory_recovered` with param `where` = `import`, `attachment` or `pdf`.

**Acceptance criteria**
- Forcing an `OutOfMemoryError` in the import, attach and PDF paths (injected in tests) ends in a message, not a crash, with the database and attachment folder unchanged.
- Normal imports, photos and PDFs behave exactly as before.

**Tests:** view-model tests with an injected reader that throws `OutOfMemoryError` for import, attachment and PDF; an assertion that no rows or files remain; a `CrashReporter` fake test for the single non-fatal.

**Do not touch:** the importers' parsing rules, the Room schema, `.wheelfile` format and `BackupManager` output, the attachment cap and paywall rules, billing.

---

## 6. Listing drafts and screenshot captions for DE, FR and ES (installs)

**Problem:** Wheelfile has shipped German, French and Spanish since V7, but `docs/aso/` has listing drafts only for en-US, it-IT, pt-BR and ja-JP, and screenshot captions only in English. A translated app with an English store page converts worse in Germany, France, Spain and Latin America, where search and ranking are per language.

**Exact behaviour** (docs only; no code and no Play Console access)
- Add `docs/aso/listing-de-DE.md`, `listing-fr-FR.md` and `listing-es-ES.md` in the same layout as `listing-it-IT.md`: title up to 30 characters, short description up to 80, full description, each with the character count (Python `len()`, NFC) next to it. Write them for the language, do not machine-translate the English line by line. Spain Spanish is the base; note in the file that `es-419` can reuse it.
- Extend `screenshot-captions.md` with a section per shipped language (DE, FR, ES, IT, pt-BR, JA) for the same eight screens, within the same character limits as the English captions, and update the "Order and counts" table.
- Claims must match the app and the privacy policy: data stays on the device, no account, one-time Pro purchase with no subscription. No competitor names, no "cloud", "sync", "backup to cloud" or "multi-device" wording, and no banned connectivity word, in any language.
- Mark each new file with `NEEDS NATIVE REVIEW` at the top, and say in the PR body that a native pass is needed before the owner pastes anything into Play Console.
- Add a small unit test, `AsoLimitsTest`, that reads the `docs/aso/listing-*.md` files and fails if a title is over 30 characters or a short description over 80, and runs the banned-wording patterns from `CopyRulesTest` over every listing and caption file.

**Acceptance criteria**
- Three new listing files and the extended captions file exist, every count is correct, and `AsoLimitsTest` passes for all listings including the existing four.
- No changes outside `docs/aso/` and the one new test.

**Tests:** `AsoLimitsTest` (limits and banned wording), with an in-memory sample for each failing case.

**Do not touch:** app code and resources, existing listing text for en-US, it-IT, pt-BR and ja-JP (except to fix a count the test proves wrong, listed in the PR body), billing, `versionCode` / `versionName`, workflows.
