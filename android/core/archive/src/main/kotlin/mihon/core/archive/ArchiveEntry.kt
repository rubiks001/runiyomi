package mihon.core.archive

class ArchiveEntry(
    val name: String,
    val isFile: Boolean,
    /** Null if the archive doesn't say. */
    val size: Long? = null,
    /** In seconds since 1970, or null if the archive doesn't say. */
    val modifiedAt: Long? = null,
)
