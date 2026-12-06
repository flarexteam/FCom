package az.flare.fcom.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import az.flare.fcom.ui.components.AnimatedGradientBox
import az.flare.fcom.ui.components.FLogo
import az.flare.fcom.ui.components.FTextField
import az.flare.fcom.ui.components.GradientButton
import az.flare.fcom.ui.theme.Orange
import kotlinx.coroutines.delay

@Composable
fun CodeScreen(vm: AuthViewModel, s: AuthState) {
    var code by rememberSaveable { mutableStateOf("") }
    var left by remember { mutableIntStateOf(30) }
    LaunchedEffect(left) {
        if (left > 0) {
            delay(1000)
            left--
        }
    }

    AnimatedGradientBox(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            FLogo(36.sp)
            Spacer(Modifier.height(24.dp))
            Text("Təsdiq kodu", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "${s.email} ünvanına 6 rəqəmli kod göndərildi",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
            )
            Spacer(Modifier.height(24.dp))
            FTextField(
                value = code,
                onChange = { if (it.length <= 6 && it.all(Char::isDigit)) code = it },
                label = "Kod",
                keyboard = KeyboardType.Number,
                textStyle = TextStyle(fontSize = 24.sp, letterSpacing = 8.sp, textAlign = TextAlign.Center)
            )
            if (s.error != null) {
                Spacer(Modifier.height(8.dp))
                Text(s.error, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(16.dp))
            GradientButton(
                text = "Təsdiqlə",
                onClick = { vm.verify(code) },
                enabled = code.length == 6,
                loading = s.loading
            )
            TextButton(
                onClick = {
                    vm.resend()
                    left = 30
                },
                enabled = left == 0
            ) {
                Text(if (left > 0) "Yenidən göndər ($left)" else "Yenidən göndər", color = Orange)
            }
            TextButton(onClick = vm::cancelCode) {
                Text("Geri", color = MaterialTheme.colorScheme.onBackground)
            }
        }
    }
}
