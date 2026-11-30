package com.monkopedia.kcsg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import kotlinx.io.Source
import kotlinx.io.files.Path

class KcsgBuilderTest {
    @Test
    fun primitiveCsgImportStlAndExportFlow() {
        withTempDir("kcsg-builder-flow") { tempDir ->
            val stlPath = childPath(tempDir, "mesh.stl")
            FileUtil.toStlFile(stlPath, Cube(1.0).toCSG())

            val importedCsg = Cube(2.0).toCSG()
            val importedScript = object : ImportedScript {
                override val exports: Collection<String> = listOf("piece")
                override val targets: Collection<String> = listOf("piece")
                override fun get(name: String): CSG = importedCsg
            }
            val builder = TestBuilder(
                stlPath = stlPath,
                importedScript = importedScript,
                cachingEnabled = false,
            )

            val primitive by builder.primitive(exported = true, allowCaching = true) { cube(1.0) }
            val cachedCsg by builder.csg(allowCaching = true) { cube(1.0).toCSG() }
            val imported by builder.csg { builder.import("dep").value["piece"] }
            val stl by builder.stl("mesh")

            assertTrue(primitive.computeVolume() > 0.0)
            assertTrue(cachedCsg.computeVolume() > 0.0)
            assertEquals(importedCsg.computeVolume(), imported.computeVolume(), 1e-4)
            assertTrue(stl.polygons.isNotEmpty())

            assertTrue(builder.exported.contains("primitive"))
            assertTrue(builder.tracked.containsAll(listOf("primitive", "cachedCsg", "imported", "stl")))
            assertEquals(listOf("dep"), builder.scriptRequests)
            assertEquals(listOf("mesh"), builder.stlRequests)
        }
    }

    @Test
    fun csgRemeshDefaultsToTrueAndCanBeDisabled() {
        withTempDir("kcsg-builder-remesh") { tempDir ->
            val stlPath = childPath(tempDir, "mesh.stl")
            FileUtil.toStlFile(stlPath, Cube(1.0).toCSG())
            val imported = object : ImportedScript {
                override val exports: Collection<String> = emptyList()
                override val targets: Collection<String> = emptyList()
                override fun get(name: String): CSG = error("unused")
            }

            val builder = TestBuilder(
                stlPath = stlPath,
                importedScript = imported,
                cachingEnabled = true
            )
            val defaultRemeshed by builder.csg(allowCaching = true) { cube(2.0).toCSG() }
            val noRemesh by builder.csg(allowCaching = true, remesh = false) { cube(2.0).toCSG() }

            assertTrue(defaultRemeshed.polygons.all { it.vertices.size == 3 })
            assertTrue(noRemesh.polygons.any { it.vertices.size > 3 })
            assertEquals(2, builder.cacheStores.size)
            assertEquals(2, builder.cacheStores.toSet().size)
        }
    }

    @Test
    fun cachingAndOverrideShortCircuit() {
        withTempDir("kcsg-builder-cache") { tempDir ->
            val stlPath = childPath(tempDir, "mesh.stl")
            FileUtil.toStlFile(stlPath, Cube(1.0).toCSG())
            val imported = object : ImportedScript {
                override val exports: Collection<String> = emptyList()
                override val targets: Collection<String> = emptyList()
                override fun get(name: String): CSG = error("unused")
            }

            val cachedBuilder = TestBuilder(
                stlPath = stlPath,
                importedScript = imported,
                cachingEnabled = true,
            )
            val cachedCsg by cachedBuilder.csg(allowCaching = true) { cube(1.0).toCSG() }
            cachedCsg
            val checksAfterFirstRead = cachedBuilder.cacheChecks.size
            val storesAfterFirstRead = cachedBuilder.cacheStores.size
            assertTrue(checksAfterFirstRead > 0)
            assertTrue(storesAfterFirstRead > 0)

            cachedCsg
            assertEquals(checksAfterFirstRead, cachedBuilder.cacheChecks.size)
            assertEquals(storesAfterFirstRead, cachedBuilder.cacheStores.size)

            val sentinel = Cube(0.5).toCSG()
            val previous = CSG.opOverride
            try {
                CSG.opOverride = object : OpOverride {
                    override fun operation(s: String, vararg csg: Any?): CSG? {
                        return if (s.startsWith("p:")) sentinel else null
                    }

                    override fun bounds(s: String, vararg csg: Any?): Bounds? = null
                    override fun double(s: String, vararg csg: Any?): Double? = null
                    override fun file(path: Path): CSG? = null
                    override fun source(sourceFactory: () -> Source): CSG? = null
                }
                val overrideBuilder = TestBuilder(
                    stlPath = stlPath,
                    importedScript = imported,
                    cachingEnabled = false,
                )
                val overrideCsg by overrideBuilder.csg(allowCaching = true) { cube(1.0).toCSG() }
                assertSame(sentinel, overrideCsg)
            } finally {
                CSG.opOverride = previous
            }
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun cacheKeyDependsOnRotationConvention() {
        withTempDir("kcsg-builder-rotation-key") { tempDir ->
            val stlPath = childPath(tempDir, "mesh.stl")
            FileUtil.toStlFile(stlPath, Cube(1.0).toCSG())
            val imported = object : ImportedScript {
                override val exports: Collection<String> = emptyList()
                override val targets: Collection<String> = emptyList()
                override fun get(name: String): CSG = error("unused")
            }

            fun storedKeys(legacy: Boolean): List<String> {
                Transform.legacyRotation = legacy
                val builder = TestBuilder(stlPath = stlPath, importedScript = imported, cachingEnabled = true)
                val rotated by builder.csg(allowCaching = true) {
                    Cube(Vector3d.xyz(1.5, 0.0, 0.0), Vector3d.xyz(1.0, 0.4, 0.4)).toCSG()
                        .rot(0.0, 0.0, 30.0)
                }
                val plain by builder.csg(allowCaching = true) { cube(1.0).toCSG() }
                rotated.polygons
                plain.polygons
                return builder.cacheStores.toList()
            }

            try {
                val current = storedKeys(legacy = false)
                val legacy = storedKeys(legacy = true)
                assertEquals(2, current.size)
                assertEquals(2, legacy.size)
                // A disk cache filled under one convention never answers a lookup made under
                // the other, for rotated and rotation-free properties alike (#112).
                assertTrue(current.intersect(legacy.toSet()).isEmpty())
                assertEquals(legacy, storedKeys(legacy = true))
            } finally {
                Transform.legacyRotation = false
            }
        }
    }

    @Test
    fun exportByPropertyReferenceAndDefaultCacheImplementations() {
        withTempDir("kcsg-builder-default-cache") { tempDir ->
            val stlPath = childPath(tempDir, "mesh.stl")
            FileUtil.toStlFile(stlPath, Cube(1.0).toCSG())
            val imported = object : ImportedScript {
                override val exports: Collection<String> = emptyList()
                override val targets: Collection<String> = emptyList()
                override fun get(name: String): CSG = error("unused")
            }

            val referenceBuilder = TestBuilder(
                stlPath = stlPath,
                importedScript = imported,
                cachingEnabled = false,
            )
            referenceBuilder.export(ExportPropertyHolder::piece)
            assertTrue(referenceBuilder.exported.contains("piece"))

            val defaultCacheBuilder = DefaultCacheBuilder(stlPath, imported)
            val cached by defaultCacheBuilder.csg(allowCaching = true) { cube(1.0).toCSG() }
            val trackedLazy = defaultCacheBuilder.trackedLazies.getValue("cached")
            assertFalse(trackedLazy.isInitialized())
            assertTrue(cached.computeVolume() > 0.0)
            assertTrue(trackedLazy.isInitialized())
        }
    }

    private class TestBuilder(
        private val stlPath: Path,
        private val importedScript: ImportedScript,
        private val cachingEnabled: Boolean,
    ) : KcsgBuilder() {
        val exported = mutableListOf<String>()
        val tracked = mutableListOf<String>()
        val stlRequests = mutableListOf<String>()
        val scriptRequests = mutableListOf<String>()
        val cacheChecks = mutableListOf<String>()
        val cacheStores = mutableListOf<String>()
        private val cache = mutableMapOf<String, CSG>()

        override fun exportProperty(propertyName: String) {
            exported.add(propertyName)
        }

        override fun track(propertyName: String, lazy: Lazy<CSG>) {
            tracked.add(propertyName)
        }

        override fun findStl(stlName: String): Path {
            stlRequests.add(stlName)
            return stlPath
        }

        override fun findScript(csgsName: String): ImportedScript {
            scriptRequests.add(csgsName)
            return importedScript
        }

        override val supportsCaching: Boolean
            get() = cachingEnabled

        override fun checkCached(hash: String): CSG? {
            cacheChecks.add(hash)
            return cache[hash]
        }

        override fun storeCached(hash: String, csg: CSG) {
            cacheStores.add(hash)
            cache[hash] = csg
        }
    }

    private class DefaultCacheBuilder(
        private val stlPath: Path,
        private val importedScript: ImportedScript,
    ) : KcsgBuilder() {
        val trackedLazies = mutableMapOf<String, Lazy<CSG>>()

        override val supportsCaching: Boolean
            get() = true

        override fun exportProperty(propertyName: String) = Unit

        override fun track(propertyName: String, lazy: Lazy<CSG>) {
            trackedLazies[propertyName] = lazy
        }

        override fun findStl(stlName: String): Path = stlPath

        override fun findScript(csgsName: String): ImportedScript = importedScript
    }

    private class ExportPropertyHolder {
        val piece: CSG = Cube(1.0).toCSG()
    }

    private fun withTempDir(prefix: String, block: (Path) -> Unit) {
        val dir = Files.createTempDirectory(prefix)
        try {
            block(Path(dir.toString()))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private fun childPath(parent: Path, child: String): Path {
        return Path(parent, child)
    }
}
