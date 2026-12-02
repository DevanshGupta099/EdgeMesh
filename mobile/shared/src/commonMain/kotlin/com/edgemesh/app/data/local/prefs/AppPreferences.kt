package com.edgemesh.app.data.local.prefs

import com.edgemesh.app.data.remote.GatewayConfig
import com.edgemesh.app.data.remote.TransportMode
import com.edgemesh.app.domain.model.HardwareDelegate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class UserRole(val displayName: String) {
    INSPECTOR("Field Inspector"),
    ML_ENGINEER("ML Engineer"),
    ORG_ADMIN("Org Admin"),
}

data class AppPreferencesSnapshot(
    val isAuthenticated: Boolean = false,
    val userEmail: String? = null,
    val userRole: UserRole = UserRole.INSPECTOR,
    val orgId: String = DEFAULT_ORG_ID,
    val deviceId: String = DEFAULT_DEVICE_ID,
    val authToken: String? = null,
    val gatewayMode: TransportMode = TransportMode.SANDBOX_LOOPBACK,
    val gatewayBaseUrl: String = GatewayConfig.DEFAULT_GATEWAY_URL,
    val preferredDelegate: HardwareDelegate = HardwareDelegate.NPU,
) {
    companion object {
        const val DEFAULT_ORG_ID: String = "org-edgemesh-ind"
        const val DEFAULT_DEVICE_ID: String = "em-field-0001"
        const val SANDBOX_SESSION_PREFIX: String = "em-sandbox-"
    }
}

interface AppPreferences {
    val state: StateFlow<AppPreferencesSnapshot>

    fun snapshot(): AppPreferencesSnapshot = state.value

    fun setAuthSession(
        isAuthenticated: Boolean,
        userEmail: String?,
        userRole: UserRole,
        orgId: String,
        authToken: String?,
    )

    fun clearAuthSession()

    fun setGatewayMode(mode: TransportMode)

    fun setGatewayBaseUrl(baseUrl: String)

    fun setAuthToken(authToken: String?)

    fun setPreferredDelegate(delegate: HardwareDelegate)
}

class InMemoryAppPreferences(
    initial: AppPreferencesSnapshot = AppPreferencesSnapshot(),
) : AppPreferences {

    private val _state = MutableStateFlow(initial)
    override val state: StateFlow<AppPreferencesSnapshot> = _state.asStateFlow()

    override fun setAuthSession(
        isAuthenticated: Boolean,
        userEmail: String?,
        userRole: UserRole,
        orgId: String,
        authToken: String?,
    ) {
        _state.update { current ->
            current.copy(
                isAuthenticated = isAuthenticated,
                userEmail = userEmail,
                userRole = userRole,
                orgId = orgId.ifBlank { AppPreferencesSnapshot.DEFAULT_ORG_ID },
                authToken = authToken,
            )
        }
    }

    override fun clearAuthSession() {
        _state.update { current ->
            current.copy(
                isAuthenticated = false,
                userEmail = null,
                authToken = null,
            )
        }
    }

    override fun setGatewayMode(mode: TransportMode) {
        _state.update { it.copy(gatewayMode = mode) }
    }

    override fun setGatewayBaseUrl(baseUrl: String) {
        _state.update { it.copy(gatewayBaseUrl = baseUrl) }
    }

    override fun setAuthToken(authToken: String?) {
        _state.update { it.copy(authToken = authToken?.takeIf { token -> token.isNotBlank() }) }
    }

    override fun setPreferredDelegate(delegate: HardwareDelegate) {
        _state.update { it.copy(preferredDelegate = delegate) }
    }
}

expect fun createPlatformAppPreferences(): AppPreferences
