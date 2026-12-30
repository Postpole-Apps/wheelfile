# Next 6 build issues (batch c)

Written 30 Dec 2026 against `main` @ `4df8360` (after PR #116). Each item is one issue, one branch `issue-<n>`, one PR to `main`. Do them in any order; none depends on another.

## Duplicate check (30 Dec 2026)
- Previous backlogs are fully built and merged: `next-6.md` (#84 to #89) and `next-6b.md` (#98 reminder actions, #99 History search, #100 backup before destructive actions, #101 widget, #102 year summary, #103 Italian, merged in PR #116). None is repeated here.
- Checked `git log` on `main` (the full history, down to V1) for shipped work. No commit matches any item below.
- Checked the source for each idea before writing it:
  - Starter reminders: no suggested service reminders exist. `RegionPresets` only suggests documents (Settings string `presets_title`), and reminders are created one at a time in `ReminderFormScreen`.
  - Restore preview: `DataTransferViewModel.restore(uri)` goes straight to `BackupManager` and reports `Restored(vehicles, archivedForCap)` only after the data is replaced. There is no look inside the file first.
  - Reminder time: `ReminderScheduler.FIRST_RUN_HOUR = 9` is a constant; there is no setting for it.
  - Share the app: Settings has only `ACTION_SENDTO` (support email) and the privacy link. The other `ACTION_SEND` uses are the PDF share and the year summary text. No "tell a friend" row, and no Play Store link in `app/src/main`.
  - Japanese: no `values-ja`; `locales_config.xml` lists en, de, es, fr, it and pt-BR only. Spec §7 ("Later") lists JA for v1.1.
  - Attachment files: `Attachments.kt` and `DocumentDetail.kt` open files through `FileProvider` and `BitmapFactory`; no test covers a row whose file is gone.
- Already shipped, so not proposed: vehicle comparison and year summary (Reports), widget, shortcuts, snooze actions, History search, backup nudge and backup-before-wipe, generic CSV, in-app review, per-app language, odometer soft warning, theme setting.
- Not proposed because they break the rules: a Quick Settings tile (a new exported component), receipt OCR (new dependency and data-safety line), cloud sync or family sharing (running cost).
- The `gh` command is not permitted for the build agent, so the GitHub issue and PR lists could not be queried. **Before starting an item, the implementer searches open and closed issues for the item title and stops with a comment on the issue if it already exists.**

Picked for installs, retention, crash safety and policy, with no backend cost. None of the six changes `ProPromptPolicy`, billing or the free limits, so Pro conversion keeps relying on the existing prompts; the items above feed it by getting more users to a second visit.

## Rules for every issue below
- Follow `CLAUDE.md` and the studio rules in `docs/README.md`. Run `./gradlew assembleDebug testDebugUnitTest lint` and paste the summary in the PR body.
- **Do not touch:** the Room schema (`AppDatabase` stays at version 1: no new entity, column or migration), the `.wheelfile` backup format and CSV export columns, billing code and product IDs, `versionCode` / `versionName`, `.github/workflows`, secrets, `google-services.json`, signing config, the `AD_ID` permission, GA4 and Crashlytics wiring.
- New user-visible strings go in `values/strings.xml` and every shipped translation (DE, FR, ES, pt-BR and IT; plus JA once item 5 merges). `CopyRulesTest` must pass for every shipped language (banned wording applies to all of them), and the string-key parity tests must stay green.
- No new permissions, no new exported component and no new network use unless the item says so. No free text in analytics params (enums and counts only).
- Free tier limits and ad rules do not change. Never show an ad on a form, import, export or backup screen.
- Never use the banned connectivity word in code, strings, comments, docs or PR text; describe storage instead ("Your data stays on your device").

---

## 1. Starter reminders for a new vehicle (retention)

**Problem:** A new user adds a vehicle and then faces an empty Reminders screen. Reminders are the reason people come back, but creating the first one takes a form with a title, a type and an interval, and many users never do it. The app should offer a sensible starting set in one tap.

**Exact behaviour**
- After the first vehicle is saved in onboarding, and from the empty state of the Reminders screen, show **Add suggested reminders** with a checklist: Oil change (12 months or 10,000 km / 6,000 mi, first of), Tyre rotation (6 months), Brake check (12 months), Air filter (24 months), Battery check (12 months). Electric vehicles skip oil change and air filter and get Cabin filter (12 months) instead. All items are unchecked by default except Oil change and Brake check.
- Distance values come from the vehicle's distance unit. Odometer-based items are added only if the vehicle has at least one odometer reading; otherwise they are date-only.
- Each checked item is saved through the existing reminder repository insert, as an ordinary reminder the user can edit or delete. Nothing is stored apart from normal reminder rows. The offer is shown once per vehicle (a DataStore flag keyed by vehicle id) and can be dismissed with **Not now**.
- Titles are localised strings, not hard-coded. The sheet carries a one-line note, "Typical intervals; check your owner's manual."
- The notification permission prompt keeps its current in-context rules; do not ask for it from this sheet.
- GA4: `starter_reminders` with params `count` (0 to 5) and `action` = `added` or `dismissed`.

**Acceptance criteria**
- Adding three suggestions creates exactly three reminders with correct due dates, once, even on a double tap.
- Archived or deleted vehicles never get the offer. Delete all data clears the flags.
- Works at 200% font scale and in all shipped languages.

**Tests:** a pure `StarterReminders` builder test (petrol, EV, miles vs km, no odometer, injectable clock), a view-model test for once-per-vehicle and double tap, `DataWiperTest` for the flag keys, a UI test for the sheet.

**Do not touch:** Room entities and DAO signatures, `ReminderEngine` maths, the permission set, billing, ad policy.

---

## 2. Show what is inside a backup before Restore replaces your data (crash safety)

**Problem:** Restore replaces everything on the device. The user picks a `.wheelfile` and the only confirmation says that data will be replaced. They cannot tell whether they picked last week's backup or a two-year-old one, and a wrong pick loses newer entries. This is the last gap after the backup prompts in #100.

**Exact behaviour**
- After a file is picked and before the existing confirmation, read the backup without writing anything and show: the date it was created, the number of vehicles, entries (fill-ups, charges, services, expenses), reminders and documents, and the newest entry date.
- Next to it show the same counts for the data currently on the device. If the backup has fewer entries than the device, or its newest entry is older than the device's newest entry, add the warning line "This backup is older than your current logs."
- The buttons are **Restore** and **Cancel**. Cancel leaves everything untouched and deletes any temporary copy.
- The preview reads the existing backup JSON through a new read-only function in `BackupManager`. It must not change the file format or the restore code path, and it reuses the existing checks for newer, too-large and invalid files (#54): those errors appear at this step with the same messages.
- Large files are read on a background dispatcher with a progress indicator; the preview must not load attachment bytes (read the zip entry list only).
- GA4: `restore_preview` with params `outcome` = `confirmed`, `cancelled` or `invalid`, and `older` = true/false.

**Acceptance criteria**
- Counts equal what a restore then produces on a fixture backup.
- An unreadable or newer-format file shows the existing error and never reaches the confirmation.
- Cancel at any step leaves the database and attachments byte-identical.

**Tests:** a `BackupPreviewTest` with synthetic fixtures (normal, empty, older than device, corrupt zip, newer format version, oversize), a `DataTransferViewModel` test for cancel, a Settings UI test for the preview dialog.

**Do not touch:** the `.wheelfile` format and `BackupManager` output, restore safety checks, `DataWiper`, billing, ads.

---

## 3. Choose the time reminders arrive (retention)

**Problem:** The daily reminder worker is fixed at 09:00 local time. A user who fills up on the way to work, or who wants the notification in the evening, cannot change it, and a notification at the wrong time gets swiped away or switched off in system settings, which loses the retention loop.

**Exact behaviour**
- Settings > Reminders gets **Notification time** with a Material time picker. Default 09:00; allowed range 06:00 to 22:00 in 30-minute steps, so notifications never land at night.
- The choice is stored in DataStore. Saving it re-enqueues the daily work with `ExistingPeriodicWorkPolicy.UPDATE` (or the existing replace path) using the new initial delay computed by `ReminderScheduler.initialDelayMillis`. No new periodic work and no exact alarms.
- Time-zone and daylight-saving changes are handled by the existing next-run calculation: the next run is always the next occurrence of the chosen local time.
- Snoozed reminders (#98) and document alerts keep working unchanged and fire at the chosen time.
- Delete all data resets the setting to the default.
- GA4: `reminder_time_changed` with param `bucket` = `morning`, `midday`, `evening` (06:00 to 11:59, 12:00 to 16:59, 17:00 to 22:00). No exact time in analytics.

**Acceptance criteria**
- Changing the time from 09:00 to 18:30 results in a single periodic job whose next run is 18:30 today, or tomorrow if that time has passed.
- Values outside the allowed range or a corrupt stored value fall back to 09:00.
- The existing notification-blocked banner and permission flow are unchanged.

**Tests:** extend `ReminderSchedulerTest` (default, custom time, passed today, DST day, out-of-range value), `SettingsDefaultsTest` and `DataWiperTest` for the new key, a Settings UI test for the picker.

**Do not touch:** the worker's checking logic, Room, the permission set (no exact-alarm permission), billing, ads.

---

## 4. Tell a friend: share Wheelfile from Settings (installs)

**Problem:** The app has no way to recommend it. People who like a tool that keeps their data on their device are the best source of installs, and the Android share sheet costs nothing and needs no permission.

**Exact behaviour**
- Settings gets a **Share Wheelfile** row. It opens the standard share sheet with plain text: a localised one-line pitch ("Wheelfile keeps your car's fuel, service and reminders on your phone. No account needed.") and the Play link `https://play.google.com/store/apps/details?id=com.postpole.wheelfile&referrer=utm_source%3Dapp_share%26utm_medium%3Dshare`.
- No user data, vehicle names or counts are included. The Play URL is a constant in code (not a secret), kept next to the other store constants.
- If no app can handle the share, show a snackbar and do not crash (catch `ActivityNotFoundException`).
- The row is shown to everyone, Pro or not. No ad, no Pro gate, no prompt counters touched.
- Show the row below the language setting and above Privacy; keep Settings order otherwise.
- GA4: `app_share_tapped` (no params).

**Acceptance criteria**
- The share text has no vehicle data and is a single URL with the package id and referrer.
- The row works at 200% font scale and in all shipped languages. No new permission or manifest entry (`ManifestPermissionsTest` stays green).

**Tests:** a pure `ShareText` builder test (URL, referrer encoding, per-locale pitch not empty), a Robolectric test that the share intent is `ACTION_SEND` with `text/plain` and no extras other than the text, and a missing-handler test.

**Do not touch:** the permission set, exported components, billing, ads, the review prompt policy.

---

## 5. Japanese (ja) translation (installs)

**Problem:** The app ships EN, DE, FR, ES, IT and pt-BR. Spec §7 lists Japanese as a v1.1 language. Japan is a large Play market with many cars, strict inspection (shaken) and many users who track fuel carefully, and a Japanese listing gives a first-class store page for install conversion.

**Exact behaviour**
- Add `values-ja/strings.xml`, `values-ja/strings_pro_auto.xml` and any other string files the other languages keep (for example the delete-data and backup-before-destructive strings), covering every string the other translations cover. Keep placeholders, plurals (Japanese has the `other` quantity only) and argument order identical.
- Register `ja` in `res/xml/locales_config.xml`. The in-app language picker and `LocaleConfigTest` must list it.
- Add `docs/aso/listing-ja-JP.md` next to the other listing files (title up to 30 chars, short description up to 80, full description) for the owner to paste in Play Console. Do not paste Play Console content from code.
- Extend `CopyRulesTest` with the Japanese equivalents of the banned connectivity wording and of "sync / cloud backup / family sharing / multi-device", as escaped regex patterns, not literal text in docs.
- Check `LocaleDefaults` returns km, L and JPY for `ja_JP` and add a test if missing. JPY has no minor unit, so confirm price fields accept whole yen and the price-per-litre field still takes decimals. If the regional document presets have no Japan entry, do not add one in this issue (note it in the PR body instead).
- Mark `strings_pro_auto.xml` with the `NEEDS NATIVE REVIEW` comment that `CopyRulesTest` already requires. Flag in the PR body that a native-speaker pass is needed before the listing goes live.
- Check that the bundled Roboto Flex font falls back to the system CJK font with no missing glyphs ("tofu") on Garage, forms and paywall.

**Acceptance criteria:** The app runs in Japanese with no untranslated or truncated text on Garage, forms, paywall and Settings at 200% font scale; lint reports no `MissingTranslation`.

**Tests:** `LocaleConfigTest`, `CopyRulesTest` for `ja`, the existing string-key parity test extended to `ja`, a `LocaleDefaults` test for `ja_JP`.

**Do not touch:** Room, backup, billing, `versionCode` / `versionName` (the release bump is a separate issue), workflows.

---

## 6. Missing or unreadable attachment files fail safely (crash safety)

**Problem:** Attachments live in app-private storage and are opened through `FileProvider` and `BitmapFactory`. If a file is gone (the user cleared storage with a file manager on a rooted or work-profile device, a restore was interrupted, a copy failed half way) the row still exists. Opening it must never crash the app, and the user should be told what happened. No test covers this today.

**Exact behaviour**
- First, check how the attachment and document viewers behave when the file is missing, zero bytes or not decodable. Record what you found in the PR body.
- Everywhere an attachment is opened or shown as a thumbnail (entry forms, History rows, document detail, PDF report builder), a missing or unreadable file shows a placeholder tile with "File not found" and a **Remove** action (an existing delete path for the attachment row) instead of crashing, logging an exception or leaving a blank space.
- A thumbnail decode that returns null or throws (`OutOfMemoryError` included) shows the same placeholder.
- The PDF report skips a missing image and continues; the report must still produce its pages.
- The attachment count toward the free cap is unchanged by this issue. Removing a placeholder frees one slot like any delete.
- Record a non-fatal Crashlytics report once per session per attachment id through the existing `CrashReporter` (id and reason enum only; no file names or paths). Breadcrumbs follow the style of #86.
- GA4: `attachment_missing` with param `where` = `entry`, `document` or `pdf`.

**Acceptance criteria**
- With a file deleted from disk, opening History, the entry detail, the document detail and generating a PDF all complete without exceptions.
- Remove on the placeholder deletes the row and any leftover file once, and the cap count drops by one.
- Normal attachments behave exactly as before.

**Tests:** an `AttachmentStore` and viewer-helper unit test for missing, empty and corrupt files, a PDF report smoke test with a missing image (page count still above zero), a UI test for the placeholder and Remove, `AttachmentCascadeTest` still green.

**Do not touch:** Room entities and DAO signatures, the attachment cap (30) and paywall rules, backup format and `BackupManager` output, billing, the permission set.
