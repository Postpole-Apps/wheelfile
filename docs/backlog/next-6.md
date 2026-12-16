# Next 6 build issues

Written 16 Dec 2026 against `main` @ `3f1d6b4` (release 1.0.2, versionCode 3). Each item is one issue, one branch `issue-<n>`, one PR to `main`. Do them in any order; none depends on another.

Picked for installs, retention, crash safety and Pro conversion. Already shipped and not repeated here: Pro prompts (Garage, Service, Reports, entries milestone), paywall PDF lead, custom categories (Pro), history delete, fill-up/charge edit, form keyboard support, settings defaults, per-app language, notification-blocked banner, restore failure messages, in-app review, import archived-overflow upsell, golden screenshots.

## Rules for every issue below
- Follow `CLAUDE.md` and the studio rules in `docs/README.md`. Run `./gradlew assembleDebug testDebugUnitTest lint` and paste the summary in the PR body.
- **Do not touch:** the Room schema (`AppDatabase` stays at version 1, no new entity, column or migration), the `.wheelfile` backup format and CSV export columns, billing code and product IDs, `versionCode` / `versionName`, `.github/workflows`, secrets, `google-services.json`, signing config, the `AD_ID` permission, GA4 and Crashlytics wiring.
- New user-visible strings go in `values/strings.xml` and the DE/FR/ES files. `CopyRulesTest` must pass (banned wording applies to all four languages).
- No new permissions. No new network use. No free text in analytics params (enums and counts only).
- Free tier limits and ad rules do not change. Never show an ad on a form, import, export or backup screen.

---

## 1. Edit a service or an expense (retention)

**Why:** Fill-ups and charges can be edited (#55) but services and expenses can only be deleted and re-entered. A typo in cost or odometer means re-typing the whole record and losing its attachments, which is a common reason to stop using a log.

**Scope**
- In History, tapping a service or expense row opens the existing service / expense form pre-filled. Save updates the row in place (same id, same attachments, `updatedAt` refreshed).
- Reuse the pattern from `EntryFormViewModel` / `EntryFormScreen` edit mode and `RecordForm` in `domain/entry/`. Keep delete as it is.
- Odometer soft warning, custom category chips and the keyboard flow (Next/Done, Ctrl+Enter) behave as in add mode.
- Log `entry_edited` (`Events.ENTRY_EDITED`) with `kind` = `service` or `expense`. No ad and no Pro prompt on this save (an edit is not a rest point).
- Editing a service must not recreate or duplicate its "next reminder".

**Acceptance criteria**
- Edit cost, date, odometer, items/category and note; reopen and see the new values; row count unchanged.
- Attachments survive an edit and still count toward the cap of 30.
- Economy and cost cards recompute after an edit.

**Tests:** `RecordFormTest` edit cases (prefill, update keeps id), a UI test beside `EntryFormEditTest`, `HistoryBuilderTest` ordering after a date change.

**Do not touch:** Room entities/DAO signatures that would need a migration (use the existing update queries), backup/CSV, billing, ad policy.

---

## 2. Backup nudge (crash safety, retention)

**Why:** Data lives only on the device. Cloud backup is off by design, so a lost or reset phone loses everything unless the user made a `.wheelfile`. A gentle reminder protects users and the reviews we get from them.

**Scope**
- Store `last_backup_at` (epoch millis) in DataStore via `SettingsRepository`. Set it when a backup export completes successfully (the same place that logs `backup_exported`). No Room change, no change to the file contents.
- Show a dismissible card at the top of Garage when all hold: the user has at least 20 saved entries in total, no backup was ever made or the last one is older than 60 days, the card was not dismissed in the last 30 days, and this is not the first session.
- Card text: "Back up your logs. Your vehicle logs are stored on your device only." Buttons **Back up now** (opens Settings > Backup and Restore) and **Not now** (stores `backup_nudge_dismissed_at`).
- The card is not an ad and not a Pro prompt. It must not appear on the same screen as a Pro card; if both are due, the Pro card wins and the nudge waits.
- Delete all data clears `last_backup_at` and `backup_nudge_dismissed_at`; Restore does not set `last_backup_at`.
- GA4: `backup_nudge_shown`, `backup_nudge_tap` (param `kind` = `backup` or `dismiss`).

**Acceptance criteria:** The rules above are covered by a pure Kotlin `BackupNudgePolicy` with an injectable clock, so tests need no UI.

**Tests:** `BackupNudgePolicyTest` (each condition, boundary days, dismissal), `SettingsRepository` read/write test, `DataWiperTest` extended for the new keys, a Garage UI test for card visibility.

**Do not touch:** `BackupManager` file format, backup rules XML, billing, ads.

---

## 3. Crashlytics breadcrumbs and non-fatal reports for risky flows (crash safety)

**Why:** Restore, import, PDF export, attachment copy and the reminder worker are the flows where a failure loses user trust. Today a handled failure shows a message but leaves nothing in Crashlytics, so we cannot see how often it happens or why.

**Scope**
- Add `CrashReporter` (interface + Firebase impl + no-op for tests, bound in Hilt like `Analytics`). Methods: `log(breadcrumb: String)`, `recordNonFatal(area: String, throwable: Throwable)`, `setKey(name, value)` with enum/count values only.
- Call it from: backup restore failure (the existing `RestoreFailureReason` paths), import failure, PDF generation failure, attachment copy failure, `ReminderWorker` failure. One breadcrumb at the start of each flow, one non-fatal at each handled failure.
- Set non-identifying keys once per session: `entitlement` (free / remove_ads / pro), `vehicle_count`, `entry_bucket` (0, 1-19, 20-99, 100+), `app_language`.
- **Privacy:** never include file names, URIs, vehicle names, plates, VINs, notes, amounts or exception messages that embed them. Wrap messages by area and reason enum. A unit test asserts that no recorded string contains a sample plate or note.
- Do not change the Crashlytics plugin setup, `google-services.json` handling or ProGuard/R8 mapping upload. Crashlytics must stay enabled.

**Acceptance criteria:** Forcing each handled failure in a test records exactly one non-fatal with the expected area. Release build with R8 still assembles.

**Tests:** `CrashReporterTest` with a fake, per-flow failure tests added to `BackupRestoreSafetyTest`, `ImportServiceTest`, `PdfReportViewModelTest`, `ReminderSchedulerTest`.

**Do not touch:** Room, backup format, billing, workflows, any secret.

---

## 4. Launcher shortcuts: "Add fill-up" and "Add charge" (retention)

**Why:** The core loop is logging at the pump. Today that takes launch, pick vehicle, tap FAB. Long-press shortcuts cut it to one step and bring users back every fill-up, which is what feeds retention and the review prompt. Spec "Later" lists a quick-add entry point; shortcuts are the smallest version and need no widget or service.

**Scope**
- Static shortcuts in `res/xml/shortcuts.xml` (referenced from `MainActivity` in the manifest) plus a dynamic shortcut updated for the most recently used vehicle ("Fill-up: <vehicle name>" or "Charge: <vehicle name>" for electric).
- Deep link into the existing fill-up/charge form for that vehicle; with several vehicles and no recent one, open the Garage. Back from the form goes to Garage as it does today.
- Shortcut labels in EN/DE/FR/ES. Icons reuse existing vector drawables.
- Remove the dynamic shortcut when its vehicle is deleted or archived, and on Delete all data. No vehicle name or plate goes to analytics.
- GA4: `shortcut_opened` (param `kind` = `fillup` or `charge`).
- A shortcut must not bypass the free vehicle cap, consent or onboarding: if onboarding is not complete, open the normal start screen.

**Acceptance criteria:** Long-press shows two static shortcuts plus the dynamic one; each opens the right form; archived vehicles are never targeted.

**Tests:** a pure `ShortcutTargetResolver` unit test (no vehicles, one vehicle, EV vs liquid, archived), Robolectric intent test for the deep link, manifest test that the shortcut resource exists.

**Do not touch:** the permission set (`ManifestPermissionsTest` must stay green), Room, billing, ads policy.

---

## 5. Generic CSV import with a column mapper (installs)

**Why:** Fuelio, Drivvo, aCar and Simply Auto are covered. Everyone else (spreadsheets, Road Trip, smaller apps, hand-made logs) is turned away at the file picker. Spec §4.4 lists "Generic CSV" as the v1.1 gap; it widens the switcher funnel that the listing is built around.

**Scope**
- When `FormatDetector` finds no known format in a `.csv`, route to a mapping step instead of an error. Map columns to: date (with a format picker: `yyyy-MM-dd`, `dd/MM/yyyy`, `MM/dd/yyyy`, `dd.MM.yyyy`), odometer, quantity, total cost (or price per unit), full-tank flag (yes/no values chosen by the user), optional notes.
- Header sniffing suggests a mapping; the user can change every column. Decimal separator picker (dot / comma). Units and currency come from the existing vehicle mapping and currency step.
- Reuse the existing preview, duplicate skipping (`importKey`), result report with line numbers, and the archived-overflow rule. Imported rows are fill-ups only; no service or expense mapping in this issue.
- Parser is pure Kotlin under `importer/generic/` with synthetic fixtures in `app/src/test/resources/import/`. Do not commit third-party data.
- In-app label stays neutral ("Import from a CSV file"). No competitor names (see `docs/aso/importer-copy.md` and `CopyRulesTest`).
- GA4: reuse the import event with `format` = `generic`.

**Acceptance criteria:** A synthetic file with comma decimals and `dd/MM/yyyy` dates imports with exact counts; re-import adds 0; bad rows are listed with line numbers; nothing crashes on an empty file, a header-only file, or 50,000 rows.

**Tests:** `GenericCsvParserTest` (separators, date formats, quoted fields, BOM, bad rows), `ImportServiceTest` additions for de-dup and cap, ViewModel test for mapping state.

**Do not touch:** the existing four parsers' behaviour, Room, backup/CSV export format, billing.

---

## 6. Brazilian Portuguese (pt-BR) translation (installs)

**Why:** Spec lists pt-BR as the next language. Brazil is a large Play market and home of one of the main competitors' user bases (Drivvo is Brazilian), so the import-from-another-app angle lands there. Today the app ships EN, DE, FR, ES.

**Scope**
- Add `values-pt-rBR/strings.xml` and `values-pt-rBR/strings_pro_auto.xml` (and `strings_delete_data` strings wherever the other languages keep them), covering every string the DE/FR/ES files cover. Keep placeholders, plurals and `%1$s` order identical.
- Register `pt-BR` in `res/xml/locales_config.xml`; the in-app language picker and `LocaleConfigTest` must list it.
- Add a pt-BR variant to `docs/aso/listing-en-US.md`'s sibling folder as `docs/aso/listing-pt-BR.md` (title up to 30 chars, short description up to 80, full description) for the owner to paste in Play Console. Do not paste Play Console content from code.
- Extend `CopyRulesTest` with the Portuguese equivalents of the banned connectivity wording and of "sync / cloud backup / family sharing / multi-device". Keep the patterns as escaped regex, not literal text in docs.
- Region presets and units are unchanged (BR defaults come from the existing locale logic; check `LocaleDefaults` returns km, L, BRL for `pt_BR` and add a test if missing).
- Mark `strings_pro_auto.xml` with the `NEEDS NATIVE REVIEW` comment that `CopyRulesTest` already requires, and flag in the PR body that the translation needs a native-speaker pass before the listing goes live.

**Acceptance criteria:** App runs in pt-BR with no untranslated or truncated text on the Garage, forms, paywall and Settings at 200% font scale; lint reports no `MissingTranslation`.

**Tests:** `LocaleConfigTest`, `CopyRulesTest` for pt-BR, a string-key parity test (every key in `values/strings.xml` exists in pt-BR unless marked `translatable="false"`).

**Do not touch:** Room, backup, billing, `versionCode` / `versionName` (the release bump is a separate issue), workflows.
