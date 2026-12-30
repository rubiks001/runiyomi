package website.rubiks.runiyomi.local

/** Sorts "page 2" before "page 10", ignoring case. */
object NaturalOrder : Comparator<String> {
    private val chunks = Regex("[0-9]+|[^0-9]+")

    /** Text that sorts the same way in a database. */
    fun key(name: String): String = chunks.findAll(name.lowercase()).joinToString("") {
        if (it.value[0] in '0'..'9') it.value.trimStart('0').padStart(10, '0') else it.value
    }

    override fun compare(a: String, b: String): Int {
        val left = chunks.findAll(a.lowercase()).map { it.value }.toList()
        val right = chunks.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(left.size, right.size)) {
            val result = compareChunk(left[i], right[i])
            if (result != 0) return result
        }
        return (left.size - right.size).takeIf { it != 0 } ?: a.compareTo(b)
    }

    private fun compareChunk(a: String, b: String): Int {
        if (a[0] !in '0'..'9' || b[0] !in '0'..'9') return a.compareTo(b)
        val x = a.trimStart('0')
        val y = b.trimStart('0')
        return if (x.length != y.length) x.length - y.length else x.compareTo(y)
    }
}
