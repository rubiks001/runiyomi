package tachiyomi.source.local.io

import tachiyomi.domain.chapter.service.ChapterRecognition

/** A year, month and day, such as in the names of newspaper strips and weekly pages. */
private val date = Regex("""(?<![0-9])[12][0-9]{3}([-._ ])(?:0?[1-9]|1[0-2])\1(?:0?[1-9]|[12][0-9]|3[01])(?![0-9])""")

/** Tells the app that the chapter has no number, so it doesn't look for one in the name either. */
private const val NO_NUMBER = -2.0

/**
 * The number in the name of a chapter's file. A date isn't one: "1905-11-26" would become chapter 1905.11, the same as
 * the one of a week before, with 1904 chapters missing.
 */
fun localChapterNumber(mangaTitle: String, name: String): Double {
    if (!date.containsMatchIn(name)) return ChapterRecognition.parseChapterNumber(mangaTitle, name, -1.0)
    val number = ChapterRecognition.parseChapterNumber(mangaTitle, name.replace(date, " "), -1.0)
    return if (number >= 0) number else NO_NUMBER
}
