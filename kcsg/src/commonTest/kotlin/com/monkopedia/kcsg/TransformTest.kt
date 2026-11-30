package com.monkopedia.kcsg

import com.monkopedia.kcsg.ext.vvecmath.Plane
import com.monkopedia.kcsg.testutil.GeometryAssertions.assertVectorClose
import com.monkopedia.kcsg.testutil.GeometryAssertions.assertVolumeClose
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TransformTest {
    @Test
    fun unityFromAndToMatrixValues() {
        val values = DoubleArray(16) { -1.0 }
        val identity = Transform.unity()
        val returned = identity.to(values)

        assertSame(values, returned)
        assertContentEquals(
            doubleArrayOf(
                1.0, 0.0, 0.0, 0.0,
                0.0, 1.0, 0.0, 0.0,
                0.0, 0.0, 1.0, 0.0,
                0.0, 0.0, 0.0, 1.0,
            ),
            values,
        )

        val from = Transform.from(
            1.0, 0.0, 0.0, 4.0,
            0.0, 1.0, 0.0, -3.0,
            0.0, 0.0, 1.0, 2.0,
            0.0, 0.0, 0.0, 1.0,
        )
        assertVectorClose(Vector3d.xyz(5.0, -2.0, 3.0), from.transform(Vector3d.xyz(1.0, 1.0, 1.0)), EPS)
    }

    @Test
    fun axisRotationOverloads() {
        // Right-handed since 0.6.0 (#112); see RotationConventionTest for the full convention.
        assertVectorClose(
            Vector3d.xyz(0.0, 0.0, 1.0),
            Transform.unity().rotX(90.0).transform(Vector3d.Y_ONE),
            ROTATION_EPS,
        )
        assertVectorClose(
            Vector3d.xyz(0.0, 0.0, -1.0),
            Transform.unity().rotY(90.0).transform(Vector3d.X_ONE),
            ROTATION_EPS,
        )
        assertVectorClose(
            Vector3d.xyz(0.0, 1.0, 0.0),
            Transform.unity().rotZ(90.0).transform(Vector3d.X_ONE),
            ROTATION_EPS,
        )

        val probe = Vector3d.xyz(0.7, -2.0, 5.0)
        assertVectorClose(
            Transform.unity().rot(15.0, 30.0, -45.0).transform(probe),
            Transform.unity().rot(Vector3d.xyz(15.0, 30.0, -45.0)).transform(probe),
            ROTATION_EPS,
        )
    }

    @Test
    fun vectorAndAxisBasedRotationOverloads() {
        val rotatedFromTo = Transform.unity().rot(Vector3d.X_ONE, Vector3d.Y_ONE)
        assertVectorClose(
            Vector3d.Y_ONE,
            rotatedFromTo.transform(Vector3d.X_ONE).normalized(),
            ROTATION_EPS,
        )

        val noOpFromTo = Transform.unity().rot(Vector3d.X_ONE, Vector3d.X_ONE)
        val original = Vector3d.xyz(2.0, -3.0, 4.0)
        assertVectorClose(original, noOpFromTo.transform(original), EPS)

        val axisRotation = Transform.unity().rot(Vector3d.ZERO, Vector3d.Z_ONE, 90.0)
        assertVectorClose(Vector3d.xyz(0.0, 1.0, 0.0), axisRotation.transform(Vector3d.X_ONE), ROTATION_EPS)
    }

    @Test
    fun translateAndScaleOverloads() {
        val probe = Vector3d.xyz(1.0, 2.0, 3.0)
        assertVectorClose(
            Vector3d.xyz(4.0, 6.0, 8.0),
            Transform.unity().translate(Vector3d.xyz(3.0, 4.0, 5.0)).transform(probe),
            EPS,
        )
        assertVectorClose(
            Vector3d.xyz(4.0, 6.0, 8.0),
            Transform.unity().translate(3.0, 4.0, 5.0).transform(probe),
            EPS,
        )
        assertVectorClose(Vector3d.xyz(4.0, 2.0, 3.0), Transform.unity().translateX(3.0).transform(probe), EPS)
        assertVectorClose(Vector3d.xyz(1.0, 5.0, 3.0), Transform.unity().translateY(3.0).transform(probe), EPS)
        assertVectorClose(Vector3d.xyz(1.0, 2.0, 6.0), Transform.unity().translateZ(3.0).transform(probe), EPS)

        assertVectorClose(
            Vector3d.xyz(2.0, 6.0, 12.0),
            Transform.unity().scale(Vector3d.xyz(2.0, 3.0, 4.0)).transform(probe),
            EPS,
        )
        assertVectorClose(
            Vector3d.xyz(2.0, 6.0, 12.0),
            Transform.unity().scale(2.0, 3.0, 4.0).transform(probe),
            EPS,
        )
        assertVectorClose(Vector3d.xyz(2.0, 4.0, 6.0), Transform.unity().scale(2.0).transform(probe), EPS)
        assertVectorClose(Vector3d.xyz(2.0, 2.0, 3.0), Transform.unity().scaleX(2.0).transform(probe), EPS)
        assertVectorClose(Vector3d.xyz(1.0, 4.0, 3.0), Transform.unity().scaleY(2.0).transform(probe), EPS)
        assertVectorClose(Vector3d.xyz(1.0, 2.0, 6.0), Transform.unity().scaleZ(2.0).transform(probe), EPS)
    }

    @Test
    fun mirrorTransformApplyAndAmountInterpolation() {
        val mirrored = Transform.unity().mirror(Plane.XY_PLANE)
        assertTrue(mirrored.isMirror)
        assertVectorClose(Vector3d.xyz(1.0, 2.0, -3.0), mirrored.transform(Vector3d.xyz(1.0, 2.0, 3.0)), EPS)
        assertFalse(Transform.unity().scale(2.0).isMirror)

        val base = Vector3d.xyz(1.0, -2.0, 3.0)
        val translation = Transform.unity().translate(10.0, 0.0, -4.0)
        assertVectorClose(Vector3d.xyz(11.0, -2.0, -1.0), translation.transform(base), EPS)
        assertVectorClose(Vector3d.xyz(6.0, -2.0, 1.0), translation.transform(base, 0.5), EPS)

        val viaApply = Transform.unity()
            .apply(Transform.unity().translate(2.0, 3.0, 4.0))
            .apply(Transform.unity().scale(2.0))
        val viaChain = Transform.unity().translate(2.0, 3.0, 4.0).scale(2.0)
        assertVectorClose(viaChain.transform(base), viaApply.transform(base), EPS)
    }

    @Test
    fun toStringContainsMatrixContent() {
        val asString = Transform.unity().translate(1.0, 2.0, 3.0).toString()
        assertTrue(asString.isNotBlank())
        assertTrue(asString.contains("1.0"))
    }

    @Test
    fun scaleByZeroIsRejectedForEveryOverload() {
        assertFailsWith<IllegalArgumentException> {
            Transform.unity().scale(Vector3d.xyz(0.0, 1.0, 1.0))
        }
        assertFailsWith<IllegalArgumentException> {
            Transform.unity().scale(1.0, 0.0, 1.0)
        }
        assertFailsWith<IllegalArgumentException> {
            Transform.unity().scale(0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            Transform.unity().scaleX(0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            Transform.unity().scaleY(0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            Transform.unity().scaleZ(0.0)
        }
    }

    @Test
    fun rotFromToAntiParallelIsAHalfTurn() {
        val pairs = listOf(
            Vector3d.Z_ONE to Vector3d.Z_ONE.negated(),
            Vector3d.X_ONE to Vector3d.X_ONE.negated(),
            Vector3d.Y_ONE to Vector3d.Y_ONE.negated(),
            Vector3d.xyz(1.0, 2.0, 3.0) to Vector3d.xyz(-1.0, -2.0, -3.0),
            Vector3d.xyz(0.0, 0.0, 2.0) to Vector3d.xyz(0.0, 0.0, -7.0),
        )
        for ((from, to) in pairs) {
            val transform = Transform.unity().rot(from, to)
            val label = "rot($from, $to)"
            assertVectorClose(
                to.normalized(),
                transform.transform(from.normalized()),
                ROTATION_EPS,
                "$label maps from onto to",
            )
            assertProperRotation(transform, label)

            val center = Vector3d.xyz(0.5, -1.0, 5.0)
            val solid = Cube(center, Vector3d.xyz(1.0, 2.0, 3.0)).toCSG()
            val rotated = solid.transformed(transform)
            assertVolumeClose(solid.computeVolume(), rotated, message = "$label volume")
            assertVectorClose(
                transform.transform(center),
                rotated.bounds.center,
                ROTATION_EPS,
                "$label moves the solid",
            )
        }
        // A half turn about the chosen axis flips Z onto -Z, so a part at z=+5 lands at z=-5.
        val flipped = Cube(Vector3d.xyz(0.0, 0.0, 5.0), Vector3d.xyz(1.0, 1.0, 1.0)).toCSG()
            .transformed(Transform.unity().rot(Vector3d.Z_ONE, Vector3d.Z_ONE.negated()))
        assertEquals(-5.0, flipped.bounds.center.z, ROTATION_EPS)
    }

    @Test
    fun rotFromToNearlyAntiParallelKeepsExistingBehaviour() {
        val to = Vector3d.xyz(1e-6, 0.0, -1.0)
        val transform = Transform.unity().rot(Vector3d.Z_ONE, to)
        // Unchanged path: rotate about Z x to (the +Y axis) by the angle between them.
        val expected = Transform.unity()
            .rot(Vector3d.ZERO, Vector3d.Y_ONE, Vector3d.Z_ONE.angle(to.normalized()))
        assertContentEquals(expected.to(DoubleArray(16)), transform.to(DoubleArray(16)))
        assertVectorClose(to.normalized(), transform.transform(Vector3d.Z_ONE), ROTATION_EPS)
        assertProperRotation(transform, "nearly anti-parallel")
    }

    @Test
    fun rotFromToParallelIsIdentity() {
        val from = Vector3d.xyz(1.0, 2.0, 3.0)
        val transform = Transform.unity().rot(from, from.times(4.0))
        assertContentEquals(
            Transform.unity().to(DoubleArray(16)),
            transform.to(DoubleArray(16)),
        )
    }

    private fun assertProperRotation(transform: Transform, label: String) {
        val v = transform.to(DoubleArray(16))
        val r = Array(3) { i -> DoubleArray(3) { j -> v[i * 4 + j] } }
        for (i in 0 until 3) {
            for (j in 0 until 3) {
                val dot = (0 until 3).sumOf { k -> r[k][i] * r[k][j] }
                assertEquals(if (i == j) 1.0 else 0.0, dot, ROTATION_EPS, "$label orthonormal")
            }
            assertEquals(0.0, v[i * 4 + 3], ROTATION_EPS, "$label translation")
        }
        val det = r[0][0] * (r[1][1] * r[2][2] - r[1][2] * r[2][1]) -
            r[0][1] * (r[1][0] * r[2][2] - r[1][2] * r[2][0]) +
            r[0][2] * (r[1][0] * r[2][1] - r[1][1] * r[2][0])
        assertEquals(1.0, det, ROTATION_EPS, "$label determinant")
    }

    companion object {
        private const val EPS = 1e-9
        private const val ROTATION_EPS = 1e-6
    }
}
