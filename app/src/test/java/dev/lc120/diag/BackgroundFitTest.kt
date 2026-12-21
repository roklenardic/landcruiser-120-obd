package dev.lc120.diag

import dev.lc120.diag.background.BackgroundFit
import dev.lc120.diag.background.BackgroundFit.Issue
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundFitTest {

    @Test fun ratios() {
        assertEquals("5:3", BackgroundFit.ratio(800, 480))
        assertEquals("16:9", BackgroundFit.ratio(1920, 1080))
        assertEquals("2.35:1", BackgroundFit.ratio(1880, 800))
        assertEquals("?", BackgroundFit.ratio(0, 480))
    }

    @Test fun wider_photo_is_cut_left_and_right() {
        // 16:9 photo on a 4:3 screen keeps the full height, the middle 1440 px.
        assertArrayEquals(intArrayOf(240, 0, 1680, 1080), BackgroundFit.crop(1920, 1080, 800f, 600f))
    }

    @Test fun taller_photo_is_cut_top_and_bottom() {
        // 4:3 photo on a 5:3 screen keeps the full width.
        assertArrayEquals(intArrayOf(0, 90, 1200, 810), BackgroundFit.crop(1200, 900, 800f, 480f))
    }

    @Test fun same_shape_is_not_cut() {
        assertArrayEquals(intArrayOf(0, 0, 1600, 960), BackgroundFit.crop(1600, 960, 800f, 480f))
    }

    @Test fun store_scale_still_covers_and_never_enlarges() {
        val k = BackgroundFit.storeScale(4000, 3000, 1280, 720)
        assertTrue(4000 * k >= 1280 - 0.5 && 3000 * k >= 720 - 0.5)
        assertEquals(0.32f, k, 1e-4f)
        assertEquals(1f, BackgroundFit.storeScale(640, 480, 1280, 720))
    }

    @Test fun issues() {
        assertEquals(emptySet<Issue>(), BackgroundFit.issues(1600, 960, 800, 480))
        assertEquals(setOf(Issue.TOO_SMALL), BackgroundFit.issues(600, 360, 800, 480))
        // Portrait phone photo on a wide screen: most of it is cut off.
        assertTrue(Issue.CROPPED in BackgroundFit.issues(3000, 4000, 800, 480))
        assertNull(BackgroundFit.issueText(emptySet(), 1, 1))
    }

    @Test fun advice_names_the_car_screen() {
        assertTrue(BackgroundFit.advice(800, 480).contains("800 × 480 px (5:3)"))
        assertTrue(BackgroundFit.advice(0, 0).contains("1920 × 1080"))
    }

    @Test fun dim_is_clamped() {
        assertEquals(BackgroundFit.DIM_MAX, BackgroundFit.dimOk(1f))
        assertEquals(BackgroundFit.DIM_MIN, BackgroundFit.dimOk(0f))
        assertEquals(BackgroundFit.DIM_DEFAULT, BackgroundFit.dimOk(Float.NaN))
    }
}
