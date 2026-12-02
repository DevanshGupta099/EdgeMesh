package com.edgemesh.app.data.local.prefs

import com.edgemesh.app.data.remote.GatewayConfig
import com.edgemesh.app.data.remote.TransportMode
import com.edgemesh.app.domain.model.HardwareDelegate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults

class IosAppPreferences(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : AppPreferences {

    private val _state: MutableStateFlow<AppPreferencesSnapshot>

    init {
        val stableDeviceId = defaults.stringForKey(KEY_DEVICE_ID)?.takeIf { it.isNotBlank() }
            ?: "em-ios-${NSUUID().UUIDString.take(8).lowercase()}".also { generated ->
                defaults.setObject(generated, forKey = KEY_DEVICE_ID)
                defaults.synchronize()
            }

        val roleName = defaults.stringForKey(KEY_USER_ROLE)
        val role = UserRole.entries.firstOrNull { it.name == roleName } ?: UserRole.INSPECTOR

        val modeName = defaults.stringForKey(KEY_GATEWAY_MODE)
        val mode = TransportMode.entries.firstOrNull { it.name == modeName }
            ?: TransportMode.SANDBOX_LOOPBACK

        val delegateName = defaults.stringForKey(KEY_PREFERRED_DELEGATE)
        val delegate = HardwareDelegate.entries.firstOrNull { it.name == delegateName }
            ?: HardwareDelegate.NPU

        _state = MutableStateFlow(
            AppPreferencesSnapshot(
                isAuthenticated = defaults.boolForKey(KEY_IS_AUTHENTICATED),
                userEmail = defaults.stringForKey(KEY_USER_EMAIL),
                userRole = role,
                orgId = defaults.stringForKey(KEY_ORG_ID)?.takeIf { it.isNotBlank() }
                    ?: AppPreferencesSnapshot.DEFAULT_ORG_ID,
                deviceId = stableDeviceId,
                authToken = defaults.stringForKey(KEY_AUTH_TOKEN)?.takeIf { it.isNotBlank() },
                gatewayMode = mode,
                gatewayBaseUrl = defaults.stringForKey(KEY_GATEWAY_URL)?.takeIf { it.isNotBlank() }
                    ?: GatewayConfig.DEFAULT_GATEWAY_URL,
                preferredDelegate = delegate,
            ),
        )
    }

    override val state: StateFlow<AppPreferencesSnapshot> = _state.asStateFlow()

    override fun setAuthSession(
        isAuthenticated: Boolean,
        userEmail: String?,
        userRole: UserRole,
        orgId: String,
        authToken: String?,
    ) {
        val cleanOrgId = orgId.trim().ifBlank { AppPreferencesSnapshot.DEFAULT_ORG_ID }
        val cleanEmail = userEmail?.trim()?.takeIf { it.isNotBlank() }
        val cleanToken = authToken?.trim()?.takeIf { it.isNotBlank() }

        defaults.setBool(isAuthenticated, forKey = KEY_IS_AUTHENTICATED)
        if (cleanEmail != null) {
            defaults.setObject(cleanEmail, forKey = KEY_USER_EMAIL)
        } else {
            defaults.removeObjectForKey(KEY_USER_EMAIL)
        }
        defaults.setObject(userRole.name, forKey = KEY_USER_ROLE)
        defaults.setObject(cleanOrgId, forKey = KEY_ORG_ID)
        if (cleanToken != null) {
            defaults.setObject(cleanToken, forKey = KEY_AUTH_TOKEN)
        } else {
            defaults.removeObjectForKey(KEY_AUTH_TOKEN)
        }
        defaults.synchronize()

        _state.update { current ->
            current.copy(
                isAuthenticated = isAuthenticated,
                userEmail = cleanEmail,
                userRole = userRole,
                orgId = cleanOrgId,
                authToken = cleanToken,
            )
        }
    }

    override fun clearAuthSession() {
        defaults.setBool(false, forKey = KEY_IS_AUTHENTICATED)
        defaults.removeObjectForKey(KEY_USER_EMAIL)
        defaults.removeObjectForKey(KEY_AUTH_TOKEN)
        defaults.synchronize()

        _state.update { current ->
            current.copy(
                isAuthenticated = false,
                userEmail = null,
                authToken = null,
            )
        }
    }

    override fun setGatewayMode(mode: TransportMode) {
        defaults.setObject(mode.name, forKey = KEY_GATEWAY_MODE)
        defaults.synchronize()
        _state.update { it.copy(gatewayMode = mode) }
    }

    override fun setGatewayBaseUrl(baseUrl: String) {
        defaults.setObject(baseUrl, forKey = KEY_GATEWAY_URL)
        defaults.synchronize()
        _state.update { it.copy(gatewayBaseUrl = baseUrl) }
    }

    override fun setAuthToken(authToken: String?) {
        val cleanToken = authToken?.trim()?.takeIf { it.isNotBlank() }
        if (cleanToken != null) {
            defaults.setObject(cleanToken, forKey = KEY_AUTH_TOKEN)
        } else {
            defaults.removeObjectForKey(KEY_AUTH_TOKEN)
        }
        defaults.synchronize()
        _state.update { it.copy(authToken = cleanToken) }
    }

    override fun setPreferredDelegate(delegate: HardwareDelegate) {
        defaults.setObject(delegate.name, forKey = KEY_PREFERRED_DELEGATE)
        defaults.synchronize()
        _state.update { it.copy(preferredDelegate = delegate) }
    }

    private companion object {
        const val KEY_IS_AUTHENTICATED = "edgemesh_is_authenticated"
        const val KEY_USER_EMAIL = "edgemesh_user_email"
        const val KEY_USER_ROLE = "edgemesh_user_role"
        const val KEY_ORG_ID = "edgemesh_org_id"
        const val KEY_DEVICE_ID = "edgemesh_device_id"
        const val KEY_AUTH_TOKEN = "edgemesh_auth_token"
        const val KEY_GATEWAY_MODE = "edgemesh_gateway_mode"
        const val KEY_GATEWAY_URL = "edgemesh_gateway_base_url"
        const val KEY_PREFERRED_DELEGATE = "edgemesh_preferred_delegate"
    }
}

actual fun createPlatformAppPreferences(): AppPreferences = IosAppPreferences()
