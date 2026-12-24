# Next 6 build issues (batch b)

Written 24 Dec 2026 against `main` @ `2311239` (after PR #95). Each item is one issue, one branch `issue-<n>`, one PR to `main`. Do them in any order; none depends on another.

## Duplicate check (24 Dec 2026)
- Previous backlog `docs/backlog/next-6.md` is fully built: #84 edit service/expense, #85 backup nudge, #86 Crashlytics breadcrumbs, #87 launcher shortcuts, #88 generic CSV import, #89 pt-BR. None is repeated here.
- Checked `git log` on `main` (the last ~100 commits, down to V2) for shipped work: Pro prompts, paywall PDF lead, custom categories, history delete, fill-up/charge edit, keyboard support, settings defaults, per-app language, notification-blocked banner, restore failure messages, in-app review, golden screenshots, backup nudge, shortcuts, generic CSV, pt-BR. No commit matches any item below.
- Checked the source for each idea before writing it: no reminder notification actions or snooze, no History search or filter, no app widget (no Glance / `AppWidget`), no Italian resources (`values`, `-de`, `-es`, `-fr`, `-pt-rBR` only), no annual summary. Reports already has a Pro vehicle comparison, so that is not proposed.
- The GitHub issue and PR lists could not be queried from the build agent (the `gh` command is not permitted there). **Before starting an item, the implementer searches open and closed issues for the item title and stops with a comment on the issue if it already exists.**

Picked for installs, retention, crash safety and Pro conversion, with no backend cost.

## Rules for every issue below
- Follow `CLAUDE.md` and the studio rules in `docs/README.md`. Run `./gradlew assembleDebug testDebugUnitTest lint` and paste the summary in the PR body.
- **Do not touch:** the Room schema (`AppDatabase` stays at version 1: no new entity, column or migration), the `.wheelfile` backup format and CSV export columns, billing code and product IDs, `versionCode` / `versionName`, `.github/workflows`, secrets, `google-services.json`, signing config, the `AD_ID` permission, GA4 and Crashlytics wiring.
- New user-visible strings go in `values/strings.xml` and every shipped translation (DE, FR, ES, pt-BR). `CopyRulesTest` must pass (banned wording applies to all languages).
- No new permissions unless the item says so. No new network use. No free text in analytics params (enums and counts only).
- Free tier limits and ad rules do not change. Never show an ad on a form, import, export or backup screen.

---

## 1. Reminder notification actions: Snooze and Mark done (retention)

**Problem:** A due reminder notification can only be tapped. To dismiss "Oil change due" for a week or to say "done" the user must open the app, find the reminder and edit it. Most people swipe the notification away instead, and the reminder is forgotten or fires again with no way to defer it. Reminders are the main reason people come back, so this loop should take one tap.

**Exact behaviour**
- Reminder notifications (date, odometer and document-expiry alerts posted by the existing reminder worker) get two actions: **Snooze** (1 day by default; choose 1 day, 3 days or 1 week in Settings > Reminders) and **Mark done**.
- Snooze re-notifies at the next daily worker run on or after the snooze end. Store the snooze end in DataStore keyed by reminder id (not in Room). A snoozed reminder is not re-posted by the worker before then, and shows a "Snoozed until <date>" line in the Reminders list.
- Mark done runs the same code path as the in-app "done" action (including creating the repeat occurrence for repeating reminders). It cancels the notification.
- Actions are handled by a `BroadcastReceiver` (not exported) with `PendingIntent.FLAG_IMMUTABLE`, and the work runs off the main thread. Tapping the body of the notification still opens the app as today.
- Document-expiry notifications get Snooze only (done is not a document concept).
- Deleting a reminder or all data clears its snooze keys.
- GA4: `reminder_action` with param `action` = `snooze` or `done`.

**Acceptance criteria**
- Snooze on a due reminder removes the notification, and the worker does not post it again until the snooze ends; it posts it then.
- Mark done on a repeating reminder creates the next occurrence exactly once, even if the action is tapped twice.
- Works with notifications from before the update (no crash on a missing extra).

**Tests:** a pure `SnoozePolicy` test with an injectable clock (boundaries, multiple reminders), `ReminderSchedulerTest` additions for skip-while-snoozed, a Robolectric receiver test for both actions and a double tap, `DataWiperTest` for the new keys, a manifest test that the receiver is not exported.

**Do not touch:** Room entities and DAO signatures (use the existing update queries), backup/CSV, billing, the permission set (`ManifestPermissionsTest` stays green), ad policy.

---

## 2. History search and filter (retention)

**Problem:** History is a single list of every fill-up, charge, service and expense. After a year of use, finding "the tyre change" or last winter's fills means scrolling. Users who cannot find old records stop trusting the log as a place to keep them.

**Exact behaviour**
- On the vehicle History tab add a filter row: chips **All / Fuel or charge / Service / Expense**, and a search icon that opens a search field.
- Search matches (case-insensitive, trimmed) the note, service items or category label, workshop and the custom category name. It runs on the rows already loaded, in memory. No new query.
- The filter and the search text are kept across rotation and tab switches within the vehicle screen, and cleared when the user leaves the vehicle.
- Empty result shows "No matching entries" with a **Clear filters** button. The existing empty state for a vehicle with no entries is unchanged.
- Totals and economy cards do not change with the filter; it only narrows the list. Editing and deleting from a filtered list work as before.
- No Pro gate and no ad on this screen change. No search text in analytics. GA4: `history_filter` with param `kind` = `fuel`, `service`, `expense` or `search`.

**Acceptance criteria**
- With 200 rows, typing filters without visible lag (filtering is done off the main thread or is O(n) on a `StateFlow` combine).
- Date grouping and ordering are identical to the unfiltered list, minus hidden rows.
- Entering a search then deleting a row removes it from the visible list.

**Tests:** `HistoryFilterTest` (pure Kotlin: each chip, search over each field, accents and case, empty query, no match), `VehicleDetailViewModelTest` for state retention, a UI test for the empty-result state and Clear filters.

**Do not touch:** `HistoryBuilder` output order and row ids, Room, backup/CSV, billing.

---

## 3. Offer a backup before Delete all data and before Restore (crash safety)

**Problem:** Delete all data and Restore both replace everything on the device and cannot be undone. A user who taps Delete all data by mistake, or restores an older `.wheelfile` over newer entries, loses data. The backup nudge (#85) reminds users, but the two destructive moments are where a backup matters most.

**Exact behaviour**
- Delete all data: the confirmation dialog gets a line "Back up first? A .wheelfile keeps your logs." with two buttons, **Back up first** and **Delete without backup** (the destructive style stays on the second). **Back up first** starts the existing backup export; the Delete confirmation reappears only after the export completes successfully, with the text unchanged and the line replaced by "Backup saved." If the export is cancelled or fails, return to the dialog and delete nothing.
- Restore: before replacing data, if `last_backup_at` is missing or older than the newest saved entry's `updatedAt`, show "Your current logs aren't in a backup. Back up now before restoring?" with **Back up now** and **Restore anyway**. If the device has no entries, skip this step.
- Reuse the existing export flow and `last_backup_at` update from #85. Do not change `BackupManager` output.
- GA4: `destructive_backup_prompt` with params `flow` = `wipe` or `restore`, `choice` = `backup` or `skip`.

**Acceptance criteria**
- Wipe is impossible without a second explicit confirmation, and an export failure never leads to a wipe.
- Restore with no entries behaves exactly as today.
- Both dialogs work at 200% font scale and in all shipped languages.

**Tests:** a pure `BackupBeforeDestructivePolicy` test with an injectable clock (never backed up, backed up before the newest edit, backed up after it, empty device), `DataTransferViewModel` tests for cancel and failure paths, a Settings UI test for the new wipe dialog.

**Do not touch:** the `.wheelfile` format, `DataWiper` behaviour after confirmation, restore safety checks (#54), billing, ads.

---

## 4. Home-screen widget: next reminder and quick add (retention)

**Problem:** The core loop is logging at the pump and acting on due dates. Shortcuts (#87) need a long-press. A small widget keeps the next due item on the home screen and gives a one-tap path to add a fill-up. The spec lists widgets as a v1.1 item, and a widget is a daily reminder that the app exists.

**Exact behaviour**
- One resizable widget (min 2x1, default 3x1) built with Jetpack Glance. It shows the most urgent open reminder across non-archived vehicles ("Oil change · Golf · in 12 days", or distance for odometer reminders), or "All caught up" when none, and a **+ Fill-up** (or **+ Charge** for an electric vehicle) button for the most recently used non-archived vehicle.
- Tapping the text opens the Reminders screen. The button reuses the deep link and `ShortcutTargetResolver` from #87. With no vehicles or incomplete onboarding the widget shows "Open Wheelfile to get started" and opens the normal start screen.
- Data is read from the existing repositories in a `GlanceAppWidget` with a small state snapshot refreshed by the daily reminder worker, after a save, and after Delete all data. No new periodic work and no exact alarms.
- Vehicle names do not go to analytics. GA4: `widget_tap` with param `target` = `reminders` or `add`.
- Delete all data leaves the widget in the "get started" state. Light/dark follows the system.

**Acceptance criteria**
- The widget appears in the picker with a preview, shows a correct row, and updates within a day (or immediately after a save).
- An archived or deleted vehicle is never shown or targeted.
- Release build with R8 still assembles; the new dependency is the only addition to the version catalog.

**Tests:** a pure `WidgetStateBuilder` test (no reminders, overdue, odometer, EV vs liquid, archived), a Robolectric deep link test for the button, a manifest test for the receiver and `appwidget-provider` resource, `ManifestPermissionsTest` unchanged.

**Do not touch:** the permission set, Room, billing, ads policy, backup/CSV.

---

## 5. Annual summary in Reports (Pro conversion)

**Problem:** At year end people want to know what the car cost them. Reports shows ranges, but there is no single "your year" view to look at or share, and nothing that shows older years to free users. This is a natural moment to show the value of Pro (all-time history) without blocking anything free.

**Exact behaviour**
- Reports tab gets a **Year summary** card with a year selector. For one vehicle and the chosen calendar year it shows: total spent, split by fuel or charge / service / expense, cost per distance, distance driven, average economy, number of fill-ups and services, and the most expensive single entry (category label only, no note text).
- Free: the current calendar year and the one before it (the existing 12-month free window logic decides; do not widen it). Earlier years show a lock and the existing Pro prompt pattern (`ProGate`), with a sample of the card. Pro: every year that has data.
- Reuse `Reports` and `EconomyEngine` maths; no new formulas. Amounts are in the vehicle's currency and are never converted. Empty year shows "No entries in <year>".
- A **Share** action exports the card as text through the Android share sheet (plain text, no attachments). Free for the years the user can see.
- GA4: `year_summary_view` (param `locked` = true/false), reuse the existing paywall trigger infrastructure with trigger `year_summary_locked` (enum value only; no billing changes).

**Acceptance criteria**
- Totals equal the sum of the vehicle's Reports cost series for the same year.
- Years before the first entry are not offered. Year boundaries use the device time zone and are inclusive.
- Free users see the lock on older years and can still view the current and previous year.

**Tests:** `YearSummaryTest` (boundaries on 1 Jan and 31 Dec, EV, PHEV, no distance, one entry), a view-model test for the free/Pro year list, a UI test for the lock, `CopyRulesTest` still green.

**Do not touch:** `ProPromptPolicy` caps and cadence, product IDs and billing code, free window rules, Room, backup/CSV.

---

## 6. Italian (it) translation (installs)

**Problem:** The app ships EN, DE, FR, ES and pt-BR. Spec §7 lists Italian as the next language. Italy is a large Play market with many cars per household and a strict periodic inspection (revisione), and an Italian listing gives a first-class page for install conversion.

**Exact behaviour**
- Add `values-it/strings.xml`, `values-it/strings_pro_auto.xml` and any other string files the other languages keep (for example the delete-data strings), covering every string the DE/FR/ES/pt-BR files cover. Keep placeholders, plurals and argument order identical.
- Register `it` in `res/xml/locales_config.xml`. The in-app language picker and `LocaleConfigTest` must list it.
- Add `docs/aso/listing-it-IT.md` next to the other listing files (title up to 30 chars, short description up to 80, full description) for the owner to paste in Play Console. Do not paste Play Console content from code.
- Extend `CopyRulesTest` with the Italian equivalents of the banned connectivity wording and of "sync / cloud backup / family sharing / multi-device", as escaped regex patterns, not literal text in docs.
- Check `LocaleDefaults` returns km, L and EUR for `it_IT` and add a test if missing. If the regional document presets have no Italian entry, do not add one in this issue (note it in the PR body instead).
- Mark `strings_pro_auto.xml` with the `NEEDS NATIVE REVIEW` comment that `CopyRulesTest` already requires. Flag in the PR body that a native-speaker pass is needed before the listing goes live.

**Acceptance criteria:** The app runs in Italian with no untranslated or truncated text on Garage, forms, paywall and Settings at 200% font scale; lint reports no `MissingTranslation`.

**Tests:** `LocaleConfigTest`, `CopyRulesTest` for `it`, and the existing string-key parity test extended to `it`.

**Do not touch:** Room, backup, billing, `versionCode` / `versionName` (the release bump is a separate issue), workflows.
