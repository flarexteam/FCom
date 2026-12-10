package az.flare.fcom.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import az.flare.fcom.data.ContactPrefs

@Composable
internal fun PinSetupDialog(onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val valid = pin.length in 4..8 && pin == again
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Çat kilidi PIN-i") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { v -> pin = v.filter { it.isDigit() }.take(8) },
                    label = { Text("PIN (4-8 rəqəm)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
                OutlinedTextField(
                    value = again,
                    onValueChange = { v -> again = v.filter { it.isDigit() }.take(8) },
                    label = { Text("PIN təkrar") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
            }
        },
        confirmButton = { TextButton(onClick = { onDone(pin) }, enabled = valid) { Text("Yadda saxla") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Ləğv et") } }
    )
}

@Composable
internal fun ChatLockSwitch(chatId: String) {
    ContactPrefs.init(LocalContext.current)
    var setup by remember { mutableStateOf(false) }
    val locked = ContactPrefs.isLocked(chatId)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Çat kilidi", Modifier.weight(1f))
        Switch(
            checked = locked,
            onCheckedChange = { on ->
                if (!on) ContactPrefs.setLocked(chatId, false)
                else if (ContactPrefs.hasPin()) ContactPrefs.setLocked(chatId, true)
                else setup = true
            }
        )
    }
    if (setup) {
        PinSetupDialog(onDismiss = { setup = false }) { pin ->
            ContactPrefs.setPin(pin)
            ContactPrefs.setLocked(chatId, true)
            setup = false
        }
    }
}

@Composable
internal fun ChatLockGate(title: String, onUnlocked: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }

    fun biometric() {
        if (activity == null) return
        val can = BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) return
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onUnlocked()
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Çat kilidi")
                .setSubtitle(title)
                .setNegativeButtonText("PIN ilə aç")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .build()
        )
    }

    val deviceCredential = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            ContactPrefs.clearPin()
            resetting = true
        }
    }

    LaunchedEffect(Unit) { biometric() }
    BackHandler(onBack = onCancel)

    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Lock, null, tint = Orange, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text("Bu çat kilidlidir", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = pin,
            onValueChange = { v ->
                pin = v.filter { it.isDigit() }.take(8)
                error = false
            },
            label = { Text("PIN") },
            singleLine = true,
            isError = error,
            supportingText = if (error) ({ Text("PIN yanlışdır") }) else null,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { if (ContactPrefs.checkPin(pin)) onUnlocked() else error = true },
            enabled = pin.length >= 4,
            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Color.Black)
        ) { Text("Aç") }
        TextButton(onClick = { biometric() }) { Text("Barmaq izi ilə aç") }
        TextButton(onClick = {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            val intent = km.createConfirmDeviceCredentialIntent("Çat kilidi", "PIN-i sıfırlamaq üçün telefonun ekran kilidini təsdiqlə")
            if (intent == null) {
                Toast.makeText(context, "Telefonda ekran kilidi qurulmayıb", Toast.LENGTH_SHORT).show()
            } else {
                deviceCredential.launch(intent)
            }
        }) { Text("PIN-i unutdum") }
    }
    if (resetting) {
        PinSetupDialog(onDismiss = { resetting = false }) { newPin ->
            ContactPrefs.setPin(newPin)
            resetting = false
            onUnlocked()
        }
    }
}
