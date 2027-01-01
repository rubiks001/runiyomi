package tachiyomi.domain.updates.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import tachiyomi.domain.updates.model.UpdatesWithRelations
import tachiyomi.domain.updates.repository.UpdatesRepository
import kotlin.time.Instant
import tachiyomi.domain.updates.service.UpdatesPreferences

@Inject
class GetUpdates(
    private val repository: UpdatesRepository,
    private val preferences: UpdatesPreferences,
) {

    suspend fun await(read: Boolean, after: Instant): List<UpdatesWithRelations> {
        return repository.awaitWithRead(read, after, limit = 500).foundAfter(preferences.clearedAt.get())
    }

    fun subscribe(
        instant: Instant,
        unread: Boolean?,
        started: Boolean?,
        bookmarked: Boolean?,
        hideExcludedScanlators: Boolean,
        includedCategories: List<Long>,
        excludedCategories: List<Long>,
    ): Flow<List<UpdatesWithRelations>> {
        return repository.subscribeAll(
            instant,
            limit = 500,
            unread = unread,
            started = started,
            bookmarked = bookmarked,
            hideExcludedScanlators = hideExcludedScanlators,
            includedCategories = includedCategories,
            excludedCategories = excludedCategories,
        ).withoutCleared()
    }

    fun subscribe(read: Boolean, after: Instant): Flow<List<UpdatesWithRelations>> {
        return repository.subscribeWithRead(read, after, limit = 500).withoutCleared()
    }

    private fun Flow<List<UpdatesWithRelations>>.withoutCleared() =
        combine(preferences.clearedAt.changes()) { updates, clearedAt -> updates.foundAfter(clearedAt) }
}

internal fun List<UpdatesWithRelations>.foundAfter(millis: Long) =
    if (millis <= 0) this else filter { it.dateFetch.toEpochMilliseconds() > millis }
