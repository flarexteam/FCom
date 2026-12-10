package az.flare.fcom.call

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.Manifest
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import az.flare.fcom.R
import az.flare.fcom.data.Notifier

class CallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_HANGUP) {
            CallManager.hangup()
            stopSelf()
            return START_NOT_STICKY
        }
        Notifier.ensureChannels(this)
        val s = CallManager.state.value
        val open = PendingIntent.getActivity(
            this, 10, CallActivity.open(this), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hang = PendingIntent.getService(
            this, 11, Intent(this, CallService::class.java).setAction(ACTION_HANGUP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = NotificationCompat.Builder(this, Notifier.CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_fcom)
            .setContentTitle(s.peerName)
            .setContentText(if (s.video) "Video zəng" else "Səsli zəng")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "Bitir", hang)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            val cam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (s.video && cam) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            startForeground(Notifier.ONGOING_NOTIFICATION_ID, n, type)
        } else {
            startForeground(Notifier.ONGOING_NOTIFICATION_ID, n)
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val ACTION_HANGUP = "az.flare.fcom.HANGUP"

        fun start(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, CallService::class.java)) }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, CallService::class.java))
        }
    }
}
