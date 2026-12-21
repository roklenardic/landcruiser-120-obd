package dev.lc120.diag.dtc

import android.content.Context

/**
 * Code → description, from the `dtc-descriptions.tsv` asset when the build has one (it comes from the
 * local, git-ignored `reference/assets` folder). Without it, only codes and their family are shown.
 */
class DtcDescriptions(private val map: Map<String, String>) {
    fun of(code: String): String? = map[code]
    val available get() = map.isNotEmpty()

    companion object {
        const val ASSET = "dtc-descriptions.tsv"

        fun load(context: Context): DtcDescriptions = DtcDescriptions(
            runCatching { context.assets.open(ASSET).bufferedReader().use { parse(it.readText()) } }.getOrDefault(emptyMap()),
        )

        /** "P0401<TAB>text" per line; lines starting with # are comments. */
        fun parse(text: String): Map<String, String> = text.lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .mapNotNull { line -> line.split('\t', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }
            .toMap()
    }
}
