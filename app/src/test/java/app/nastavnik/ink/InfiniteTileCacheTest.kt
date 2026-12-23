package app.nastavnik.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InfiniteTileCacheTest {

    @Test
    fun lodAndWorldTileSizeFollowPowersOfTwo() {
        assertEquals(0, InfiniteTileMath.lodForScale(1.0f))
        assertEquals(1.0f, InfiniteTileMath.tileScaleForLod(0), 1e-4f)
        assertEquals(512f, InfiniteTileMath.worldTileSize(0), 1e-4f)

        assertEquals(1, InfiniteTileMath.lodForScale(1.8f))
        assertEquals(2.0f, InfiniteTileMath.tileScaleForLod(1), 1e-4f)
        assertEquals(256f, InfiniteTileMath.worldTileSize(1), 1e-4f)

        assertEquals(-1, InfiniteTileMath.lodForScale(0.5f))
        assertEquals(0.5f, InfiniteTileMath.tileScaleForLod(-1), 1e-4f)
        assertEquals(1024f, InfiniteTileMath.worldTileSize(-1), 1e-4f)

        assertEquals(InfiniteTileMath.MIN_LOD, InfiniteTileMath.lodForScale(0.01f))
        assertEquals(InfiniteTileMath.MAX_LOD, InfiniteTileMath.lodForScale(32f))
    }

    @Test
    fun tileIndexHandlesNegativeAndBoundaryCoordinates() {
        val tileW = 512f
        assertEquals(0, InfiniteTileMath.tileIndex(0f, tileW))
        assertEquals(0, InfiniteTileMath.tileIndex(511.9f, tileW))
        assertEquals(1, InfiniteTileMath.tileIndex(512f, tileW))
        assertEquals(-1, InfiniteTileMath.tileIndex(-0.1f, tileW))
        assertEquals(-1, InfiniteTileMath.tileIndex(-512f, tileW))
        assertEquals(-2, InfiniteTileMath.tileIndex(-512.1f, tileW))
    }

    @Test
    fun spatialIndexQueriesCorrectRegionAndPreservesZOrder() {
        val index = SpatialStrokeIndex(512f)
        val s0 = Stroke(Tool.PEN, 0xFF000000.toInt(), 3f, floatArrayOf(-800f, -600f, 0.5f, -300f, -200f, 0.5f))
        val s1 = Stroke(Tool.HIGHLIGHTER, 0xFFFFFF00.toInt(), 18f, floatArrayOf(100f, 100f, 0.5f, 200f, 200f, 0.5f))
        val s2 = Stroke(Tool.PEN, 0xFF1F4FD1.toInt(), 3f, floatArrayOf(-400f, -300f, 0.5f, 150f, 150f, 0.5f))
        val s3 = Stroke(Tool.PEN, 0xFFE5484D.toInt(), 3f, floatArrayOf(2000f, 2000f, 0.5f, 2100f, 2100f, 0.5f))

        index.rebuild(listOf(s0, s1, s2))
        index.add(s3)

        // Отрицательный квадрант: должны вернуться s0 и s2 в строгом порядке z-order
        val neg = index.query(-1024f, -1024f, -1f, -1f)
        assertEquals(listOf(s0, s2), neg)

        // Положительный квадрант [0..512]: s1, затем s2 (пересекающий 0,0)
        val pos = index.query(0f, 0f, 512f, 512f)
        assertEquals(listOf(s1, s2), pos)

        // Далёкий угол: только s3
        val far = index.query(1900f, 1900f, 2200f, 2200f)
        assertEquals(listOf(s3), far)

        // Пустая область
        assertTrue(index.query(5000f, 5000f, 5512f, 5512f).isEmpty())
    }
}
