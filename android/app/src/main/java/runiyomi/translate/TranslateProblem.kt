package runiyomi.translate

/** Why a page isn't translated. The add-on only says which one it is, and the app puts it into words. */
sealed class TranslateProblem(val stopsAll: Boolean = true) : Exception() {
    /** The add-on isn't there. */
    data object Missing : TranslateProblem()

    /** Free mode needs these languages on the phone first. */
    data class Pack(val languages: List<String>) : TranslateProblem()

    /** Free mode doesn't know this language, or can't read it in pictures. */
    data object Pair : TranslateProblem()
    data object Key : TranslateProblem()
    data object Credit : TranslateProblem()
    data object Busy : TranslateProblem()
    data object Offline : TranslateProblem()
    data object Space : TranslateProblem()

    /** More than fits into the memory of this phone. */
    data object Big : TranslateProblem(stopsAll = false)
    data class Other(val why: String) : TranslateProblem(stopsAll = false)

    companion object {
        fun of(name: String, languages: List<String>, why: String): TranslateProblem = when (name) {
            "pack" -> Pack(languages)
            "pair" -> Pair
            "key" -> Key
            "credit" -> Credit
            "busy" -> Busy
            "offline" -> Offline
            "space" -> Space
            "big" -> Big
            else -> Other(why)
        }

        /** What keeps a file from being read or written. [room] is how much space the phone has left. */
        fun of(e: Exception, room: Long): TranslateProblem = if (room < LITTLE) Space else Other(e.toString())

        private const val LITTLE = 20_000_000L
    }
}
