package com.arkoupdate.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer

class Narrator(context: Context, private val message: (String) -> Unit) {
    private val manager by lazy { context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private var player: MediaPlayer? = null
    private var hasAudioFocus = false
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes).setOnAudioFocusChangeListener { if(it < 0) stop() }.build()
    fun play(story: Story) {
        stop()
        if(story.audio == null) return
        if(manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        hasAudioFocus = true
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(attributes)
                setDataSource(ApiEndpoint.baseUrl + story.audio)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { stop() }
                setOnErrorListener { _, _, _ -> stop(); message("Recorded narration could not play"); true }
                prepareAsync()
            }
        } catch(_: Exception) { stop(); message("Recorded narration could not play") }
    }
    fun stop() {
        player?.release()
        player = null
        if(hasAudioFocus) {
            hasAudioFocus = false
            manager.abandonAudioFocusRequest(focus)
        }
    }
    fun close() { stop() }
}
