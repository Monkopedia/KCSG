package com.monkopedia.kcsg

import com.monkopedia.kcsg.ext.vvecmath.Matrix4d
import com.monkopedia.kcsg.testutil.GeometryAssertions.assertVectorClose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins the 0.6.0 rotation convention (right-handed, OpenSCAD `rotate([x, y, z])` order) and
 * the temporary [Transform.legacyRotation] switch back to the pre-0.6.0 one (#112).
 */
@Suppress("DEPRECATION")
class RotationConventionTest {
    private class RecordingLogger : Logger {
        val warnings = mutableListOf<String>()

        override fun log(level: Logger.Level, tag: String, message: String, throwable: Throwable?) {
            if (level == Logger.Level.WARN) {
                warnings += message
            }
        }
    }

    private val recorder = RecordingLogger()

    @BeforeTest
    fun setUp() {
        Transform.legacyRotation = false
        Transform.resetLegacyRotationWarning()
        Logger.setLogger(recorder)
    }

    @AfterTest
    fun tearDown() {
        Transform.legacyRotation = false
        Transform.resetLegacyRotationWarning()
        Logger.setLogger(null)
    }

    @Test
    fun singleAxisRotationsAreRightHanded() {
        assertVectorClose(Vector3d.Y_ONE, Transform.unity().rotZ(90.0).transform(Vector3d.X_ONE), EPS)
        assertVectorClose(Vector3d.Z_ONE, Transform.unity().rotX(90.0).transform(Vector3d.Y_ONE), EPS)
        assertVectorClose(Vector3d.X_ONE, Transform.unity().rotY(90.0).transform(Vector3d.Z_ONE), EPS)
    }

    @Test
    fun singleAxisRotationsAgreeWithAxisAngleRotation() {
        val probe = Vector3d.xyz(0.3, -1.7, 2.9)
        for (degrees in listOf(-135.0, -32.0, 17.5, 90.0, 211.0)) {
            for ((axis, single) in listOf(
                Vector3d.X_ONE to Transform.unity().rotX(degrees),
                Vector3d.Y_ONE to Transform.unity().rotY(degrees),
                Vector3d.Z_ONE to Transform.unity().rotZ(degrees),
            )) {
                assertVectorClose(
                    Transform.unity().rot(Vector3d.ZERO, axis, degrees).transform(probe),
                    single.transform(probe),
                    EPS,
                    "axis=$axis degrees=$degrees",
                )
            }
        }
    }

    @Test
    fun threeAngleRotationMatchesOpenScadOrder() {
        // OpenSCAD rotate([x, y, z]) applies Rz * Ry * Rx to a point: X first, then Y, then Z,
        // about fixed axes. Built here from textbook matrices, independent of Transform.
        val probe = doubleArrayOf(1.0, 2.0, 3.0)
        for ((x, y, z) in listOf(
            Triple(1.0, 2.0, 3.0),
            Triple(10.0, 20.0, 30.0),
            Triple(25.0, 50.0, 20.0),
            Triple(-15.0, 50.0, 125.0),
        )) {
            val expected = mul(rz(z), mul(ry(y), mul(rx(x), probe)))
            val point = Vector3d.xyz(probe[0], probe[1], probe[2])
            val expectedVec = Vector3d.xyz(expected[0], expected[1], expected[2])
            assertVectorClose(expectedVec, Transform.unity().rot(x, y, z).transform(point), EPS)
            assertVectorClose(
                expectedVec,
                Transform.unity().rot(Vector3d.xyz(x, y, z)).transform(point),
                EPS,
            )
        }
        // Rendered with the pinned OpenSCAD: rotate([90, 90, 0]) maps (1, 2, 3) to (2, -3, -1)
        // and rotate([10, 20, 30]) maps it to (1.0674, 2.2891, 2.7606).
        assertVectorClose(
            Vector3d.xyz(2.0, -3.0, -1.0),
            Transform.unity().rot(90.0, 90.0, 0.0).transform(Vector3d.xyz(1.0, 2.0, 3.0)),
            EPS,
        )
        assertVectorClose(
            Vector3d.xyz(1.0674, 2.2891, 2.7606),
            Transform.unity().rot(10.0, 20.0, 30.0).transform(Vector3d.xyz(1.0, 2.0, 3.0)),
            1e-4,
        )
    }

    @Test
    fun threeAngleRotationIsRotZThenRotYThenRotXInBuilderOrder() {
        assertContentEquals(
            matrix(Transform.unity().rotZ(30.0).rotY(20.0).rotX(10.0)),
            matrix(Transform.unity().rot(10.0, 20.0, 30.0)),
        )
    }

    @Test
    fun legacyFlagReproducesPreviousMatricesBitForBit() {
        Transform.legacyRotation = true
        for (degrees in listOf(-270.0, -90.0, -37.8, 0.0, 17.0, 32.0, 90.0, 180.0, 360.0)) {
            // Transform folds every factor into its matrix by multiplication, starting from
            // unity, so the reference does too (that product also normalises -0.0 entries).
            assertBitsEqual(fromUnity(oldRotX(degrees)), matrix(Transform.unity().rotX(degrees)), "rotX($degrees)")
            assertBitsEqual(fromUnity(oldRotY(degrees)), matrix(Transform.unity().rotY(degrees)), "rotY($degrees)")
            assertBitsEqual(fromUnity(oldRotZ(degrees)), matrix(Transform.unity().rotZ(degrees)), "rotZ($degrees)")
        }
        for ((x, y, z) in listOf(Triple(10.0, 20.0, 30.0), Triple(-15.0, 50.0, 125.0))) {
            val old = oldRot(x, y, z)
            assertBitsEqual(old, matrix(Transform.unity().rot(x, y, z)), "rot($x, $y, $z)")
            assertBitsEqual(old, matrix(Transform.unity().rot(Vector3d.xyz(x, y, z))), "rot(vec)")
        }
        // A chain mixing rotations with other operations composes the same old factors.
        val chain = Transform.unity().translate(1.0, 2.0, 3.0).rotX(90.0).rotZ(-45.0).scale(2.0)
        val expected = Matrix4d(Transform.unity().translate(1.0, 2.0, 3.0).to(DoubleArray(16))) *
            Matrix4d(oldRotX(90.0)) * Matrix4d(oldRotZ(-45.0)) *
            Matrix4d(
                doubleArrayOf(
                    2.0, 0.0, 0.0, 0.0, 0.0, 2.0, 0.0, 0.0, 0.0, 0.0, 2.0, 0.0, 0.0, 0.0, 0.0, 1.0
                )
            )
        assertBitsEqual(expected[DoubleArray(16)], matrix(chain), "chain")
    }

    @Test
    fun legacyFlagIsTheInverseOfTheNewConvention() {
        val probe = Vector3d.xyz(1.0, 2.0, 3.0)
        val current = Transform.unity().rot(90.0, 90.0, 0.0).transform(probe)
        Transform.legacyRotation = true
        val legacy = Transform.unity().rot(90.0, 90.0, 0.0).transform(probe)
        // The pre-0.6.0 value quoted in #112.
        assertVectorClose(Vector3d.xyz(-3.0, 1.0, -2.0), legacy, EPS)
        assertVectorClose(probe, Transform.unity().rot(90.0, 90.0, 0.0).transform(current), EPS)
        assertVectorClose(Vector3d.xyz(0.0, -1.0, 0.0), Transform.unity().rotZ(90.0).transform(Vector3d.X_ONE), EPS)
    }

    @Test
    fun axisAndFromToRotationsIgnoreTheLegacyFlag() {
        val axis = matrix(Transform.unity().rot(Vector3d.ZERO, Vector3d.Z_ONE, 33.0))
        val fromTo = matrix(Transform.unity().rot(Vector3d.X_ONE, Vector3d.Y_ONE))
        Transform.legacyRotation = true
        assertContentEquals(axis, matrix(Transform.unity().rot(Vector3d.ZERO, Vector3d.Z_ONE, 33.0)))
        assertContentEquals(fromTo, matrix(Transform.unity().rot(Vector3d.X_ONE, Vector3d.Y_ONE)))
        assertTrue(recorder.warnings.isEmpty(), "no legacy-mode rotation was built")
    }

    @Test
    fun legacyModeLogsTheDeprecationExactlyOnce() {
        Transform.unity().rotX(10.0).rot(1.0, 2.0, 3.0)
        assertTrue(recorder.warnings.isEmpty(), "the default convention must not warn")

        Transform.legacyRotation = true
        assertTrue(Transform.legacyRotation)
        Transform.unity().rotX(10.0)
        Transform.unity().rotY(10.0).rotZ(10.0)
        Transform.unity().rot(1.0, 2.0, 3.0)
        Transform.unity().rot(Vector3d.xyz(1.0, 2.0, 3.0))

        assertEquals(1, recorder.warnings.size, "warnings: ${recorder.warnings}")
        val message = recorder.warnings.single()
        assertTrue("deprecated" in message, message)
        assertTrue("0.7.0" in message, message)
        assertTrue("Transform.legacyRotation" in message, message)

        // Toggling the flag back and forth does not re-arm the one-time warning.
        Transform.legacyRotation = false
        assertFalse(Transform.legacyRotation)
        Transform.legacyRotation = true
        Transform.unity().rotZ(5.0)
        assertEquals(1, recorder.warnings.size)
    }

    private fun matrix(t: Transform): DoubleArray = t.to(DoubleArray(16))

    private fun assertBitsEqual(expected: DoubleArray, actual: DoubleArray, message: String) {
        assertEquals(
            expected.map { it.toRawBits() },
            actual.map { it.toRawBits() },
            "$message: expected ${expected.toList()} actual ${actual.toList()}",
        )
    }

    // The pre-0.6.0 Transform.rotX/rotY/rotZ/rot(x, y, z), copied verbatim, so legacy mode is
    // compared against the exact old arithmetic on every platform's own sin/cos.
    private fun oldRotX(degrees: Double): DoubleArray {
        val radians = degrees * PI * (1.0 / 180.0)
        val cos = cos(radians)
        val sin = sin(radians)
        return doubleArrayOf(
            1.0, 0.0, 0.0, 0.0, 0.0, cos, sin, 0.0, 0.0, -sin, cos, 0.0, 0.0, 0.0, 0.0, 1.0
        )
    }

    private fun oldRotY(degrees: Double): DoubleArray {
        val radians = degrees * PI * (1.0 / 180.0)
        val cos = cos(radians)
        val sin = sin(radians)
        return doubleArrayOf(
            cos, 0.0, -sin, 0.0, 0.0, 1.0, 0.0, 0.0, sin, 0.0, cos, 0.0, 0.0, 0.0, 0.0, 1.0
        )
    }

    private fun oldRotZ(degrees: Double): DoubleArray {
        val radians = degrees * PI * (1.0 / 180.0)
        val cos = cos(radians)
        val sin = sin(radians)
        return doubleArrayOf(
            cos, sin, 0.0, 0.0, -sin, cos, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0
        )
    }

    private fun fromUnity(factor: DoubleArray): DoubleArray =
        (Matrix4d(Transform.unity().to(DoubleArray(16))) * Matrix4d(factor))[DoubleArray(16)]

    private fun oldRot(x: Double, y: Double, z: Double): DoubleArray {
        val unity = Matrix4d(Transform.unity().to(DoubleArray(16)))
        return (unity * Matrix4d(oldRotX(x)) * Matrix4d(oldRotY(y)) * Matrix4d(oldRotZ(z)))[
            DoubleArray(16)
        ]
    }

    private fun rad(degrees: Double) = degrees * PI / 180.0

    private fun rx(a: Double): Array<DoubleArray> {
        val c = cos(rad(a))
        val s = sin(rad(a))
        return arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, c, -s), doubleArrayOf(0.0, s, c))
    }

    private fun ry(a: Double): Array<DoubleArray> {
        val c = cos(rad(a))
        val s = sin(rad(a))
        return arrayOf(doubleArrayOf(c, 0.0, s), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(-s, 0.0, c))
    }

    private fun rz(a: Double): Array<DoubleArray> {
        val c = cos(rad(a))
        val s = sin(rad(a))
        return arrayOf(doubleArrayOf(c, -s, 0.0), doubleArrayOf(s, c, 0.0), doubleArrayOf(0.0, 0.0, 1.0))
    }

    private fun mul(m: Array<DoubleArray>, v: DoubleArray): DoubleArray =
        DoubleArray(3) { i -> m[i][0] * v[0] + m[i][1] * v[1] + m[i][2] * v[2] }

    private companion object {
        const val EPS = 1e-9
    }
}
