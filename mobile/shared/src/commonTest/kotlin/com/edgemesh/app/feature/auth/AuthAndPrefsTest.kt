package com.edgemesh.app.feature.auth

import com.edgemesh.app.data.local.prefs.AppPreferencesSnapshot
import com.edgemesh.app.data.local.prefs.InMemoryAppPreferences
import com.edgemesh.app.data.local.prefs.UserRole
import com.edgemesh.app.data.remote.GatewayConfigStore
import com.edgemesh.app.data.remote.TransportMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthAndPrefsTest {

    @Test
    fun gatewayConfigStorePersistsModeUrlAndTokenIntoAppPreferences() {
        val prefs = InMemoryAppPreferences()
        val store = GatewayConfigStore(prefs)

        store.setMode(TransportMode.LIVE_GATEWAY)
        store.setBaseUrl("http://192.168.1.42:8080")
        store.setAuthToken("jwt-token-xyz")

        // Simulate process restart with a fresh GatewayConfigStore reading persisted prefs
        val rehydratedStore = GatewayConfigStore(prefs)
        val config = rehydratedStore.config.value

        assertEquals(TransportMode.LIVE_GATEWAY, config.mode)
        assertEquals("http://192.168.1.42:8080", config.baseUrl)
        assertEquals("jwt-token-xyz", config.authToken)
    }

    @Test
    fun authViewModelValidatesInputsAndPersistsSessionOnSignIn() {
        val prefs = InMemoryAppPreferences(
            AppPreferencesSnapshot(deviceId = "em-android-deadbeef"),
        )
        val store = GatewayConfigStore(prefs)
        val viewModel = AuthViewModel(prefs, store)

        viewModel.onEmailChange("invalid-email")
        viewModel.onPasswordChange("123")
        viewModel.submitCredentials()
        assertFalse(prefs.snapshot().isAuthenticated)
        assertNotNull(viewModel.uiState.value.errorMessage)

        viewModel.onEmailChange("maya@edgemesh.io")
        viewModel.onPasswordChange("supersecret")
        viewModel.onOrgIdChange("org-plant-west")
        viewModel.onGatewayUrlChange("http://10.0.2.2:9090")
        viewModel.onSelectRole(UserRole.ML_ENGINEER)
        viewModel.submitCredentials()

        val snapshot = prefs.snapshot()
        assertTrue(snapshot.isAuthenticated)
        assertEquals("maya@edgemesh.io", snapshot.userEmail)
        assertEquals(UserRole.ML_ENGINEER, snapshot.userRole)
        assertEquals("org-plant-west", snapshot.orgId)
        assertEquals("em-android-deadbeef", snapshot.deviceId)
        assertNotNull(snapshot.authToken)
        assertEquals("http://10.0.2.2:9090", store.config.value.baseUrl)
        assertEquals(snapshot.authToken, store.config.value.authToken)

        prefs.clearAuthSession()
        assertFalse(prefs.snapshot().isAuthenticated)
        assertNull(prefs.snapshot().userEmail)
        assertNull(prefs.snapshot().authToken)
    }

    @Test
    fun continueInOfflineFieldModeConfiguresSandboxSession() {
        val prefs = InMemoryAppPreferences()
        val store = GatewayConfigStore(prefs)
        store.setMode(TransportMode.LIVE_GATEWAY)
        store.setAuthToken("stale-token")

        val viewModel = AuthViewModel(prefs, store)
        viewModel.onOrgIdChange("org-field-ops")
        viewModel.continueInOfflineFieldMode()

        val snapshot = prefs.snapshot()
        assertTrue(snapshot.isAuthenticated)
        assertEquals("field-inspector@offline.local", snapshot.userEmail)
        assertEquals(UserRole.INSPECTOR, snapshot.userRole)
        assertEquals("org-field-ops", snapshot.orgId)
        assertNull(snapshot.authToken)
        assertEquals(TransportMode.SANDBOX_LOOPBACK, store.config.value.mode)
    }
}
