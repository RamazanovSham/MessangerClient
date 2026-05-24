package com.example.messangerclient.data.model

data class User(
    val id: String,
    val login: String,
    val password: String,
    val displayName: String,
    val avatarBase64: String,
    val about: String,
    val birthDate: String,
    val friendLogins: List<String>,
)
