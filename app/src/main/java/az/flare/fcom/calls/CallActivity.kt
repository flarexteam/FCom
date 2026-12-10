package az.flare.fcom.call

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import az.flare.fcom.ui.CallScreen
import az.flare.fcom.ui.theme.FComTheme
import kotlinx.coroutines.delay

class CallActivity : ComponentActivity() {
    private var afterPermission: ((Boolean) -> Unit)? = null
    private var needVideo = false

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val audio = r[Manifest.permission.RECORD_AUDIO] == true || granted(Manifest.permission.RECORD_AUDIO)
        val cam = r[Manifest.permission.CAMERA] == true || granted(Manifest.permission.CAMERA)
        val action = afterPermission
        afterPermission = null
        if (!audio) {
            Toast.makeText(this, "Mikrofon icazəsi lazımdır", Toast.LENGTH_SHORT).show()
            if (CallManager.state.value.phase == CallPhase.INCOMING) CallManager.decline()
            if (!CallManager.isBusy()) finish()
        } else {
            action?.invoke(needVideo && cam)
        }
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun withPermissions(video: Boolean, then: (Boolean) -> Unit) {
        val need = buildList {
            if (!granted(Manifest.permission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
            if (video && !granted(Manifest.permission.CAMERA)) add(Manifest.permission.CAMERA)
        }
        if (need.isEmpty()) {
            then(video)
        } else {
            needVideo = video
            afterPermission = then
            permissions.launch(need.toTypedArray())
        }
    }

    private fun acceptCall() {
        val s = CallManager.state.value
        withPermissions(s.video) { cam -> CallManager.accept(this, cam) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (savedInstanceState == null) handle(intent)
        setContent {
            FComTheme(dark = true) {
                val s by CallManager.state.collectAsState()
                val local by CallManager.localVideo.collectAsState()
                val remote by CallManager.remoteVideo.collectAsState()
                LaunchedEffect(s.phase) {
                    if (s.phase == CallPhase.ENDED) {
                        delay(1200)
                        CallManager.reset()
                        finish()
                    }
                }
                BackHandler(enabled = s.phase != CallPhase.INCOMING) { moveTaskToBack(true) }
                CallScreen(
                    state = s,
                    local = local,
                    remote = remote,
                    onAccept = { acceptCall() },
                    onDecline = { CallManager.decline() },
                    onHangup = { CallManager.hangup() },
                    onMute = { CallManager.toggleMute() },
                    onSpeaker = { CallManager.toggleSpeaker() },
                    onCamera = { CallManager.toggleCamera() },
                    onSwitch = { CallManager.switchCamera() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent) {
        val callId = i.getStringExtra(EXTRA_CALL_ID).orEmpty()
        val name = i.getStringExtra(EXTRA_NAME).orEmpty()
        val video = i.getBooleanExtra(EXTRA_VIDEO, false)
        when (i.action) {
            ACTION_OUTGOING -> {
                val peer = i.getStringExtra(EXTRA_PEER).orEmpty()
                if (CallManager.isBusy()) return
                withPermissions(video) { cam -> CallManager.startOutgoing(this, peer, name, video && cam) }
            }

            ACTION_INCOMING -> CallManager.prepareIncoming(this, callId, name, video)
            ACTION_ACCEPT -> {
                CallManager.prepareIncoming(this, callId, name, video)
                acceptCall()
            }

            else -> if (!CallManager.isBusy()) finish()
        }
    }

    companion object {
        const val ACTION_OUTGOING = "az.flare.fcom.CALL_OUT"
        const val ACTION_INCOMING = "az.flare.fcom.CALL_IN"
        const val ACTION_ACCEPT = "az.flare.fcom.CALL_ACCEPT"
        const val ACTION_OPEN = "az.flare.fcom.CALL_OPEN"
        private const val EXTRA_CALL_ID = "callId"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_VIDEO = "video"
        private const val EXTRA_PEER = "peer"

        private fun base(ctx: Context, action: String) = Intent(ctx, CallActivity::class.java)
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        fun incoming(ctx: Context, callId: String, name: String, video: Boolean) =
            base(ctx, ACTION_INCOMING).putExtra(EXTRA_CALL_ID, callId).putExtra(EXTRA_NAME, name).putExtra(EXTRA_VIDEO, video)

        fun accept(ctx: Context, callId: String, name: String, video: Boolean) =
            base(ctx, ACTION_ACCEPT).putExtra(EXTRA_CALL_ID, callId).putExtra(EXTRA_NAME, name).putExtra(EXTRA_VIDEO, video)

        fun outgoing(ctx: Context, peerUid: String, name: String, video: Boolean) =
            base(ctx, ACTION_OUTGOING).putExtra(EXTRA_PEER, peerUid).putExtra(EXTRA_NAME, name).putExtra(EXTRA_VIDEO, video)

        fun open(ctx: Context) = base(ctx, ACTION_OPEN)
    }
}
