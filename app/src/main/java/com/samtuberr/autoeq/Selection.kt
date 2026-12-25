package com.samtuberr.autoeq

/** What is making sound right now. Each context owns one equalizer curve. */
enum class SoundContext(val title: String) {
    CALL("Phone & app calls"),
    SPOTIFY("Spotify"),
    MEDIA("Any other audio"),
}

const val SPOTIFY_PACKAGE = "com.spotify.music"

/** Raw facts gathered from the system. */
data class AudioFacts(
    val inCall: Boolean = false,
    val audioPlaying: Boolean = false,
    /** Packages whose media session is in the playing state. */
    val playingPackages: Set<String> = emptySet(),
)

/** Picks the context to apply, or null for silence. A call outranks music. */
fun selectContext(facts: AudioFacts): SoundContext? = when {
    facts.inCall -> SoundContext.CALL
    SPOTIFY_PACKAGE in facts.playingPackages -> SoundContext.SPOTIFY
    facts.audioPlaying || facts.playingPackages.isNotEmpty() -> SoundContext.MEDIA
    else -> null
}
