package app.gagachat.feature.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gagachat.core.data.preferences.ExpandedSettingsPreferences
import app.gagachat.core.data.preferences.SettingsCenterPreferences
import app.gagachat.core.data.preferences.SettingsEffects
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/**
 * Snapshot of the Settings Center expansion preferences. Rows read values with
 * [toggle] / [choice] and fall back to the default declared at the call site, so
 * a control always has an explicit default even before the user touches it.
 */
data class SettingsCenterState(
    val toggles: Map<String, Boolean> = emptyMap(),
    val choices: Map<String, String> = emptyMap(),
) {
    fun toggle(key: String, default: Boolean = false): Boolean = toggles[key] ?: default
    fun choice(key: String, default: String): String = choices[key] ?: default
}

/**
 * Backs every Settings Center V2.0 sub-screen (categories 16–30). Persists each
 * control through [ExpandedSettingsPreferences] and exposes a single reactive
 * state so the UI reflects saved values immediately (spec §5 — immediate
 * feedback, persistent preferences).
 */
@HiltViewModel
class SettingsCenterViewModel @Inject constructor(
    private val prefs: ExpandedSettingsPreferences,
    private val facade: SettingsCenterPreferences,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsCenterState())
    val state: StateFlow<SettingsCenterState> = _state.asStateFlow()

    private val _saveError = MutableStateFlow<String?>(null)
    val saveError: StateFlow<String?> = _saveError.asStateFlow()
    private val _saveNotice = MutableStateFlow<String?>(null)
    val saveNotice: StateFlow<String?> = _saveNotice.asStateFlow()

    fun clearSaveError() { _saveError.value = null }
    fun clearSaveNotice() { _saveNotice.value = null }

    init {
        viewModelScope.launch {
            combine(prefs.toggles, prefs.choices) { toggles, choices ->
                SettingsCenterState(toggles = toggles, choices = choices)
            }.collect { _state.value = it }
        }
        // Mirror the authoritative server policy into the local store so the
        // discovery/typing/recommendation rows reflect what the backend is
        // actually enforcing (Master Spec §8 — Backend Enforcement).
        viewModelScope.launch { facade.seedDiscoveryFromServer() }
        // Same treatment for account-wide chat defaults: the server owns the
        // disappearing-message window, so mirror it into the local store.
        viewModelScope.launch { facade.seedChatDefaultsFromServer() }
    }

    /**
     * Persists a toggle. Privacy/discovery controls are routed through the
     * [SettingsCenterPreferences] bridge so the change is written to the
     * server-enforced account policy as well as the local store; every other
     * control is device-only and stays in the expansion store.
     */
    fun setToggle(key: String, value: Boolean) {
        // Defence in depth for Settings Truth: the UI already renders planned
        // controls as "Soon", but a future call site must not be able to persist
        // a value that no production code consumes.
        if (!SettingsEffects.isLive(key)) {
            _saveError.value = "This setting is planned and is not active yet."
            return
        }
        viewModelScope.launch {
            _saveError.value = null
            _saveNotice.value = null
            try {
                when (key) {
                SettingsCenterPreferences.KEY_SEARCHABLE_USERNAME -> facade.setSearchableUsername(value)
                SettingsCenterPreferences.KEY_SEARCHABLE_PHONE -> facade.setSearchablePhone(value)
                SettingsCenterPreferences.KEY_SEARCHABLE_EMAIL -> facade.setSearchableEmail(value)
                SettingsCenterPreferences.KEY_TYPING_INDICATOR -> facade.setTypingIndicator(value)
                SettingsCenterPreferences.KEY_PRIORITY_RECOMMENDATIONS -> facade.setPriorityRecommendations(value)
                SettingsCenterPreferences.KEY_ENTER_TO_SEND -> facade.setEnterToSend(value)
                SettingsCenterPreferences.KEY_LINK_PREVIEWS -> facade.setLinkPreviews(value)
                SettingsCenterPreferences.KEY_SAVE_TO_GALLERY -> facade.setSaveToGallery(value)
                SettingsCenterPreferences.KEY_WIFI_ONLY_UPLOADS -> facade.setWifiOnlyUploads(value)
                SettingsCenterPreferences.KEY_DATA_SAVER -> facade.setDataSaver(value)
                else -> prefs.setToggle(key, value)
                }
                _saveNotice.value = "Setting saved"
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Server-enforced privacy toggles roll back in the facade.
                // Surface a recoverable error rather than crashing this screen.
                _saveError.value = "Could not save this setting. Check your connection and retry."
            }
        }
    }

    fun setChoice(key: String, value: String) {
        if (!SettingsEffects.isLive(key)) {
            _saveError.value = "This setting is planned and is not active yet."
            return
        }
        viewModelScope.launch {
            _saveError.value = null
            _saveNotice.value = null
            try {
                // Backend-enforced controls must go through the facade; writing
                // them to the device store alone would be cosmetic.
                if (key == SettingsCenterPreferences.KEY_DISAPPEARING_DEFAULT) {
                    facade.setDisappearingDefault(value)
                } else {
                    prefs.setChoice(key, value)
                }
                _saveNotice.value = "Setting saved"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _saveError.value = "Could not save this setting. Check your connection and retry."
            }
        }
    }

    /** Resets device-only Settings Center preferences; server-owned privacy/chat defaults are retained. */
    fun resetAll() {
        viewModelScope.launch {
            _saveError.value = null
            _saveNotice.value = null
            try {
                prefs.resetAll()
                _saveNotice.value = "Settings reset to defaults"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _saveError.value = "Could not reset settings. Please retry."
            }
        }
    }

    /** Clears a single stored value only when its setting has a live consumer. */
    fun clearValue(key: String) {
        if (!SettingsEffects.isLive(key)) {
            _saveError.value = "This setting is planned and is not active yet."
            return
        }
        viewModelScope.launch {
            _saveError.value = null
            _saveNotice.value = null
            try {
                prefs.setChoice(key, "")
                _saveNotice.value = "Setting cleared"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _saveError.value = "Could not clear this setting. Please retry."
            }
        }
    }
}
