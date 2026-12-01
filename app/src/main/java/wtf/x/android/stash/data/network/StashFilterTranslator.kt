package wtf.x.android.stash.data.network

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import wtf.x.android.stash.data.model.FilterLookupItem
import wtf.x.android.stash.data.model.ListQuerySpec
import wtf.x.android.stash.data.model.SavedFilterDto
import wtf.x.android.stash.data.model.SortDirection
import wtf.x.android.stash.data.model.StashFilterMode
import java.util.Locale

/**
 * Bidirectional translator between:
 * 1) Android [ListQuerySpec]
 * 2) Stash GraphQL `*FilterType` query inputs (`SceneFilterType`, `ImageFilterType`, etc.)
 * 3) Stash Web UI `SavedFilter.object_filter` JSON format (`criterion.ts`)
 */
object StashFilterTranslator {

    private val BOOLEAN_KEYS = setOf(
        "organized", "favorite", "filter_favorites", "performer_favorite",
        "interactive", "is_zip", "ignore_auto_tag"
    )
    private val STRING_BOOLEAN_KEYS = setOf("has_markers", "has_chapters")
    private val RAW_STRING_KEYS = setOf("is_missing")
    private val HIERARCHICAL_ID_KEYS = setOf(
        "tags", "studios", "groups", "performer_tags", "scene_tags",
        "parents", "children", "containing_groups", "sub_groups", "parent_folder"
    )
    private val MULTI_ID_KEYS = setOf("performers", "galleries", "scenes", "movies")

    private fun normalizeResolutionEnum(raw: String): String = when (raw.trim().lowercase(Locale.US)) {
        "144p", "very_low" -> "VERY_LOW"
        "240p", "low" -> "LOW"
        "360p", "r360p" -> "R360P"
        "480p", "standard" -> "STANDARD"
        "540p", "web_hd" -> "WEB_HD"
        "720p", "standard_hd" -> "STANDARD_HD"
        "1080p", "full_hd" -> "FULL_HD"
        "1440p", "quad_hd" -> "QUAD_HD"
        "4k", "2160p", "four_k" -> "FOUR_K"
        "5k", "five_k" -> "FIVE_K"
        "6k", "six_k" -> "SIX_K"
        "7k", "seven_k" -> "SEVEN_K"
        "8k", "eight_k" -> "EIGHT_K"
        "8k+", "huge" -> "HUGE"
        else -> raw.uppercase(Locale.US)
    }

    private fun normalizeOrientationEnum(raw: String): String = when (raw.trim().lowercase(Locale.US)) {
        "landscape" -> "LANDSCAPE"
        "portrait" -> "PORTRAIT"
        "square" -> "SQUARE"
        else -> raw.uppercase(Locale.US)
    }

    /**
     * Converts a Stash Web `SavedFilter.object_filter` JSON object into a valid GraphQL `*FilterType` input object.
     */
    fun savedObjectFilterToGraphQl(savedObj: JsonObject): JsonObject = buildJsonObject {
        for ((key, elem) in savedObj) {
            if (elem is JsonNull) continue
            // If already a primitive (e.g. direct boolean), pass through
            if (elem is JsonPrimitive) {
                put(key, elem)
                continue
            }
            val obj = elem as? JsonObject ?: continue
            val modifier = obj["modifier"]?.jsonPrimitive?.content ?: "EQUALS"
            val valueElem = obj["value"]

            when {
                key in BOOLEAN_KEYS -> {
                    val boolVal = valueElem?.jsonPrimitive?.booleanOrNull
                        ?: (valueElem?.jsonPrimitive?.content?.equals("true", ignoreCase = true) == true)
                    put(key, JsonPrimitive(boolVal))
                }
                key in STRING_BOOLEAN_KEYS || key in RAW_STRING_KEYS -> {
                    val strVal = valueElem?.jsonPrimitive?.content
                    if (!strVal.isNullOrBlank()) put(key, JsonPrimitive(strVal))
                }
                key == "orientation" -> {
                    val arr = (valueElem as? JsonArray)?.mapNotNull {
                        it.jsonPrimitive.content.takeIf { s -> s.isNotBlank() }?.let(::normalizeOrientationEnum)
                    }.orEmpty()
                    if (arr.isNotEmpty()) {
                        put("orientation", buildJsonObject {
                            put("value", JsonArray(arr.map(::JsonPrimitive)))
                        })
                    }
                }
                key == "resolution" || key == "average_resolution" -> {
                    val resStr = valueElem?.jsonPrimitive?.content
                    if (!resStr.isNullOrBlank()) {
                        put(key, buildJsonObject {
                            put("modifier", modifier)
                            put("value", normalizeResolutionEnum(resStr))
                        })
                    }
                }
                key in HIERARCHICAL_ID_KEYS -> {
                    // Saved format: { modifier, value: { items: [{id, label}], excluded: [{id, label}], depth: 0 } }
                    // OR already GraphQL format: { modifier, value: ["1"], depth: -1 }
                    when (valueElem) {
                        is JsonObject -> {
                            val ids = (valueElem["items"] as? JsonArray)?.mapNotNull {
                                (it as? JsonObject)?.get("id")?.jsonPrimitive?.content
                            }.orEmpty()
                            val exIds = (valueElem["excluded"] as? JsonArray)?.mapNotNull {
                                (it as? JsonObject)?.get("id")?.jsonPrimitive?.content
                            }.orEmpty()
                            val depth = valueElem["depth"]?.jsonPrimitive?.intOrNull ?: 0
                            put(key, buildJsonObject {
                                put("modifier", modifier)
                                put("value", JsonArray(ids.map(::JsonPrimitive)))
                                if (exIds.isNotEmpty()) put("excludes", JsonArray(exIds.map(::JsonPrimitive)))
                                put("depth", if (modifier == "EQUALS") 0 else depth)
                            })
                        }
                        is JsonArray -> {
                            val ids = valueElem.mapNotNull {
                                (it as? JsonObject)?.get("id")?.jsonPrimitive?.content
                                    ?: (it as? JsonPrimitive)?.content
                            }
                            put(key, buildJsonObject {
                                put("modifier", modifier)
                                put("value", JsonArray(ids.map(::JsonPrimitive)))
                                obj["depth"]?.jsonPrimitive?.intOrNull?.let { put("depth", it) }
                            })
                        }
                        else -> if (modifier in listOf("IS_NULL", "NOT_NULL")) {
                            put(key, buildJsonObject { put("modifier", modifier) })
                        }
                    }
                }
                key in MULTI_ID_KEYS -> {
                    val ids = (valueElem as? JsonArray)?.mapNotNull {
                        (it as? JsonObject)?.get("id")?.jsonPrimitive?.content
                            ?: (it as? JsonPrimitive)?.content
                    }.orEmpty()
                    put(key, buildJsonObject {
                        put("modifier", modifier)
                        if (ids.isNotEmpty()) put("value", JsonArray(ids.map(::JsonPrimitive)))
                    })
                }
                else -> {
                    // Numeric / Date / String criterion:
                    // In SavedFilter, Number/Range value can be { value: 80, value2: 100 } or raw primitive 80
                    if (valueElem is JsonObject && valueElem.containsKey("value")) {
                        put(key, buildJsonObject {
                            put("modifier", modifier)
                            valueElem["value"]?.takeIf { it !is JsonNull }?.let { put("value", it) }
                            valueElem["value2"]?.takeIf { it !is JsonNull }?.let { put("value2", it) }
                        })
                    } else {
                        put(key, buildJsonObject {
                            put("modifier", modifier)
                            if (valueElem != null && valueElem !is JsonNull) {
                                put("value", valueElem)
                            } else if (modifier in listOf("IS_NULL", "NOT_NULL")) {
                                put("value", 0)
                            }
                            obj["value2"]?.takeIf { it !is JsonNull }?.let { put("value2", it) }
                        })
                    }
                }
            }
        }
    }

    /**
     * Hydrates a [ListQuerySpec] when the user taps a server [SavedFilterDto],
     * preserving any context-locked entity IDs (`fixedPerformerId`, etc.) while keeping `rawSavedObjectFilter`
     * so even exotic Web-only criteria execute faithfully!
     */
    fun applySavedFilterToSpec(
        base: ListQuerySpec,
        saved: SavedFilterDto,
        defaultSort: String
    ): ListQuerySpec {
        val ff = saved.findFilter
        val rawSort = ff?.sort ?: defaultSort
        val randomMatch = Regex("^random_(\\d+)$").find(rawSort)
        val parsedSort = if (randomMatch != null) "random" else rawSort
        val seed = randomMatch?.groupValues?.get(1)?.toIntOrNull() ?: base.randomSeed

        return ListQuerySpec(
            searchQuery = ff?.q ?: "",
            sortField = parsedSort,
            sortDirection = ff?.direction ?: base.sortDirection,
            randomSeed = seed,
            fixedPerformerId = base.fixedPerformerId,
            fixedStudioId = base.fixedStudioId,
            fixedTagId = base.fixedTagId,
            galleryId = base.galleryId,
            groupId = base.groupId,
            appliedSavedFilterId = saved.id,
            appliedSavedFilterName = saved.name,
            rawSavedObjectFilter = saved.objectFilter
        )
    }

    private fun buildMultiCriterion(ids: List<String>, modifier: String): JsonObject = buildJsonObject {
        if (modifier == "EXCLUDES") {
            put("value", JsonArray(ids.map(::JsonPrimitive)))
            put("modifier", "EXCLUDES")
        } else {
            put("value", JsonArray(ids.map(::JsonPrimitive)))
            put("modifier", modifier)
        }
    }

    private fun buildHierarchicalCriterion(ids: List<String>, modifier: String): JsonObject = buildJsonObject {
        if (modifier == "EXCLUDES") {
            put("value", JsonArray(emptyList()))
            put("excludes", JsonArray(ids.map(::JsonPrimitive)))
            put("modifier", "INCLUDES")
            put("depth", -1)
        } else {
            put("value", JsonArray(ids.map(::JsonPrimitive)))
            put("modifier", modifier)
            put("depth", -1)
        }
    }

    fun buildEntityFilter(mode: StashFilterMode, spec: ListQuerySpec): JsonObject {
        val map = mutableMapOf<String, JsonElement>()

        // 1. Start with translated server SavedFilter criteria if active
        spec.rawSavedObjectFilter?.let { savedObj ->
            for ((k, v) in savedObjectFilterToGraphQl(savedObj)) {
                map[k] = v
            }
        }

        // 2. Apply explicit Android UI criteria
        spec.organizedOnly?.let {
            if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.GALLERIES, StashFilterMode.STUDIOS)) {
                map["organized"] = JsonPrimitive(it)
            }
        }

        if (spec.favoritesOnly) {
            when (mode) {
                StashFilterMode.PERFORMERS -> map["filter_favorites"] = JsonPrimitive(true)
                StashFilterMode.STUDIOS, StashFilterMode.TAGS -> map["favorite"] = JsonPrimitive(true)
                StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.GALLERIES ->
                    map["performer_favorite"] = JsonPrimitive(true)
                else -> Unit
            }
        }

        spec.hasMarkers?.let {
            if (mode == StashFilterMode.SCENES) map["has_markers"] = JsonPrimitive(it.toString())
        }
        spec.hasChapters?.let {
            if (mode == StashFilterMode.GALLERIES) map["has_chapters"] = JsonPrimitive(it.toString())
        }

        val missing = when {
            !spec.missingField.isNullOrBlank() -> spec.missingField
            spec.standaloneImagesOnly && mode == StashFilterMode.IMAGES -> "galleries"
            else -> null
        }
        if (missing != null && mode != StashFilterMode.SCENE_MARKERS) {
            map["is_missing"] = JsonPrimitive(missing)
        }

        spec.minRating100?.let { r ->
            if (mode !in setOf(StashFilterMode.TAGS, StashFilterMode.SCENE_MARKERS)) {
                map["rating100"] = if (r < 0) {
                    buildJsonObject {
                        put("value", 0)
                        put("modifier", "IS_NULL")
                    }
                } else {
                    buildJsonObject {
                        put("value", (r - 1).coerceAtLeast(0))
                        put("modifier", "GREATER_THAN")
                    }
                }
            }
        }

        spec.oCounterMin?.let { oMin ->
            if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.PERFORMERS, StashFilterMode.GROUPS)) {
                map["o_counter"] = buildJsonObject {
                    put("value", (oMin - 1).coerceAtLeast(0))
                    put("modifier", "GREATER_THAN")
                }
            }
        }

        spec.playCountMin?.let { pMin ->
            if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.PERFORMERS)) {
                map["play_count"] = buildJsonObject {
                    put("value", (pMin - 1).coerceAtLeast(0))
                    put("modifier", "GREATER_THAN")
                }
            }
        }

        if (spec.durationMinSec != null || spec.durationMaxSec != null) {
            if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.GROUPS, StashFilterMode.SCENE_MARKERS)) {
                val dMin = spec.durationMinSec
                val dMax = spec.durationMaxSec
                map["duration"] = when {
                    dMin != null && dMax != null -> buildJsonObject {
                        put("value", dMin)
                        put("value2", dMax)
                        put("modifier", "BETWEEN")
                    }
                    dMin != null -> buildJsonObject {
                        put("value", dMin)
                        put("modifier", "GREATER_THAN")
                    }
                    else -> buildJsonObject {
                        put("value", dMax!!)
                        put("modifier", "LESS_THAN")
                    }
                }
            }
        }

        if (spec.orientations.isNotEmpty() && mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES)) {
            map["orientation"] = buildJsonObject {
                put("value", JsonArray(spec.orientations.map(::JsonPrimitive)))
            }
        }

        spec.minResolution?.let { res ->
            when (mode) {
                StashFilterMode.SCENES, StashFilterMode.IMAGES -> {
                    map["resolution"] = buildJsonObject {
                        put("value", res)
                        put("modifier", spec.resolutionModifier)
                    }
                }
                StashFilterMode.GALLERIES -> {
                    map["average_resolution"] = buildJsonObject {
                        put("value", res)
                        put("modifier", spec.resolutionModifier)
                    }
                }
                else -> Unit
            }
        }

        // Merge fixed context IDs + user-selected multi IDs
        val mergedPerformerIds = (listOfNotNull(spec.fixedPerformerId) + spec.performerIds).distinct()
        if (mergedPerformerIds.isNotEmpty() && mode in setOf(
                StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.GALLERIES,
                StashFilterMode.GROUPS, StashFilterMode.SCENE_MARKERS, StashFilterMode.PERFORMERS
            )
        ) {
            val mod = if (spec.fixedPerformerId != null && spec.performerIds.isNotEmpty()) "INCLUDES_ALL" else spec.performerModifier
            map["performers"] = buildMultiCriterion(mergedPerformerIds, mod)
        }

        val mergedStudioIds = (listOfNotNull(spec.fixedStudioId) + spec.studioIds).distinct()
        if (mergedStudioIds.isNotEmpty() && mode in setOf(
                StashFilterMode.SCENES, StashFilterMode.IMAGES, StashFilterMode.GALLERIES,
                StashFilterMode.PERFORMERS, StashFilterMode.GROUPS
            )
        ) {
            map["studios"] = buildHierarchicalCriterion(mergedStudioIds, spec.studioModifier)
        }

        val mergedTagIds = (listOfNotNull(spec.fixedTagId) + spec.tagIds).distinct()
        if (mergedTagIds.isNotEmpty() && mode != StashFilterMode.TAGS) {
            val mod = if (spec.fixedTagId != null && spec.tagIds.isNotEmpty()) "INCLUDES_ALL" else spec.tagModifier
            map["tags"] = buildHierarchicalCriterion(mergedTagIds, mod)
        }

        spec.galleryId?.let { gid ->
            if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.IMAGES)) {
                map["galleries"] = buildMultiCriterion(listOf(gid), "INCLUDES")
            }
        }

        spec.groupId?.let { grid ->
            if (mode in setOf(StashFilterMode.SCENES, StashFilterMode.PERFORMERS)) {
                map["groups"] = buildHierarchicalCriterion(listOf(grid), "INCLUDES")
            }
        }

        return JsonObject(map)
    }

    /**
     * Converts [ListQuerySpec] into Stash Web's `SavedFilter.object_filter` JSON format for `saveFilter` mutation!
     */
    fun specToSavedObjectFilter(
        mode: StashFilterMode,
        spec: ListQuerySpec,
        performerMap: Map<String, String> = emptyMap(),
        studioMap: Map<String, String> = emptyMap(),
        tagMap: Map<String, String> = emptyMap()
    ): JsonObject = buildJsonObject {
        spec.rawSavedObjectFilter?.forEach { (k, v) -> put(k, v) }

        spec.organizedOnly?.let {
            put("organized", buildJsonObject {
                put("modifier", "EQUALS")
                put("value", it.toString())
            })
        }
        if (spec.favoritesOnly) {
            val favKey = when (mode) {
                StashFilterMode.PERFORMERS -> "filter_favorites"
                StashFilterMode.STUDIOS, StashFilterMode.TAGS -> "favorite"
                else -> "performer_favorite"
            }
            put(favKey, buildJsonObject {
                put("modifier", "EQUALS")
                put("value", "true")
            })
        }
        spec.hasMarkers?.let {
            put("has_markers", buildJsonObject {
                put("modifier", "EQUALS")
                put("value", it.toString())
            })
        }
        spec.hasChapters?.let {
            put("has_chapters", buildJsonObject {
                put("modifier", "EQUALS")
                put("value", it.toString())
            })
        }
        spec.minRating100?.let { r ->
            if (r < 0) {
                put("rating100", buildJsonObject { put("modifier", "IS_NULL") })
            } else {
                put("rating100", buildJsonObject {
                    put("modifier", "GREATER_THAN")
                    put("value", buildJsonObject { put("value", (r - 1).coerceAtLeast(0)) })
                })
            }
        }
        if (spec.orientations.isNotEmpty()) {
            put("orientation", buildJsonObject {
                put("modifier", "EQUALS")
                put("value", JsonArray(spec.orientations.map { o ->
                    JsonPrimitive(o.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) })
                }))
            })
        }
        spec.minResolution?.let { res ->
            val webRes = when (res) {
                "STANDARD" -> "480p"
                "STANDARD_HD" -> "720p"
                "FULL_HD" -> "1080p"
                "QUAD_HD" -> "1440p"
                "FOUR_K" -> "4k"
                else -> "1080p"
            }
            val key = if (mode == StashFilterMode.GALLERIES) "average_resolution" else "resolution"
            put(key, buildJsonObject {
                put("modifier", spec.resolutionModifier)
                put("value", webRes)
            })
        }
        if (spec.performerIds.isNotEmpty()) {
            put("performers", buildJsonObject {
                put("modifier", spec.performerModifier)
                put("value", JsonArray(spec.performerIds.map { id ->
                    buildJsonObject {
                        put("id", id)
                        put("label", performerMap[id] ?: "#$id")
                    }
                }))
            })
        }
        if (spec.studioIds.isNotEmpty()) {
            put("studios", buildJsonObject {
                put("modifier", if (spec.studioModifier == "EXCLUDES") "INCLUDES" else spec.studioModifier)
                put("value", buildJsonObject {
                    val items = if (spec.studioModifier == "EXCLUDES") emptyList() else spec.studioIds
                    val ex = if (spec.studioModifier == "EXCLUDES") spec.studioIds else emptyList()
                    put("items", JsonArray(items.map { id ->
                        buildJsonObject { put("id", id); put("label", studioMap[id] ?: "#$id") }
                    }))
                    put("excluded", JsonArray(ex.map { id ->
                        buildJsonObject { put("id", id); put("label", studioMap[id] ?: "#$id") }
                    }))
                    put("depth", -1)
                })
            })
        }
        if (spec.tagIds.isNotEmpty()) {
            put("tags", buildJsonObject {
                put("modifier", if (spec.tagModifier == "EXCLUDES") "INCLUDES" else spec.tagModifier)
                put("value", buildJsonObject {
                    val items = if (spec.tagModifier == "EXCLUDES") emptyList() else spec.tagIds
                    val ex = if (spec.tagModifier == "EXCLUDES") spec.tagIds else emptyList()
                    put("items", JsonArray(items.map { id ->
                        buildJsonObject { put("id", id); put("label", tagMap[id] ?: "#$id") }
                    }))
                    put("excluded", JsonArray(ex.map { id ->
                        buildJsonObject { put("id", id); put("label", tagMap[id] ?: "#$id") }
                    }))
                    put("depth", -1)
                })
            })
        }
        spec.missingField?.takeIf { it.isNotBlank() }?.let { mf ->
            put("is_missing", buildJsonObject {
                put("modifier", "EQUALS")
                put("value", mf)
            })
        }
    }
}
