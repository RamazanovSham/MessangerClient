package com.example.messangerclient.data.auth

import com.example.messangerclient.data.model.User

interface AuthRepository {
    suspend fun login(login: String, password: String): Result<User>
    suspend fun register(login: String, password: String, displayName: String, about: String, birthDate: String): Result<User>
    suspend fun updateProfile(currentLogin: String, displayName: String, about: String, birthDate: String): Result<User>
    suspend fun friendsOf(currentLogin: String): List<User>
    suspend fun availableFriends(currentLogin: String): List<User>
    suspend fun sendFriendRequest(currentLogin: String, friendLogin: String): Result<Unit>
    suspend fun incomingFriendRequests(currentLogin: String): List<User>
    suspend fun outgoingFriendRequests(currentLogin: String): List<User>
    suspend fun acceptFriendRequest(currentLogin: String, senderLogin: String): Result<User>
    suspend fun declineFriendRequest(currentLogin: String, senderLogin: String): Result<Unit>
    suspend fun cancelFriendRequest(currentLogin: String, receiverLogin: String): Result<Unit>
    suspend fun removeFriend(currentLogin: String, friendLogin: String): Result<User>
}
