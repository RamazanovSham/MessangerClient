package com.example.messangerclient.data.message

import android.content.Context
import com.example.messangerclient.data.auth.IoDispatcher
import com.example.messangerclient.data.model.ChatMessage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

class FileMessageRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : MessageRepository {

    override suspend fun conversation(firstLogin: String, secondLogin: String): List<ChatMessage> =
        withContext(ioDispatcher) {
            messageFile().readLinesOrEmpty()
                .mapNotNull(::parseMessage)
                .filter { message ->
                    (message.sender == firstLogin && message.receiver == secondLogin) ||
                        (message.sender == secondLogin && message.receiver == firstLogin)
                }
                .sortedBy { it.timestamp }
        }

    override suspend fun send(sender: String, receiver: String, text: String): ChatMessage =
        withContext(ioDispatcher) {
            val message = ChatMessage(
                sender = sender,
                receiver = receiver,
                text = text.trim(),
                timestamp = System.currentTimeMillis(),
            )
            messageFile().appendText("${serializeMessage(message)}\n", Charsets.UTF_8)
            message
        }

    private fun messageFile(): File {
        val file = File(context.filesDir, MESSAGES_FILE_NAME)
        if (!file.exists()) {
            context.assets.open(MESSAGES_FILE_NAME).use { input ->
                file.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
        return file
    }

    private fun File.readLinesOrEmpty(): List<String> =
        if (exists()) readLines(Charsets.UTF_8) else emptyList()

    private fun parseMessage(line: String): ChatMessage? {
        val parts = line.split("|", limit = 4)
        return if (parts.size == 4) {
            ChatMessage(
                timestamp = parts[0].toLongOrNull() ?: return null,
                sender = parts[1],
                receiver = parts[2],
                text = parts[3].replace("\\n", "\n"),
            )
        } else {
            null
        }
    }

    private fun serializeMessage(message: ChatMessage): String =
        listOf(
            message.timestamp.toString(),
            message.sender,
            message.receiver,
            message.text.replace("\n", "\\n").replace("|", "/"),
        ).joinToString("|")

    private companion object {
        const val MESSAGES_FILE_NAME = "messages.txt"
    }
}
