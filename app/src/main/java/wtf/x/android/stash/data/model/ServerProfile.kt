package wtf.x.android.stash.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class AuthMode {
    CREDENTIALS, // Username + Password (/login session cookie)
    API_KEY,     // ApiKey HTTP header / apikey query param
    NONE         // Local unauthenticated server
}

@Serializable
data class CustomHeader(
    val name: String,
    val value: String
)

@Serializable
data class ServerProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseUrl: String,
    val authMode: AuthMode = AuthMode.CREDENTIALS,
    val username: String = "",
    val password: String = "",
    val apiKey: String = "",
    val customHeaders: List<CustomHeader> = emptyList(),
    val trustSelfSignedCerts: Boolean = false,
    val lastConnectedVersion: String? = null
) {
    val normalizedBaseUrl: String
        get() = baseUrl
            .trim()
            .replace('：', ':')
            .replace('／', '/')
            .replace(" ", "")
            .trimEnd('/')
}

data class ConnectionTestResult(
    val success: Boolean,
    val latencyMs: Long,
    val stashVersion: String? = null,
    val buildHash: String? = null,
    val os: String? = null,
    val sceneCount: Int? = null,
    val imageCount: Int? = null,
    val galleryCount: Int? = null,
    val errorMessage: String? = null
)

@Serializable
enum class MainCategory(
    val id: String
) {
    SCENES("scenes"),
    IMAGES("images"),
    GALLERIES("galleries"),
    PERFORMERS("performers"),
    CATEGORIES("categories");

    companion object {
        val defaultOrder: List<MainCategory> = entries.toList()
    }
}

@Serializable
enum class AppLanguage {
    SYSTEM,
    ZH,
    EN
}

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Serializable
enum class ImageReadingMode {
    LEFT_TO_RIGHT,
    RIGHT_TO_LEFT,
    VERTICAL_CONTINUOUS
}

@Serializable
enum class ImageFitMode {
    FIT_SCREEN,
    FIT_WIDTH,
    CROP_FILL
}

@Serializable
enum class ImageGridLayout {
    MASONRY,
    UNIFORM_GRID
}

@Serializable
enum class PreferredStreamQuality {
    DIRECT,
    HLS_AUTO,
    FULL_HD_1080P,
    HD_720P,
    SD_480P
}

@Serializable
enum class RatingDisplayMode {
    STARS_5,
    SCORE_100
}

@Serializable
data class AppSettings(
    // Language
    val language: AppLanguage = AppLanguage.SYSTEM,

    // Navigation & 5 Major Categories
    val categoryOrder: List<MainCategory> = MainCategory.defaultOrder,
    val hiddenCategories: Set<MainCategory> = emptySet(),
    val defaultCategory: MainCategory = MainCategory.SCENES,
    val alwaysShowNavLabels: Boolean = true,

    // Appearance
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val pureBlackDark: Boolean = false,
    val ratingDisplayMode: RatingDisplayMode = RatingDisplayMode.STARS_5,
    val showCardMetadataBadges: Boolean = true,

    // Image & Gallery Reading Experience
    val imageGridLayout: ImageGridLayout = ImageGridLayout.MASONRY,
    val imageGridColumns: Int = 2,
    val imageReadingMode: ImageReadingMode = ImageReadingMode.LEFT_TO_RIGHT,
    val imageFitMode: ImageFitMode = ImageFitMode.FIT_SCREEN,
    val preloadAheadCount: Int = 3, // Preload next N full-res images!
    val preloadOnlyOnWifi: Boolean = false,
    val tapZonesPageTurn: Boolean = true,
    val volumeKeysPageTurn: Boolean = false,
    val keepScreenOnWhileReading: Boolean = true,
    val enableHdrImages: Boolean = true,
    val slideshowIntervalSeconds: Int = 4,
    val showFilmstripInViewer: Boolean = true,

    // Video Playback
    val preferredStreamQuality: PreferredStreamQuality = PreferredStreamQuality.DIRECT,
    val autoPlayVideo: Boolean = true,
    val autoResumeScene: Boolean = true,
    val syncPlaybackToServer: Boolean = true,
    val doubleTapSeekSeconds: Int = 10,
    val loopShortVideosSeconds: Int = 0, // 0 = off

    // Privacy & Security
    val biometricLockEnabled: Boolean = false,
    val secureScreenFlag: Boolean = false, // FLAG_SECURE (hide in recents & block screenshots)
    val sfwBlurMode: Boolean = false,      // Blur thumbnails/covers in lists

    // Storage & Cache
    val diskCacheSizeMb: Int = 512,
    val pageSize: Int = 30
) {
    val visibleCategories: List<MainCategory>
        get() {
            val ordered = MainCategory.defaultOrder.let { all ->
                (categoryOrder + all).distinct()
            }
            val visible = ordered.filter { it !in hiddenCategories }
            return visible.ifEmpty { listOf(ordered.first()) }
        }
}
