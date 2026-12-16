package ai.antigem.fastai.viewmodel

import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ai.antigem.fastai.data.model.UserProfile
import ai.antigem.fastai.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    val isSignUp: Boolean = false,
    val isForgotPasswordMode: Boolean = false,
    val isFirebaseConfigured: Boolean = true,
    val currentUser: UserProfile? = null,
    val isEmailVerified: Boolean = false,
    val verificationSent: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val showConfigGuide: Boolean = false,
    /** Set when a persisted session is revoked (account banned) so the UI can route back to auth. */
    val sessionRevoked: Boolean = false
)

class AuthViewModel @JvmOverloads constructor(
    private val authRepository: AuthRepository = AuthRepository.getInstance()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        checkSession()
    }

    fun checkSession() {
        val configured = authRepository.isFirebaseConfigured()
        val email = authRepository.getCurrentUserEmail()
        val uid = authRepository.getCurrentUserId()
        val displayName = authRepository.getCurrentUserDisplayName()
        val isVerified = authRepository.isEmailVerified()

        _uiState.value = _uiState.value.copy(
            isFirebaseConfigured = configured,
            isEmailVerified = isVerified,
            currentUser = if (email != null && uid != null) {
                UserProfile(
                    uid = uid,
                    email = email,
                    displayName = if (!displayName.isNullOrBlank()) displayName else email.substringBefore("@")
                )
            } else null
        )

        // Ban enforcement for a persisted Firebase session: if the admin panel
        // has banned this account, sign out and surface the suspended message
        // on the auth screen. A failed read (offline etc.) leaves the session
        // untouched — isUserBanned fails safe to false.
        if (uid != null && email != null && !authRepository.isGuestSession()) {
            viewModelScope.launch {
                if (authRepository.isUserBanned(uid)) {
                    authRepository.signOut()
                    _uiState.value = _uiState.value.copy(
                        currentUser = null,
                        isEmailVerified = false,
                        sessionRevoked = true,
                        errorMessage = "Your account has been suspended. Please contact support if you believe this is a mistake."
                    )
                }
            }
        }
    }

    fun consumeSessionRevoked() {
        _uiState.value = _uiState.value.copy(sessionRevoked = false)
    }

    fun toggleSignUpMode() {
        _uiState.value = _uiState.value.copy(
            isSignUp = !_uiState.value.isSignUp,
            isForgotPasswordMode = false,
            errorMessage = null,
            successMessage = null
        )
    }

    fun toggleForgotPasswordMode(enabled: Boolean? = null) {
        val next = enabled ?: !_uiState.value.isForgotPasswordMode
        _uiState.value = _uiState.value.copy(
            isForgotPasswordMode = next,
            errorMessage = null,
            successMessage = null
        )
    }

    fun toggleConfigGuide(show: Boolean? = null) {
        val next = show ?: !_uiState.value.showConfigGuide
        _uiState.value = _uiState.value.copy(showConfigGuide = next)
    }

    fun signInWithEmail(email: String, pass: String, onSuccess: () -> Unit) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || pass.isBlank()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please enter both email and password")
            return
        }

        if (!isValidEmail(cleanEmail)) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please enter a valid email address")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            val result = authRepository.signInWithEmail(cleanEmail, pass)
            result.onSuccess { profile ->
                val verified = authRepository.isEmailVerified()
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    currentUser = profile,
                    isEmailVerified = verified,
                    errorMessage = null
                )
                onSuccess()
            }.onFailure { ex ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = ex.message ?: "Sign in failed"
                )
            }
        }
    }

    fun signUpWithEmail(
        email: String,
        pass: String,
        confirmPass: String,
        displayName: String = "",
        onSuccess: () -> Unit
    ) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || pass.isBlank()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please enter both email and password")
            return
        }
        if (!isValidEmail(cleanEmail)) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please enter a valid email address (e.g. name@domain.com)")
            return
        }
        if (pass.length < 6) {
            _uiState.value = _uiState.value.copy(errorMessage = "Password must be at least 6 characters")
            return
        }
        if (pass != confirmPass) {
            _uiState.value = _uiState.value.copy(errorMessage = "Passwords do not match")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            val result = authRepository.signUpWithEmail(cleanEmail, pass, displayName)
            result.onSuccess { profile ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    currentUser = profile,
                    verificationSent = true,
                    successMessage = "Account created! Verification email sent to $cleanEmail.",
                    errorMessage = null
                )
                onSuccess()
            }.onFailure { ex ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = ex.message ?: "Sign up failed"
                )
            }
        }
    }

    fun sendEmailVerification() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val result = authRepository.sendEmailVerification()
            result.onSuccess {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    verificationSent = true,
                    successMessage = "Verification link resent to your email address."
                )
            }.onFailure { ex ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = ex.message ?: "Failed to send verification email"
                )
            }
        }
    }

    fun sendPasswordReset(email: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !isValidEmail(cleanEmail)) {
            _uiState.value = _uiState.value.copy(errorMessage = "Enter a valid email address to reset password")
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            val result = authRepository.sendPasswordReset(cleanEmail)
            result.onSuccess {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    successMessage = "Password reset instructions sent to $cleanEmail",
                    errorMessage = null
                )
            }.onFailure { ex ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = ex.message ?: "Failed to send reset email"
                )
            }
        }
    }

    fun signInWithGoogle(idToken: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            val result = authRepository.signInWithGoogle(idToken)
            result.onSuccess { profile ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    currentUser = profile,
                    errorMessage = null
                )
                onSuccess()
            }.onFailure { ex ->
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = ex.message ?: "Google sign in failed"
                )
            }
        }
    }

    fun signInAsGuest(onSuccess: () -> Unit) {
        val guest = authRepository.signInAsGuest()
        _uiState.value = _uiState.value.copy(
            currentUser = guest,
            errorMessage = null,
            successMessage = "Signed in as Guest (Offline Mode)"
        )
        onSuccess()
    }

    fun signOut(onComplete: () -> Unit) {
        authRepository.signOut()
        _uiState.value = AuthUiState(isFirebaseConfigured = authRepository.isFirebaseConfigured())
        onComplete()
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun clearSuccess() {
        _uiState.value = _uiState.value.copy(successMessage = null)
    }

    private fun isValidEmail(email: String): Boolean {
        return try {
            Patterns.EMAIL_ADDRESS.matcher(email).matches()
        } catch (_: Exception) {
            email.contains("@") && email.contains(".")
        }
    }
}
