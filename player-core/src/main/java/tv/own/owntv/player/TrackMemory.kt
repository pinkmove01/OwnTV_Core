package tv.own.owntv.player

import tv.own.owntv.core.player.PlaybackPrefsStore

/**
 * Remembered audio / subtitle choice for one item, turned into what an engine
 * should do once it knows the stream's tracks.
 *
 * A remembered choice is stored as a *language*, not a track id — ids change between streams of the
 * same channel, and between episodes of the same series, while "the German track" does not. When the
 * stream has no track in that language nothing changes, so the global preferred language still applies.
 */
internal object TrackMemory {

    /** The audio track to switch to, or null when none matches or a matching one is already playing. */
    fun audioToSelect(tracks: List<TrackOption>, lang: String?): TrackOption? {
        if (lang.isNullOrBlank()) return null
        if (tracks.any { it.selected && subtitleLanguageMatches(lang, it.lang) }) return null
        return tracks.firstOrNull { subtitleLanguageMatches(lang, it.lang) }
    }

    sealed interface SubtitleAction {
        data object None : SubtitleAction
        data object Off : SubtitleAction
        data class Select(val track: TrackOption) : SubtitleAction
    }

    /**
     * What to do with subtitles. [allowImage] is false where a bitmap subtitle would cost an engine
     * handoff (mpv VOD) or cannot be drawn at all (mpv live) — a remembered choice never triggers that.
     *
     * Custom 버전17: among the tracks of the target language the pick is made by [SubtitleAutoPick]
     * (non-forced, non-SDH first; identical bare tracks take the second one). The target language is
     * the remembered per-item choice, else the global [preferredLang], else the language of the track
     * the engine already picked on its own — so a first play of a file with [forced, full, SDH] Korean
     * tracks no longer stays on the empty forced track mpv/exo chose.
     */
    fun subtitleAction(
        tracks: List<TrackOption>,
        choice: String?,
        allowImage: Boolean,
        preferredLang: String = "",
    ): SubtitleAction {
        if (choice == PlaybackPrefsStore.SUBTITLES_OFF) {
            return if (tracks.any { it.selected }) SubtitleAction.Off else SubtitleAction.None
        }
        val remembered = choice?.takeIf { it.isNotBlank() }
        val selected = tracks.firstOrNull { it.selected }
        val targetLang = remembered
            ?: preferredLang.takeIf { it.isNotBlank() }
            ?: selected?.lang?.takeIf { it.isNotBlank() }
            ?: return SubtitleAction.None
        // Nothing was asked for this language and the engine picked another one (an attached
        // external subtitle, or its own fallback pick): leave that pick alone.
        if (remembered == null && selected != null && !subtitleLanguageMatches(targetLang, selected.lang)) {
            return SubtitleAction.None
        }
        val candidates = tracks
            .filter { subtitleLanguageMatches(targetLang, it.lang) && (allowImage || !it.image) }
            .map { SubtitleAutoPick.Candidate(it.mpvId, it.label, it.forced, it.hearingImpaired, it.image) }
        val pick = SubtitleAutoPick.pick(candidates) ?: return SubtitleAction.None
        if (selected?.mpvId == pick.id) return SubtitleAction.None
        val track = tracks.firstOrNull { it.mpvId == pick.id } ?: return SubtitleAction.None
        return SubtitleAction.Select(track)
    }
}

/**
 * One load's remembered track languages, the same on both engines. Each half is applied once, when both
 * the answer from the database and that kind's track list are in — whichever arrives last does it. A pick
 * by the user closes that half too, so a database answer arriving after it cannot undo it.
 */
internal class TrackRecall(val key: String) {
    private var loaded = false
    private var audio: String? = null
    private var sub: String? = null
    var audioDone = false
    private var subDone = false

    /** The database answered (or the "original language" stood in for it). */
    fun load(audio: String?, sub: String?) {
        this.audio = audio
        this.sub = sub
        loaded = true
    }

    /** Apply whichever half is ready. [allowImage] / [preferredSubLang]: see [TrackMemory.subtitleAction]. */
    fun apply(
        audioTracks: List<TrackOption>,
        subTracks: List<TrackOption>,
        allowImage: Boolean,
        selectAudio: (Int) -> Unit,
        subtitlesOff: () -> Unit,
        selectSubtitle: (Int) -> Unit,
        preferredSubLang: String = "",
    ) {
        if (!loaded) return
        if (!audioDone && audioTracks.isNotEmpty()) {
            audioDone = true
            TrackMemory.audioToSelect(audioTracks, audio)?.let { selectAudio(it.mpvId) }
        }
        if (!subDone && subTracks.isNotEmpty()) {
            subDone = true
            when (val action = TrackMemory.subtitleAction(subTracks, sub, allowImage, preferredSubLang)) {
                TrackMemory.SubtitleAction.None -> Unit
                TrackMemory.SubtitleAction.Off -> subtitlesOff()
                is TrackMemory.SubtitleAction.Select -> selectSubtitle(action.track.mpvId)
            }
        }
    }

    /**
     * The user picked a track: that half is closed. Returns the language to store, or null when the track
     * has none. A picked audio language is also what an engine switch later in this load re-applies.
     */
    fun picked(isAudio: Boolean, lang: String?): String? {
        if (isAudio) audioDone = true else subDone = true
        if (lang.isNullOrBlank()) return null
        if (isAudio) audio = lang
        return lang
    }
}
