package com.example.messangerclient

import android.graphics.Color
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import android.app.DatePickerDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.messangerclient.data.model.ChatMessage
import com.example.messangerclient.data.model.User
import com.example.messangerclient.ui.ChatPreview
import com.example.messangerclient.ui.MessengerUiState
import com.example.messangerclient.ui.MessengerViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import dagger.hilt.android.AndroidEntryPoint
import java.util.Calendar

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private val viewModel: MessengerViewModel by viewModels()
    private var wasLoggedIn = false
    private var registerDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(
                systemBars.left,
                systemBars.top,
                systemBars.right,
                maxOf(systemBars.bottom, ime.bottom),
            )
            insets
        }

        bindActions()
        bindBackNavigation()
        viewModel.state.observe(this, ::render)
    }

    private fun bindActions() {
        findViewById<MaterialButton>(R.id.loginButton).setOnClickListener {
            viewModel.login(
                findViewById<TextInputEditText>(R.id.loginEditText).text?.toString().orEmpty(),
                findViewById<TextInputEditText>(R.id.passwordEditText).text?.toString().orEmpty(),
            )
        }

        findViewById<MaterialButton>(R.id.registerButton).setOnClickListener {
            showRegisterDialog()
        }

        findViewById<MaterialButton>(R.id.logoutButton).setOnClickListener {
            findViewById<TextInputEditText>(R.id.passwordEditText).text = null
            viewModel.logout()
        }

        findViewById<MaterialButton>(R.id.backButton).setOnClickListener {
            viewModel.backToChats()
        }

        findViewById<MaterialButton>(R.id.addFriendButton).setOnClickListener {
            showAddFriendDialog(viewModel.state.value?.availableFriends.orEmpty())
        }

        findViewById<MaterialButton>(R.id.friendRequestsButton).setOnClickListener {
            val state = viewModel.state.value ?: return@setOnClickListener
            showFriendRequestsDialog(state.incomingRequests, state.outgoingRequests)
        }

        findViewById<MaterialButton>(R.id.sendButton).setOnClickListener {
            val editText = findViewById<TextInputEditText>(R.id.messageEditText)
            viewModel.sendMessage(editText.text?.toString().orEmpty())
            editText.text = null
        }
    }

    private fun render(state: MessengerUiState) {
        val isLoggedIn = state.currentUser != null
        val isChatOpen = state.selectedUser != null
        if (isLoggedIn && !wasLoggedIn) {
            registerDialog?.dismiss()
            registerDialog = null
            hideKeyboard()
        }
        wasLoggedIn = isLoggedIn

        findViewById<View>(R.id.loginSection).visibility = if (!isLoggedIn) View.VISIBLE else View.GONE
        findViewById<View>(R.id.chatsSection).visibility = if (isLoggedIn && !isChatOpen) View.VISIBLE else View.GONE
        findViewById<View>(R.id.chatSection).visibility = if (isLoggedIn && isChatOpen) View.VISIBLE else View.GONE

        renderToolbar(isChatOpen)
        renderError(state.error)
        renderNotification(state.notification)
        renderFriendRequestsButton(state.incomingRequests.size, state.outgoingRequests.size)
        renderUsers(state.currentUser, state.chatPreviews)
        renderMessages(
            state.currentUser,
            state.selectedUser,
            state.messages,
            state.chatPreviews.firstOrNull { it.user.login == state.selectedUser?.login }?.isFavorite == true,
        )
    }

    private fun renderToolbar(isChatOpen: Boolean) {
        findViewById<View>(R.id.toolbar).visibility = if (isChatOpen) View.GONE else View.VISIBLE
    }

    private fun renderFriendRequestsButton(incomingCount: Int, outgoingCount: Int) {
        findViewById<MaterialButton>(R.id.friendRequestsButton).apply {
            visibility = if (incomingCount + outgoingCount > 0) View.VISIBLE else View.GONE
            text =
            if (incomingCount > 0) {
                "Заявки ($incomingCount)"
            } else {
                "Заявки"
            }
        }
    }

    private fun bindBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (viewModel.state.value?.selectedUser != null) {
                        viewModel.backToChats()
                    } else {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            },
        )
    }

    private fun renderError(error: String?) {
        val errorView = findViewById<TextView>(R.id.errorTextView)
        errorView.text = error
        errorView.visibility = if (error == null) View.GONE else View.VISIBLE
    }

    private var lastNotification: String? = null

    private fun renderNotification(notification: String?) {
        if (notification == null || notification == lastNotification) {
            return
        }
        lastNotification = notification
        Snackbar.make(findViewById(R.id.main), notification, Snackbar.LENGTH_SHORT).show()
    }

    private fun renderUsers(currentUser: User?, chatPreviews: List<ChatPreview>) {
        if (currentUser == null) {
            return
        }

        findViewById<ImageView>(R.id.currentUserAvatarImageView).setUserAvatar(currentUser)
        findViewById<TextView>(R.id.currentUserNameTextView).text = currentUser.displayName
        findViewById<View>(R.id.currentUserProfileLayout).setOnClickListener {
            showEditProfileDialog(currentUser)
        }
        val container = findViewById<LinearLayout>(R.id.usersContainer)
        container.removeAllViews()

        chatPreviews.forEach { preview ->
            container.addView(chatPreviewView(currentUser.login, preview))
        }
    }

    private fun chatPreviewView(currentLogin: String, preview: ChatPreview): LinearLayout =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
            setOnClickListener { viewModel.selectChat(preview.user) }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(76),
            )

            addView(avatarView(preview.user))
            addView(
                LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        1f,
                    ).apply {
                        marginStart = dp(12)
                        marginEnd = dp(10)
                    }

                    addView(
                        TextView(this@MainActivity).apply {
                            text = if (preview.isFavorite) "♥ ${preview.user.displayName}" else preview.user.displayName
                            textSize = 16f
                            setTextColor(Color.rgb(25, 28, 26))
                            setSingleLine(true)
                            ellipsize = TextUtils.TruncateAt.END
                        },
                    )
                    val previewLine = previewText(currentLogin, preview)
                    if (previewLine.isNotBlank()) {
                        addView(
                            TextView(this@MainActivity).apply {
                                text = previewLine
                                textSize = 14f
                                setTextColor(Color.rgb(91, 99, 95))
                                setSingleLine(true)
                                ellipsize = TextUtils.TruncateAt.END
                            },
                        )
                    }
                },
            )
            addView(chatStatusColumn(preview))
        }

    private fun avatarView(user: User): ImageView =
        ImageView(this).apply {
            setUserAvatar(user)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
        }

    private fun ImageView.setUserAvatar(user: User) {
        val bitmap = runCatching {
            val avatarBytes = Base64.decode(user.avatarBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(avatarBytes, 0, avatarBytes.size)
        }.getOrNull()

        if (bitmap == null) {
            setImageResource(R.drawable.ic_messenger_logo)
        } else {
            setImageBitmap(bitmap)
        }
        scaleType = ImageView.ScaleType.CENTER_CROP
    }

    private fun messageCountBadge(count: Int): TextView =
        TextView(this).apply {
            text = count.toString()
            gravity = Gravity.CENTER
            textSize = 13f
            setTextColor(Color.WHITE)
            minWidth = dp(28)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.rgb(0, 106, 96))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

    private fun birthdayBadge(): TextView =
        TextView(this).apply {
            text = "🎂"
            gravity = Gravity.CENTER
            textSize = 18f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

    private fun chatStatusColumn(preview: ChatPreview): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            if (viewModel.hasBirthdayToday(preview.user)) {
                addView(birthdayBadge())
            }
            if (preview.unreadCount > 0) {
                addView(messageCountBadge(preview.unreadCount))
            }
        }

    private fun previewText(currentLogin: String, preview: ChatPreview): String {
        val message = preview.lastMessage ?: return ""
        val prefix = if (message.sender == currentLogin) "Вы: " else ""
        return prefix + message.text.replace("\n", " ")
    }

    private fun renderMessages(
        currentUser: User?,
        selectedUser: User?,
        messages: List<ChatMessage>,
        isSelectedFavorite: Boolean,
    ) {
        if (currentUser == null || selectedUser == null) {
            return
        }

        findViewById<TextView>(R.id.chatTitleTextView).apply {
            text = if (isSelectedFavorite) "♥ ${selectedUser.displayName}" else selectedUser.displayName
            setOnClickListener { showUserInfoDialog(selectedUser, isSelectedFavorite) }
        }
        findViewById<ImageView>(R.id.chatAvatarImageView).setUserAvatar(selectedUser)
        findViewById<ImageView>(R.id.chatCurrentUserAvatarImageView).setUserAvatar(currentUser)
        val container = findViewById<LinearLayout>(R.id.messagesContainer)
        container.removeAllViews()

        if (messages.isEmpty()) {
            container.addView(
                TextView(this).apply {
                    text = "Сообщений пока нет"
                    gravity = Gravity.CENTER
                    setTextColor(Color.GRAY)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        topMargin = dp(24)
                    }
                },
            )
        } else {
            messages.forEach { message ->
                container.addView(messageView(message, message.sender == currentUser.login))
            }
        }

        findViewById<ScrollView>(R.id.messagesScrollView).post {
            findViewById<ScrollView>(R.id.messagesScrollView).fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun messageView(message: ChatMessage, isOwn: Boolean): TextView =
        TextView(this).apply {
            text = message.text
            textSize = 16f
            setTextColor(if (isOwn) Color.WHITE else Color.rgb(25, 28, 26))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            maxWidth = resources.displayMetrics.widthPixels - dp(96)
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(if (isOwn) Color.rgb(0, 106, 96) else Color.rgb(224, 230, 225))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = if (isOwn) Gravity.END else Gravity.START
                topMargin = dp(6)
                bottomMargin = dp(6)
            }
        }

    private fun showUserInfoDialog(user: User, isFavorite: Boolean) {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(8))

            addView(
                ImageView(this@MainActivity).apply {
                    setUserAvatar(user)
                    layoutParams = LinearLayout.LayoutParams(dp(72), dp(72)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                    }
                },
            )
            addView(
                TextView(this@MainActivity).apply {
                    text = user.displayName
                    gravity = Gravity.CENTER
                    textSize = 20f
                    setTextColor(Color.rgb(25, 28, 26))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        topMargin = dp(12)
                    }
                },
            )
            addView(infoLine("Логин", user.login))
            addView(infoLine("О себе", user.about.ifBlank { "Не указано" }))
            addView(infoLine("Дата рождения", user.birthDate.ifBlank { "Не указана" }))
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Профиль")
            .setView(content)
            .setPositiveButton(if (isFavorite) "♥ Убрать" else "♡ В избранное", null)
            .setNegativeButton("Удалить", null)
            .setNeutralButton("Закрыть", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                viewModel.toggleFavorite(user)
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                viewModel.deleteUser(user)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showAddFriendDialog(availableFriends: List<User>) {
        if (availableFriends.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Добавить друга")
                .setMessage("Нет доступных пользователей")
                .setPositiveButton("ОК", null)
                .show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Добавить друга")
            .setItems(availableFriends.map { it.displayName }.toTypedArray()) { _, index ->
                viewModel.sendFriendRequest(availableFriends[index])
            }
            .show()
    }

    private fun showFriendRequestsDialog(incoming: List<User>, outgoing: List<User>) {
        val items = buildList {
            incoming.forEach { add("Входящая: ${it.displayName}") }
            outgoing.forEach { add("Отправлена: ${it.displayName}") }
        }

        if (items.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Заявки")
                .setMessage("Заявок нет")
                .setPositiveButton("ОК", null)
                .show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Заявки")
            .setItems(items.toTypedArray()) { _, index ->
                if (index < incoming.size) {
                    showIncomingRequestActionDialog(incoming[index])
                } else {
                    showOutgoingRequestActionDialog(outgoing[index - incoming.size])
                }
            }
            .show()
    }

    private fun showIncomingRequestActionDialog(user: User) {
        AlertDialog.Builder(this)
            .setTitle(user.displayName)
            .setMessage("Принять заявку в друзья?")
            .setPositiveButton("Принять") { _, _ -> viewModel.acceptFriendRequest(user) }
            .setNegativeButton("Отклонить") { _, _ -> viewModel.declineFriendRequest(user) }
            .setNeutralButton("Закрыть", null)
            .show()
    }

    private fun showOutgoingRequestActionDialog(user: User) {
        AlertDialog.Builder(this)
            .setTitle(user.displayName)
            .setMessage("Отменить отправленную заявку?")
            .setPositiveButton("Отменить заявку") { _, _ -> viewModel.cancelFriendRequest(user) }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun showRegisterDialog() {
        val loginInput = dialogInput("Логин *")
        val passwordInput = dialogInput("Пароль *").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val nameInput = dialogInput("Имя *")
        val birthDateInput = dateInput("Дата рождения", "")
        val aboutInput = multilineDialogInput("О себе")
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(0))
            addView(loginInput)
            addView(passwordInput)
            addView(nameInput)
            addView(birthDateInput)
            addView(aboutInput)
        }

        registerDialog = AlertDialog.Builder(this)
            .setTitle("Регистрация")
            .setView(content)
            .setPositiveButton("Создать", null)
            .setNegativeButton("Отмена", null)
            .create()
            .apply {
                setOnDismissListener {
                    if (registerDialog === this) {
                        registerDialog = null
                    }
                }
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        viewModel.register(
                            loginInput.text?.toString().orEmpty(),
                            passwordInput.text?.toString().orEmpty(),
                            nameInput.text?.toString().orEmpty(),
                            aboutInput.text?.toString().orEmpty(),
                            birthDateInput.text?.toString().orEmpty(),
                        )
                    }
                }
                show()
            }
    }

    private fun showEditProfileDialog(user: User) {
        val nameInput = dialogInput("Имя").apply { setText(user.displayName) }
        val birthDateInput = dateInput("Дата рождения", user.birthDate)
        val aboutInput = multilineDialogInput("О себе").apply { setText(user.about) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(0))
            addView(labeledField("Имя", nameInput))
            addView(labeledField("Дата рождения", birthDateInput))
            addView(labeledField("О себе", aboutInput))
        }

        AlertDialog.Builder(this)
            .setTitle("Мой профиль")
            .setView(content)
            .setPositiveButton("Сохранить") { _, _ ->
                viewModel.updateProfile(
                    nameInput.text?.toString().orEmpty(),
                    aboutInput.text?.toString().orEmpty(),
                    birthDateInput.text?.toString().orEmpty(),
                )
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun dialogInput(hint: String): EditText =
        EditText(this).apply {
            this.hint = hint
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(8)
            }
            setSingleLine(true)
        }

    private fun multilineDialogInput(hint: String): EditText =
        EditText(this).apply {
            this.hint = hint
            minLines = 4
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(8)
            }
        }

    private fun labeledField(label: String, input: EditText): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(10)
            }
            addView(
                TextView(this@MainActivity).apply {
                    text = label
                    textSize = 13f
                    setTextColor(Color.rgb(91, 99, 95))
                },
            )
            addView(input)
        }

    private fun dateInput(hint: String, initialValue: String): EditText =
        dialogInput(hint).apply {
            setText(initialValue)
            isFocusable = false
            setOnClickListener { showDatePicker(this) }
        }

    private fun showDatePicker(target: EditText) {
        val calendar = Calendar.getInstance()
        val currentValue = target.text?.toString().orEmpty()
        if (currentValue.length >= 10) {
            runCatching {
                calendar.set(
                    currentValue.substring(0, 4).toInt(),
                    currentValue.substring(5, 7).toInt() - 1,
                    currentValue.substring(8, 10).toInt(),
                )
            }
        }

        DatePickerDialog(
            this,
            { _, year, month, dayOfMonth ->
                target.setText("%04d-%02d-%02d".format(year, month + 1, dayOfMonth))
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH),
        ).show()
    }

    private fun infoLine(label: String, value: String): TextView =
        TextView(this).apply {
            text = "$label: $value"
            textSize = 15f
            setTextColor(Color.rgb(91, 99, 95))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(10)
            }
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()


    private fun hideKeyboard() {
        val view = currentFocus ?: findViewById(R.id.main)
        getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(view.windowToken, 0)
        view.clearFocus()
    }
}
