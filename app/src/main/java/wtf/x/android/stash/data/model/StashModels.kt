package wtf.x.android.stash.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class GraphQlResponse<T>(
    val data: T? = null,
    val errors: List<GraphQlError>? = null
)

@Serializable
data class GraphQlError(
    val message: String,
    val path: List<String>? = null
)

// --- System, Version, Stats, Jobs ---

@Serializable
data class SystemStatus(
    val status: String = "OK",
    val databaseSchema: Int? = null,
    val appSchema: Int? = null,
    val os: String? = null,
    val databasePath: String? = null,
    val configPath: String? = null,
    val workingDir: String? = null
)

@Serializable
data class StashVersion(
    val version: String? = null,
    val hash: String = "",
    @SerialName("build_time") val buildTime: String = ""
)

@Serializable
data class StashStats(
    @SerialName("scene_count") val sceneCount: Int = 0,
    @SerialName("scenes_size") val scenesSize: Double = 0.0,
    @SerialName("scenes_duration") val scenesDuration: Double = 0.0,
    @SerialName("image_count") val imageCount: Int = 0,
    @SerialName("images_size") val imagesSize: Double = 0.0,
    @SerialName("gallery_count") val galleryCount: Int = 0,
    @SerialName("performer_count") val performerCount: Int = 0,
    @SerialName("studio_count") val studioCount: Int = 0,
    @SerialName("group_count") val groupCount: Int = 0,
    @SerialName("tag_count") val tagCount: Int = 0,
    @SerialName("total_o_count") val totalOCount: Int = 0,
    @SerialName("total_play_duration") val totalPlayDuration: Double = 0.0,
    @SerialName("total_play_count") val totalPlayCount: Int = 0,
    @SerialName("scenes_played") val scenesPlayed: Int = 0
)

@Serializable
data class StashJob(
    val id: String,
    val status: String,
    val description: String = "",
    val progress: Double? = null,
    val subTasks: List<String>? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val addTime: String = "",
    val error: String? = null
)

@Serializable
data class StashLogEntry(
    val time: String = "",
    val level: String = "",
    val message: String = ""
)

@Serializable
data class StashLibraryPath(
    val path: String = "",
    val excludeVideo: Boolean = false,
    val excludeImage: Boolean = false
)

@Serializable
data class ServerGeneralConfig(
    val stashes: List<StashLibraryPath> = emptyList(),
    val databasePath: String = "",
    val generatedPath: String = "",
    val cachePath: String = "",
    val parallelTasks: Int = 1,
    val createGalleriesFromFolders: Boolean = false,
    val writeImageThumbnails: Boolean = true,
    val username: String = ""
)

// --- Files ---

@Serializable
data class VideoFile(
    val id: String = "",
    val path: String = "",
    val basename: String = "",
    val size: Long = 0L,
    val format: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val duration: Double = 0.0,
    @SerialName("video_codec") val videoCodec: String = "",
    @SerialName("audio_codec") val audioCodec: String = "",
    @SerialName("frame_rate") val frameRate: Double = 0.0,
    @SerialName("bit_rate") val bitRate: Long = 0L
)

@Serializable
data class VisualFileDto(
    @SerialName("__typename") val typeName: String = "ImageFile",
    val id: String = "",
    val path: String = "",
    val basename: String = "",
    val size: Long = 0L,
    val format: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val duration: Double? = null,
    @SerialName("video_codec") val videoCodec: String? = null
)

@Serializable
data class FolderDto(
    val id: String = "",
    val path: String = "",
    val basename: String = ""
)

@Serializable
data class GalleryFileDto(
    val id: String = "",
    val path: String = "",
    val basename: String = "",
    val size: Long = 0L
)

// --- Slim / Embedded References ---

@Serializable
data class StudioSlim(
    val id: String,
    val name: String,
    @SerialName("image_path") val imagePath: String? = null
)

@Serializable
data class PerformerSlim(
    val id: String,
    val name: String,
    val disambiguation: String? = null,
    val gender: String? = null,
    val favorite: Boolean = false,
    @SerialName("image_path") val imagePath: String? = null
)

@Serializable
data class TagSlim(
    val id: String,
    val name: String,
    val favorite: Boolean = false
)

@Serializable
data class GallerySlim(
    val id: String,
    val title: String? = null,
    @SerialName("image_count") val imageCount: Int = 0,
    val folder: FolderDto? = null,
    val files: List<GalleryFileDto> = emptyList()
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() }
            ?: folder?.basename
            ?: files.firstOrNull()?.basename
            ?: "Gallery #$id"
}

@Serializable
data class GroupSlim(
    val id: String,
    val name: String,
    @SerialName("front_image_path") val frontImagePath: String? = null
)

@Serializable
data class SceneGroupLink(
    val group: GroupSlim,
    @SerialName("scene_index") val sceneIndex: Int? = null
)

// --- Core Entities ---

@Serializable
data class ScenePaths(
    val screenshot: String? = null,
    val preview: String? = null,
    val stream: String? = null,
    val webp: String? = null,
    val vtt: String? = null,
    val sprite: String? = null,
    val caption: String? = null
)

@Serializable
data class SceneStreamEndpoint(
    val url: String,
    @SerialName("mime_type") val mimeType: String? = null,
    val label: String? = null
)

@Serializable
data class VideoCaption(
    @SerialName("language_code") val languageCode: String,
    @SerialName("caption_type") val captionType: String
)

@Serializable
data class Scene(
    val id: String,
    val title: String? = null,
    val code: String? = null,
    val details: String? = null,
    val director: String? = null,
    val urls: List<String> = emptyList(),
    val date: String? = null,
    val rating100: Int? = null,
    val organized: Boolean = false,
    @SerialName("o_counter") val oCounter: Int? = null,
    @SerialName("resume_time") val resumeTime: Double? = null,
    @SerialName("play_duration") val playDuration: Double? = null,
    @SerialName("play_count") val playCount: Int? = null,
    @SerialName("last_played_at") val lastPlayedAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    val files: List<VideoFile> = emptyList(),
    val paths: ScenePaths = ScenePaths(),
    val studio: StudioSlim? = null,
    val performers: List<PerformerSlim> = emptyList(),
    val tags: List<TagSlim> = emptyList(),
    val galleries: List<GallerySlim> = emptyList(),
    val groups: List<SceneGroupLink> = emptyList(),
    @SerialName("scene_markers") val sceneMarkers: List<SceneMarker> = emptyList(),
    val sceneStreams: List<SceneStreamEndpoint> = emptyList(),
    val captions: List<VideoCaption>? = null
) {
    val primaryFile: VideoFile? get() = files.firstOrNull()
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() }
            ?: primaryFile?.basename?.substringBeforeLast('.')
            ?: "Scene #$id"
}

@Serializable
data class SceneSlimRef(
    val id: String,
    val title: String? = null,
    val paths: ScenePaths = ScenePaths(),
    val files: List<VideoFile> = emptyList()
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() }
            ?: files.firstOrNull()?.basename?.substringBeforeLast('.')
            ?: "Scene #$id"
}

@Serializable
data class SceneMarker(
    val id: String,
    val title: String,
    val seconds: Double,
    @SerialName("end_seconds") val endSeconds: Double? = null,
    @SerialName("primary_tag") val primaryTag: TagSlim,
    val tags: List<TagSlim> = emptyList(),
    val stream: String = "",
    val preview: String = "",
    val screenshot: String = "",
    val scene: SceneSlimRef? = null
)

@Serializable
data class ImagePaths(
    val thumbnail: String? = null,
    val preview: String? = null,
    val image: String? = null
)

@Serializable
data class StashImage(
    val id: String,
    val title: String? = null,
    val code: String? = null,
    val rating100: Int? = null,
    val urls: List<String> = emptyList(),
    val date: String? = null,
    val details: String? = null,
    val photographer: String? = null,
    @SerialName("o_counter") val oCounter: Int? = null,
    val organized: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    @SerialName("visual_files") val visualFiles: List<VisualFileDto> = emptyList(),
    val paths: ImagePaths = ImagePaths(),
    val studio: StudioSlim? = null,
    val performers: List<PerformerSlim> = emptyList(),
    val tags: List<TagSlim> = emptyList(),
    val galleries: List<GallerySlim> = emptyList()
) {
    val primaryFile: VisualFileDto? get() = visualFiles.firstOrNull()
    val width: Int get() = primaryFile?.width ?: 0
    val height: Int get() = primaryFile?.height ?: 0
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) {
            (width.toFloat() / height.toFloat()).coerceIn(0.35f, 2.8f)
        } else {
            0.75f
        }
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() }
            ?: primaryFile?.basename?.substringBeforeLast('.')
            ?: "Image #$id"
}

@Serializable
data class GalleryPaths(
    val cover: String = "",
    val preview: String = ""
)

@Serializable
data class GalleryChapter(
    val id: String,
    val title: String,
    @SerialName("image_index") val imageIndex: Int // 1-based in Stash!
)

@Serializable
data class Gallery(
    val id: String,
    val title: String? = null,
    val code: String? = null,
    val urls: List<String> = emptyList(),
    val date: String? = null,
    val details: String? = null,
    val photographer: String? = null,
    val rating100: Int? = null,
    val organized: Boolean = false,
    @SerialName("image_count") val imageCount: Int = 0,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    val folder: FolderDto? = null,
    val files: List<GalleryFileDto> = emptyList(),
    val chapters: List<GalleryChapter> = emptyList(),
    val studio: StudioSlim? = null,
    val performers: List<PerformerSlim> = emptyList(),
    val tags: List<TagSlim> = emptyList(),
    val scenes: List<SceneSlimRef> = emptyList(),
    val paths: GalleryPaths = GalleryPaths(),
    val cover: StashImage? = null
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() }
            ?: folder?.basename
            ?: files.firstOrNull()?.basename?.substringBeforeLast('.')
            ?: "Gallery #$id"
}

@Serializable
data class Performer(
    val id: String,
    val name: String,
    val disambiguation: String? = null,
    val urls: List<String>? = null,
    val gender: String? = null,
    val birthdate: String? = null,
    @SerialName("death_date") val deathDate: String? = null,
    val ethnicity: String? = null,
    val country: String? = null,
    @SerialName("eye_color") val eyeColor: String? = null,
    @SerialName("hair_color") val hairColor: String? = null,
    @SerialName("height_cm") val heightCm: Int? = null,
    val weight: Int? = null,
    val measurements: String? = null,
    @SerialName("fake_tits") val fakeTits: String? = null,
    @SerialName("career_start") val careerStart: String? = null,
    @SerialName("career_end") val careerEnd: String? = null,
    val tattoos: String? = null,
    val piercings: String? = null,
    @SerialName("alias_list") val aliasList: List<String> = emptyList(),
    val favorite: Boolean = false,
    @SerialName("image_path") val imagePath: String? = null,
    @SerialName("scene_count") val sceneCount: Int = 0,
    @SerialName("image_count") val imageCount: Int = 0,
    @SerialName("gallery_count") val galleryCount: Int = 0,
    @SerialName("group_count") val groupCount: Int = 0,
    @SerialName("o_counter") val oCounter: Int? = null,
    val rating100: Int? = null,
    val details: String? = null,
    val tags: List<TagSlim> = emptyList()
)

@Serializable
data class Studio(
    val id: String,
    val name: String,
    val urls: List<String> = emptyList(),
    @SerialName("parent_studio") val parentStudio: StudioSlim? = null,
    @SerialName("child_studios") val childStudios: List<StudioSlim> = emptyList(),
    val aliases: List<String> = emptyList(),
    val tags: List<TagSlim> = emptyList(),
    val organized: Boolean = false,
    @SerialName("image_path") val imagePath: String? = null,
    @SerialName("scene_count") val sceneCount: Int = 0,
    @SerialName("image_count") val imageCount: Int = 0,
    @SerialName("gallery_count") val galleryCount: Int = 0,
    @SerialName("performer_count") val performerCount: Int = 0,
    @SerialName("group_count") val groupCount: Int = 0,
    @SerialName("o_counter") val oCounter: Int = 0,
    val rating100: Int? = null,
    val favorite: Boolean = false,
    val details: String? = null
)

@Serializable
data class Tag(
    val id: String,
    val name: String,
    val description: String? = null,
    val aliases: List<String> = emptyList(),
    val favorite: Boolean = false,
    @SerialName("image_path") val imagePath: String? = null,
    @SerialName("scene_count") val sceneCount: Int = 0,
    @SerialName("scene_marker_count") val sceneMarkerCount: Int = 0,
    @SerialName("image_count") val imageCount: Int = 0,
    @SerialName("gallery_count") val galleryCount: Int = 0,
    @SerialName("performer_count") val performerCount: Int = 0,
    @SerialName("studio_count") val studioCount: Int = 0,
    @SerialName("group_count") val groupCount: Int = 0,
    val parents: List<TagSlim> = emptyList(),
    val children: List<TagSlim> = emptyList()
)

@Serializable
data class GroupDescriptionDto(
    val group: GroupSlim,
    val description: String? = null
)

@Serializable
data class StashGroup(
    val id: String,
    val name: String,
    val aliases: String? = null,
    val duration: Int? = null,
    val date: String? = null,
    val rating100: Int? = null,
    val studio: StudioSlim? = null,
    val director: String? = null,
    val synopsis: String? = null,
    val urls: List<String> = emptyList(),
    val tags: List<TagSlim> = emptyList(),
    @SerialName("front_image_path") val frontImagePath: String? = null,
    @SerialName("back_image_path") val backImagePath: String? = null,
    @SerialName("scene_count") val sceneCount: Int = 0,
    @SerialName("performer_count") val performerCount: Int = 0,
    @SerialName("sub_group_count") val subGroupCount: Int = 0,
    @SerialName("containing_groups") val containingGroups: List<GroupDescriptionDto> = emptyList(),
    @SerialName("sub_groups") val subGroups: List<GroupDescriptionDto> = emptyList(),
    val scenes: List<Scene> = emptyList()
)

// --- Paginated Results & Query Envelopes ---

@Serializable
data class PagedResult<T>(
    val count: Int,
    val items: List<T>
)

@Serializable
enum class SortDirection {
    ASC, DESC
}

@Serializable
enum class StashFilterMode {
    SCENES,
    SCENE_MARKERS,
    IMAGES,
    GALLERIES,
    PERFORMERS,
    STUDIOS,
    TAGS,
    GROUPS
}

@Serializable
data class SavedFindFilterDto(
    val q: String? = null,
    val page: Int? = null,
    @SerialName("per_page") val perPage: Int? = null,
    val sort: String? = null,
    val direction: SortDirection? = null
)

@Serializable
data class SavedFilterDto(
    val id: String,
    val mode: StashFilterMode,
    val name: String,
    @SerialName("find_filter") val findFilter: SavedFindFilterDto? = null,
    @SerialName("object_filter") val objectFilter: JsonObject? = null
)

data class FilterLookupItem(
    val id: String,
    val name: String
)

data class ListQuerySpec(
    val searchQuery: String = "",
    val sortField: String = "",
    val sortDirection: SortDirection = SortDirection.DESC,
    val randomSeed: Int = 48291034,

    // Boolean / Status criteria
    val favoritesOnly: Boolean = false,
    val organizedOnly: Boolean? = null, // null = Any, true = Organized, false = Unorganized
    val hasMarkers: Boolean? = null,
    val hasChapters: Boolean? = null,
    val standaloneImagesOnly: Boolean = false,

    // Numeric / Range criteria
    val minRating100: Int? = null, // -1 = IS_NULL (Unrated), >0 = GREATER_THAN (minRating100 - 1)
    val oCounterMin: Int? = null,
    val playCountMin: Int? = null,
    val durationMinSec: Int? = null,
    val durationMaxSec: Int? = null,

    // Media dimensions
    val orientations: Set<String> = emptySet(), // LANDSCAPE, PORTRAIT, SQUARE
    val minResolution: String? = null,          // STANDARD, STANDARD_HD, FULL_HD, QUAD_HD, FOUR_K
    val resolutionModifier: String = "GREATER_THAN",

    // Multi-select taxonomy filters
    val performerIds: List<String> = emptyList(),
    val performerModifier: String = "INCLUDES",
    val studioIds: List<String> = emptyList(),
    val studioModifier: String = "INCLUDES",
    val tagIds: List<String> = emptyList(),
    val tagModifier: String = "INCLUDES_ALL",

    // Context-locked scope (e.g. inside Performer / Studio / Tag / Gallery / Group detail pages)
    val fixedPerformerId: String? = null,
    val fixedStudioId: String? = null,
    val fixedTagId: String? = null,
    val galleryId: String? = null,
    val groupId: String? = null,

    // Missing metadata check (Stash Web "Is Missing")
    val missingField: String? = null,

    // Server SavedFilter integration
    val appliedSavedFilterId: String? = null,
    val appliedSavedFilterName: String? = null,
    val rawSavedObjectFilter: JsonObject? = null
) {
    val resolvedSort: String
        get() = if (sortField == "random") "random_$randomSeed" else sortField

    val hasActiveCriteria: Boolean
        get() = favoritesOnly ||
            organizedOnly != null ||
            hasMarkers != null ||
            hasChapters != null ||
            standaloneImagesOnly ||
            minRating100 != null ||
            oCounterMin != null ||
            playCountMin != null ||
            durationMinSec != null ||
            durationMaxSec != null ||
            orientations.isNotEmpty() ||
            minResolution != null ||
            performerIds.isNotEmpty() ||
            studioIds.isNotEmpty() ||
            tagIds.isNotEmpty() ||
            !missingField.isNullOrBlank() ||
            rawSavedObjectFilter != null

    fun resetUserCriteria(defaultSort: String, defaultDir: SortDirection = SortDirection.DESC): ListQuerySpec =
        ListQuerySpec(
            searchQuery = searchQuery,
            sortField = defaultSort,
            sortDirection = defaultDir,
            fixedPerformerId = fixedPerformerId,
            fixedStudioId = fixedStudioId,
            fixedTagId = fixedTagId,
            galleryId = galleryId,
            groupId = groupId
        )
}
