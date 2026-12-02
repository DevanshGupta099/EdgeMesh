package com.edgemesh.app.data.remote

import com.edgemesh.app.data.local.prefs.AppPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class TransportMode {
    SANDBOX_LOOPBACK,
    LIVE_GATEWAY,
}

data class GatewayConfig(
    val mode: TransportMode = TransportMode.SANDBOX_LOOPBACK,
    val baseUrl: String = DEFAULT_GATEWAY_URL,
    val authToken: String? = null,
) {
    val normalizedBaseUrl: String
        get() = baseUrl.trim().trimEnd('/').ifBlank { DEFAULT_GATEWAY_URL }

    companion object {
        const val DEFAULT_GATEWAY_URL: String = "http://10.0.2.2:8080"
    }
}

class GatewayConfigStore(
    initialConfig: GatewayConfig = GatewayConfig(),
    private val appPreferences: AppPreferences? = null,
) {
    constructor(appPreferences: AppPreferences) : this(
        initialConfig = appPreferences.snapshot().let { prefs ->
            GatewayConfig(
                mode = prefs.gatewayMode,
                baseUrl = prefs.gatewayBaseUrl,
                authToken = prefs.authToken,
            )
        },
        appPreferences = appPreferences,
    )

    private val _config = MutableStateFlow(initialConfig)
    val config: StateFlow<GatewayConfig> = _config.asStateFlow()

    fun setMode(mode: TransportMode) {
        appPreferences?.setGatewayMode(mode)
        _config.update { it.copy(mode = mode) }
    }

    fun setBaseUrl(baseUrl: String) {
        appPreferences?.setGatewayBaseUrl(baseUrl)
        _config.update { it.copy(baseUrl = baseUrl) }
    }

    fun setAuthToken(authToken: String?) {
        val normalized = authToken?.takeIf { it.isNotBlank() }
        appPreferences?.setAuthToken(normalized)
        _config.update { it.copy(authToken = normalized) }
    }
}
