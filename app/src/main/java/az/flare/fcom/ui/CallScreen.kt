package az.flare.fcom.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun CallScreen(name: String, video: Boolean, connected: Boolean = false, onEnd: (Long) -> Unit) {
    var seconds by remember { mutableLongStateOf(0L) }
    var muted by remember { mutableStateOf(false) }
    var speaker by remember { mutableStateOf(false) }
    var cameraOn by remember { mutableStateOf(video) }
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "scale"
    )

    BackHandler { onEnd(seconds) }
    LaunchedEffect(connected) {
        if (connected) {
            while (true) {
                delay(1000)
                seconds++
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0E0E0E), Color(0xFF3A1500))))
            .systemBarsPadding()
    ) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(64.dp))
            Box(
                Modifier.size(140.dp).scale(if (connected) 1f else pulse).background(AccentBrush, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = name.trim().firstOrNull()?.uppercase() ?: "?",
                    color = Color.White,
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(24.dp))
            Text(name, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                text = when {
                    connected -> formatDuration(seconds * 1000)
                    video -> "Video zəng edilir..."
                    else -> "Zəng edilir..."
                },
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 16.sp
            )
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                CallButton(if (muted) Icons.Default.MicOff else Icons.Default.Mic, muted) { muted = !muted }
                CallButton(Icons.Default.VolumeUp, speaker) { speaker = !speaker }
                if (video) {
                    CallButton(if (cameraOn) Icons.Default.Videocam else Icons.Default.VideocamOff, !cameraOn) {
                        cameraOn = !cameraOn
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            FloatingActionButton(
                onClick = { onEnd(seconds) },
                containerColor = Color(0xFFD32F2F),
                contentColor = Color.White
            ) { Icon(Icons.Default.CallEnd, null) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CallButton(icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(60.dp)
            .background(if (active) Color.White else Color.White.copy(alpha = 0.15f), CircleShape)
    ) {
        Icon(icon, null, tint = if (active) Color.Black else Color.White)
    }
}
