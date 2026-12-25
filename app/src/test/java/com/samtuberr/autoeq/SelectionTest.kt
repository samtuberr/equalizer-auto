package com.samtuberr.autoeq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SelectionTest {
    @Test fun silenceSelectsNothing() = assertNull(selectContext(AudioFacts()))

    @Test fun anyAudioSelectsMedia() =
        assertEquals(SoundContext.MEDIA, selectContext(AudioFacts(audioPlaying = true)))

    @Test fun otherPlayerSelectsMedia() =
        assertEquals(SoundContext.MEDIA, selectContext(AudioFacts(playingPackages = setOf("com.example"))))

    @Test fun spotifySelectsSpotify() = assertEquals(
        SoundContext.SPOTIFY,
        selectContext(AudioFacts(audioPlaying = true, playingPackages = setOf("com.example", SPOTIFY_PACKAGE))),
    )

    @Test fun pausedSpotifyDoesNotClaimOtherAudio() =
        assertEquals(SoundContext.MEDIA, selectContext(AudioFacts(audioPlaying = true, playingPackages = emptySet())))

    @Test fun callOutranksSpotify() = assertEquals(
        SoundContext.CALL,
        selectContext(AudioFacts(inCall = true, audioPlaying = true, playingPackages = setOf(SPOTIFY_PACKAGE))),
    )
}
