package az.flare.fcom.data

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import az.flare.fcom.profile.ProfileStore
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifier.KEY_REPLY)?.toString()?.trim()
        val convId = intent.getStringExtra(Notifier.EXTRA_CONV) ?: return
        val group = intent.getBooleanExtra(Notifier.EXTRA_GROUP, false)
        val peer = intent.getStringExtra(Notifier.EXTRA_PEER).orEmpty()
        val title = intent.getStringExtra(Notifier.EXTRA_TITLE).orEmpty()
        val nm = context.getSystemService(NotificationManager::class.java)
        val id = Notifier.convNotificationId(convId)
        if (text.isNullOrEmpty()) {
            nm.cancel(id)
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val profile = ProfileStore(context).load()
                val conv = Conversation(convId, title, group, if (group) null else peer, "")
                FireRepo.send(conv, MsgKind.TEXT, text, "", 0, 0, profile.name.ifBlank { profile.code })
                val old = nm.activeNotifications.firstOrNull { it.id == id }?.notification
                val style = old?.let { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it) }
                if (style != null) {
                    style.addMessage(text, System.currentTimeMillis(), null as Person?)
                    val n = NotificationCompat.Builder(context, Notifier.CH_MESSAGES)
                        .setSmallIcon(az.flare.fcom.R.drawable.ic_stat_fcom)
                        .setStyle(style)
                        .setOnlyAlertOnce(true)
                        .setAutoCancel(true)
                        .build()
                    nm.notify(id, n)
                } else {
                    nm.cancel(id)
                }
            } catch (e: Exception) {
                nm.cancel(id)
                CoroutineScope(Dispatchers.Main).launch {
                    Toast.makeText(context, "Mesaj göndərilmədi", Toast.LENGTH_SHORT).show()
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class MarkReadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val convId = intent.getStringExtra(Notifier.EXTRA_CONV) ?: return
        val group = intent.getBooleanExtra(Notifier.EXTRA_GROUP, false)
        context.getSystemService(NotificationManager::class.java).cancel(Notifier.convNotificationId(convId))
        if (group) return
        val me = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val ref = FirebaseDatabase.getInstance().getReference("chats/$convId/messages")
                val snap = ref.orderByKey().limitToLast(50).get().await()
                val updates = hashMapOf<String, Any>()
                snap.children.forEach {
                    val sender = it.child("s").getValue(String::class.java)
                    val st = it.child("st").getValue(String::class.java)
                    if (sender != null && sender != me && st != "r") updates["${it.key}/st"] = "r"
                }
                if (updates.isNotEmpty()) ref.updateChildren(updates).await()
            } catch (e: Exception) {
            } finally {
                pending.finish()
            }
        }
    }
}

class CallDeclineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val callId = intent.getStringExtra("callId") ?: return
        Notifier.cancelCall(context)
        az.flare.fcom.call.CallManager.declineById(context, callId)
    }
}
