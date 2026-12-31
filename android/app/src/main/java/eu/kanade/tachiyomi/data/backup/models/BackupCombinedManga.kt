package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import runiyomi.combine.CombinedGroup
import runiyomi.combine.MangaKey

/** Manga that are shown as one. */
@Serializable
data class BackupCombinedManga(
    @ProtoNumber(1) val members: List<Member> = emptyList(),
    @ProtoNumber(2) val main: Int = 0,
) {
    @Serializable
    data class Member(
        @ProtoNumber(1) val source: Long = 0,
        @ProtoNumber(2) val url: String = "",
    )

    fun toGroup(): CombinedGroup? {
        val keys = members.map { MangaKey(it.source, it.url) }
        return CombinedGroup(keys, keys.getOrNull(main) ?: return null)
    }
}

fun CombinedGroup.toBackup() = BackupCombinedManga(
    members = members.map { BackupCombinedManga.Member(it.source, it.url) },
    main = members.indexOf(main),
)
