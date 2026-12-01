package wtf.x.android.stash.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface StashRoute {
    // 5 Major Categories (Bottom Navigation)
    @Serializable
    data object ScenesTab : StashRoute

    @Serializable
    data object ImagesTab : StashRoute

    @Serializable
    data object GalleriesTab : StashRoute

    @Serializable
    data object PerformersTab : StashRoute

    @Serializable
    data object CategoriesTab : StashRoute

    // Onboarding / Server Configuration
    @Serializable
    data class ServerEditor(val serverId: String? = null) : StashRoute

    // Detail & Player / Viewer Screens
    @Serializable
    data class SceneDetail(val sceneId: String, val startSeconds: Double = -1.0) : StashRoute

    @Serializable
    data object ImageViewer : StashRoute

    @Serializable
    data class GalleryDetail(val galleryId: String) : StashRoute

    @Serializable
    data class PerformerDetail(val performerId: String) : StashRoute

    @Serializable
    data class StudioDetail(val studioId: String) : StashRoute

    @Serializable
    data class TagDetail(val tagId: String) : StashRoute

    @Serializable
    data class GroupDetail(val groupId: String) : StashRoute

    // Settings & Server Administration
    @Serializable
    data object Settings : StashRoute

    @Serializable
    data object ServerAdmin : StashRoute
}
