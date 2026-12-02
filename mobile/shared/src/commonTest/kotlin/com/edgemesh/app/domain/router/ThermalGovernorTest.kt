package com.edgemesh.app.domain.router

import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.ThermalState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThermalGovernorTest {

    private val governor = ThermalGovernor()

    @Test
    fun nominalAllowsFullFpsAndNpuGpu() {
        val policy = governor.policyFor(ThermalState.NOMINAL)

        assertEquals(30, policy.targetAnalyzerFps)
        assertEquals(
            listOf(HardwareDelegate.NPU, HardwareDelegate.GPU, HardwareDelegate.CPU),
            policy.preferredDelegateFallback,
        )
        assertFalse(policy.emitThrottleWarning)
    }

    @Test
    fun moderateReducesFpsTo20AndAllowsNpuGpu() {
        val policy = governor.policyFor(ThermalState.MODERATE)

        assertEquals(20, policy.targetAnalyzerFps)
        assertEquals(
            listOf(HardwareDelegate.NPU, HardwareDelegate.GPU, HardwareDelegate.CPU),
            policy.preferredDelegateFallback,
        )
        assertFalse(policy.emitThrottleWarning)
    }

    @Test
    fun severeReducesFpsTo10AndPrefersGpuCpu() {
        val policy = governor.policyFor(ThermalState.SEVERE)

        assertEquals(10, policy.targetAnalyzerFps)
        assertEquals(
            listOf(HardwareDelegate.GPU, HardwareDelegate.CPU),
            policy.preferredDelegateFallback,
        )
        assertFalse(policy.emitThrottleWarning)
    }

    @Test
    fun criticalForces5FpsCpuOnlyAndEmitsWarning() {
        val policy = governor.policyFor(ThermalState.CRITICAL)

        assertEquals(5, policy.targetAnalyzerFps)
        assertEquals(listOf(HardwareDelegate.CPU), policy.preferredDelegateFallback)
        assertTrue(policy.emitThrottleWarning)
    }
}
