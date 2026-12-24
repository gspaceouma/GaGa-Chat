package app.gagachat.feature.groups

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gagachat.core.common.di.DispatcherProvider
import app.gagachat.core.common.network.NetworkMonitor
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.data.repository.AuthRepository
import app.gagachat.core.data.repository.FriendsRepository
import app.gagachat.core.data.repository.ConversationRepository
import app.gagachat.core.data.repository.GroupRepository
import app.gagachat.core.model.CircleType
import app.gagachat.core.model.Friend
import app.gagachat.core.model.Group
import app.gagachat.core.model.accessFor
import app.gagachat.core.model.canRemoveMember
import app.gagachat.core.network.storage.SupabaseStorageApi
import app.gagachat.core.ui.state.ScreenState
import app.gagachat.core.ui.state.dataOrNull
import app.gagachat.core.ui.util.toScreenStateError
import app.gagachat.core.ui.util.toUserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Transient state for group mutations (add/remove/leave/delete/edit). */
data class GroupActionState(
    val isBusy: Boolean = false,
    val isUploadingAvatar: Boolean = false,
    val errorMessage: String? = null,
    val noticeMessage: String? = null,
)

/** Group detail: members, add/remove, leave/delete/edit (Master Spec §C). */
@HiltViewModel
class GroupInfoViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val groupRepository: GroupRepository,
    private val conversationRepository: ConversationRepository,
    private val networkMonitor: NetworkMonitor,
    private val friendsRepository: FriendsRepository,
    private val authRepository: AuthRepository,
    private val storageApi: SupabaseStorageApi,
    private val dispatchers: DispatcherProvider,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val groupId: String = savedStateHandle.get<String>(GroupsRoutes.ARG_GROUP_ID).orEmpty()

    private val _state = MutableStateFlow<ScreenState<Group>>(ScreenState.Initial)
    val state: StateFlow<ScreenState<Group>> = _state.asStateFlow()

    private val _friends = MutableStateFlow<List<Friend>>(emptyList())
    val friends: StateFlow<List<Friend>> = _friends.asStateFlow()

    private val _action = MutableStateFlow(GroupActionState())
    val action: StateFlow<GroupActionState> = _action.asStateFlow()

    val currentUserId: String get() = authRepository.sessionFlow.value?.userId.orEmpty()

    val conversation = conversationRepository.observeConversation(groupId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setPinned(pinned: Boolean) = saveChatPreference(pinned = pinned)
    fun setMuted(muted: Boolean) = saveChatPreference(muted = muted)

    private fun saveChatPreference(pinned: Boolean? = null, muted: Boolean? = null) {
        if (conversation.value == null ||
            !beginAction(_state.value.dataOrNull()?.accessFor(currentUserId)?.isMember == true)) return
        viewModelScope.launch {
            try {
                pinned?.let { conversationRepository.setPinned(groupId, it) }
                muted?.let { conversationRepository.setMuted(groupId, it) }
                _action.update { it.copy(noticeMessage = "Chat settings saved") }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _action.update { it.copy(errorMessage = "Couldn't save chat settings. Check your connection and retry.") }
            } finally {
                _action.update { it.copy(isBusy = false) }
            }
        }
    }


    init {
        refresh()
        viewModelScope.launch { conversationRepository.syncConversations(forceFull = true) }
        viewModelScope.launch {
            friendsRepository.refresh()
            friendsRepository.friends.collect { _friends.value = it }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            if (_state.value !is ScreenState.Content) _state.value = ScreenState.Loading
            try {
                when (val result = groupRepository.getGroup(groupId)) {
                    is AppResult.Success -> _state.value = ScreenState.Content(result.data)
                    is AppResult.Failure -> _state.value =
                        result.error.toScreenStateError(networkMonitor.isCurrentlyOnline())
                    AppResult.Loading -> showIncompleteGroupRefresh()
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                showIncompleteGroupRefresh()
            }
        }
    }

    private fun showIncompleteGroupRefresh() {
        val current = _state.value
        _state.value = when {
            current is ScreenState.Content -> current.copy(isRefreshing = false, isPartial = true)
            !networkMonitor.isCurrentlyOnline() -> ScreenState.Offline
            else -> ScreenState.Error("Group details could not be loaded. Please retry.")
        }
    }

    private fun beginAction(allowed: Boolean): Boolean {
        if (_action.value.isBusy || _action.value.isUploadingAvatar) return false
        if (!allowed) {
            _action.update { it.copy(errorMessage = "You don't have permission for this group action.") }
            return false
        }
        _action.update { it.copy(isBusy = true, errorMessage = null, noticeMessage = null) }
        return true
    }

    fun addMembers(userIds: List<String>) = viewModelScope.launch {
        if (userIds.isEmpty()) return@launch
        if (!beginAction(_state.value.dataOrNull()?.accessFor(currentUserId)?.canManageMembers == true)) return@launch
        when (val result = groupRepository.addMembers(groupId, userIds)) {
            is AppResult.Success -> {
                _action.update { it.copy(isBusy = false, noticeMessage = "Member added") }
                refresh()
            }
            is AppResult.Failure ->
                _action.update { it.copy(isBusy = false, errorMessage = result.error.toUserMessage()) }
            AppResult.Loading -> _action.update { it.copy(isBusy = false, errorMessage = "The group action did not complete. Please retry.") }
        }
    }

    fun removeMember(userId: String) = viewModelScope.launch {
        if (!beginAction(_state.value.dataOrNull()?.canRemoveMember(currentUserId, userId) == true)) return@launch
        when (val result = groupRepository.removeMember(groupId, userId)) {
            is AppResult.Success -> {
                _action.update { it.copy(isBusy = false, noticeMessage = "Member removed") }
                refresh()
            }
            is AppResult.Failure ->
                _action.update { it.copy(isBusy = false, errorMessage = result.error.toUserMessage()) }
            AppResult.Loading -> _action.update { it.copy(isBusy = false, errorMessage = "The group action did not complete. Please retry.") }
        }
    }

    fun leave(onLeft: () -> Unit) = viewModelScope.launch {
        if (!beginAction(_state.value.dataOrNull()?.accessFor(currentUserId)?.canLeave == true)) return@launch
        when (val result = groupRepository.leaveGroup(groupId)) {
            is AppResult.Success -> {
                _action.update { it.copy(isBusy = false) }
                onLeft()
            }
            is AppResult.Failure ->
                _action.update { it.copy(isBusy = false, errorMessage = result.error.toUserMessage()) }
            AppResult.Loading -> _action.update { it.copy(isBusy = false, errorMessage = "The group action did not complete. Please retry.") }
        }
    }

    fun delete(onDeleted: () -> Unit) = viewModelScope.launch {
        if (!beginAction(_state.value.dataOrNull()?.accessFor(currentUserId)?.canDelete == true)) return@launch
        when (val result = groupRepository.deleteGroup(groupId)) {
            is AppResult.Success -> {
                _action.update { it.copy(isBusy = false) }
                onDeleted()
            }
            is AppResult.Failure ->
                _action.update { it.copy(isBusy = false, errorMessage = result.error.toUserMessage()) }
            AppResult.Loading -> _action.update { it.copy(isBusy = false, errorMessage = "The group action did not complete. Please retry.") }
        }
    }

    /** Saves name/description/avatar/circle-type edits for the group. */
    fun updateGroup(
        name: String,
        description: String?,
        avatar: String?,
        circleType: CircleType? = null,
        onSaved: () -> Unit,
    ) = viewModelScope.launch {
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            _action.update { it.copy(errorMessage = "Group name can't be empty") }
            return@launch
        }
        if (!beginAction(_state.value.dataOrNull()?.accessFor(currentUserId)?.canEdit == true)) return@launch
        when (
            val result = groupRepository.updateGroup(
                groupId = groupId,
                name = trimmed,
                description = description?.trim()?.takeIf { it.isNotBlank() },
                avatar = avatar,
                circleType = circleType,
            )
        ) {
            is AppResult.Success -> {
                _action.update { it.copy(isBusy = false, noticeMessage = "Group updated") }
                refresh()
                onSaved()
            }
            is AppResult.Failure ->
                _action.update { it.copy(isBusy = false, errorMessage = result.error.toUserMessage()) }
            AppResult.Loading -> _action.update { it.copy(isBusy = false, errorMessage = "The group action did not complete. Please retry.") }
        }
    }

    /**
     * Announcements-only mode. The switch is admin-gated in the UI, but the
     * server authorizes independently, so a stale screen cannot grant a member
     * the ability to change it.
     */
    fun setAnnouncements(enabled: Boolean) {
        if (!beginAction(_state.value.dataOrNull()?.accessFor(currentUserId)?.canManageMembers == true)) return
        viewModelScope.launch {
            when (val result = groupRepository.setAnnouncements(groupId, enabled)) {
                is AppResult.Success -> {
                    _action.update {
                        it.copy(
                            isBusy = false,
                            noticeMessage = if (result.data) {
                                "Only admins can post in this group now"
                            } else {
                                "Everyone can post in this group again"
                            },
                        )
                    }
                    refresh()
                }
                is AppResult.Failure ->
                    _action.update { it.copy(isBusy = false, errorMessage = result.error.toUserMessage()) }
                AppResult.Loading -> _action.update { it.copy(isBusy = false, errorMessage = "The group action did not complete. Please retry.") }
            }
        }
    }

    /**
     * Uploads a picked image to the public `avatars` bucket under the caller's own
     * folder (so it satisfies the storage RLS policy) and returns the public URL.
     */
    fun uploadAvatar(uri: Uri, onUploaded: (String) -> Unit) {
        val uid = currentUserId
        if (uid.isBlank()) {
            _action.update { it.copy(errorMessage = "Your session has expired. Please sign in again.") }
            return
        }
        if (!beginAction(_state.value.dataOrNull()?.accessFor(uid)?.canEdit == true)) return
        _action.update { it.copy(isBusy = false, isUploadingAvatar = true) }
        viewModelScope.launch {
            val url = withContext(dispatchers.io) {
                runCatching {
                    val mime = context.contentResolver.getType(uri)?.lowercase()
                        ?: error("The selected file type could not be verified")
                    val extension = GroupAvatarUploadPolicy.extensionFor(mime)
                        ?: error("Choose a JPG, PNG, WEBP or GIF image")
                    val maxBytes = GroupAvatarUploadPolicy.MAX_BYTES
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8 * 1024)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= maxBytes) { "Group photo must be 8 MB or smaller" }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } ?: error("Could not read the selected image")
                    require(GroupAvatarUploadPolicy.isValidSize(bytes.size)) { "Group photo must be between 1 byte and 8 MB" }
                    storageApi.uploadToBucket(
                        bucket = "avatars",
                        objectPath = "$uid/group-$groupId.$extension",
                        bytes = bytes,
                        mime = mime,
                    )
                }.getOrNull()
            }
            _action.update {
                it.copy(
                    isUploadingAvatar = false,
                    errorMessage = if (url == null) "Could not upload photo. Use a JPG, PNG, WEBP or GIF image no larger than 8 MB, then retry." else null,
                )
            }
            if (url != null) onUploaded(url)
        }
    }

    fun clearMessages() = _action.update { it.copy(errorMessage = null, noticeMessage = null) }
}
