package moe.twicestans.anigui.android.data

import java.util.Locale

private val videoExtensions = setOf("mkv", "mp4", "webm", "avi", "mov", "m4v", "mpeg", "ts")
private val parts = Regex("[0-9]+|[^0-9]+")

/** Sort numeric runs by value, so episode 2 precedes episode 10. */
internal fun compareEpisodeNames(a: String, b: String): Int {
    val left = parts.findAll(a.lowercase(Locale.ROOT)).map { it.value }.toList()
    val right = parts.findAll(b.lowercase(Locale.ROOT)).map { it.value }.toList()
    for (i in 0 until minOf(left.size, right.size)) {
        val x = left[i]; val y = right[i]
        val numeric = x.first().isDigit() && y.first().isDigit()
        val cmp = if (numeric) {
            val nx = x.trimStart('0').ifEmpty { "0" }
            val ny = y.trimStart('0').ifEmpty { "0" }
            nx.length.compareTo(ny.length).takeIf { it != 0 } ?: nx.compareTo(ny)
        } else x.compareTo(y)
        if (cmp != 0) return cmp
    }
    return left.size.compareTo(right.size).takeIf { it != 0 } ?: a.compareTo(b)
}

internal fun acervoVideoFiles(files: List<AniFile>): List<AniFile> =
    files.filter { !it.isDirectory && (it.extension ?: it.name.substringAfterLast('.', ""))
        .removePrefix(".").lowercase(Locale.ROOT) in videoExtensions }
        .sortedWith { a, b -> compareEpisodeNames(a.name, b.name) }
