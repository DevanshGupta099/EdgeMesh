package com.edgemesh.app.feature.auth

import androidx.lifecycle.ViewModel
import com.edgemesh.app.core.platform.ClockProvider
import com.edgemesh.app.core.platform.createPlatformClock
import com.edgemesh.app.data.local.prefs.AppPreferences
import com.edgemesh.app.data.local.prefs.AppPreferencesSnapshot
import com.edgemesh.app.data.local.prefs.UserRole
import com.edgemesh.app.data.remote.GatewayConfig
import com.edgemesh.app.data.remote.GatewayConfigStore
import com.edgemesh.app.data.remote.TransportMode
import com.edgemesh.app.domain.router.UuidV7Generator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AuthUiState(
    val email: String = "",
    val password: String = "",
    val orgId: String = AppPreferencesSnapshot.DEFAULT_ORG_ID,
    val gatewayUrl: String = GatewayConfig.DEFAULT_GATEWAY_URL,
    val bearerToken: String = "",
    val selectedRole: UserRole = UserRole.INSPECTOR,
    val isCreateAccountMode: Boolean = false,
    val deviceId: String = AppPreferencesSnapshot.DEFAULT_DEVICE_ID,
    val errorMessage: String? = null,
)

class AuthViewModel(
    private val appPreferences: AppPreferences,
    private val gatewayConfigStore: GatewayConfigStore,
    private val clock: ClockProvider = createPlatformClock(),
    private val uuidGenerator: UuidV7Generator = UuidV7Generator(clock = clock),
) : ViewModel() {

    private val initialPrefs = appPreferences.snapshot()

    private val _uiState = MutableStateFlow(
        AuthUiState(
            email = initialPrefs.userEmail.orEmpty(),
            orgId = initialPrefs.orgId,
            gatewayUrl = initialPrefs.gatewayBaseUrl,
            bearerToken = initialPrefs.authToken
                ?.takeUnless { it.startsWith(SANDBOX_SESSION_PREFIX) }
                .orEmpty(),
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

    fun onBearerTokenChange(token: String) {
        _uiState.update { it.copy(bearerToken = token, errorMessage = null) }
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
        val cleanBearerToken = current.bearerToken.trim().takeIf { it.isNotBlank() }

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

        // Real OIDC/JWT bearer tokens activate LIVE_GATEWAY mode; without one, stay strictly in
        // SANDBOX_LOOPBACK with an ephemeral UUIDv7 local session marker that EdgeMeshApiClient
        // never transmits as a Bearer header.
        val resolvedToken = if (cleanBearerToken != null) {
            gatewayConfigStore.setMode(TransportMode.LIVE_GATEWAY)
            cleanBearerToken
        } else {
            gatewayConfigStore.setMode(TransportMode.SANDBOX_LOOPBACK)
            "$SANDBOX_SESSION_PREFIX${uuidGenerator.generate()}"
        }

        appPreferences.setAuthSession(
            isAuthenticated = true,
            userEmail = cleanEmail,
            userRole = current.selectedRole,
            orgId = cleanOrgId,
            authToken = resolvedToken,
        )
        gatewayConfigStore.setAuthToken(resolvedToken)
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

    companion object {
        const val SANDBOX_SESSION_PREFIX: String = AppPreferencesSnapshot.SANDBOX_SESSION_PREFIX
    }
}
