# Next 6 build issues (batch e)

Written 31 Dec 2026 against `main` @ `1fb7ef4` (after PR #144). Each item is one issue, one branch `issue-<n>`, one PR to `main`. Do them in any order; none depends on another.

## Duplicate check (31 Dec 2026)
- Previous backlogs are fully built and merged: `next-6.md` (#84 to #89), `next-6b.md` (#98 to #103), `next-6c.md` (#118 to #123) and `next-6d.md` (#132 log service after Mark done, #133 damaged settings file, #134 `PolicyDocsTest`, #135 paywall numbers, #136 out-of-memory safety net, #137 DE/FR/ES listings, merged in PRs #138 to #144). None is repeated here.
- Checked `git log` on `main` (the full history, down to V1) for shipped work. No commit matches any item below.
- Checked the source for each idea before writing it:
  - First-run entry points: `GarageScreen` empty state (`garage_empty_title`, `garage_empty_body`) has only the Add vehicle action. `OnboardingScreens` has no import or restore action. Import and Restore live only in Settings.
  - Undo: no `Undo` snackbar action exists. The only `SnackbarResult.ActionPerformed` uses are Retry-style saves in the form screens and #132's Log service. `RecordDeleter` deletes attachment files straight after the Room transaction commits.
  - Duplicate warning: the only "duplicate" logic is custom-item de-duplication (`RecordForm`) and the importer's own duplicate skipping (`ImportService`). Manual entry saves have no check.
  - Free-limit meter: the attachment count is already shown. `documents_attachment_counter` ("%1$d of %2$d free attachments used", all shipped languages) is displayed by `DocumentsTab` (using `AttachmentLimit.FREE_ATTACHMENTS`; Pro owners get `documents_attachment_count_pro`). That is **not** repeated here. What does not exist: any vehicle "x of y used" line, any count in Settings, and any "left" hint in the attachment section of a form. `VehicleLimit` and `AttachmentLimit.canAdd` only gate the action at the cap.
  - Privacy policy draft: `PolicyDocsTest` (#134) reads `merged-manifest.md` and `data-safety.md` only. `docs/privacy-policy-draft.md` is not covered.
  - Orphan files: `AttachmentStore.stage`/`commit` write the file before the row, and `discardAll` handles a failed form. Nothing sweeps files that a killed process left behind (no match for "orphan" or "sweep" outside a `RecordDeleter` comment).
  - Feedback mail: `settings_feedback` already exists in Settings, so it is **not** proposed.
- Already shipped, so not proposed: everything listed in `next-6d.md`, Restore purchases on the paywall, feedback mail, crash session keys (`setSessionKeys`), backup nudge, in-app review, per-app language, theme setting.
- Not proposed because they break the rules: a Quick Settings tile (a new exported component), a calendar write (a new permission), receipt OCR (new dependency and data-safety line), cloud sync or family sharing (running cost), price changes or a subscription (billing), stored "deleted items" or a trash table (Room schema), a duplicate flag column (Room schema).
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

## 1. Import and Restore on the empty Garage (installs)

**Problem:** Many new installs come from someone who already keeps a log in Fuelio, Drivvo, Simply Auto, aCar, a spreadsheet, or an earlier Wheelfile backup on a new phone. The empty Garage offers only Add vehicle, and Import and Restore are two levels down in Settings. A switcher who cannot find them starts from zero or leaves.

**Exact behaviour**
- On the empty Garage (no vehicles, active or archived), under the Add vehicle button, show two text buttons: **Import from another app** and **Restore a backup**. They open the existing import screen and the existing restore picker and preview (#119). No new flow.
- Once any vehicle exists, the two buttons disappear. Settings is unchanged.
- The onboarding screens are unchanged; this is only the empty state.
- Restore keeps every existing safeguard, including the backup preview. On an empty database there is nothing to back up first, so the backup-before-destructive offer (#100) does not appear, exactly as today.
- GA4: `garage_empty_action` with param `action` = `import`, `restore`. Counts and enums only.

**Acceptance criteria**
- A fresh install shows both buttons; tapping each lands on the same screen as the Settings entry.
- After the first vehicle is added, or after a restore, the buttons are gone.
- Works at 200% font scale, on 360 x 640 dp and in all shipped languages.

**Tests:** a UI test for the empty state (both buttons, each opens the right destination, absent once a vehicle exists), a view-model or navigation test that the events fire once per tap.

**Do not touch:** the importers, `BackupManager`, the restore preview logic, Room, the backup nudge, billing, ads.

---

## 2. Undo after deleting an entry (retention, crash safety)

**Problem:** Deleting a fill-up, charge, service or expense from History is final the moment the dialog is confirmed: the row and its attachment files go. A slip of the thumb loses a record, and often a receipt photo that cannot be recovered. Fear of this makes people avoid cleaning up their logs.

**Exact behaviour**
- After the existing delete confirmation for an energy log, service or expense, show a snackbar "Entry deleted" with the action **Undo** for the normal snackbar duration. Vehicle, document and reminder deletes are not part of this item.
- Undo puts back the same row with the same values and the same attachment rows. Do this without a schema change: hold the deleted entity and its attachment rows in memory in the deleting view-model, and keep the attachment files in place until the snackbar is gone (Undo pressed, snackbar dismissed, or the screen leaves). Only then run the file deletion that `RecordDeleter` does today, so a user who does not tap Undo sees exactly today's end state.
- If the process dies while the snackbar is showing, the record stays deleted (as today) and the files are removed by the orphan sweep in item 6, or are simply left until then. Nothing new is written to disk.
- Undo restores the original id so links to it stay valid, and the History order and economy numbers return to what they were. If the owning vehicle was deleted in the meantime, Undo does nothing and shows no snackbar.
- Free attachment count: an Undo never lets a free user pass the cap, because the files were never removed.
- GA4: `entry_delete_undo` with param `type` = `fill_up`, `charge`, `service`, `expense`.

**Acceptance criteria**
- Delete then Undo restores the entry, its odometer-based economy numbers and its attachments.
- Delete without Undo removes the entry and files exactly as today, after the snackbar ends.
- Two deletes in a row: the first one is finalised when the second snackbar replaces it.

**Tests:** `RecordDeleter` / view-model tests for delete, undo, timeout and two-in-a-row; an economy test that numbers match before delete and after Undo; a test that the files exist until finalise and are gone afterwards; a UI test for the snackbar action.

**Do not touch:** Room entities and DAO signatures beyond using the existing insert, the backup format, the attachment cap logic, billing, ads.

---

## 3. Warn about a likely duplicate entry before saving (retention, data quality)

**Problem:** A double tap on Save, a second try after a slow screen, or logging the same fill-up from a receipt that was already entered all create two near-identical rows. Duplicates skew the consumption and cost reports and the PDF, and the user's trust in the numbers drops.

**Exact behaviour**
- On saving a **new** fill-up or charge, check the same vehicle for an existing energy log with the same date, the same odometer reading and the same quantity. For a new service or expense: same vehicle, date, title (trimmed, ignoring case) and amount.
- On a match, do not save yet. Show a dialog "This looks like an entry you already have." with **Save anyway** and **Cancel**. Cancel returns to the form with the typed values kept.
- Editing an existing entry never triggers the check (it ignores itself). Imports are not affected.
- The check is read-only, uses the rows already loaded by the form's repository calls, and stores nothing.
- GA4: `duplicate_warning` with param `result` = `saved_anyway`, `cancelled`.

**Acceptance criteria**
- Entering the same fill-up twice shows the dialog on the second save; Save anyway stores it, Cancel does not.
- A different odometer, quantity, date or amount does not trigger it. Editing does not trigger it.
- Works at 200% font scale and in all shipped languages.

**Tests:** a pure matcher test (match, one field different, case and whitespace in titles, edit ignores itself, archived vehicle), form view-model tests for both dialog outcomes, a UI test for the dialog.

**Do not touch:** the Room schema (no unique index), the importers and their duplicate skipping, `PriceMath`, `EconomyEngine`, billing, ads.

---

## 4. Show how much of the free allowance is used (Pro conversion)

**Problem:** The paywall opens on the 3rd vehicle and the 31st attachment, with no warning. A user who hits a wall they did not see coming feels blocked. The attachment total is already visible on a vehicle's Documents tab (`documents_attachment_counter`), but the vehicle allowance is not shown anywhere, and neither number is visible at the moment the user adds a vehicle or attaches a file. The counts are already on the device.

**Exact behaviour**
- **Reuse, do not duplicate:** the existing `documents_attachment_counter` string and its `DocumentsTab` line stay exactly as they are. Add no second attachment "x of y used" string.
- In **Settings**, in the Pro section, for users who do not own Pro, add one read-only line: "Free vehicles: %1$d of %2$d used". The limit comes from the existing constant in `VehicleLimit`, not from a new literal. Active and archived counting follows exactly what the existing limit check counts today.
- In the attachment section of a form, when the user is within 3 of the cap and not on Pro, show the small caption "%1$d free attachments left." (the remaining count from the same total the Documents tab uses). Nothing at 0 left beyond what the form shows today.
- Tapping the lines does nothing. No new button, no new paywall trigger, no change to prompt timing.
- Pro and Remove ads owners see nothing new (Remove ads does not lift the caps, so it counts as not owning Pro).
- Counts are read when the screen opens, on a background dispatcher, and are not stored or sent. GA4 adds nothing.
- Plural resources in every language (Japanese has `other` only).

**Acceptance criteria**
- A user with 2 vehicles and 28 attachments sees "Free vehicles: 2 of 2 used" in Settings and "2 free attachments left." in the form. The Documents tab line is unchanged.
- A Pro owner sees none of the new lines.
- The lines wrap at 200% font scale and in all shipped languages.

**Tests:** a pure builder test for the vehicle line and the "left" caption (0, below, at the cap, archived vehicles per today's rule, Pro owner), a view-model test that counts load once, a UI test for presence and absence.

**Do not touch:** `Entitlements`, billing code, product IDs, prices, `ProPromptPolicy`, `AdsPolicy`, the free caps (2 vehicles, 30 attachments), Room.

---

## 5. Cover the privacy policy draft with `PolicyDocsTest` (policy)

**Problem:** #134 made `PolicyDocsTest` guard `merged-manifest.md` and `data-safety.md`. The third document the owner copies into the policy page and Play Console, `docs/privacy-policy-draft.md`, is not guarded. It can drift: a mention of a permission or data type the app no longer has, or a missing one the app now has.

**Exact behaviour** (docs and test only; no production code)
- Extend `PolicyDocsTest` (or add `PrivacyPolicyDocTest` beside it, reusing the same repository-path property and parsing helpers) to check `docs/privacy-policy-draft.md`:
  - it names every data type that `data-safety.md` says GA4 and Crashlytics collect;
  - it states that vehicle logs, photos and documents stay on the device and that there is no account;
  - it mentions the advertising ID and the ads consent choice, matching the `AD_ID` line in `merged-manifest.md`;
  - it contains the support address and the privacy policy URL from `docs/README.md`;
  - it has none of the banned connectivity wording and none of the words "cloud sync", "multi-device" or "subscription".
- If the draft already disagrees with the app, fix the draft in the same PR and list each correction in the PR body. Do not change the manifest or any app code.
- The test reads repository files only. A missing file fails with a message that names it.

**Acceptance criteria**
- Removing the advertising ID paragraph, or adding a banned word, fails the test with a message naming the problem.
- `./gradlew testDebugUnitTest` passes from a clean checkout and in CI.

**Tests:** the extended test, plus the parsing helper on a small in-memory sample for each failing case (missing section, banned word, missing contact line).

**Do not touch:** `AndroidManifest.xml`, the permission set, workflows, billing, any production code, the live privacy policy page (owner-managed).

---

## 6. Remove attachment files that no record points to (crash safety)

**Problem:** Attachment files are written before their row is inserted (`AttachmentStore.stage`, then `commit`). If the process is killed in between, or a delete was interrupted after its transaction (see item 2), the file stays in the app folder with no row and nothing ever removes it. Photos are the biggest thing in the app's storage, so over months this wastes space on small phones and makes backups larger than needed.

**Exact behaviour**
- Add a sweep that runs at most once per day, from the existing `ReminderWorker` run (no new worker, no new schedule), inside the existing `guardedReminderRun` so a failure can never break reminders.
- The sweep lists files in the attachment folder and compares them with the attachment rows in Room. A file with no row is removed only if it is **older than 24 hours**, so a form that is open right now, with staged files, is never touched.
- It never touches files that have a row, never touches anything outside the attachment folder, and never follows a symlink out of it. Any `IOException` on one file skips that file.
- A removal is logged as a breadcrumb with a count only (no file names), and one non-fatal is recorded only if the sweep itself throws (area `attachment_sweep`, reason enum only). GA4: `attachment_sweep` with param `removed` as a bucket (`0`, `1_5`, `6_plus`).
- The last-run time is stored with the existing preference keys style in the existing `DataStore<Preferences>` (one new key is allowed; no Room change). A damaged store (#133) just means the sweep runs again.
- Backups and restore are unchanged: restore already replaces the folder, and the backup writes only rows' files.

**Acceptance criteria**
- A file with no row, older than 24 hours, is removed on the next run. A new unreferenced file and every referenced file stay.
- Running twice in a day does the sweep once.
- A thrown error in the sweep still lets reminders fire.

**Tests:** a sweep test with an injected clock and file lister (orphan old, orphan new, referenced, unreadable, symlink outside the folder), a once-per-day test, a `ReminderWorker` test that a failing sweep does not block reminders, a `CrashReporter` fake test.

**Do not touch:** Room entities and DAOs beyond a read of existing attachment rows, the backup format and `BackupManager` output, reminder scheduling and `ReminderEngine`, the attachment cap and paywall rules, billing.
