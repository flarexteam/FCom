package az.flare.fcom

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import az.flare.fcom.ui.AppSettings
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import az.flare.fcom.ui.auth.AuthViewModel
import az.flare.fcom.ui.auth.CodeScreen
import az.flare.fcom.ui.auth.LoginScreen
import az.flare.fcom.ui.home.HomeScreen
import az.flare.fcom.ui.theme.FComTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppSettings.init(this)
        setContent {
            FComTheme(dark) {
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
                        else -> HomeScreen(onToggleTheme = { dark = !dark }, onLogout = vm::logout)
                    }
                }
            }
        }
    }
}

