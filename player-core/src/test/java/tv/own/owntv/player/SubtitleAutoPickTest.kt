package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.player.PlaybackPrefsStore

/** Custom 버전17: the smart subtitle pick across same-language tracks (forced / SDH / bare ordering). */
class SubtitleAutoPickTest {

    private fun c(
        id: Int,
        label: String = "",
        forced: Boolean = false,
        sdh: Boolean = false,
        image: Boolean = false,
    ) = SubtitleAutoPick.Candidate(id, label, forced, sdh, image)

    @Test fun `three bare identical tracks take the second one`() {
        val tracks = listOf(c(0), c(1), c(2))
        assertEquals(1, SubtitleAutoPick.pick(tracks)?.id)
    }

    @Test fun `two bare identical tracks take the second one`() {
        assertEquals(1, SubtitleAutoPick.pick(listOf(c(0), c(1)))?.id)
    }

    @Test fun `a single track is kept`() {
        assertEquals(0, SubtitleAutoPick.pick(listOf(c(0)))?.id)
        assertNull(SubtitleAutoPick.pick(emptyList()))
    }

    @Test fun `flags win - the full track beats forced and SDH`() {
        val tracks = listOf(c(0, forced = true), c(1), c(2, sdh = true))
        assertEquals(1, SubtitleAutoPick.pick(tracks)?.id)
    }

    @Test fun `order does not matter when flags name the full track`() {
        val tracks = listOf(c(0, forced = true), c(1, sdh = true), c(2))
        assertEquals(2, SubtitleAutoPick.pick(tracks)?.id)
    }

    @Test fun `SDH is better than an empty forced track`() {
        val tracks = listOf(c(0, forced = true), c(1, sdh = true))
        assertEquals(1, SubtitleAutoPick.pick(tracks)?.id)
    }

    @Test fun `a forced track is kept only when nothing else exists`() {
        assertEquals(0, SubtitleAutoPick.pick(listOf(c(0, forced = true)))?.id)
    }

    @Test fun `title labels mark forced and SDH tracks when the container has no flags`() {
        val tracks = listOf(c(0, label = "Korean (Forced)"), c(1, label = "Korean"), c(2, label = "Korean SDH"))
        assertEquals(1, SubtitleAutoPick.pick(tracks)?.id)
        assertEquals(true, SubtitleAutoPick.forcedFromLabel("한국어 강제"))
        assertEquals(true, SubtitleAutoPick.sdhFromLabel("Korean CC"))
        assertEquals(true, SubtitleAutoPick.sdhFromLabel("청각장애"))
        assertEquals(false, SubtitleAutoPick.sdhFromLabel("Korean"))
    }

    @Test fun `an image track does not join an identical text group`() {
        val tracks = listOf(c(0, image = true), c(1))
        assertEquals(0, SubtitleAutoPick.pick(tracks)?.id)
    }

    private fun t(
        id: Int,
        lang: String? = "kor",
        selected: Boolean = false,
        forced: Boolean = false,
        sdh: Boolean = false,
    ) = TrackOption(
        label = "",
        mpvId = id,
        selected = selected,
        lang = lang,
        labelKind = TrackLabelKind.SUBTITLE,
        forced = forced,
        hearingImpaired = sdh,
    )

    @Test fun `first play switches off the forced track for the preferred language`() {
        val tracks = listOf(t(1, selected = true, forced = true), t(2), t(3, sdh = true))
        val action = TrackMemory.subtitleAction(tracks, choice = null, allowImage = false, preferredLang = "kor")
        assertEquals(TrackMemory.SubtitleAction.Select(tracks[1]), action)
    }

    @Test fun `three bare Korean tracks pick the second on first play`() {
        val tracks = listOf(t(1, selected = true), t(2), t(3))
        val action = TrackMemory.subtitleAction(tracks, choice = null, allowImage = false, preferredLang = "kor")
        assertEquals(TrackMemory.SubtitleAction.Select(tracks[1]), action)
    }

    @Test fun `remembered language also lands on the full track`() {
        val tracks = listOf(t(1, selected = true, forced = true), t(2), t(3, sdh = true))
        val action = TrackMemory.subtitleAction(tracks, choice = "kor", allowImage = false)
        assertEquals(TrackMemory.SubtitleAction.Select(tracks[1]), action)
    }

    @Test fun `an attached external subtitle is left alone`() {
        val external = TrackOption(label = "movie.ko", mpvId = 9, selected = true, lang = null, labelKind = TrackLabelKind.SUBTITLE)
        val tracks = listOf(t(1, forced = true), t(2), external)
        assertEquals(
            TrackMemory.SubtitleAction.None,
            TrackMemory.subtitleAction(tracks, choice = null, allowImage = false, preferredLang = "kor"),
        )
    }

    @Test fun `subtitles off stays off`() {
        val tracks = listOf(t(1, selected = true))
        assertEquals(
            TrackMemory.SubtitleAction.Off,
            TrackMemory.subtitleAction(tracks, PlaybackPrefsStore.SUBTITLES_OFF, allowImage = false, preferredLang = "kor"),
        )
    }
}
