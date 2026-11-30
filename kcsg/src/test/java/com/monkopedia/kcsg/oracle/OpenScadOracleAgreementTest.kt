package com.monkopedia.kcsg.oracle

import com.monkopedia.kcsg.CSG
import com.monkopedia.kcsg.Cube
import com.monkopedia.kcsg.Cylinder
import com.monkopedia.kcsg.Extrude
import com.monkopedia.kcsg.Sphere
import com.monkopedia.kcsg.STL
import com.monkopedia.kcsg.Transform
import com.monkopedia.kcsg.Vector3d
import com.monkopedia.kcsg.ext.vvecmath.Plane
import com.monkopedia.kcsg.testutil.GeometryAssertions.assertBoundsClose
import com.monkopedia.kcsg.testutil.GeometryAssertions.assertFiniteMesh
import com.monkopedia.kcsg.testutil.GeometryAssertions.assertVolumeClose
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.math.abs

class OpenScadOracleAgreementTest {
    private data class OracleScenario(
        val name: String,
        val relativeVolumeTolerance: Double,
        val boundsTolerance: Double,
        val builder: () -> CSG
    )

    private val scenarios = listOf(
        OracleScenario("disjoint_union", 0.08, 0.03, ::disjointUnion),
        OracleScenario("overlap_intersection", 0.08, 0.03, ::overlapIntersection),
        OracleScenario("containment_difference", 0.06, 0.03, ::containmentDifference),
        OracleScenario("face_tangent_union", 0.01, 0.01, ::faceTangentUnion),
        OracleScenario("edge_tangent_union", 0.01, 0.01, ::edgeTangentUnion),
        OracleScenario("vertex_tangent_union", 0.01, 0.01, ::vertexTangentUnion),
        OracleScenario("offset_cylinder_union", 0.08, 0.03, ::offsetCylinderUnion),
        OracleScenario("many_reductions_union", 0.10, 0.05, ::manyReductionsUnion),
        OracleScenario("transformed_union_chain", 0.08, 0.03, ::transformedUnionChain),
        OracleScenario("hull_tripod", 0.08, 0.03, ::hullTripod),
        OracleScenario("extrude_profile_difference", 0.08, 0.03, ::extrudeProfileDifference),
        OracleScenario("mirrored_intersection", 0.08, 0.03, ::mirroredIntersection),
        OracleScenario("signed_rotation_union", 0.01, 0.01, ::signedRotationUnion)
    )

    @Before
    fun configureDefaults() {
        CSG.setDefaultOptType(CSG.OptType.NONE)
    }

    @Test
    fun cgalOracleAgreesWithKcsg() {
        assertBackendAgreement("cgal")
    }

    @Test
    fun manifoldOracleAgreesWithKcsg() {
        assertBackendAgreement("manifold")
    }

    private fun assertBackendAgreement(backend: String) {
        val oracleDir = fixtureRoot().resolve(backend)
        assertTrue(
            "Missing oracle backend directory: $oracleDir. Run ./gradlew :kcsg:oracleGenerateFixtures",
            Files.isDirectory(oracleDir)
        )

        for (scenario in scenarios) {
            val referencePath = oracleDir.resolve("${scenario.name}.stl")
            assertTrue("Missing oracle fixture: $referencePath", Files.isRegularFile(referencePath))

            val expected = STL.file(kotlinx.io.files.Path(referencePath.toString()))
            val actual = scenario.builder()
            val expectedVolume = abs(expected.computeVolume())
            val actualVolume = abs(actual.computeVolume())

            assertFiniteMesh(expected)
            assertFiniteMesh(actual)
            assertVolumeClose(
                expected = expectedVolume,
                actual = actualVolume,
                relativeTolerance = scenario.relativeVolumeTolerance,
                absoluteTolerance = 1e-5,
                message = "backend=$backend scenario=${scenario.name}"
            )
            assertBoundsClose(
                expected = expected.bounds,
                actual = actual.bounds,
                tolerance = scenario.boundsTolerance,
                message = "backend=$backend scenario=${scenario.name}"
            )
        }
    }

    private fun fixtureRoot(): Path {
        val localBuild = Paths.get("build", "oracle-fixtures")
        if (Files.isDirectory(localBuild)) {
            return localBuild
        }

        val rootBuild = Paths.get("kcsg", "build", "oracle-fixtures")
        return if (Files.isDirectory(rootBuild)) rootBuild else localBuild
    }

    private fun disjointUnion(): CSG {
        return cube(-2.0, 0.0, 0.0, 2.0).union(
            sphere(2.0, 0.0, 0.0, 1.0)
        )
    }

    private fun overlapIntersection(): CSG {
        return cube(0.0, 0.0, 0.0, 2.0).intersect(
            sphere(0.4, 0.0, 0.0, 1.35)
        )
    }

    private fun containmentDifference(): CSG {
        return cube(0.0, 0.0, 0.0, 3.0).difference(
            sphere(0.0, 0.0, 0.0, 0.75)
        )
    }

    private fun faceTangentUnion(): CSG {
        return cube(-1.0, 0.0, 0.0, 2.0).union(
            cube(1.0, 0.0, 0.0, 2.0)
        )
    }

    private fun edgeTangentUnion(): CSG {
        return cube(-1.0, -1.0, 0.0, 2.0).union(
            cube(1.0, 1.0, 0.0, 2.0)
        )
    }

    private fun vertexTangentUnion(): CSG {
        return cube(-1.0, -1.0, -1.0, 2.0).union(
            cube(1.0, 1.0, 1.0, 2.0)
        )
    }

    private fun offsetCylinderUnion(): CSG {
        return sphere(0.0, 0.0, 0.0, 1.2).union(
            centeredCylinder(0.35, -0.15, 0.0, 2.6, 0.55)
        )
    }

    private fun manyReductionsUnion(): CSG {
        val parts = mutableListOf<CSG>()

        for (i in -1..1) {
            for (j in -1..1) {
                parts += sphere(i * 0.9, j * 0.9, 0.0, 0.45)
            }
        }

        for (i in -1..1) {
            parts += centeredCylinder(i * 1.2, 0.0, 0.0, 2.0, 0.3)
            parts += centeredCylinder(0.0, i * 1.2, 0.0, 2.0, 0.3)
        }

        return parts.reduce { acc, csg -> acc.union(csg) }
    }

    private fun transformedUnionChain(): CSG {
        val transformedCube = Cube(
            center = Vector3d.ZERO,
            dimensions = Vector3d.xyz(1.8, 1.2, 0.9)
        ).toCSG()
            .transformed(Transform.unity().scale(1.2, 0.8, 1.1))
            .transformed(Transform.unity().rotZ(32.0))
            .transformed(Transform.unity().translate(0.45, -0.3, 0.2))

        val rotatedCylinder = centeredCylinder(0.0, 0.0, 0.0, 2.2, 0.35)
            .transformed(Transform.unity().rotY(90.0))
            .transformed(Transform.unity().translate(-0.35, 0.45, -0.25))

        return transformedCube.union(rotatedCylinder)
    }

    private fun hullTripod(): CSG {
        return centeredCylinder(-1.1, 0.0, 0.0, 1.2, 0.35).hull(
            centeredCylinder(1.1, 0.0, 0.0, 1.2, 0.35),
            centeredCylinder(0.0, 1.2, 0.2, 1.2, 0.35)
        )
    }

    private fun extrudeProfileDifference(): CSG {
        val body = Extrude.points(
            dir = Vector3d.xyz(0.0, 0.0, 1.6),
            points = listOf(
                Vector3d.xyz(-1.2, -0.4, 0.0),
                Vector3d.xyz(1.0, -0.7, 0.0),
                Vector3d.xyz(1.3, 0.3, 0.0),
                Vector3d.xyz(0.1, 1.0, 0.0),
                Vector3d.xyz(-1.0, 0.7, 0.0)
            )
        )
        val cutout = Cylinder(0.35, 1.8, 32).toCSG().transformed(
            Transform.unity().translate(0.2, 0.1, -0.1)
        )
        return body.difference(cutout)
    }

    private fun mirroredIntersection(): CSG {
        val base = Cube(
            center = Vector3d.ZERO,
            dimensions = Vector3d.xyz(1.2, 1.6, 1.0)
        ).toCSG()
        val left = base.transformed(Transform.unity().translate(0.6, 0.0, 0.0))
        val right = base.transformed(Transform.unity().translate(0.6, 0.35, 0.0))
            .transformed(Transform.unity().mirror(Plane.XZ_PLANE))
        val union = left.union(right)
        return union.intersect(sphere(0.15, 0.0, 0.0, 1.1))
    }

    /**
     * Off-origin boxes under non-symmetric rotations: rotating by -angle instead of +angle, or
     * composing rot(x, y, z) in the reverse order, moves the bounds by far more than the
     * tolerance, unlike [transformedUnionChain] whose parts are centred so +/- give equal
     * AABBs (#112).
     */
    private fun signedRotationUnion(): CSG {
        val core = cube(0.0, 0.0, 0.0, 2.2)
        val arm = Cube(
            center = Vector3d.xyz(1.6, 0.0, 0.0),
            dimensions = Vector3d.xyz(1.2, 0.4, 0.5)
        ).toCSG().transformed(Transform.unity().rotZ(35.0))
        val post = Cube(
            center = Vector3d.xyz(0.0, 0.0, 1.5),
            dimensions = Vector3d.xyz(0.4, 0.6, 0.8)
        ).toCSG().transformed(Transform.unity().rot(25.0, 50.0, 20.0))
        return core.union(arm).union(post)
    }

    private fun cube(x: Double, y: Double, z: Double, size: Double): CSG {
        return Cube(
            center = Vector3d.xyz(x, y, z),
            dimensions = Vector3d.xyz(size, size, size)
        ).toCSG()
    }

    private fun sphere(x: Double, y: Double, z: Double, radius: Double): CSG {
        return Sphere(radius, 32, 16, Vector3d.xyz(x, y, z)).toCSG()
    }

    private fun centeredCylinder(
        x: Double,
        y: Double,
        z: Double,
        height: Double,
        radius: Double
    ): CSG {
        val uncentered = Cylinder(radius, height, 32).toCSG()
        return uncentered.transformed(
            Transform.unity().translate(x, y, z - (height / 2.0))
        )
    }
}
