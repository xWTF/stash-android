package wtf.x.android.stash.data.network

object StashQueries {

    const val FRAGMENT_SCENE_SLIM = """
        fragment SceneSlimFields on Scene {
          id
          title
          code
          details
          director
          urls
          date
          rating100
          organized
          o_counter
          resume_time
          play_duration
          play_count
          last_played_at
          created_at
          updated_at
          files {
            id
            path
            basename
            size
            format
            width
            height
            duration
            video_codec
            audio_codec
            frame_rate
            bit_rate
          }
          paths {
            screenshot
            preview
            stream
            webp
            vtt
            sprite
            caption
          }
          studio {
            id
            name
            image_path
          }
          performers {
            id
            name
            disambiguation
            gender
            favorite
            image_path
          }
          tags {
            id
            name
            favorite
          }
        }
    """

    const val FRAGMENT_IMAGE_FIELDS = """
        fragment ImageFields on Image {
          id
          title
          code
          rating100
          urls
          date
          details
          photographer
          o_counter
          organized
          created_at
          updated_at
          visual_files {
            __typename
            ... on ImageFile {
              id
              path
              basename
              size
              format
              width
              height
            }
            ... on VideoFile {
              id
              path
              basename
              size
              format
              width
              height
              duration
              video_codec
            }
          }
          paths {
            thumbnail
            preview
            image
          }
          studio {
            id
            name
            image_path
          }
          performers {
            id
            name
            disambiguation
            gender
            favorite
            image_path
          }
          tags {
            id
            name
            favorite
          }
          galleries {
            id
            title
            image_count
            folder { id path basename }
            files { id path basename size }
          }
        }
    """

    const val CONNECTION_CHECK = """
        query ConnectionCheck {
          systemStatus {
            status
            databaseSchema
            appSchema
            os
            databasePath
            configPath
            workingDir
          }
          version {
            version
            hash
            build_time
          }
          stats {
            scene_count
            scenes_size
            scenes_duration
            image_count
            images_size
            gallery_count
            performer_count
            studio_count
            group_count
            tag_count
            total_o_count
            total_play_duration
            total_play_count
            scenes_played
          }
        }
    """

    const val SERVER_DASHBOARD = """
        query ServerDashboard {
          systemStatus {
            status
            databaseSchema
            appSchema
            os
            databasePath
            configPath
            workingDir
          }
          version {
            version
            hash
            build_time
          }
          stats {
            scene_count
            scenes_size
            scenes_duration
            image_count
            images_size
            gallery_count
            performer_count
            studio_count
            group_count
            tag_count
            total_o_count
            total_play_duration
            total_play_count
            scenes_played
          }
          jobQueue {
            id
            status
            description
            progress
            subTasks
            startTime
            endTime
            addTime
            error
          }
          configuration {
            general {
              stashes { path excludeVideo excludeImage }
              databasePath
              generatedPath
              cachePath
              parallelTasks
              createGalleriesFromFolders
              writeImageThumbnails
              username
            }
          }
        }
    """

    const val SERVER_LOGS = """
        query ServerLogs {
          logs {
            time
            level
            message
          }
        }
    """

    const val FIND_SAVED_FILTERS = """
        query FindSavedFilters(${'$'}mode: FilterMode) {
          findSavedFilters(mode: ${'$'}mode) {
            id
            mode
            name
            find_filter {
              q
              page
              per_page
              sort
              direction
            }
            object_filter
          }
        }
    """

    const val MUTATION_SAVE_FILTER = """
        mutation SaveFilter(${'$'}input: SaveFilterInput!) {
          saveFilter(input: ${'$'}input) {
            id
            mode
            name
            find_filter {
              q
              page
              per_page
              sort
              direction
            }
            object_filter
          }
        }
    """

    const val MUTATION_DESTROY_SAVED_FILTER = """
        mutation DestroySavedFilter(${'$'}input: DestroyFilterInput!) {
          destroySavedFilter(input: ${'$'}input)
        }
    """

    const val FILTER_LOOKUP_DIRECTORY = """
        query FilterLookupDirectory {
          findPerformers(filter: { per_page: 200, sort: "scenes_count", direction: DESC }) {
            performers { id name }
          }
          findStudios(filter: { per_page: 200, sort: "scenes_count", direction: DESC }) {
            studios { id name }
          }
          findTags(filter: { per_page: 300, sort: "name", direction: ASC }) {
            tags { id name }
          }
        }
    """

    const val FIND_SCENES = """
        $FRAGMENT_SCENE_SLIM
        query FindScenes(${'$'}filter: FindFilterType, ${'$'}scene_filter: SceneFilterType) {
          findScenes(filter: ${'$'}filter, scene_filter: ${'$'}scene_filter) {
            count
            scenes {
              ...SceneSlimFields
            }
          }
        }
    """

    const val FIND_SCENE_DETAIL = """
        $FRAGMENT_SCENE_SLIM
        query FindSceneDetail(${'$'}id: ID!) {
          findScene(id: ${'$'}id) {
            ...SceneSlimFields
            captions {
              language_code
              caption_type
            }
            sceneStreams {
              url
              mime_type
              label
            }
            galleries {
              id
              title
              image_count
              folder { id path basename }
              files { id path basename size }
            }
            groups {
              scene_index
              group {
                id
                name
                front_image_path
              }
            }
            scene_markers {
              id
              title
              seconds
              end_seconds
              stream
              preview
              screenshot
              primary_tag { id name favorite }
              tags { id name favorite }
            }
          }
        }
    """

    const val FIND_SCENE_MARKERS = """
        query FindSceneMarkers(${'$'}filter: FindFilterType, ${'$'}scene_marker_filter: SceneMarkerFilterType) {
          findSceneMarkers(filter: ${'$'}filter, scene_marker_filter: ${'$'}scene_marker_filter) {
            count
            scene_markers {
              id
              title
              seconds
              end_seconds
              stream
              preview
              screenshot
              primary_tag { id name favorite }
              tags { id name favorite }
              scene {
                id
                title
                paths { screenshot stream preview }
                files { id basename duration width height }
              }
            }
          }
        }
    """

    const val FIND_IMAGES = """
        $FRAGMENT_IMAGE_FIELDS
        query FindImages(${'$'}filter: FindFilterType, ${'$'}image_filter: ImageFilterType) {
          findImages(filter: ${'$'}filter, image_filter: ${'$'}image_filter) {
            count
            images {
              ...ImageFields
            }
          }
        }
    """

    const val FIND_IMAGE_DETAIL = """
        $FRAGMENT_IMAGE_FIELDS
        query FindImageDetail(${'$'}id: ID!) {
          findImage(id: ${'$'}id) {
            ...ImageFields
          }
        }
    """

    const val FIND_GALLERIES = """
        query FindGalleries(${'$'}filter: FindFilterType, ${'$'}gallery_filter: GalleryFilterType) {
          findGalleries(filter: ${'$'}filter, gallery_filter: ${'$'}gallery_filter) {
            count
            galleries {
              id
              title
              code
              urls
              date
              details
              photographer
              rating100
              organized
              image_count
              created_at
              updated_at
              folder { id path basename }
              files { id path basename size }
              chapters { id title image_index }
              studio { id name image_path }
              performers { id name disambiguation gender favorite image_path }
              tags { id name favorite }
              paths { cover preview }
            }
          }
        }
    """

    const val FIND_GALLERY_DETAIL = """
        query FindGalleryDetail(${'$'}id: ID!) {
          findGallery(id: ${'$'}id) {
            id
            title
            code
            urls
            date
            details
            photographer
            rating100
            organized
            image_count
            created_at
            updated_at
            folder { id path basename }
            files { id path basename size }
            chapters { id title image_index }
            studio { id name image_path }
            performers { id name disambiguation gender favorite image_path }
            tags { id name favorite }
            scenes {
              id
              title
              paths { screenshot stream preview }
              files { id basename duration width height }
            }
            paths { cover preview }
          }
        }
    """

    const val FIND_PERFORMERS = """
        query FindPerformers(${'$'}filter: FindFilterType, ${'$'}performer_filter: PerformerFilterType) {
          findPerformers(filter: ${'$'}filter, performer_filter: ${'$'}performer_filter) {
            count
            performers {
              id
              name
              disambiguation
              urls
              gender
              birthdate
              death_date
              ethnicity
              country
              eye_color
              hair_color
              height_cm
              weight
              measurements
              fake_tits
              career_start
              career_end
              tattoos
              piercings
              alias_list
              favorite
              image_path
              scene_count
              image_count
              gallery_count
              group_count
              o_counter
              rating100
              details
              tags { id name favorite }
            }
          }
        }
    """

    const val FIND_PERFORMER_DETAIL = """
        query FindPerformerDetail(${'$'}id: ID!) {
          findPerformer(id: ${'$'}id) {
            id
            name
            disambiguation
            urls
            gender
            birthdate
            death_date
            ethnicity
            country
            eye_color
            hair_color
            height_cm
            weight
            measurements
            fake_tits
            career_start
            career_end
            tattoos
            piercings
            alias_list
            favorite
            image_path
            scene_count
            image_count
            gallery_count
            group_count
            o_counter
            rating100
            details
            tags { id name favorite }
          }
        }
    """

    const val FIND_STUDIOS = """
        query FindStudios(${'$'}filter: FindFilterType, ${'$'}studio_filter: StudioFilterType) {
          findStudios(filter: ${'$'}filter, studio_filter: ${'$'}studio_filter) {
            count
            studios {
              id
              name
              urls
              parent_studio { id name image_path }
              child_studios { id name image_path }
              aliases
              tags { id name favorite }
              organized
              image_path
              scene_count
              image_count
              gallery_count
              performer_count
              group_count
              o_counter
              rating100
              favorite
              details
            }
          }
        }
    """

    const val FIND_STUDIO_DETAIL = """
        query FindStudioDetail(${'$'}id: ID!) {
          findStudio(id: ${'$'}id) {
            id
            name
            urls
            parent_studio { id name image_path }
            child_studios { id name image_path }
            aliases
            tags { id name favorite }
            organized
            image_path
            scene_count
            image_count
            gallery_count
            performer_count
            group_count
            o_counter
            rating100
            favorite
            details
          }
        }
    """

    const val FIND_TAGS = """
        query FindTags(${'$'}filter: FindFilterType, ${'$'}tag_filter: TagFilterType) {
          findTags(filter: ${'$'}filter, tag_filter: ${'$'}tag_filter) {
            count
            tags {
              id
              name
              description
              aliases
              favorite
              image_path
              scene_count
              scene_marker_count
              image_count
              gallery_count
              performer_count
              studio_count
              group_count
              parents { id name favorite }
              children { id name favorite }
            }
          }
        }
    """

    const val FIND_TAG_DETAIL = """
        query FindTagDetail(${'$'}id: ID!) {
          findTag(id: ${'$'}id) {
            id
            name
            description
            aliases
            favorite
            image_path
            scene_count
            scene_marker_count
            image_count
            gallery_count
            performer_count
            studio_count
            group_count
            parents { id name favorite }
            children { id name favorite }
          }
        }
    """

    const val FIND_GROUPS = """
        query FindGroups(${'$'}filter: FindFilterType, ${'$'}group_filter: GroupFilterType) {
          findGroups(filter: ${'$'}filter, group_filter: ${'$'}group_filter) {
            count
            groups {
              id
              name
              aliases
              duration
              date
              rating100
              studio { id name image_path }
              director
              synopsis
              urls
              tags { id name favorite }
              front_image_path
              back_image_path
              scene_count
              performer_count
              sub_group_count
            }
          }
        }
    """

    const val FIND_GROUP_DETAIL = """
        $FRAGMENT_SCENE_SLIM
        query FindGroupDetail(${'$'}id: ID!) {
          findGroup(id: ${'$'}id) {
            id
            name
            aliases
            duration
            date
            rating100
            studio { id name image_path }
            director
            synopsis
            urls
            tags { id name favorite }
            front_image_path
            back_image_path
            scene_count
            performer_count
            sub_group_count
            containing_groups {
              description
              group { id name front_image_path }
            }
            sub_groups {
              description
              group { id name front_image_path }
            }
            scenes {
              ...SceneSlimFields
            }
          }
        }
    """

    // --- Mutations ---

    const val MUTATION_SCENE_UPDATE = """
        mutation SceneUpdate(${'$'}input: SceneUpdateInput!) {
          sceneUpdate(input: ${'$'}input) {
            id
            title
            details
            rating100
            organized
            o_counter
            resume_time
            studio { id name image_path }
            performers { id name disambiguation gender favorite image_path }
            tags { id name favorite }
          }
        }
    """

    const val MUTATION_SCENE_SAVE_ACTIVITY = """
        mutation SceneSaveActivity(${'$'}id: ID!, ${'$'}resume_time: Float, ${'$'}playDuration: Float) {
          sceneSaveActivity(id: ${'$'}id, resume_time: ${'$'}resume_time, playDuration: ${'$'}playDuration)
        }
    """

    const val MUTATION_SCENE_ADD_PLAY = """
        mutation SceneAddPlay(${'$'}id: ID!) {
          sceneAddPlay(id: ${'$'}id) {
            count
          }
        }
    """

    const val MUTATION_SCENE_ADD_O = """
        mutation SceneAddO(${'$'}id: ID!) {
          sceneAddO(id: ${'$'}id) {
            count
          }
        }
    """

    const val MUTATION_SCENE_DELETE_O = """
        mutation SceneDeleteO(${'$'}id: ID!) {
          sceneDeleteO(id: ${'$'}id) {
            count
          }
        }
    """

    const val MUTATION_SCENE_RESET_O = """
        mutation SceneResetO(${'$'}id: ID!) {
          sceneResetO(id: ${'$'}id)
        }
    """

    const val MUTATION_IMAGE_UPDATE = """
        mutation ImageUpdate(${'$'}input: ImageUpdateInput!) {
          imageUpdate(input: ${'$'}input) {
            id
            title
            details
            photographer
            rating100
            organized
            o_counter
            studio { id name image_path }
            performers { id name disambiguation gender favorite image_path }
            tags { id name favorite }
          }
        }
    """

    const val MUTATION_IMAGE_INCREMENT_O = """
        mutation ImageIncrementO(${'$'}id: ID!) {
          imageIncrementO(id: ${'$'}id)
        }
    """

    const val MUTATION_IMAGE_DECREMENT_O = """
        mutation ImageDecrementO(${'$'}id: ID!) {
          imageDecrementO(id: ${'$'}id)
        }
    """

    const val MUTATION_IMAGE_RESET_O = """
        mutation ImageResetO(${'$'}id: ID!) {
          imageResetO(id: ${'$'}id)
        }
    """

    const val MUTATION_GALLERY_UPDATE = """
        mutation GalleryUpdate(${'$'}input: GalleryUpdateInput!) {
          galleryUpdate(input: ${'$'}input) {
            id
            title
            details
            photographer
            rating100
            organized
          }
        }
    """

    const val MUTATION_PERFORMER_UPDATE = """
        mutation PerformerUpdate(${'$'}input: PerformerUpdateInput!) {
          performerUpdate(input: ${'$'}input) {
            id
            name
            favorite
            rating100
            details
          }
        }
    """

    const val MUTATION_STUDIO_UPDATE = """
        mutation StudioUpdate(${'$'}input: StudioUpdateInput!) {
          studioUpdate(input: ${'$'}input) {
            id
            name
            favorite
            rating100
            details
          }
        }
    """

    const val MUTATION_TAG_UPDATE = """
        mutation TagUpdate(${'$'}input: TagUpdateInput!) {
          tagUpdate(input: ${'$'}input) {
            id
            name
            favorite
            description
          }
        }
    """

    const val MUTATION_GROUP_UPDATE = """
        mutation GroupUpdate(${'$'}input: GroupUpdateInput!) {
          groupUpdate(input: ${'$'}input) {
            id
            name
            rating100
            synopsis
          }
        }
    """

    const val MUTATION_METADATA_SCAN = """
        mutation MetadataScan(${'$'}input: ScanMetadataInput!) {
          metadataScan(input: ${'$'}input)
        }
    """

    const val MUTATION_METADATA_GENERATE = """
        mutation MetadataGenerate(${'$'}input: GenerateMetadataInput!) {
          metadataGenerate(input: ${'$'}input)
        }
    """

    const val MUTATION_METADATA_AUTOTAG = """
        mutation MetadataAutoTag(${'$'}input: AutoTagMetadataInput!) {
          metadataAutoTag(input: ${'$'}input)
        }
    """

    const val MUTATION_VERIFY_PATHS = """
        mutation VerifyPaths {
          verifyPaths(input: {})
        }
    """

    const val MUTATION_OPTIMISE_DB = """
        mutation OptimiseDatabase {
          optimiseDatabase
        }
    """

    const val MUTATION_STOP_JOB = """
        mutation StopJob(${'$'}job_id: ID!) {
          stopJob(job_id: ${'$'}job_id)
        }
    """

    const val MUTATION_STOP_ALL_JOBS = """
        mutation StopAllJobs {
          stopAllJobs
        }
    """
}
