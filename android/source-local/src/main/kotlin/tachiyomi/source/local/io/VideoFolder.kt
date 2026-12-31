package tachiyomi.source.local.io

private val pictureTypes = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "heif", "heic", "jxl", "bmp")
private val coverNames = setOf("cover", "poster", "folder", "thumb", "thumbnail", "fanart", "banner")

/** Whether a folder with these files has pages to read. Pictures that belong to videos aren't pages. */
fun hasPages(names: List<String>): Boolean = names.any {
    val name = it.lowercase()
    !name.startsWith('.') && name.substringAfterLast('.', "") in pictureTypes && name.substringBeforeLast('.') !in coverNames
}
