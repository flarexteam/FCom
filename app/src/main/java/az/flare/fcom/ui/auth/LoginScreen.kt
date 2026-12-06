package az.flare.fcom.ui.auth

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import az.flare.fcom.R
import az.flare.fcom.ui.components.AnimatedGradientBox
import az.flare.fcom.ui.components.FLogo
import az.flare.fcom.ui.components.FTextField
import az.flare.fcom.ui.components.GradientButton
import az.flare.fcom.ui.theme.Orange
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.launch

private suspend fun googleToken(context: Context): String {
    val option = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(false)
        .setServerClientId(context.getString(R.string.web_client_id))
        .build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val result = CredentialManager.create(context).getCredential(context, request)
    return GoogleIdTokenCredential.createFrom(result.credential.data).idToken
}

@Composable
fun LoginScreen(vm: AuthViewModel, s: AuthState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var register by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var pass by rememberSaveable { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    AnimatedGradientBox(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            FLogo()
            Spacer(Modifier.height(6.dp))
            Text("Flare ilə rabitə", color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
            Spacer(Modifier.height(32.dp))

            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(700)) + slideInVertically(tween(700)) { it / 3 }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FTextField(email, { email = it }, "Email", keyboard = KeyboardType.Email)
                    FTextField(pass, { pass = it }, "Parol", password = true)

                    AnimatedVisibility(visible = s.error != null) {
                        Text(s.error ?: "", color = MaterialTheme.colorScheme.error)
                    }

                    GradientButton(
                        text = if (register) "Qeydiyyatdan keç" else "Daxil ol",
                        onClick = {
                            if (register) vm.register(email.trim(), pass) else vm.login(email.trim(), pass)
                        },
                        loading = s.loading
                    )

                    TextButton(
                        onClick = { register = !register },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(
                            if (register) "Hesabın var? Daxil ol" else "Hesabın yoxdur? Qeydiyyat",
                            color = Orange
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HorizontalDivider(Modifier.weight(1f))
                        Text("  və  ", color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f))
                        HorizontalDivider(Modifier.weight(1f))
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                try {
                                    vm.googleSignIn(googleToken(context))
                                } catch (e: Exception) {
                                    vm.setError("Google girişi alınmadı")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Orange)
                    ) {
                        Text("Google ilə davam et", color = MaterialTheme.colorScheme.onBackground)
                    }
                }
            }
        }
    }
}
