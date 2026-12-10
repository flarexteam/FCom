package az.flare.fcom.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import az.flare.fcom.MainActivity
import az.flare.fcom.R
import az.flare.fcom.call.CallActivity

object Notifier {
    const val CH_MESSAGES = "messages"
    const val CH_CALLS = "calls_v1"
    const val CH_ONGOING = "ongoing_call"
    const val KEY_REPLY = "reply_text"
    const val EXTRA_CONV = "conv"
    const val EXTRA_GROUP = "group"
    const val EXTRA_PEER = "peer"
    const val EXTRA_TITLE = "title"
    const val CALL_NOTIFICATION_ID = 7001
    const val ONGOING_NOTIFICATION_ID = 7002

    fun convNotificationId(conv: String) = conv.hashCode()

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_MESSAGES, "Mesajlar", NotificationManager.IMPORTANCE_HIGH)
        )
        val ring = NotificationChannel(CH_CALLS, "Gələn zənglər", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIC)
                    .build()
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 600, 800, 600)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(ring)
        nm.createNotificationChannel(
            NotificationChannel(CH_ONGOING, "Davam edən zəng", NotificationManager.IMPORTANCE_LOW)
        )
    }

    fun showMessage(
        ctx: Context,
        conv: String,
        group: Boolean,
        peerUid: String,
        title: String,
        sender: String,
        text: String
    ) {
        ensureChannels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val id = convNotificationId(conv)
        val existing = nm.activeNotifications.firstOrNull { it.id == id }?.notification
        val style = existing?.let { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it) }
            ?: NotificationCompat.MessagingStyle(Person.Builder().setName("Mən").build()).also {
                if (group) {
                    it.isGroupConversation = true
                    it.conversationTitle = title
                }
            }
        style.addMessage(text, System.currentTimeMillis(), Person.Builder().setName(sender).build())

        val extras = Intent().putExtra(EXTRA_CONV, conv).putExtra(EXTRA_GROUP, group)
            .putExtra(EXTRA_PEER, peerUid).putExtra(EXTRA_TITLE, title)

        val replyIntent = Intent(ctx, ReplyReceiver::class.java).putExtras(extras)
        val replyPending = PendingIntent.getBroadcast(
            ctx, id, replyIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val replyAction = NotificationCompat.Action.Builder(0, "Cavab yaz", replyPending)
            .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Mesaj yaz").build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setAllowGeneratedReplies(true)
            .build()

        val readIntent = Intent(ctx, MarkReadReceiver::class.java).putExtras(extras)
        val readPending = PendingIntent.getBroadcast(
            ctx, id, readIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val readAction = NotificationCompat.Action.Builder(0, "Oxundu", readPending)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .build()

        val open = PendingIntent.getActivity(
            ctx, id, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val n = NotificationCompat.Builder(ctx, CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_fcom)
            .setStyle(style)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(replyAction)
            .addAction(readAction)
            .build()
        nm.notify(id, n)
    }

    fun showIncomingCall(ctx: Context, callId: String, name: String, video: Boolean) {
        ensureChannels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val full = PendingIntent.getActivity(
            ctx, 1, CallActivity.incoming(ctx, callId, name, video),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val accept = PendingIntent.getActivity(
            ctx, 2, CallActivity.accept(ctx, callId, name, video),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val decline = PendingIntent.getBroadcast(
            ctx, 3,
            Intent(ctx, CallDeclineReceiver::class.java).putExtra("callId", callId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val person = Person.Builder().setName(name).setImportant(true).build()
        val n = NotificationCompat.Builder(ctx, CH_CALLS)
            .setSmallIcon(R.drawable.ic_stat_fcom)
            .setContentTitle(name)
            .setContentText(if (video) "Gələn video zəng" else "Gələn zəng")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(45000)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person, decline, accept).setIsVideo(video))
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT
        nm.notify(CALL_NOTIFICATION_ID, n)
    }

    fun cancelCall(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancel(CALL_NOTIFICATION_ID)
    }
}
