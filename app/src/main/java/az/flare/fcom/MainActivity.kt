package az.flare.fcom

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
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

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppSettings.init(this)
        if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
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