package com.edgemesh.app.feature.auth

import androidx.lifecycle.ViewModel
import com.edgemesh.app.data.local.prefs.AppPreferences
import com.edgemesh.app.data.local.prefs.AppPreferencesSnapshot
import com.edgemesh.app.data.local.prefs.UserRole
import com.edgemesh.app.data.remote.GatewayConfig
import com.edgemesh.app.data.remote.GatewayConfigStore
import com.edgemesh.app.data.remote.TransportMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AuthUiState(
    val email: String = "",
    val password: String = "",
    val orgId: String = AppPreferencesSnapshot.DEFAULT_ORG_ID,
    val gatewayUrl: String = GatewayConfig.DEFAULT_GATEWAY_URL,
    val selectedRole: UserRole = UserRole.INSPECTOR,
    val isCreateAccountMode: Boolean = false,
    val deviceId: String = AppPreferencesSnapshot.DEFAULT_DEVICE_ID,
    val errorMessage: String? = null,
)

class AuthViewModel(
    private val appPreferences: AppPreferences,
    private val gatewayConfigStore: GatewayConfigStore,
) : ViewModel() {

    private val initialPrefs = appPreferences.snapshot()

    private val _uiState = MutableStateFlow(
        AuthUiState(
            email = initialPrefs.userEmail.orEmpty(),
            orgId = initialPrefs.orgId,
            gatewayUrl = initialPrefs.gatewayBaseUrl,
            selectedRole = initialPrefs.userRole,
            deviceId = initialPrefs.deviceId,
        ),
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun onEmailChange(email: String) {
        _uiState.update { it.copy(email = email, errorMessage = null) }
    }

    fun onPasswordChange(password: String) {
        _uiState.update { it.copy(password = password, errorMessage = null) }
    }

    fun onOrgIdChange(orgId: String) {
        _uiState.update { it.copy(orgId = orgId, errorMessage = null) }
    }

    fun onGatewayUrlChange(gatewayUrl: String) {
        _uiState.update { it.copy(gatewayUrl = gatewayUrl, errorMessage = null) }
    }

    fun onSelectRole(role: UserRole) {
        _uiState.update { it.copy(selectedRole = role) }
    }

    fun toggleCreateAccountMode() {
        _uiState.update {
            it.copy(
                isCreateAccountMode = !it.isCreateAccountMode,
                errorMessage = null,
            )
        }
    }

    fun submitCredentials() {
        val current = _uiState.value
        val cleanEmail = current.email.trim()
        val cleanOrgId = current.orgId.trim()
        val cleanPassword = current.password

        when {
            cleanEmail.isBlank() || !cleanEmail.contains("@") -> {
                _uiState.update { it.copy(errorMessage = "Enter a valid operator email address.") }
                return
            }
            cleanPassword.length < 6 -> {
                _uiState.update { it.copy(errorMessage = "Password must be at least 6 characters.") }
                return
            }
            cleanOrgId.isBlank() -> {
                _uiState.update { it.copy(errorMessage = "Organization ID is required.") }
                return
            }
        }

        val cleanGatewayUrl = current.gatewayUrl.trim()
        if (cleanGatewayUrl.isNotBlank()) {
            gatewayConfigStore.setBaseUrl(cleanGatewayUrl)
        }
        val sessionToken = "em-sess-${cleanEmail.hashCode().toUInt().toString(16)}-${cleanOrgId.hashCode().toUInt().toString(16)}"

        appPreferences.setAuthSession(
            isAuthenticated = true,
            userEmail = cleanEmail,
            userRole = current.selectedRole,
            orgId = cleanOrgId,
            authToken = sessionToken,
        )
        gatewayConfigStore.setAuthToken(sessionToken)
    }

    fun continueInOfflineFieldMode() {
        val current = _uiState.value
        val cleanOrgId = current.orgId.trim().ifBlank { AppPreferencesSnapshot.DEFAULT_ORG_ID }
        val cleanGatewayUrl = current.gatewayUrl.trim()
        if (cleanGatewayUrl.isNotBlank()) {
            gatewayConfigStore.setBaseUrl(cleanGatewayUrl)
        }
        gatewayConfigStore.setMode(TransportMode.SANDBOX_LOOPBACK)
        gatewayConfigStore.setAuthToken(null)
        appPreferences.setAuthSession(
            isAuthenticated = true,
            userEmail = "field-inspector@offline.local",
            userRole = UserRole.INSPECTOR,
            orgId = cleanOrgId,
            authToken = null,
        )
    }
}
