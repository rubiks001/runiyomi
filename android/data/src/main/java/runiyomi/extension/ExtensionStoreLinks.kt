package runiyomi.extension

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Works out where an extension store's index can be from the link a user pasted: the index itself,
 * one of its older names, the folder it's in, or the store's GitHub page.
 */
object ExtensionStoreLinks {

    private const val INDEX = "index.pb"
    private const val LEGACY_INDEX = "index.min.json"
    private const val LEGACY_REPO = "repo.json"
    private val LEGACY_NAMES = setOf(LEGACY_INDEX, LEGACY_REPO)

    /** Branch that stores made from the common template publish their index on. */
    private const val DEFAULT_BRANCH = "repo"

    /** @return addresses to try, best first. Empty if [input] isn't a link. */
    fun candidates(input: String): List<String> {
        val text = input.trim()
        // "Add to app" links carry the address as a parameter
        if ("://add-" in text) {
            val target = "https://link/?${text.substringAfter('?', "")}".toHttpUrlOrNull()?.queryParameter("url")
            return target?.let(::candidates).orEmpty()
        }
        val url = (if ("://" in text) text else "https://$text").toHttpUrlOrNull() ?: return emptyList()
        if ('.' !in url.host && url.host != "localhost") return emptyList()

        val path = url.pathSegments.filter { it.isNotEmpty() }
        if (url.host == "github.com" || url.host == "www.github.com") return githubCandidates(path)

        val file = path.lastOrNull().orEmpty()
        return when {
            file in LEGACY_NAMES -> listOf(url.toString(), url.sibling(INDEX))
            '.' in file -> listOf(url.toString())
            else -> {
                val folder = url.newBuilder().apply { if (url.pathSegments.last() != "") addPathSegment("") }.build()
                listOf(folder.sibling(INDEX), folder.sibling(LEGACY_INDEX), url.toString())
            }
        }
    }

    private fun githubCandidates(path: List<String>): List<String> {
        if (path.size < 2) return emptyList()
        val (owner, name) = path
        val repository = name.removeSuffix(".git")
        val rest = path.drop(2)
        val isInBranch = rest.size >= 2 && rest[0] in setOf("tree", "blob", "raw")
        val branch = if (isInBranch) rest[1] else DEFAULT_BRANCH
        val inside = if (isInBranch) rest.drop(2) else emptyList()
        val location = (listOf(owner, repository, branch) + inside).joinToString("/")
        return candidates("https://raw.githubusercontent.com/$location" + if ('.' in inside.lastOrNull().orEmpty()) "" else "/")
            // The folder itself is never served there
            .filterNot { it.endsWith("/") }
    }

    private fun HttpUrl.sibling(name: String): String {
        return newBuilder().setPathSegment(pathSize - 1, name).build().toString()
    }
}
