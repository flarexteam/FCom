package az.flare.fcom.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import az.flare.fcom.data.CodeApi
import az.flare.fcom.data.CodeException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class AuthState(
    val loading: Boolean = false,
    val error: String? = null,
    val loggedIn: Boolean = false,
    val awaitingCode: Boolean = false,
    val email: String = ""
)

class AuthViewModel : ViewModel() {
    private val auth = FirebaseAuth.getInstance()
    private val _state = MutableStateFlow(
        AuthState(loggedIn = auth.currentUser?.isEmailVerified == true)
    )
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                block()
            } catch (e: Exception) {
                _state.update { it.copy(error = message(e)) }
            }
            _state.update { it.copy(loading = false) }
        }
    }

    private fun message(e: Exception): String = when (e) {
        is CodeException -> e.message ?: "Xəta"
        is FirebaseAuthWeakPasswordException -> "Parol ən azı 6 simvol olmalıdır"
        is FirebaseAuthInvalidCredentialsException -> "Email və ya parol yanlışdır"
        is FirebaseAuthInvalidUserException -> "İstifadəçi tapılmadı"
        is FirebaseAuthUserCollisionException -> "Bu email artıq qeydiyyatdadır"
        is FirebaseNetworkException, is java.io.IOException -> "İnternet bağlantısı yoxdur"
        else -> "Xəta: ${e.localizedMessage}"
    }

    private suspend fun token(): String = auth.currentUser!!.getIdToken(false).await().token!!

    private fun check(email: String, pass: String) {
        if (!email.contains("@") || pass.length < 6) {
            throw CodeException("Email düzgün deyil və ya parol 6 simvoldan qısadır")
        }
    }

    fun register(email: String, pass: String) = run {
        check(email, pass)
        auth.createUserWithEmailAndPassword(email, pass).await()
        CodeApi.send(token())
        _state.update { it.copy(awaitingCode = true, email = email) }
    }

    fun login(email: String, pass: String) = run {
        check(email, pass)
        auth.signInWithEmailAndPassword(email, pass).await()
        val user = auth.currentUser!!
        user.reload().await()
        if (user.isEmailVerified) {
            _state.update { it.copy(loggedIn = true) }
        } else {
            CodeApi.send(token())
            _state.update { it.copy(awaitingCode = true, email = email) }
        }
    }

    fun googleSignIn(idToken: String) = run {
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
        _state.update { it.copy(loggedIn = true) }
    }

    fun verify(code: String) = run {
        CodeApi.verify(token(), code)
        val user = auth.currentUser!!
        user.reload().await()
        user.getIdToken(true).await()
        if (user.isEmailVerified) {
            _state.update { it.copy(loggedIn = true, awaitingCode = false) }
        } else {
            throw CodeException("Təsdiq alınmadı")
        }
    }

    fun resend() = run { CodeApi.send(token()) }

    fun cancelCode() {
        auth.signOut()
        _state.value = AuthState()
    }

    fun logout() {
        auth.signOut()
        _state.value = AuthState()
    }

    fun setError(message: String) {
        _state.update { it.copy(error = message) }
    }
}
