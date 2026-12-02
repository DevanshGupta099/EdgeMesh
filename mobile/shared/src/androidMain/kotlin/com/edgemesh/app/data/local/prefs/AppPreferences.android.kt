package com.edgemesh.app.data.local.prefs

import android.content.Context
import android.content.SharedPreferences
import com.edgemesh.app.core.platform.AndroidContextHolder
import com.edgemesh.app.data.remote.GatewayConfig
import com.edgemesh.app.data.remote.TransportMode
import com.edgemesh.app.domain.model.HardwareDelegate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

class AndroidAppPreferences(
    context: Context,
) : AppPreferences {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state: MutableStateFlow<AppPreferencesSnapshot>

    init {
        val stableDeviceId = prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }
            ?: "em-android-${UUID.randomUUID().toString().take(8)}".also { generated ->
                prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
            }

        val roleName = prefs.getString(KEY_USER_ROLE, UserRole.INSPECTOR.name)
        val role = UserRole.entries.firstOrNull { it.name == roleName } ?: UserRole.INSPECTOR

        val modeName = prefs.getString(KEY_GATEWAY_MODE, TransportMode.SANDBOX_LOOPBACK.name)
        val mode = TransportMode.entries.firstOrNull { it.name == modeName }
            ?: TransportMode.SANDBOX_LOOPBACK

        val delegateName = prefs.getString(KEY_PREFERRED_DELEGATE, HardwareDelegate.NPU.name)
        val delegate = HardwareDelegate.entries.firstOrNull { it.name == delegateName }
            ?: HardwareDelegate.NPU

        val initialSnapshot = AppPreferencesSnapshot(
            isAuthenticated = prefs.getBoolean(KEY_IS_AUTHENTICATED, false),
            userEmail = prefs.getString(KEY_USER_EMAIL, null),
            userRole = role,
            orgId = prefs.getString(KEY_ORG_ID, null)?.takeIf { it.isNotBlank() }
                ?: AppPreferencesSnapshot.DEFAULT_ORG_ID,
            deviceId = stableDeviceId,
            authToken = prefs.getString(KEY_AUTH_TOKEN, null)?.takeIf { it.isNotBlank() },
            gatewayMode = mode,
            gatewayBaseUrl = prefs.getString(KEY_GATEWAY_URL, null)?.takeIf { it.isNotBlank() }
                ?: GatewayConfig.DEFAULT_GATEWAY_URL,
            preferredDelegate = delegate,
        )
        _state = MutableStateFlow(initialSnapshot)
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

        prefs.edit()
            .putBoolean(KEY_IS_AUTHENTICATED, isAuthenticated)
            .putString(KEY_USER_EMAIL, cleanEmail)
            .putString(KEY_USER_ROLE, userRole.name)
            .putString(KEY_ORG_ID, cleanOrgId)
            .putString(KEY_AUTH_TOKEN, cleanToken)
            .apply()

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
        prefs.edit()
            .putBoolean(KEY_IS_AUTHENTICATED, false)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_AUTH_TOKEN)
            .apply()

        _state.update { current ->
            current.copy(
                isAuthenticated = false,
                userEmail = null,
                authToken = null,
            )
        }
    }

    override fun setGatewayMode(mode: TransportMode) {
        prefs.edit().putString(KEY_GATEWAY_MODE, mode.name).apply()
        _state.update { it.copy(gatewayMode = mode) }
    }

    override fun setGatewayBaseUrl(baseUrl: String) {
        prefs.edit().putString(KEY_GATEWAY_URL, baseUrl).apply()
        _state.update { it.copy(gatewayBaseUrl = baseUrl) }
    }

    override fun setAuthToken(authToken: String?) {
        val cleanToken = authToken?.trim()?.takeIf { it.isNotBlank() }
        val editor = prefs.edit()
        if (cleanToken == null) {
            editor.remove(KEY_AUTH_TOKEN)
        } else {
            editor.putString(KEY_AUTH_TOKEN, cleanToken)
        }
        editor.apply()
        _state.update { it.copy(authToken = cleanToken) }
    }

    override fun setPreferredDelegate(delegate: HardwareDelegate) {
        prefs.edit().putString(KEY_PREFERRED_DELEGATE, delegate.name).apply()
        _state.update { it.copy(preferredDelegate = delegate) }
    }

    private companion object {
        const val PREFS_NAME = "edgemesh_preferences"
        const val KEY_IS_AUTHENTICATED = "is_authenticated"
        const val KEY_USER_EMAIL = "user_email"
        const val KEY_USER_ROLE = "user_role"
        const val KEY_ORG_ID = "org_id"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_AUTH_TOKEN = "auth_token"
        const val KEY_GATEWAY_MODE = "gateway_mode"
        const val KEY_GATEWAY_URL = "gateway_base_url"
        const val KEY_PREFERRED_DELEGATE = "preferred_delegate"
    }
}

actual fun createPlatformAppPreferences(): AppPreferences =
    AndroidAppPreferences(AndroidContextHolder.requireAppContext())
