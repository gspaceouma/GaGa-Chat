package app.gagachat.feature.calls.call

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import org.json.JSONArray
import org.json.JSONObject

/**
 * A call the user has scheduled for later.
 *
 * Scheduled calls are deliberately device-local: GaGa has no server-side
 * "scheduled call" table, so rather than inventing one the app keeps the plan on
 * the phone and hands it to the two places that can actually deliver it — the
 * device calendar and the system share sheet (which carries a deep link back
 * into the conversation). That keeps the feature honest: nothing claims to be
 * synced that is not.
 */
data class ScheduledCall(
    val id: String,
    val conversationId: String,
    val peerName: String,
    val isVideo: Boolean,
    val startAtMillis: Long,
    val durationMinutes: Int,
) {
    /** Deep link that opens the conversation and offers the call. */
    fun meetingLink(): String {
        val kind = if (isVideo) "video" else "audio"
        // Firebase Hosting default domain is the only canonical origin; the
        // former custom domain has been removed from the product.
        return "https://gagachat.app/chat/$conversationId?call=$kind&at=$startAtMillis"
    }

    fun endAtMillis(): Long = startAtMillis + durationMinutes * 60_000L
}

/**
 * Tiny JSON-backed store for [ScheduledCall]s.
 *
 * SharedPreferences is the right size for this: a handful of rows, read once
 * when the Calls tab opens. Using the database would mean a schema migration
 * for data that is intentionally not synced.
 */
class ScheduledCallStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun all(): List<ScheduledCall> {
        val raw = prefs.getString(KEY_CALLS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        ScheduledCall(
                            id = obj.getString("id"),
                            conversationId = obj.getString("conversationId"),
                            peerName = obj.optString("peerName"),
                            isVideo = obj.optBoolean("isVideo", true),
                            startAtMillis = obj.getLong("startAt"),
                            durationMinutes = obj.optInt("duration", 30),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun upcoming(now: Long = System.currentTimeMillis()): List<ScheduledCall> =
        all().filter { it.endAtMillis() > now }.sortedBy { it.startAtMillis }

    fun add(call: ScheduledCall): List<ScheduledCall> {
        val merged = (all().filterNot { it.id == call.id } + call)
            .sortedBy { it.startAtMillis }
        persist(merged)
        return merged
    }

    fun remove(id: String): List<ScheduledCall> {
        val remaining = all().filterNot { it.id == id }
        persist(remaining)
        return remaining
    }

    private fun persist(calls: List<ScheduledCall>) {
        val array = JSONArray()
        calls.forEach { call ->
            array.put(
                JSONObject().apply {
                    put("id", call.id)
                    put("conversationId", call.conversationId)
                    put("peerName", call.peerName)
                    put("isVideo", call.isVideo)
                    put("startAt", call.startAtMillis)
                    put("duration", call.durationMinutes)
                },
            )
        }
        prefs.edit().putString(KEY_CALLS, array.toString()).apply()
    }

    private companion object {
        const val PREFS_NAME = "gaga_scheduled_calls"
        const val KEY_CALLS = "calls"
    }
}

/** Builds the platform intents used to deliver a scheduled call. */
object CallScheduling {

    /**
     * Calendar insert intent. Opens the user's default calendar app with the
     * event pre-filled, so the reminder lives wherever their other events do.
     */
    fun calendarIntent(call: ScheduledCall): Intent =
        Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title(call))
            .putExtra(CalendarContract.Events.DESCRIPTION, description(call))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, call.startAtMillis)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, call.endAtMillis())
            .putExtra(CalendarContract.Events.EVENT_LOCATION, "GaGa")
            .putExtra(CalendarContract.Reminders.MINUTES, 10)
            .putExtra(CalendarContract.Reminders.EVENT_ID, 0)

    /** Share-sheet intent carrying the meeting link. */
    fun shareIntent(call: ScheduledCall): Intent {
        val text = buildString {
            append(title(call))
            append('\n')
            append(description(call))
            append('\n')
            append(call.meetingLink())
        }
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title(call))
            putExtra(Intent.EXTRA_TEXT, text)
        }
    }

    fun title(call: ScheduledCall): String {
        val kind = if (call.isVideo) "Video call" else "Voice call"
        val who = call.peerName.takeIf { it.isNotBlank() }
        return if (who == null) "GaGa $kind" else "GaGa $kind with $who"
    }

    fun description(call: ScheduledCall): String =
        "Join on GaGa. Open the link to start or join the call."
}
