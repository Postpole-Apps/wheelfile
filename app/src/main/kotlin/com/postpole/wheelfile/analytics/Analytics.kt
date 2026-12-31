package com.postpole.wheelfile.analytics

import com.postpole.wheelfile.ads.ProPromptDismissMethod
import com.postpole.wheelfile.ads.ProPromptSurface
import com.postpole.wheelfile.ads.ProPromptTrigger

/** Event and parameter names. Values mirror Firebase's standard names where one exists. */
object AnalyticsEvents {
    const val APP_OPEN = "app_open"
    const val FIRST_LAUNCH = "first_launch"
    const val SCREEN_VIEW = "screen_view"
    const val PRO_SCREEN_VIEW = "pro_screen_view"
    const val PURCHASE_STARTED = "purchase_started"
    const val PURCHASE = "purchase"
    const val PURCHASE_RESTORED = "purchase_restored"
    const val REMOVE_ADS_PAYWALL_VIEW = "remove_ads_paywall_view"
    const val REMOVE_ADS_PURCHASE_START = "remove_ads_purchase_start"
    const val REMOVE_ADS_PURCHASE_SUCCESS = "remove_ads_purchase_success"
    const val REMOVE_ADS_PURCHASE_FAIL = "remove_ads_purchase_fail"
    const val BACKUP_EXPORTED = "backup_exported"
    const val BACKUP_IMPORTED = "backup_imported"
    const val BACKUP_RESTORE_FAILED = "backup_restore_failed"
    const val RESTORE_PREVIEW = "restore_preview"
    const val VEHICLE_ADDED = "vehicle_added"
    const val ONBOARDING_COMPLETE = "onboarding_complete"
    const val FILLUP_SAVED = "fillup_saved"
    const val CHARGE_SAVED = "charge_saved"
    const val SERVICE_SAVED = "service_saved"
    const val EXPENSE_SAVED = "expense_saved"
    const val REMINDER_CREATED = "reminder_created"
    const val DOCUMENT_SAVED = "document_saved"
    const val PRESETS_ADDED = "presets_added"
    const val ATTACHMENT_CAP_REACHED = "attachment_cap_reached"

    /** An attachment file was missing, empty or unreadable. Param: `where` (`entry`, `document` or `pdf`). Never an id or file name. */
    const val ATTACHMENT_MISSING = "attachment_missing"
    const val PRO_PROMPT_SHOWN = "pro_prompt_shown"
    const val PRO_PROMPT_DISMISSED = "pro_prompt_dismissed"
    const val PRO_PROMPT_CTA_TAP = "pro_prompt_cta_tap"
    const val REVIEW_PROMPT_REQUESTED = "review_prompt_requested"
    const val ENTRY_DELETED = "entry_deleted"
    const val ENTRY_EDITED = "entry_edited"

    /** A History chip or the search was used. Param: `kind` (`fuel`, `service`, `expense` or `search`). Never the search text. */
    const val HISTORY_FILTER = "history_filter"

    /** The Reports year summary was shown for a year. Param: `locked` (true or false). Never the year or any amount. */
    const val YEAR_SUMMARY_VIEW = "year_summary_view"
    const val REMINDER_NOTIFICATIONS_BLOCKED_SHOWN = "reminder_notifications_blocked_shown"
    const val REMINDER_NOTIFICATION_SETTINGS_OPENED = "reminder_notification_settings_opened"

    /** After Mark done on a vehicle reminder. Param: `action` = `shown` or `opened`. Never the title. */
    const val REMINDER_LOG_SERVICE = "reminder_log_service"
    const val BACKUP_NUDGE_SHOWN ="backup_nudge_shown"
    const val BACKUP_NUDGE_TAP = "backup_nudge_tap"

    /** The backup offer before Delete all data or Restore. Params: `flow` (`wipe`/`restore`), `choice` (`backup`/`skip`). */
    const val DESTRUCTIVE_BACKUP_PROMPT = "destructive_backup_prompt"
    const val CUSTOM_CATEGORY_CREATED = "custom_category_created"
    const val SHORTCUT_OPENED = "shortcut_opened"

    /** A reminder notification action was tapped. Param: `action` (`snooze` or `done`). */
    const val REMINDER_ACTION = "reminder_action"

    /** A home-screen widget tap reached the app. Param: `target` (`reminders` or `add`). Never a vehicle name. */
    const val WIDGET_TAP = "widget_tap"

    /** The starter reminders offer was answered. Params: `count` (0 to 5), `action` (`added` or `dismissed`). */
    const val STARTER_REMINDERS = "starter_reminders"

    /** The daily notification time was changed. Param: `bucket` (`morning`, `midday` or `evening`). Never the exact time. */
    const val REMINDER_TIME_CHANGED = "reminder_time_changed"

    /** The Settings "Share Wheelfile" row was tapped. No params. */
    const val APP_SHARE_TAPPED = "app_share_tapped"

    /** A history-file import finished. Param: `format` (`fuelio`, `drivvo`, `acar`, `simply_auto` or `generic`). */
    const val IMPORT_COMPLETED = "import_completed"

    /** An unreadable settings file was replaced by defaults. No params. */
    const val SETTINGS_STORE_RESET = "settings_store_reset"

    /** An OutOfMemoryError was caught at the edge of a user action and the app carried on. Param: `where` (`import`, `attachment` or `pdf`). */
    const val LOW_MEMORY_RECOVERED = "low_memory_recovered"
}

object AnalyticsParams {
    const val SCREEN_NAME = "screen_name"
    const val VALUE = "value"
    const val CURRENCY = "currency"
    const val ITEM_ID = "item_id"

    /** Which entry point opened the paywall (an enum value such as `pdf_report`). */
    const val TRIGGER = "trigger"
    const val ITEM_COUNT = "item_count"
    const val FORMAT = "format"
    const val POWERTRAIN = "powertrain"
    const val UNIT_SYSTEM = "unit_system"

    /** `sheet` or `card` (automatic Pro prompts). */
    const val SURFACE = "surface"

    /** `close`, `not_now` or `swipe` (automatic Pro prompts). */
    const val METHOD = "method"

    /** `fill_up`, `charge`, `service` or `expense` (`entry_deleted`); `backup` or `dismiss` (`backup_nudge_tap`); `fillup` or `charge` (`shortcut_opened`). */
    const val KIND = "kind"

    /** Number of reminders added (`starter_reminders`, 0 to 5). */
    const val COUNT = "count"

    /** `snooze` or `done` (`reminder_action`); `added` or `dismissed` (`starter_reminders`). */
    const val ACTION = "action"

    /** `true` or `false` (`year_summary_view`). */
    const val LOCKED = "locked"

    /** `reminders` or `add` (`widget_tap`). */
    const val TARGET = "target"

    /** `wipe` or `restore` (`destructive_backup_prompt`). */
    const val FLOW = "flow"

    /** `backup` or `skip` (`destructive_backup_prompt`). */
    const val CHOICE = "choice"

    /** `invalid`, `newer`, `too_large` or `no_space` (`backup_restore_failed`). */
    const val REASON = "reason"

    /** `confirmed`, `cancelled` or `invalid` (`restore_preview`). */
    const val OUTCOME = "outcome"

    /** `morning`, `midday` or `evening` (`reminder_time_changed`). */
    const val BUCKET = "bucket"

    /** `entry`, `document` or `pdf` (`attachment_missing`); `import`, `attachment` or `pdf` (`low_memory_recovered`). */
    const val WHERE = "where"

    /** `true` when the backup is older than the data on the device (`restore_preview`). */
    const val OLDER = "older"
}

/**
 * Automatic Pro prompt events (spec v0.2.2 §5.4a). The only inputs are enums, so no free text, count, ID or user
 * data can reach the event.
 */
fun Analytics.logProPromptShown(trigger: ProPromptTrigger, surface: ProPromptSurface) =
    logEvent(AnalyticsEvents.PRO_PROMPT_SHOWN, proPromptParams(trigger, surface))

fun Analytics.logProPromptDismissed(
    trigger: ProPromptTrigger,
    surface: ProPromptSurface,
    method: ProPromptDismissMethod,
) = logEvent(
    AnalyticsEvents.PRO_PROMPT_DISMISSED,
    proPromptParams(trigger, surface) + (AnalyticsParams.METHOD to method.id),
)

fun Analytics.logProPromptCtaTap(trigger: ProPromptTrigger, surface: ProPromptSurface) =
    logEvent(AnalyticsEvents.PRO_PROMPT_CTA_TAP, proPromptParams(trigger, surface))

private fun proPromptParams(trigger: ProPromptTrigger, surface: ProPromptSurface): Map<String, Any> =
    mapOf(AnalyticsParams.TRIGGER to trigger.id, AnalyticsParams.SURFACE to surface.id)

/**
 * App-facing analytics + crash reporting seam. Backed by Firebase when the app has a
 * google-services.json, otherwise [NoOpAnalytics]. Never put personal data in params.
 */
interface Analytics {
    /** Values may be String, Long, Int, Double or Boolean. */
    fun logEvent(name: String, params: Map<String, Any> = emptyMap())

    fun setUserProperty(name: String, value: String?)

    fun logScreenView(screenName: String)

    /** Records a handled exception (Crashlytics non-fatal). */
    fun recordNonFatal(throwable: Throwable)
}

/** Used when Firebase isn't configured: every call is safe and does nothing. */
object NoOpAnalytics : Analytics {
    override fun logEvent(name: String, params: Map<String, Any>) = Unit
    override fun setUserProperty(name: String, value: String?) = Unit
    override fun logScreenView(screenName: String) = Unit
    override fun recordNonFatal(throwable: Throwable) = Unit
}
