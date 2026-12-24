package app.gagachat.feature.calls.call

import app.gagachat.core.data.preferences.ExpandedSettingsPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Typed read-side of the calling preferences declared in
 * `CallsSettingsScreen` (Settings Center → Calls).
 *
 * The Settings Center stores every control in [ExpandedSettingsPreferences]
 * under a generic `calls.*` key. Before this class existed those keys were
 * written but never read, so toggling "Default speaker" or "Network quality
 * warnings" changed nothing. Each property here maps one stored key to the
 * behaviour the call surface actually implements, with the same default the
 * settings row shows so the two can never disagree.
 */
@Singleton
class CallPreferences @Inject constructor(
    private val store: ExpandedSettingsPreferences,
) {

    /** "Earpiece" | "Speaker" | "Bluetooth" — where new calls start playing. */
    val defaultSpeaker: Flow<String> =
        store.choices.map { it[KEY_DEFAULT_SPEAKER] ?: DEFAULT_SPEAKER }

    /** "Automatic" | "Ask each call" | "Phone only" — Bluetooth routing policy. */
    val bluetoothBehaviour: Flow<String> =
        store.choices.map { values ->
            when (values[KEY_BLUETOOTH]) {
                null, BLUETOOTH_PREFER -> BLUETOOTH_AUTOMATIC // Migrate the retired preference safely.
                else -> values.getValue(KEY_BLUETOOTH)
            }
        }

    /** "Allow" | "Silence" | "Block" — what happens to calls from strangers. */
    val unknownCallers: Flow<String> =
        store.choices.map { it[KEY_UNKNOWN_CALLERS] ?: UNKNOWN_SILENCE }

    /** When false a second incoming call is rejected as busy instead of queued. */
    val callWaitingEnabled: Flow<Boolean> =
        store.toggles.map { it[KEY_CALL_WAITING] ?: true }

    /** When false the in-call connection-quality pill stays hidden. */
    val qualityWarningsEnabled: Flow<Boolean> =
        store.toggles.map { it[KEY_QUALITY_WARNINGS] ?: true }

    /** Mirror the local self-view by default (front camera only). */
    val mirrorSelfView: Flow<Boolean> =
        store.toggles.map { it[KEY_MIRROR_SELF_VIEW] ?: true }

    /**
     * Low-data mode: publish a low-resolution camera layer and prefer audio
     * only when the network is already poor.
     */
    val lowDataMode: Flow<Boolean> =
        store.toggles.map { it[KEY_LOW_DATA] ?: false }

    /** "Off" | "Standard" | "Aggressive" — how hard to suppress background noise. */
    val noiseCancellation: Flow<String> =
        store.choices.map { it[KEY_NOISE_CANCELLATION] ?: NOISE_STANDARD }

    /** True when the user asked for the loudspeaker as the default route. */
    fun speakerDefaultIsSpeaker(value: String): Boolean = value == SPEAKER

    companion object {
        const val KEY_UNKNOWN_CALLERS = "calls.unknownCallers"
        const val KEY_CALL_WAITING = "calls.callWaiting"
        const val KEY_MISSED_FOLLOW_UP = "calls.missedFollowUp"
        const val KEY_QUALITY_WARNINGS = "calls.qualityWarnings"
        const val KEY_BLUETOOTH = "calls.bluetooth"
        const val KEY_DEFAULT_SPEAKER = "calls.speakerDefault"
        const val KEY_MIRROR_SELF_VIEW = "calls.mirrorSelfView"
        const val KEY_LOW_DATA = "calls.lowDataMode"
        const val KEY_NOISE_CANCELLATION = "calls.noiseCancellation"

        const val AUTOMATIC = "Automatic"
        const val EARPIECE = "Earpiece"
        const val SPEAKER = "Speaker"
        const val BLUETOOTH = "Bluetooth"
        const val DEFAULT_SPEAKER = AUTOMATIC

        const val BLUETOOTH_AUTOMATIC = "Automatic"
        const val BLUETOOTH_PREFER = "Prefer Bluetooth" // Legacy value; read as Automatic.
        const val BLUETOOTH_ASK = "Ask each call"
        const val BLUETOOTH_PHONE_ONLY = "Phone only"

        const val UNKNOWN_ALLOW = "Allow"
        const val UNKNOWN_SILENCE = "Silence"
        const val UNKNOWN_BLOCK = "Block"

        const val NOISE_OFF = "Off"
        const val NOISE_STANDARD = "Standard"
        const val NOISE_AGGRESSIVE = "Aggressive"
    }
}
