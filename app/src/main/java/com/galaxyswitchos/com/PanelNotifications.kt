package com.galaxyswitchos.com

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow

class PanelNotifications : NotificationListenerService() {
    companion object {
        internal val feed = MutableStateFlow<List<StatusBarNotification>?>(null)
        private var listener: PanelNotifications? = null
        internal fun replied(item: StatusBarNotification, text: String) {
            listener?.hideAnswered(item, text)
        }

        internal fun dismiss(item: StatusBarNotification) {
            listener?.dismissFromPanel(item)
        }
    }

    private val hidden = mutableSetOf<String>()
    private val systemPackages = setOf("android", "com.android.systemui", "com.samsung.android.systemui")
    private val prefs by lazy { getSharedPreferences("notification_panel", MODE_PRIVATE) }

    private fun saveHidden() {
        prefs.edit().putStringSet("dismissed", hidden.toSet()).apply()
    }

    private fun dismissFromPanel(item: StatusBarNotification) {
        if (isPanelMessage(item.notification)) {
            hideAnswered(item, text = null)
            return
        }
        hidden.add(item.key)
        saveHidden()
        feed.value = feed.value?.filterNot { it.key == item.key }
        if (item.isClearable) runCatching { cancelNotification(item.key) }
    }

    private val replies by lazy { getSharedPreferences("answered_panel_messages", MODE_PRIVATE) }

    private fun conversationId(item: StatusBarNotification): String =
        item.notification.shortcutId?.let { "${item.user.hashCode()}:${item.packageName}:$it" } ?: item.key

    private fun fingerprint(text: String): String =
        android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.trim().toByteArray()), android.util.Base64.NO_WRAP)

    private fun messageBody(notice: Notification): String =
        (notice.extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: notice.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty().trim()

    private fun incoming(notice: Notification): List<androidx.core.app.NotificationCompat.MessagingStyle.Message>? {
        val style = androidx.core.app.NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notice)
            ?: return null
        return style.messages.filter { message ->
            val person = message.person ?: return@filter false
            if (person.key != null && style.user.key != null) person.key != style.user.key
            else person.name?.toString() != style.user.name?.toString()
        }
    }

    private fun messageStamp(message: androidx.core.app.NotificationCompat.MessagingStyle.Message) =
        fingerprint(listOf(message.timestamp, message.person?.name, message.text, message.dataUri).joinToString("|"))

    private fun hideAnswered(item: StatusBarNotification, text: String?) {
        val messages = incoming(item.notification).orEmpty()
        val latest = messages.maxOfOrNull { it.timestamp } ?: 0L
        val stamps = messages.filter { it.timestamp == latest }.map(::messageStamp)
        replies.edit().putString(conversationId(item), (listOf(latest.toString(),
            fingerprint(messageBody(item.notification)), text?.let(::fingerprint).orEmpty()) + stamps).joinToString(";")).apply()
        feed.value = feed.value?.filterNot { it.key == item.key }
        val current = activeNotifications?.firstOrNull { it.key == item.key }
        if (current != null && current.isClearable && awaitingIncoming(current)) {
            runCatching { cancelNotification(current.key) }
        }
        refresh()
    }

    private fun awaitingIncoming(item: StatusBarNotification): Boolean {

        val id = conversationId(item)
        val saved = replies.getString(id, null)?.split(';') ?: return false
        val timestamp = saved.first().toLongOrNull() ?: return false
        val style = androidx.core.app.NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(item.notification)
        val last = style?.messages?.lastOrNull()
        if (last != null && (last.person == null || (last.person?.name == style.user.name && last.person?.key == style.user.key))) return true
        val messages = incoming(item.notification)
        val fresh = if (messages != null) messages.any {
            it.timestamp > timestamp || (it.timestamp == timestamp && messageStamp(it) !in saved.drop(3))
        } else {
            val body = messageBody(item.notification)
            val lastReply = item.notification.extras.getCharSequenceArray(Notification.EXTRA_REMOTE_INPUT_HISTORY)
                ?.firstOrNull()?.toString()
            body.isNotBlank() && fingerprint(body) !in saved.subList(1,3) &&
                !(lastReply != null && body.endsWith(lastReply) && fingerprint(lastReply) == saved[2])
        }
        if (fresh) replies.edit().remove(id).apply()
        return !fresh
    }

    private fun refresh() {
        if (listener !== this) return
        val active = activeNotifications ?: return
        if (hidden.retainAll(active.map { it.key }.toSet())) saveHidden()
        feed.value = active.asSequence()
            .filterNot { it.packageName in systemPackages || it.key in hidden }
            .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            .filterNot(::awaitingIncoming)
            .sortedByDescending { it.postTime }.toList()
    }

    override fun onListenerConnected() {
        hidden.clear()
        hidden.addAll(prefs.getStringSet("dismissed", emptySet()).orEmpty())
        listener = this
        refresh()
    }
    override fun onNotificationPosted(sbn: StatusBarNotification) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (hidden.remove(sbn.key)) saveHidden()
        refresh()
    }
    override fun onListenerDisconnected() {
        if (listener === this) {
            listener = null
            feed.value = null
        }
    }
}
