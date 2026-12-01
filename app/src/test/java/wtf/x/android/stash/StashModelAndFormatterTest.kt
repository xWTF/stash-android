package wtf.x.android.stash

import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import wtf.x.android.stash.core.util.Formatters
import wtf.x.android.stash.data.model.AppSettings
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.MainCategory
import wtf.x.android.stash.data.model.RatingDisplayMode
import wtf.x.android.stash.data.model.SavedFilterDto
import wtf.x.android.stash.data.model.SavedFindFilterDto
import wtf.x.android.stash.data.model.SortDirection
import wtf.x.android.stash.data.model.StashFilterMode
import wtf.x.android.stash.data.network.StashFilterTranslator
import wtf.x.android.stash.ui.components.computeNextHalfStarRating

class StashModelAndFormatterTest {

    @Test
    fun categoryVisibilityPreservesAtLeastOneTab() {
        val defaultSettings = AppSettings()
        assertEquals(5, defaultSettings.visibleCategories.size)

        val hideThree = defaultSettings.copy(
            hiddenCategories = setOf(MainCategory.SCENES, MainCategory.PERFORMERS, MainCategory.CATEGORIES)
        )
        assertEquals(listOf(MainCategory.IMAGES, MainCategory.GALLERIES), hideThree.visibleCategories)

        val hideAllFallback = defaultSettings.copy(
            hiddenCategories = MainCategory.entries.toSet()
        )
        assertEquals(1, hideAllFallback.visibleCategories.size)
    }

    @Test
    fun randomSeedAndContextLockedFilterReset() {
        val spec = ListQuerySpec(
            sortField = "random",
            randomSeed = 12345678,
            fixedPerformerId = "7",
            favoritesOnly = true
        )
        assertEquals("random_12345678", spec.resolvedSort)
        assertTrue(spec.hasActiveCriteria)

        val reset = spec.resetUserCriteria("created_at")
        assertEquals("7", reset.fixedPerformerId)
        assertFalse(reset.hasActiveCriteria)
    }

    @Test
    fun savedFilterRoundTripsIntoGraphQlEntityFilter() {
        val richSpec = ListQuerySpec(
            sortField = "rating",
            sortDirection = SortDirection.DESC,
            organizedOnly = true,
            minRating100 = 80,
            orientations = setOf("PORTRAIT"),
            tagIds = listOf("2", "5"),
            tagModifier = "INCLUDES_ALL"
        )
        val uiJson = StashFilterTranslator.specToSavedObjectFilter(
            mode = StashFilterMode.IMAGES,
            spec = richSpec
        )
        val applied = StashFilterTranslator.applySavedFilterToSpec(
            base = ListQuerySpec(fixedPerformerId = "3"),
            saved = SavedFilterDto(
                id = "99",
                mode = StashFilterMode.IMAGES,
                name = "High-Rated Portraits",
                findFilter = SavedFindFilterDto(sort = "rating", direction = SortDirection.DESC),
                objectFilter = uiJson
            ),
            defaultSort = "created_at"
        )
        assertEquals("3", applied.fixedPerformerId)
        assertEquals("High-Rated Portraits", applied.appliedSavedFilterName)

        val gqlFilter = StashFilterTranslator.buildEntityFilter(StashFilterMode.IMAGES, applied)
        assertEquals("true", gqlFilter["organized"]?.jsonPrimitive?.content)
        assertTrue("performers" in gqlFilter)
        assertTrue("tags" in gqlFilter)
    }

    @Test
    fun formattersHandleDurationResolutionAndRatings() {
        assertEquals("2:05", Formatters.formatDuration(125.0))
        assertEquals("1:01:01", Formatters.formatDuration(3661.0))
        assertEquals("1080p", Formatters.formatResolutionBadge(1920, 1080))
        assertEquals("1080p", Formatters.formatResolutionBadge(1080, 1920))
        assertEquals("★ 4.5", Formatters.formatRating(90, RatingDisplayMode.STARS_5))
        assertEquals("★ 5", Formatters.formatRating(100, RatingDisplayMode.STARS_5))
        assertEquals("90", Formatters.formatRating(90, RatingDisplayMode.SCORE_100))
    }

    @Test
    fun threeStateHalfStarRatingCyclesFullHalfClear() {
        val tap1 = computeNextHalfStarRating(null, 4)
        assertEquals(80, tap1)
        val tap2 = computeNextHalfStarRating(tap1, 4)
        assertEquals(70, tap2)
        val tap3 = computeNextHalfStarRating(tap2, 4)
        assertNull(tap3)

        assertEquals(10, computeNextHalfStarRating(20, 1))
        assertNull(computeNextHalfStarRating(10, 1))
    }
}
