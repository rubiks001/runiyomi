package runiyomi.account

import dev.zacsweers.metro.Inject
import tachiyomi.data.Database

/** For work that goes through several repositories and has to happen completely or not at all. */
@Inject
class Transactions(private val database: Database) {
    suspend fun run(block: suspend () -> Unit) = database.transaction { block() }
}
