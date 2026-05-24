package com.example.messangerclient.data.auth

import android.content.Context
import com.example.messangerclient.data.model.User
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

class FileAuthRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : AuthRepository {

    override suspend fun login(login: String, password: String): Result<User> = withContext(ioDispatcher) {
        val user = readUsers().firstOrNull { it.login == login.trim() && it.password == password }
        if (user == null) {
            Result.failure(IllegalArgumentException("Неверный логин или пароль"))
        } else {
            Result.success(user)
        }
    }

    override suspend fun register(
        login: String,
        password: String,
        displayName: String,
        about: String,
        birthDate: String,
    ): Result<User> = withContext(ioDispatcher) {
        val normalizedLogin = login.trim()
        if (normalizedLogin.isBlank() || password.isBlank() || displayName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Заполните логин, пароль и имя"))
        }

        val users = readUsers()
        if (users.any { it.login == normalizedLogin }) {
            return@withContext Result.failure(IllegalArgumentException("Пользователь с таким логином уже есть"))
        }

        val user = User(
            id = nextUserId(users),
            login = normalizedLogin,
            password = password,
            displayName = displayName.trim(),
            avatarBase64 = DEFAULT_AVATAR_BASE64,
            about = about.trim(),
            birthDate = birthDate.trim(),
            friendLogins = emptyList(),
        )
        writeUsers(users + user)
        Result.success(user)
    }

    override suspend fun updateProfile(
        currentLogin: String,
        displayName: String,
        about: String,
        birthDate: String,
    ): Result<User> = withContext(ioDispatcher) {
        if (displayName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Имя не должно быть пустым"))
        }
        updateUser(currentLogin) { user ->
            user.copy(
                displayName = displayName.trim(),
                about = about.trim(),
                birthDate = birthDate.trim(),
            )
        }
    }

    override suspend fun friendsOf(currentLogin: String): List<User> = withContext(ioDispatcher) {
        val users = readUsers()
        val current = users.firstOrNull { it.login == currentLogin } ?: return@withContext emptyList()
        val byLogin = users.associateBy { it.login }
        current.friendLogins.mapNotNull(byLogin::get)
    }

    override suspend fun availableFriends(currentLogin: String): List<User> = withContext(ioDispatcher) {
        val users = readUsers()
        val current = users.firstOrNull { it.login == currentLogin } ?: return@withContext emptyList()
        val pendingLogins = readFriendRequests()
            .filter { it.sender == currentLogin || it.receiver == currentLogin }
            .flatMap { listOf(it.sender, it.receiver) }
            .toSet()
        users.filterNot {
            it.login == currentLogin ||
                it.login in current.friendLogins ||
                it.login in pendingLogins
        }
    }

    override suspend fun sendFriendRequest(currentLogin: String, friendLogin: String): Result<Unit> = withContext(ioDispatcher) {
        val users = readUsers()
        val current = users.firstOrNull { it.login == currentLogin }
        if (current == null || users.none { it.login == friendLogin }) {
            return@withContext Result.failure(IllegalArgumentException("Пользователь не найден"))
        }
        if (currentLogin == friendLogin || friendLogin in current.friendLogins) {
            return@withContext Result.failure(IllegalArgumentException("Пользователь уже в друзьях"))
        }
        val requests = readFriendRequests()
        if (requests.any { it.sender == currentLogin && it.receiver == friendLogin }) {
            return@withContext Result.failure(IllegalArgumentException("Заявка уже отправлена"))
        }
        if (requests.any { it.sender == friendLogin && it.receiver == currentLogin }) {
            return@withContext Result.failure(IllegalArgumentException("Этот пользователь уже отправил вам заявку"))
        }

        writeFriendRequests(requests + FriendRequest(currentLogin, friendLogin))
        Result.success(Unit)
    }

    override suspend fun incomingFriendRequests(currentLogin: String): List<User> = withContext(ioDispatcher) {
        val byLogin = readUsers().associateBy { it.login }
        readFriendRequests()
            .filter { it.receiver == currentLogin }
            .mapNotNull { byLogin[it.sender] }
    }

    override suspend fun outgoingFriendRequests(currentLogin: String): List<User> = withContext(ioDispatcher) {
        val byLogin = readUsers().associateBy { it.login }
        readFriendRequests()
            .filter { it.sender == currentLogin }
            .mapNotNull { byLogin[it.receiver] }
    }

    override suspend fun acceptFriendRequest(currentLogin: String, senderLogin: String): Result<User> = withContext(ioDispatcher) {
        val requests = readFriendRequests()
        if (requests.none { it.sender == senderLogin && it.receiver == currentLogin }) {
            return@withContext Result.failure(IllegalArgumentException("Заявка не найдена"))
        }

        val users = readUsers()
        val currentIndex = users.indexOfFirst { it.login == currentLogin }
        val senderIndex = users.indexOfFirst { it.login == senderLogin }
        if (currentIndex == -1 || senderIndex == -1) {
            return@withContext Result.failure(IllegalArgumentException("Пользователь не найден"))
        }

        val updatedUsers = users.toMutableList()
        updatedUsers[currentIndex] = updatedUsers[currentIndex].copy(
            friendLogins = (updatedUsers[currentIndex].friendLogins + senderLogin).distinct(),
        )
        updatedUsers[senderIndex] = updatedUsers[senderIndex].copy(
            friendLogins = (updatedUsers[senderIndex].friendLogins + currentLogin).distinct(),
        )
        writeUsers(updatedUsers)
        writeFriendRequests(requests.filterNot { it.sender == senderLogin && it.receiver == currentLogin })
        Result.success(updatedUsers[currentIndex])
    }

    override suspend fun declineFriendRequest(currentLogin: String, senderLogin: String): Result<Unit> = withContext(ioDispatcher) {
        writeFriendRequests(
            readFriendRequests().filterNot { it.sender == senderLogin && it.receiver == currentLogin },
        )
        Result.success(Unit)
    }

    override suspend fun cancelFriendRequest(currentLogin: String, receiverLogin: String): Result<Unit> = withContext(ioDispatcher) {
        writeFriendRequests(
            readFriendRequests().filterNot { it.sender == currentLogin && it.receiver == receiverLogin },
        )
        Result.success(Unit)
    }

    override suspend fun removeFriend(currentLogin: String, friendLogin: String): Result<User> = withContext(ioDispatcher) {
        val users = readUsers()
        val currentIndex = users.indexOfFirst { it.login == currentLogin }
        val friendIndex = users.indexOfFirst { it.login == friendLogin }
        if (currentIndex == -1) {
            return@withContext Result.failure(IllegalArgumentException("Пользователь не найден"))
        }

        val updatedUsers = users.toMutableList()
        updatedUsers[currentIndex] = updatedUsers[currentIndex].copy(
            friendLogins = updatedUsers[currentIndex].friendLogins.filterNot { it == friendLogin },
        )
        if (friendIndex != -1) {
            updatedUsers[friendIndex] = updatedUsers[friendIndex].copy(
                friendLogins = updatedUsers[friendIndex].friendLogins.filterNot { it == currentLogin },
            )
        }
        writeUsers(updatedUsers)
        Result.success(updatedUsers[currentIndex])
    }

    private fun readUsers(): List<User> {
        val file = cachedUsersFile()
        syncUsersCache(file)
        return file.readLines(Charsets.UTF_8)
            .mapNotNull { line ->
                parseUser(line)
            }
    }

    private fun writeUsers(users: List<User>) {
        cachedUsersFile().writeText(
            users.joinToString(separator = "\n", postfix = "\n", transform = ::serializeUser),
            Charsets.UTF_8,
        )
    }

    private fun updateUser(login: String, transform: (User) -> User): Result<User> {
        val users = readUsers()
        val index = users.indexOfFirst { it.login == login }
        if (index == -1) {
            return Result.failure(IllegalArgumentException("Пользователь не найден"))
        }

        val updated = transform(users[index])
        writeUsers(users.toMutableList().apply { set(index, updated) })
        return Result.success(updated)
    }

    private fun parseUser(line: String): User? {
        val parts = line.split(";", limit = 8)
        return when {
            parts.size >= 8 -> User(
                id = parts[0].trim(),
                login = parts[1].trim(),
                password = parts[2],
                displayName = parts[3].trim(),
                avatarBase64 = parts[4].trim(),
                about = parts[5].trim(),
                birthDate = parts[6].trim(),
                friendLogins = parts[7].split(",").map { it.trim() }.filter { it.isNotBlank() },
            )
            parts.size >= 7 -> User(
                id = parts[0].trim(),
                login = parts[1].trim(),
                password = parts[2],
                displayName = parts[3].trim(),
                avatarBase64 = parts[4].trim(),
                about = parts[5].trim(),
                birthDate = "",
                friendLogins = parts[6].split(",").map { it.trim() }.filter { it.isNotBlank() },
            )
            parts.size >= 5 -> User(
                id = parts[0].trim(),
                login = parts[0].trim(),
                password = parts[1],
                displayName = parts[2].trim(),
                avatarBase64 = parts[3].trim(),
                about = parts[4].trim(),
                birthDate = "",
                friendLogins = emptyList(),
            )
            else -> null
        }
    }

    private fun serializeUser(user: User): String =
        listOf(
            user.id,
            user.login,
            user.password,
            user.displayName,
            user.avatarBase64,
            user.about,
            user.birthDate,
            user.friendLogins.joinToString(","),
        ).joinToString(";")

    private fun nextUserId(users: List<User>): String =
        ((users.mapNotNull { it.id.toIntOrNull() }.maxOrNull() ?: 0) + 1).toString()

    private fun readFriendRequests(): List<FriendRequest> {
        val file = friendRequestsFile()
        if (!file.exists()) {
            return emptyList()
        }
        return file.readLines(Charsets.UTF_8).mapNotNull { line ->
            val parts = line.split(";", limit = 2)
            if (parts.size == 2) FriendRequest(parts[0], parts[1]) else null
        }
    }

    private fun writeFriendRequests(requests: List<FriendRequest>) {
        friendRequestsFile().writeText(
            requests.distinct().joinToString(separator = "\n", postfix = "\n") { "${it.sender};${it.receiver}" },
            Charsets.UTF_8,
        )
    }

    private fun syncUsersCache(file: File) {
        val assetContent = context.assets.open(USERS_FILE_NAME).bufferedReader(Charsets.UTF_8).use { reader ->
            reader.readText()
        }
        val versionFile = File(context.cacheDir, USERS_CACHE_VERSION_FILE_NAME)
        val cachedVersion = if (versionFile.exists()) versionFile.readText(Charsets.UTF_8) else null
        if (cachedVersion != USERS_CACHE_VERSION || !file.exists()) {
            file.writeText(assetContent, Charsets.UTF_8)
            versionFile.writeText(USERS_CACHE_VERSION, Charsets.UTF_8)
        }
    }

    private fun cachedUsersFile(): File =
        File(context.filesDir, USERS_FILE_NAME)

    private fun friendRequestsFile(): File =
        File(context.cacheDir, FRIEND_REQUESTS_FILE_NAME)

    private companion object {
        const val USERS_FILE_NAME = "users.txt"
        const val FRIEND_REQUESTS_FILE_NAME = "friend_requests.txt"
        const val USERS_CACHE_VERSION_FILE_NAME = "users.version"
        const val USERS_CACHE_VERSION = "5"
        const val DEFAULT_AVATAR_BASE64 = "iVBORw0KGgoAAAANSUhEUgAAAEAAAABACAYAAACqaXHeAAAAAXNSR0IArs4c6QAAAARnQU1BAACxjwv8YQUAAAAJcEhZcwAADsMAAA7DAcdvqGQAAAUoSURBVHhe3ZtdiFVVFMfPW/MkvgQGgUEPRi/VU77pk/hS+BARCO1DWN5z1HHCrCvooNCkhOSAyRh+ZUJXlLhgUpDFKGlXUhNzwJEmTzZhkQ/zkHCNiB3/c87Ve9c6956vtfe904Lfy7l79l5rn73XWnvtM47TL1mnljOUGqLN5r/AMN/d4/jupOO5vzu+q1Px3Lmwve9OOJ5aRbscbMFbhNKeeySzwWlEE1JzKuoVZ6NaSIccDIFinrvT8d0mM0CeCcdXi6gK/ZOKGonfElXUHBjPU9v76zew1H03YMrZBNvMUxWqmlmJlvuXTJn+0rCzLdarpxzPvZGgQP/BaqiopVRlOfHVSut7PT9Nx1cuVb28wNHxwQaZPdSE4uKrasIA84EJakp+wbLnHc8fsHILS+TwBn3PZ0CtpKalC0Jdv2O8FHiJeJm5ZPDifFmC7OeIKMOjHfwfyBAZwtOc0CmuB0t2VPWyD957wDNj21gbAyBHSMkWDcf74RPH9NSd2/qff/9mzPx5R4+e/kwPbXyd/Z0gPUIjZseQ18cbP//zNDM6CUzQ8+/vYH3IoZ6lpkcSVW4S/qAcrx79SP91/x4zNI2368dZX0LUqemtsCdezMCbL2J8C/gH2qcILCyi3EQbCZB12Xdjdu6uXrjJZ/2WR1U7JwA1N9aoHHB41KAiHPruLOtbgMZD46PQJ+784NWpMUXAFjK0CuKQaODAg7hODSnDi/vH2RileVBKC6usCQ1K8PLBfcyIMhiJCEj3QzFQ4nrj08PMiDIgQaJjCNBsTYD4/kfsp0aUwdAE6MgB0ocCIJOjRpQBW4qOIYKzVj3BHgqAfP7uvTlmSFEWb9vExhAhvrzkPwiw79wZZkgRLv86w/oWw1QGCBZVh8NMjhqUB+QARo/KYSykDwVB/KZG5cFI+GsnvESgD4UpuhVOT/3A+hLHpA9oB2Exq1PEsjf+5luEx0L60BDwCV/fvM4Mbsd8MYQQ1wH4DwZBSEOmiOSmBU6OqB3QtsaJzwLihZB5QzwB1i9Alu7aznhkeA1rZ5x4AsSLIRQYOFqv6W+uXdK/zAZdOT91VY+dOqlf2LvbxoTERRFDoRAGvDQxHhpFDc3Cpenr2vvkoF7wZoX1LQK+MQrFQEH0ubGtqW87K5gIrCA6Rmk6CqPRh4m8UQFeO7xf3wx+YoaU5Z2Tx9hYJQgeGg8RSomxZKniksA/0DELgW8aO0TgWIz9ThU2wUjtYzZ2bpABM8GNCW2YkSe3vmVk2XejlE/w3KvU9EhwZ0YbZ+T4hUmmpEngYAuHyZ4fYBe4H1y2+12moA1WH/iQ6ZKBSWpyp+CyIGdI3PvV50w5G9Qvfst0SafbzXC75PgsDsvQ5t6nPL5lhOnUg4Rb4SSJKsWZzgdIeKhSNlkxvovp1IUmvxHuJVGdIHUrQAGqlE2QdFGdEunp+LpJho+l4IioUjbJlhPQq/A8kuIPcGqjStkEmSfViVCjJuWXHgkSEhKqlE3wAqhObTRk/qMkcoqJk4CjKlXKJk93L6M1sn8YmVW6JEm2s8AWqDNQXWJqMm8+SaLiSUd0sHUIoiQ7wDIOL6vg31LartSRDBWt+hTlx5kb+tHN69uNbxYLdUUl+qjySEsB2+cBcg6o50tyJAW5dfxlOYoVVFETHD13pmV4I/lc3w+JrtgaUI4qLMkXlxt6aMOaabvLPYc8Vt2w4tT3F2ao4hKcvXbljyWjm1fTMQdSgttBNZi9dZ8aUZjfbu0MgkA8tP0HcXj63KcBcewAAAAASUVORK5CYII="
    }

    private data class FriendRequest(
        val sender: String,
        val receiver: String,
    )
}
