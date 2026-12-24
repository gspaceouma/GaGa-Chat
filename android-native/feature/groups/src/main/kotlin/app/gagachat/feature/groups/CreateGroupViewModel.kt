package app.gagachat.feature.groups

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.data.repository.FriendsRepository
import app.gagachat.core.data.repository.GroupRepository
import app.gagachat.core.model.CircleType
import app.gagachat.core.model.GroupDraftRules
import app.gagachat.core.model.Friend
import app.gagachat.core.ui.util.toUserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CreateGroupUiState(
    val name: String = "",
    val description: String = "",
    val circleType: CircleType = CircleType.GENERAL,
    val friends: List<Friend> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val isCreating: Boolean = false,
    val isLoadingFriends: Boolean = true,
    val friendsError: String? = null,
    val error: String? = null,
)

@HiltViewModel
class CreateGroupViewModel @Inject constructor(
    private val groupRepository: GroupRepository,
    private val friendsRepository: FriendsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(CreateGroupUiState())
    val state: StateFlow<CreateGroupUiState> = _state.asStateFlow()

    init {
        refreshFriends()
        viewModelScope.launch {
            friendsRepository.friends.collect { friends ->
                _state.update { it.copy(friends = friends) }
            }
        }
    }

    fun refreshFriends() {
        if (_state.value.isCreating) return
        _state.update { it.copy(isLoadingFriends = true, friendsError = null) }
        viewModelScope.launch {
            try {
                when (val result = friendsRepository.refresh()) {
                    is AppResult.Success -> _state.update {
                        it.copy(isLoadingFriends = false, friendsError = null)
                    }
                    is AppResult.Failure -> _state.update {
                        it.copy(isLoadingFriends = false, friendsError = result.error.toUserMessage())
                    }
                    AppResult.Loading -> _state.update {
                        it.copy(
                            isLoadingFriends = false,
                            friendsError = "Friends are still loading. Please retry.",
                        )
                    }
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                _state.update {
                    it.copy(
                        isLoadingFriends = false,
                        friendsError = "Could not load friends. Check your connection and retry.",
                    )
                }
            }
        }
    }

    fun onNameChange(value: String) = _state.update { if (it.isCreating) it else it.copy(name = value.take(GroupDraftRules.MAX_NAME), error = null) }
    fun onDescriptionChange(value: String) = _state.update { if (it.isCreating) it else it.copy(description = value.take(GroupDraftRules.MAX_DESCRIPTION), error = null) }
    fun onCircleTypeChange(value: CircleType) = _state.update { if (it.isCreating) it else it.copy(circleType = value, error = null) }

    fun toggleMember(userId: String) = _state.update {
        if (it.isCreating || it.friends.none { friend -> friend.user.id == userId }) return@update it
        if (userId !in it.selectedIds && it.selectedIds.size >= GroupDraftRules.MAX_INVITEES)
            return@update it.copy(error = "Choose up to ${GroupDraftRules.MAX_INVITEES} people")
        val next = if (it.selectedIds.contains(userId)) it.selectedIds - userId else it.selectedIds + userId
        it.copy(selectedIds = next)
    }

    fun create(onCreated: (String) -> Unit) {
        val snapshot = _state.value
        if (snapshot.isCreating) return
        val validationError = GroupDraftRules.error(snapshot.name, snapshot.description, snapshot.selectedIds.size)
        if (validationError != null) {
            _state.update { it.copy(error = validationError) }
            return
        }
        _state.update { it.copy(isCreating = true, error = null) }
        viewModelScope.launch {
            try {
                when (val result = groupRepository.createGroup(
                    name = snapshot.name,
                    description = snapshot.description.ifBlank { null },
                    memberIds = snapshot.selectedIds.toList(),
                    circleType = snapshot.circleType,
                )) {
                    is AppResult.Success -> {
                        _state.update { it.copy(isCreating = false) }
                        onCreated(result.data.id)
                    }
                    is AppResult.Failure -> _state.update {
                        it.copy(isCreating = false, error = result.error.toUserMessage())
                    }
                    AppResult.Loading -> _state.update {
                        it.copy(isCreating = false, error = "Group creation did not complete. Please retry.")
                    }
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                _state.update {
                    it.copy(isCreating = false, error = "Could not create the group. Check your connection and retry.")
                }
            }
        }
    }
}
