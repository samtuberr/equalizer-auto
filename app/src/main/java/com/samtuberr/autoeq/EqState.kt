package com.samtuberr.autoeq

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** What the service is doing, for the screen to show. Touched on the main thread only. */
object EqState {
    var serviceRunning by mutableStateOf(false)
    var context by mutableStateOf<SoundContext?>(null)
    var effect by mutableStateOf("Not attached")
    val log = mutableStateListOf<String>()

    fun log(message: String) {
        log.add(0, "${LocalTime.now().truncatedTo(ChronoUnit.SECONDS)}  $message")
        while (log.size > 60) log.removeAt(log.lastIndex)
    }
}
