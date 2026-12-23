package tv.own.owntv.player

import java.util.Locale

/**
 * Picks the one subtitle track to use automatically among the tracks that match a language —
 * the preferred subtitle language, a remembered per-item language, or the language the engine
 * picked on its own.
 *
 * Matroska rips often carry several tracks in the same language:
 *  - a **forced** track (only signs/songs or foreign speech; empty during normal dialogue),
 *  - the **full** track the viewer actually wants,
 *  - an **SDH / hearing-impaired** track (sound cues, speaker names).
 *
 * mpv/exo both happily take the first one (the forced, usually empty track), and their metadata
 * differs from file to file: some carry the forced / hearing-impaired flags, some only a title
 * ("Korean SDH"), and many carry neither. The order here follows what the user wants:
 *  1. a matching track that is neither forced nor SDH,
 *  2. a non-forced SDH track (better than an empty forced track),
 *  3. a forced track, only when nothing else exists.
 *
 * When not one track of the language carries a flag or a title hint (all bare and identical), the
 * order [forced, full(, SDH)] is assumed and the **second** one is taken — for three identical
 * Korean tracks the first is the forced one mpv used to land on. Flags, whenever present, win.
 */
internal object SubtitleAutoPick {

    /** One candidate track, as the picker sees it. [id] is the caller's own handle (mpv track id or Exo ordinal). */
    data class Candidate(
        val id: Int,
        val label: String,
        val forced: Boolean = false,
        val sdh: Boolean = false,
        val image: Boolean = false,
    )

    fun pick(candidates: List<Candidate>): Candidate? {
        if (candidates.isEmpty()) return null
        val forced = candidates.map { it.forced || forcedFromLabel(it.label) }
        val sdh = candidates.map { it.sdh || sdhFromLabel(it.label) }
        val hasHint = forced.any { it } || sdh.any { it }
        if (!hasHint && candidates.size >= 2 && identicalBare(candidates)) {
            // Zero metadata: identical bare tracks are ordered [forced, full, SDH...] in real rips.
            return candidates[1]
        }
        val normal = candidates.indices.filter { !forced[it] && !sdh[it] }
        if (normal.isNotEmpty()) return candidates[normal.first()]
        val sdhOnly = candidates.indices.filter { !forced[it] && sdh[it] }
        if (sdhOnly.isNotEmpty()) return candidates[sdhOnly.first()]
        val forcedOnly = candidates.indices.filter { forced[it] && !sdh[it] }
        if (forcedOnly.isNotEmpty()) return candidates[forcedOnly.first()]
        return candidates.first()
    }

    /** True when the track's title marks it as a forced-only track ("forced", "강제", "signs", "songs"). */
    fun forcedFromLabel(label: String): Boolean {
        if (label.isBlank()) return false
        val lower = label.lowercase(Locale.ROOT)
        if (lower.contains("forced") || lower.contains("강제")) return true
        val words = words(lower)
        return words.any { it in FORCED_WORDS }
    }

    /** True when the track's title marks it as SDH / CC / hearing-impaired ("SDH", "CC", "청각", "해설", "HO", "HI"). */
    fun sdhFromLabel(label: String): Boolean {
        if (label.isBlank()) return false
        val lower = label.lowercase(Locale.ROOT)
        if (SDH_PARTS.any { lower.contains(it) }) return true
        val words = words(lower)
        return words.any { it in SDH_WORDS }
    }

    private val FORCED_WORDS = setOf("signs", "songs")
    private val SDH_WORDS = setOf("cc", "ho", "hi")
    private val SDH_PARTS = listOf("sdh", "hearing", "impaired", "청각", "해설")

    private fun words(lower: String): List<String> =
        lower.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Same title text and same image/text kind for every candidate — nothing tells them apart. */
    private fun identicalBare(candidates: List<Candidate>): Boolean {
        val first = candidates.first()
        val key = normalize(first.label)
        return candidates.all { it.image == first.image && normalize(it.label) == key }
    }

    private fun normalize(label: String): String =
        label.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
}
