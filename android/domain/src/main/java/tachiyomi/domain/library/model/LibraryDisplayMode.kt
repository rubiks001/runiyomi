package tachiyomi.domain.library.model

sealed interface LibraryDisplayMode {

    data object CompactGrid : LibraryDisplayMode
    data object ComfortableGrid : LibraryDisplayMode
    data object List : LibraryDisplayMode
    data object CoverOnlyGrid : LibraryDisplayMode
    data object StaggeredGrid : LibraryDisplayMode
    data object DetailedList : LibraryDisplayMode

    object Serializer {
        fun deserialize(serialized: String): LibraryDisplayMode {
            return LibraryDisplayMode.deserialize(serialized)
        }

        fun serialize(value: LibraryDisplayMode): String {
            return value.serialize()
        }
    }

    companion object {
        val values by lazy { setOf(CompactGrid, ComfortableGrid, List, CoverOnlyGrid, StaggeredGrid, DetailedList) }
        val default = CompactGrid

        fun deserialize(serialized: String): LibraryDisplayMode {
            return when (serialized) {
                "COMFORTABLE_GRID" -> ComfortableGrid
                "COMPACT_GRID" -> CompactGrid
                "COVER_ONLY_GRID" -> CoverOnlyGrid
                "STAGGERED_GRID" -> StaggeredGrid
                "LIST" -> List
                "DETAILED_LIST" -> DetailedList
                else -> default
            }
        }
    }

    /** Lists use the full width, so the column setting doesn't apply to them. */
    val isList: Boolean
        get() = this == List || this == DetailedList

    fun serialize(): String {
        return when (this) {
            ComfortableGrid -> "COMFORTABLE_GRID"
            CompactGrid -> "COMPACT_GRID"
            CoverOnlyGrid -> "COVER_ONLY_GRID"
            StaggeredGrid -> "STAGGERED_GRID"
            List -> "LIST"
            DetailedList -> "DETAILED_LIST"
        }
    }
}
