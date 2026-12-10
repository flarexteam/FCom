package az.flare.fcom.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import az.flare.fcom.call.CallManager
import az.flare.fcom.call.CallPhase
import az.flare.fcom.call.CallState
import kotlinx.coroutines.delay
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
private fun VideoView(track: VideoTrack, mirror: Boolean, overlay: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val renderer = remember {
        SurfaceViewRenderer(context).apply {
            init(CallManager.eglBaseContext, null)
            setEnableHardwareScaler(true)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setZOrderMediaOverlay(overlay)
        }
    }
    DisposableEffect(renderer) { onDispose { runCatching { renderer.release() } } }
    DisposableEffect(track, renderer) {
        track.addSink(renderer)
        onDispose { runCatching { track.removeSink(renderer) } }
    }
    AndroidView(
        factory = { renderer },
        update = { it.setMirror(mirror) },
        modifier = modifier
    )
}

@Composable
private fun RoundButton(icon: ImageVector, color: Color, size: Int = 64, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size((size / 2).dp)) }
}

@Composable
fun CallScreen(
    state: CallState,
    local: VideoTrack?,
    remote: VideoTrack?,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onHangup: () -> Unit,
    onMute: () -> Unit,
    onSpeaker: () -> Unit,
    onCamera: () -> Unit,
    onSwitch: () -> Unit
) {
    var seconds by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state.phase, state.connectedAt) {
        while (state.phase == CallPhase.CONNECTED) {
            seconds = (SystemClock.elapsedRealtime() - state.connectedAt) / 1000
            delay(500)
        }
    }
    val status = when (state.phase) {
        CallPhase.INCOMING -> if (state.video) "Gələn video zəng" else "Gələn zəng"
        CallPhase.OUTGOING -> "Zəng edilir"
        CallPhase.CONNECTING -> "Qoşulur"
        CallPhase.CONNECTED -> formatDuration(seconds * 1000)
        CallPhase.ENDED -> state.note
        CallPhase.IDLE -> ""
    }
    val showVideo = state.video && remote != null && state.phase == CallPhase.CONNECTED

    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1A1A1A), Color(0xFF000000))))
    ) {
        if (showVideo) {
            VideoView(remote!!, mirror = false, overlay = false, modifier = Modifier.fillMaxSize())
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!showVideo) Spacer(Modifier.height(72.dp))
                if (!showVideo) {
                    Box(
                        Modifier.size(120.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Orange, DeepOrange))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            state.peerName.take(1).uppercase(),
                            color = Color.Black,
                            fontSize = 48.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                }
                Text(state.peerName, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(status, color = Color.White.copy(alpha = 0.75f), fontSize = 16.sp)
            }
            when (state.phase) {
                CallPhase.INCOMING -> Row(
                    Modifier.fillMaxWidth().padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RoundButton(Icons.Default.CallEnd, Color(0xFFE53935), 72, onDecline)
                    RoundButton(if (state.video) Icons.Default.Videocam else Icons.Default.Call, Color(0xFF2E7D32), 72, onAccept)
                }

                CallPhase.ENDED, CallPhase.IDLE -> Unit
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 20.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        RoundButton(
                            if (state.muted) Icons.Default.MicOff else Icons.Default.Mic,
                            if (state.muted) Color(0xFFE53935) else Color(0x44FFFFFF),
                            56,
                            onMute
                        )
                        RoundButton(
                            if (state.speaker) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                            if (state.speaker) Orange else Color(0x44FFFFFF),
                            56,
                            onSpeaker
                        )
                        if (state.video && local != null) {
                            RoundButton(
                                if (state.cameraOn) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                if (state.cameraOn) Color(0x44FFFFFF) else Color(0xFFE53935),
                                56,
                                onCamera
                            )
                            RoundButton(Icons.Default.Cameraswitch, Color(0x44FFFFFF), 56, onSwitch)
                        }
                    }
                    RoundButton(Icons.Default.CallEnd, Color(0xFFE53935), 72, onHangup)
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        if (state.video && local != null && state.cameraOn && state.phase != CallPhase.INCOMING) {
            Box(
                Modifier.statusBarsPadding().padding(16.dp).size(width = 110.dp, height = 160.dp)
                    .clip(RoundedCornerShape(14.dp)).align(Alignment.TopEnd)
            ) {
                VideoView(local, mirror = state.front, overlay = true, modifier = Modifier.fillMaxSize())
            }
        }
    }
}
