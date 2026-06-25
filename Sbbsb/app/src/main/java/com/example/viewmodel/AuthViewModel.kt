package com.example.viewmodel

import android.os.CountDownTimer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.MarketplaceRepository
import com.example.data.api.RetrofitClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AuthViewModel(private val repository: MarketplaceRepository) : ViewModel() {

    // Inputs
    val email = MutableStateFlow("")
    val password = MutableStateFlow("")
    val confirmPassword = MutableStateFlow("")
    val username = MutableStateFlow("")
    val otpCode = MutableStateFlow("")

    // Screens navigation & flow control
    private val _authState = MutableStateFlow<AuthState>(AuthState.Guest)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _successMessage = MutableStateFlow<String?>(null)
    val successMessage: StateFlow<String?> = _successMessage.asStateFlow()

    // OTP Rate limiting settings
    private val _otpCooldownSec = MutableStateFlow(0)
    val otpCooldownSec: StateFlow<Int> = _otpCooldownSec.asStateFlow()

    private var countdownTimer: CountDownTimer? = null
    private var otpResendAttemptsCount = 0

    init {
        // Tie to repository's current session
        viewModelScope.launch {
            repository.currentSession.collect { session ->
                if (session != null) {
                    _authState.value = AuthState.Authenticated
                } else {
                    _authState.value = AuthState.Guest
                }
            }
        }
    }

    fun clearMessages() {
        _error.value = null
        _successMessage.value = null
    }

    // Input Validations
    private fun validateEmail(mail: String): Boolean {
        val pattern = "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\$".toRegex()
        return mail.matches(pattern)
    }

    fun login() {
        val mail = email.value.trim()
        val pass = password.value

        if (mail.isEmpty() || pass.isEmpty()) {
            _error.value = "Email and Password cannot be empty."
            return
        }

        if (!validateEmail(mail)) {
            _error.value = "Please enter a valid email format."
            return
        }

        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            
            val result = repository.login(mail, pass)
            _isLoading.value = false
            
            result.onSuccess {
                _successMessage.value = "Welcome back!"
                clearInputs()
            }.onFailure { e ->
                _error.value = e.message ?: "Authentication failed."
            }
        }
    }

    fun signup() {
        val mail = email.value.trim()
        val pass = password.value
        val confirm = confirmPassword.value

        if (mail.isEmpty() || pass.isEmpty() || confirm.isEmpty()) {
            _error.value = "All fields are required."
            return
        }

        if (!validateEmail(mail)) {
            _error.value = "Invalid email format."
            return
        }

        if (pass.length < 6) {
            _error.value = "Password must be at least 6 characters."
            return
        }

        if (pass != confirm) {
            _error.value = "Passwords do not match."
            return
        }

        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null

            val result = repository.startSignup(mail, pass)
            _isLoading.value = false

            result.onSuccess {
                _authState.value = AuthState.OtpVerificationPending(mail)
                _successMessage.value = "Verification link and OTP initiated. Please enter code."
                startResendCooldown()
            }.onFailure { e ->
                val msg = e.message ?: "Signup request failed"
                if (msg.contains("limits") || msg.contains("maximum") || msg.contains("blocked")) {
                    _authState.value = AuthState.DeviceSignupBlocked(
                        "Signup Blocked: Maximum account limit of 2 accounts per physical device fingerprint has been exceeded. Sellora strictly monitors signup abuse."
                    )
                } else {
                    _error.value = msg
                }
            }
        }
    }

    fun verifyOtp(emailTarget: String) {
        val code = otpCode.value.trim()
        if (code.length < 4) {
            _error.value = "Please enter a valid OTP code."
            return
        }

        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null

            val result = repository.verifyOtp(emailTarget, code)
            _isLoading.value = false

            result.onSuccess {
                _authState.value = AuthState.Authenticated
                _successMessage.value = "Account verified successfully!"
                clearInputs()
            }.onFailure { e ->
                _error.value = e.message ?: "Verification failed. Please check the code."
            }
        }
    }

    fun resendOtp(emailTarget: String) {
        if (_otpCooldownSec.value > 0) return

        if (otpResendAttemptsCount >= 3) {
            _error.value = "Maximum resend limit reached for this session. Please try again after 1 hour."
            return
        }

        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null

            // Direct fallback logic since standard signup is running
            val result = repository.startSignup(emailTarget, password.value)
            _isLoading.value = false

            result.onSuccess {
                _successMessage.value = "A new OTP code has been dispatched."
                otpResendAttemptsCount++
                startResendCooldown()
            }.onFailure { e ->
                _error.value = e.message ?: "Could not resend OTP code."
            }
        }
    }

    private fun startResendCooldown() {
        countdownTimer?.cancel()
        _otpCooldownSec.value = 60
        countdownTimer = object : CountDownTimer(60000, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                _otpCooldownSec.value = (millisUntilFinished / 1000).toInt()
            }

            override fun onFinish() {
                _otpCooldownSec.value = 0
            }
        }.start()
    }

    fun startForgotPassword() {
        val mail = email.value.trim()
        if (mail.isEmpty() || !validateEmail(mail)) {
            _error.value = "Please enter a valid email address."
            return
        }

        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null

            try {
                // Call Supabase auth recovery
                val res = RetrofitClient.apiService.requestPasswordRecovery(
                    RetrofitClient.supabaseAnonKey,
                    mapOf("email" to mail)
                )
                _isLoading.value = false
                if (res.isSuccessful) {
                    _successMessage.value = "Recovery instructions have been sent to your email."
                } else {
                    _error.value = "Recovery error: ${res.code()}"
                }
            } catch (e: Exception) {
                _isLoading.value = false
                _error.value = "Network error: ${e.message}"
            }
        }
    }

    fun logout() {
        repository.logout()
        _authState.value = AuthState.Guest
    }

    private fun clearInputs() {
        email.value = ""
        password.value = ""
        confirmPassword.value = ""
        username.value = ""
        otpCode.value = ""
    }

    override fun onCleared() {
        super.onCleared()
        countdownTimer?.cancel()
    }
}

sealed interface AuthState {
    object Guest : AuthState
    object Authenticated : AuthState
    data class OtpVerificationPending(val email: String) : AuthState
    data class DeviceSignupBlocked(val reason: String) : AuthState
}
