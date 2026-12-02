package com.edgemesh.app.domain.router

import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.ThermalState
import kotlinx.serialization.Serializable

@Serializable
data class ThrottlePolicy(
    val targetAnalyzerFps: Int,
    val preferredDelegateFallback: List<HardwareDelegate>,
    val emitThrottleWarning: Boolean = false,
)

class ThermalGovernor {
    fun policyFor(state: ThermalState): ThrottlePolicy = when (state) {
        ThermalState.NOMINAL -> ThrottlePolicy(
            targetAnalyzerFps = 30,
            preferredDelegateFallback = listOf(
                HardwareDelegate.NPU,
                HardwareDelegate.GPU,
                HardwareDelegate.CPU,
            ),
            emitThrottleWarning = false,
        )

        ThermalState.MODERATE -> ThrottlePolicy(
            targetAnalyzerFps = 20,
            preferredDelegateFallback = listOf(
                HardwareDelegate.NPU,
                HardwareDelegate.GPU,
                HardwareDelegate.CPU,
            ),
            emitThrottleWarning = false,
        )

        ThermalState.SEVERE -> ThrottlePolicy(
            targetAnalyzerFps = 10,
            preferredDelegateFallback = listOf(
                HardwareDelegate.GPU,
                HardwareDelegate.CPU,
            ),
            emitThrottleWarning = false,
        )

        ThermalState.CRITICAL -> ThrottlePolicy(
            targetAnalyzerFps = 5,
            preferredDelegateFallback = listOf(
                HardwareDelegate.CPU,
            ),
            emitThrottleWarning = true,
        )
    }
}
