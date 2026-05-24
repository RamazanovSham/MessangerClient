package com.example.messangerclient.ui

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.messangerclient.data.auth.AuthRepository
import com.example.messangerclient.data.message.MessageRepository
import com.example.messangerclient.data.model.ChatMessage
import com.example.messangerclient.data.model.User
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MessengerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authRepository: AuthRepository,
    private val messageRepository: MessageRepository,
) : ViewModel() {

    private val _state = MutableLiveData(MessengerUiState())
    val state: LiveData<MessengerUiState> = _state
    private val readMessageCounts = mutableMapOf<String, Int>()
    private val favoriteLogins = mutableSetOf<String>()

    fun login(login: String, password: String) {
        if (login.isBlank() || password.isBlank()) {
            _state.value = _state.value?.copy(error = "Введите логин и пароль")
            return
        }

        viewModelScope.launch {
            val result = authRepository.login(login, password)
            result.fold(
                onSuccess = { user ->
                    loadUserPreferences(user.login)
                    val visibleUsers = authRepository.friendsOf(user.login)
                    val availableFriends = authRepository.availableFriends(user.login)
                    loadReadMessageCounts(user.login, visibleUsers)
                    _state.value = MessengerUiState(
                        currentUser = user,
                        users = visibleUsers,
                        availableFriends = availableFriends,
                        incomingRequests = authRepository.incomingFriendRequests(user.login),
                        outgoingRequests = authRepository.outgoingFriendRequests(user.login),
                        chatPreviews = loadChatPreviews(user.login, visibleUsers),
                    )
                },
                onFailure = { error ->
                    _state.value = _state.value?.copy(error = error.message ?: "Ошибка входа")
                },
            )
        }
    }

    fun register(login: String, password: String, displayName: String, about: String, birthDate: String) {
        viewModelScope.launch {
            val result = authRepository.register(login, password, displayName, about, birthDate)
            result.fold(
                onSuccess = { user ->
                    loadUserPreferences(user.login)
                    readMessageCounts.clear()
                    _state.value = MessengerUiState(
                        currentUser = user,
                        availableFriends = authRepository.availableFriends(user.login),
                        incomingRequests = authRepository.incomingFriendRequests(user.login),
                        outgoingRequests = authRepository.outgoingFriendRequests(user.login),
                    )
                },
                onFailure = { error ->
                    _state.value = _state.value?.copy(notification = error.message ?: "Ошибка регистрации")
                },
            )
        }
    }

    fun updateProfile(displayName: String, about: String, birthDate: String) {
        val current = _state.value?.currentUser ?: return
        viewModelScope.launch {
            val result = authRepository.updateProfile(current.login, displayName, about, birthDate)
            result.fold(
                onSuccess = { user ->
                    _state.value = _state.value?.copy(
                        currentUser = user,
                        notification = "Профиль обновлён",
                    )
                },
                onFailure = { error ->
                    _state.value = _state.value?.copy(error = error.message ?: "Не удалось обновить профиль")
                },
            )
        }
    }

    fun selectChat(user: User) {
        val current = _state.value?.currentUser ?: return
        viewModelScope.launch {
            _state.value = _state.value?.copy(selectedUser = user, error = null)
            val messages = refreshConversation(current.login, user.login)
            readMessageCounts[user.login] = messages.size
            saveReadMessageCount(current.login, user.login, messages.size)
            _state.value = _state.value?.copy(
                chatPreviews = loadChatPreviews(current.login, _state.value?.users.orEmpty()),
            )
        }
    }

    fun sendMessage(text: String) {
        val currentState = _state.value ?: return
        val current = currentState.currentUser ?: return
        val receiver = currentState.selectedUser ?: return

        if (text.isBlank()) {
            return
        }

        viewModelScope.launch {
            messageRepository.send(current.login, receiver.login, text)
            val messages = refreshConversation(current.login, receiver.login)
            readMessageCounts[receiver.login] = messages.size
            saveReadMessageCount(current.login, receiver.login, messages.size)
            _state.value = _state.value?.copy(
                chatPreviews = loadChatPreviews(current.login, currentState.users),
            )
        }
    }

    fun backToChats() {
        _state.value = _state.value?.copy(selectedUser = null, messages = emptyList(), error = null)
    }

    fun logout() {
        readMessageCounts.clear()
        favoriteLogins.clear()
        _state.value = MessengerUiState()
    }

    fun toggleFavorite(user: User) {
        val current = _state.value?.currentUser ?: return
        if (!favoriteLogins.add(user.login)) {
            favoriteLogins.remove(user.login)
        }
        saveLoginSet(FAVORITES_PREFIX + current.login, favoriteLogins)
        refreshChatPreviews()
    }

    fun deleteUser(user: User) {
        val current = _state.value?.currentUser ?: return
        viewModelScope.launch {
            authRepository.removeFriend(current.login, user.login)
            favoriteLogins.remove(user.login)
            saveLoginSet(FAVORITES_PREFIX + current.login, favoriteLogins)
            reloadFriends(current.login, selectedLoginToClear = user.login)
        }
    }

    fun sendFriendRequest(user: User) {
        val current = _state.value?.currentUser ?: return
        viewModelScope.launch {
            val result = authRepository.sendFriendRequest(current.login, user.login)
            result.fold(
                onSuccess = {
                    reloadFriends(current.login)
                    _state.value = _state.value?.copy(notification = "Заявка отправлена")
                },
                onFailure = { error ->
                    _state.value = _state.value?.copy(error = error.message ?: "Не удалось отправить заявку")
                },
            )
        }
    }

    fun acceptFriendRequest(user: User) {
        val current = _state.value?.currentUser ?: return
        viewModelScope.launch {
            val result = authRepository.acceptFriendRequest(current.login, user.login)
            result.fold(
                onSuccess = { reloadFriends(current.login) },
                onFailure = { error ->
                    _state.value = _state.value?.copy(error = error.message ?: "Не удалось принять заявку")
                },
            )
        }
    }

    fun declineFriendRequest(user: User) {
        val current = _state.value?.currentUser ?: return
        viewModelScope.launch {
            authRepository.declineFriendRequest(current.login, user.login)
            reloadFriends(current.login)
        }
    }

    fun cancelFriendRequest(user: User) {
        val current = _state.value?.currentUser ?: return
        viewModelScope.launch {
            authRepository.cancelFriendRequest(current.login, user.login)
            reloadFriends(current.login)
        }
    }

    private suspend fun refreshConversation(currentLogin: String, selectedLogin: String): List<ChatMessage> {
        val messages = messageRepository.conversation(currentLogin, selectedLogin)
        _state.value = _state.value?.copy(messages = messages, error = null)
        return messages
    }

    private suspend fun loadChatPreviews(currentLogin: String, users: List<User>): List<ChatPreview> =
        users.map { user ->
            val messages = messageRepository.conversation(currentLogin, user.login)
            val readCount = readMessageCounts[user.login] ?: 0
            ChatPreview(
                user = user,
                lastMessage = messages.lastOrNull(),
                unreadCount = (messages.size - readCount).coerceAtLeast(0),
                isFavorite = user.login in favoriteLogins,
            )
        }.sortedWith(
            compareByDescending<ChatPreview> { it.isFavorite }
                .thenByDescending { it.lastMessage?.timestamp ?: Long.MIN_VALUE }
                .thenBy { it.user.displayName },
        )

    private fun refreshChatPreviews() {
        val currentState = _state.value ?: return
        val current = currentState.currentUser ?: return
        viewModelScope.launch {
            _state.value = _state.value?.copy(
                chatPreviews = loadChatPreviews(current.login, currentState.users),
            )
        }
    }

    private fun loadUserPreferences(currentLogin: String) {
        favoriteLogins.clear()
        favoriteLogins.addAll(loadLoginSet(FAVORITES_PREFIX + currentLogin))
    }

    private suspend fun reloadFriends(currentLogin: String, selectedLoginToClear: String? = null) {
        val users = authRepository.friendsOf(currentLogin)
        val availableFriends = authRepository.availableFriends(currentLogin)
        val currentState = _state.value ?: return
        _state.value = currentState.copy(
            users = users,
            availableFriends = availableFriends,
            incomingRequests = authRepository.incomingFriendRequests(currentLogin),
            outgoingRequests = authRepository.outgoingFriendRequests(currentLogin),
            selectedUser = currentState.selectedUser?.takeIf { it.login != selectedLoginToClear },
            messages = if (currentState.selectedUser?.login == selectedLoginToClear) emptyList() else currentState.messages,
            chatPreviews = loadChatPreviews(currentLogin, users),
        )
    }

    private fun loadReadMessageCounts(currentLogin: String, users: List<User>) {
        readMessageCounts.clear()
        users.forEach { user ->
            readMessageCounts[user.login] = readPrefs.getInt(readCountKey(currentLogin, user.login), 0)
        }
    }

    private fun saveReadMessageCount(currentLogin: String, chatLogin: String, count: Int) {
        readPrefs.edit()
            .putInt(readCountKey(currentLogin, chatLogin), count)
            .apply()
    }

    private val readPrefs by lazy {
        context.getSharedPreferences(READ_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun loadLoginSet(key: String): Set<String> =
        readPrefs.getStringSet(key, emptySet()).orEmpty()

    private fun saveLoginSet(key: String, value: Set<String>) {
        readPrefs.edit()
            .putStringSet(key, value)
            .apply()
    }

    private fun readCountKey(currentLogin: String, chatLogin: String): String =
        "$currentLogin:$chatLogin"

    fun hasBirthdayToday(user: User): Boolean {
        val today = SimpleDateFormat("MM-dd", Locale.US).format(Date())
        return user.birthDate.length >= 10 && user.birthDate.substring(5, 10) == today
    }

    private companion object {
        const val READ_PREFS_NAME = "read_message_counts"
        const val FAVORITES_PREFIX = "favorites:"
    }
}

data class MessengerUiState(
    val currentUser: User? = null,
    val users: List<User> = emptyList(),
    val availableFriends: List<User> = emptyList(),
    val incomingRequests: List<User> = emptyList(),
    val outgoingRequests: List<User> = emptyList(),
    val chatPreviews: List<ChatPreview> = emptyList(),
    val selectedUser: User? = null,
    val messages: List<ChatMessage> = emptyList(),
    val error: String? = null,
    val notification: String? = null,
)

data class ChatPreview(
    val user: User,
    val lastMessage: ChatMessage?,
    val unreadCount: Int,
    val isFavorite: Boolean,
)
