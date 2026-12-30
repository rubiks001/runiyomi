package tachiyomi.domain.release.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService

@Inject
class GetApplicationRelease(
    private val service: ReleaseService,
) {
    suspend fun await(arguments: Arguments): Result {
        val release = service.latest(arguments) ?: return Result.NoNewUpdate

        // Check if latest version is different from current version
        val isNewVersion = isNewVersion(
            arguments.isNightly,
            arguments.commitCount,
            arguments.versionName,
            release.version,
        )
        return when {
            isNewVersion -> Result.NewUpdate(release)
            else -> Result.NoNewUpdate
        }
    }

    private fun isNewVersion(
        isNightly: Boolean,
        commitCount: Int,
        versionName: String,
        versionTag: String,
    ): Boolean {
        return if (isNightly) {
            // Nightly builds: based on releases in "mihonapp/mihon-preview" repo
            // tagged as something like "r1234"
            versionTag.filter(Char::isDigit).toInt() > commitCount
        } else {
            // The first part that differs decides, so 0.2.9 isn't newer than 0.3.0
            val new = versionTag.versionParts()
            val old = versionName.versionParts()
            val length = maxOf(new.size, old.size)
            (0..<length)
                .map { new.getOrElse(it) { 0 }.compareTo(old.getOrElse(it) { 0 }) }
                .firstOrNull { it != 0 }
                .let { it != null && it > 0 }
        }
    }

    /** The numbers of something like "v0.1.2" or "0.1.2-benchmark". */
    private fun String.versionParts(): List<Int> {
        val numbers = Regex("""\d+(\.\d+)*""").find(this)?.value ?: return emptyList()
        return numbers.split(".").map { it.toInt() }
    }

    data class Arguments(
        val isFoss: Boolean,
        val isNightly: Boolean,
        val commitCount: Int,
        val versionName: String,
        val website: String,
        val forceCheck: Boolean = false,
    )

    sealed interface Result {
        data class NewUpdate(val release: Release) : Result
        data object NoNewUpdate : Result
        data object OsTooOld : Result
    }
}
