package website.rubiks.runiyomi.library

import okio.Path
import website.rubiks.runiyomi.db.RuniyomiDatabase

/** [page] counts from 0. */
data class Position(val page: Int, val pages: Int, val updatedAt: Long) {
    val finished get() = page >= pages - 1
}

class ReadingProgress(database: RuniyomiDatabase) {
    private val queries = database.progressQueries

    fun save(chapter: Path, page: Int, pages: Int, now: Long) {
        queries.save(key(chapter), page.toLong(), pages.toLong(), now)
    }

    fun of(chapter: Path): Position? =
        queries.one(key(chapter)).executeAsOneOrNull()?.let { Position(it.page.toInt(), it.pages.toInt(), it.updated_at) }

    /** Positions of every chapter in a manga folder, by [key]. */
    fun inManga(manga: Path): Map<String, Position> = queries.under(key(manga)).executeAsList()
        .associate { it.path to Position(it.page.toInt(), it.pages.toInt(), it.updated_at) }

    /** Keeps positions when a manga or chapter is renamed. */
    fun move(from: Path, to: Path) {
        val old = key(from)
        queries.transaction {
            for (row in queries.under(old).executeAsList()) {
                queries.remove(row.path)
                queries.save(key(to) + row.path.removePrefix(old), row.page, row.pages, row.updated_at)
            }
        }
    }

    companion object {
        fun key(path: Path) = path.toString().replace('\\', '/')
    }
}
