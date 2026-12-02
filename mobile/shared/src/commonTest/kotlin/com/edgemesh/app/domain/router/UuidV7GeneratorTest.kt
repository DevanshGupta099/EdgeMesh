package com.edgemesh.app.domain.router

import com.edgemesh.app.core.platform.ClockProvider
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UuidV7GeneratorTest {

    private class FakeClockProvider(var nowMs: Long) : ClockProvider {
        override fun nowEpochMillis(): Long = nowMs
    }

    @Test
    fun generatedUuidMatchesRfc9562V7FormatVersionAndVariant() {
        val clock = FakeClockProvider(1_764_645_000_000L)
        val generator = UuidV7Generator(clock = clock, random = Random(seed = 42))

        val uuid = generator.generate()

        assertEquals(36, uuid.length)
        val regex = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
        assertTrue(regex.matches(uuid), "UUID '$uuid' does not match RFC 9562 UUIDv7 format")
        assertEquals('7', uuid[14])
        assertTrue(uuid[19] in setOf('8', '9', 'a', 'b'))
    }

    @Test
    fun increasingTimestampsProduceChronologicallySortedUuids() {
        val clock = FakeClockProvider(1_700_000_000_000L)
        val generator = UuidV7Generator(clock = clock, random = Random(seed = 99))

        val timestamps = listOf(
            1_700_000_000_000L,
            1_700_000_000_001L,
            1_700_000_010_000L,
            1_764_645_000_500L,
            1_800_000_000_000L,
        )

        val generated = timestamps.map { ts ->
            clock.nowMs = ts
            generator.generate()
        }

        assertEquals(generated.sorted(), generated)
        assertEquals(timestamps.size, generated.toSet().size)
    }
}
