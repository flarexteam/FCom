package az.flare.fcom.call

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

object CallSetup {
    fun ensureFullScreen(ctx: Context) {
        if (Build.VERSION.SDK_INT < 34) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.canUseFullScreenIntent()) return
        val prefs = ctx.getSharedPreferences("call_setup", Context.MODE_PRIVATE)
        if (prefs.getBoolean("asked", false)) return
        prefs.edit().putBoolean("asked", true).apply()
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
