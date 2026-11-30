package com.monkopedia.kcsg

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Matrices captured from master 5624268 (kcsg 0.5.1, JVM) before the #112 convention change.
 * With [Transform.legacyRotation] set, today's code must reproduce them bit for bit; without it,
 * every one of them must change. JVM-only because the captured bits come from the JVM's sin/cos;
 * RotationConventionTest makes the same claim on every platform against a copy of the old code.
 */
@Suppress("DEPRECATION")
class LegacyRotationGoldenTest {
    @BeforeTest
    fun setUp() {
        Transform.legacyRotation = false
    }

    @AfterTest
    fun tearDown() {
        Transform.legacyRotation = false
        Transform.resetLegacyRotationWarning()
    }

    private val golden: List<Pair<String, () -> Transform>> = listOf(
        "rotX37" to { Transform.unity().rotX(37.0) },
        "rotY37" to { Transform.unity().rotY(37.0) },
        "rotZ37" to { Transform.unity().rotZ(37.0) },
        "rot123" to { Transform.unity().rot(10.0, 20.0, 30.0) },
        "rotVec" to { Transform.unity().rot(Vector3d.xyz(-15.0, 50.0, 125.0)) },
        "chain" to {
            Transform.unity().translate(1.0, 2.0, 3.0).rotX(90.0).rotZ(-45.0).scale(2.0)
        },
    )

    private val captured: Map<String, List<ULong>> = mapOf(
        "rotX37" to listOf(
            0x3ff0000000000000UL, 0x0UL, 0x0UL, 0x0UL,
            0x0UL, 0x3fe98e6c0ea27a14UL, 0x3fe342119455beb6UL, 0x0UL,
            0x0UL, 0xbfe342119455beb6UL, 0x3fe98e6c0ea27a14UL, 0x0UL,
            0x0UL, 0x0UL, 0x0UL, 0x3ff0000000000000UL,
        ),
        "rotY37" to listOf(
            0x3fe98e6c0ea27a14UL, 0x0UL, 0xbfe342119455beb6UL, 0x0UL,
            0x0UL, 0x3ff0000000000000UL, 0x0UL, 0x0UL,
            0x3fe342119455beb6UL, 0x0UL, 0x3fe98e6c0ea27a14UL, 0x0UL,
            0x0UL, 0x0UL, 0x0UL, 0x3ff0000000000000UL,
        ),
        "rotZ37" to listOf(
            0x3fe98e6c0ea27a14UL, 0x3fe342119455beb6UL, 0x0UL, 0x0UL,
            0xbfe342119455beb6UL, 0x3fe98e6c0ea27a14UL, 0x0UL, 0x0UL,
            0x0UL, 0x0UL, 0x3ff0000000000000UL, 0x0UL,
            0x0UL, 0x0UL, 0x0UL, 0x3ff0000000000000UL,
        ),
        "rot123" to listOf(
            0x3fea0aa16f5e991bUL, 0x3fde11f642522d1bUL, 0xbfd5e3a8748a0bf5UL, 0x0UL,
            0xbfdc38d899f05d6cUL, 0x3fec3df71b9af286UL, 0x3fc4e2f2c0fa463bUL, 0x0UL,
            0x3fd839b59faa8b48UL, 0x3f9276037ca5e4e8UL, 0x3fed9d033a6cb461UL, 0x0UL,
            0x0UL, 0x0UL, 0x0UL, 0x3ff0000000000000UL,
        ),
        "rotVec" to listOf(
            0xbfd79894d34e9256UL, 0x3fe0d96c0f30879bUL, 0xbfe8836fa2cf503aUL, 0x0UL,
            0xbfe5ae3c1cd2dd5dUL, 0xbfe6ed19eae610a5UL, 0xbfc54b786f631bdcUL, 0x0UL,
            0xbfe45d9907aaae03UL, 0x3fdd4a81f7538da0UL, 0x3fe3de4a8a58a9b8UL, 0x0UL,
            0x0UL, 0x0UL, 0x0UL, 0x3ff0000000000000UL,
        ),
        "chain" to listOf(
            0x3ff6a09e667f3bcdUL, 0xbff6a09e667f3bccUL, 0x0UL, 0x3ff0000000000000UL,
            0x3c98f5a0be038ed5UL, 0x3c98f5a0be038ed7UL, 0x4000000000000000UL, 0x4000000000000000UL,
            0xbff6a09e667f3bccUL, 0xbff6a09e667f3bcdUL, 0x3ca1a62633145c07UL, 0x4008000000000000UL,
            0x0UL, 0x0UL, 0x0UL, 0x3ff0000000000000UL,
        ),
    )

    private fun bits(t: Transform): List<ULong> = t.to(DoubleArray(16)).map { it.toRawBits().toULong() }

    @Test
    fun legacyModeReproducesMasterMatricesBitForBit() {
        Transform.legacyRotation = true
        for ((name, build) in golden) {
            assertEquals(captured.getValue(name), bits(build()), name)
        }
    }

    @Test
    fun defaultModeNoLongerProducesMasterMatrices() {
        for ((name, build) in golden) {
            assertNotEquals(captured.getValue(name), bits(build()), name)
        }
    }
}
