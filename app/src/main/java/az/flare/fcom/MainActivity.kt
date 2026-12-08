package az.flare.fcom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import az.flare.fcom.ui.AppSettings
import az.flare.fcom.ui.FlareTheme
import az.flare.fcom.ui.MainScreen
import az.flare.fcom.ui.auth.AuthViewModel
import az.flare.fcom.ui.auth.CodeScreen
import az.flare.fcom.ui.auth.LoginScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppSettings.init(this)
        setContent {
            FlareTheme {
                val vm: AuthViewModel = viewModel()
                val s by vm.state.collectAsState()
                val page = when {
                    s.loggedIn -> 2
                    s.awaitingCode -> 1
                    else -> 0
                }
                Crossfade(targetState = page, label = "nav") { p ->
                    when (p) {
                        0 -> LoginScreen(vm, s)
                        1 -> CodeScreen(vm, s)
                        else -> MainScreen(onLogout = vm::logout)
                    }
                }
            }
        }
    }
}