package app.gagachat.feature.groups

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gagachat.core.common.network.NetworkMonitor
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.data.repository.AuthRepository
import app.gagachat.core.data.repository.GroupRepository
import app.gagachat.core.model.EventRsvp
import app.gagachat.core.model.GroupEvent
import app.gagachat.core.ui.util.toUserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GroupEventsUiState(
    val isLoading: Boolean = true,
    val events: List<GroupEvent> = emptyList(),
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val noticeMessage: String? = null,
)

/**
 * Group calendar. Events are read through the membership-checked
 * `gaga_group_events` RPC, so the ViewModel never has to decide whether the
 * caller may see a group — the server already did.
 */
@HiltViewModel
class GroupEventsViewModel @Inject constructor(
    private val groupRepository: GroupRepository,
    private val authRepository: AuthRepository,
    private val networkMonitor: NetworkMonitor,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val groupId: String =
        savedStateHandle.get<String>(GroupsRoutes.ARG_GROUP_ID).orEmpty()

    private val _state = MutableStateFlow(GroupEventsUiState())
    val state: StateFlow<GroupEventsUiState> = _state.asStateFlow()

    val currentUserId: String get() = authRepository.sessionFlow.value?.userId.orEmpty()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            if (_state.value.events.isEmpty()) _state.update { it.copy(isLoading = true) }
            when (val result = groupRepository.getEvents(groupId)) {
                is AppResult.Success ->
                    _state.update { it.copy(isLoading = false, events = result.data, errorMessage = null) }
                is AppResult.Failure ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = if (networkMonitor.isCurrentlyOnline()) {
                                result.error.toUserMessage()
                            } else {
                                "You're offline. Events will load when you reconnect."
                            },
                        )
                    }
                AppResult.Loading -> _state.update { it.copy(isLoading = false, errorMessage = "Events are still loading. Please retry.") }
            }
        }
    }

    fun createEvent(
        title: String,
        startsAt: Long,
        endsAt: Long?,
        description: String?,
        location: String?,
        onCreated: () -> Unit,
    ) {
        val trimmed = title.trim()
        if (trimmed.isBlank()) {
            _state.update { it.copy(errorMessage = "Give the event a title.") }
            return
        }
        if (endsAt != null && endsAt < startsAt) {
            _state.update { it.copy(errorMessage = "The event can't end before it starts.") }
            return
        }
        if (_state.value.isSaving) return
        _state.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            when (
                val result = groupRepository.createEvent(
                    groupId = groupId,
                    title = trimmed,
                    startsAt = startsAt,
                    endsAt = endsAt,
                    description = description,
                    location = location,
                )
            ) {
                is AppResult.Success -> {
                    _state.update {
                        it.copy(
                            isSaving = false,
                            events = (it.events + result.data).sortedBy { event -> event.startsAt },
                            noticeMessage = "Event added",
                        )
                    }
                    onCreated()
                }
                is AppResult.Failure ->
                    _state.update { it.copy(isSaving = false, errorMessage = result.error.toUserMessage()) }
                AppResult.Loading -> _state.update { it.copy(isSaving = false, errorMessage = "The event action could not be confirmed. Refresh before retrying.") }
            }
        }
    }

    fun rsvp(eventId: String, rsvp: EventRsvp) {
        if (_state.value.isSaving) return
        _state.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = groupRepository.rsvpEvent(eventId, rsvp)) {
                is AppResult.Success -> _state.update { current ->
                    current.copy(
                        isSaving = false,
                        events = current.events.map { event ->
                            if (event.id == eventId) event.copy(rsvps = result.data) else event
                        },
                        noticeMessage = "Your RSVP was saved",
                    )
                }
                is AppResult.Failure ->
                    _state.update { it.copy(isSaving = false, errorMessage = result.error.toUserMessage()) }
                AppResult.Loading -> _state.update { it.copy(isSaving = false, errorMessage = "The event action could not be confirmed. Refresh before retrying.") }
            }
        }
    }

    fun deleteEvent(eventId: String) {
        if (_state.value.isSaving) return
        _state.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = groupRepository.deleteEvent(eventId)) {
                is AppResult.Success -> _state.update { current ->
                    current.copy(
                        isSaving = false,
                        events = if (result.data) current.events.filterNot { it.id == eventId } else current.events,
                        noticeMessage = if (result.data) "Event deleted" else null,
                        errorMessage = if (result.data) null else "That event no longer exists.",
                    )
                }
                is AppResult.Failure ->
                    _state.update { it.copy(isSaving = false, errorMessage = result.error.toUserMessage()) }
                AppResult.Loading -> _state.update { it.copy(isSaving = false, errorMessage = "The event action could not be confirmed. Refresh before retrying.") }
            }
        }
    }

    fun clearMessages() = _state.update { it.copy(errorMessage = null, noticeMessage = null) }
}
