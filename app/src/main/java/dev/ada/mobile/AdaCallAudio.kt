package dev.ada.mobile

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor

internal val callAudioAttributes: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
    .build()

/** Keeps call playback on a permitted route until the call screen releases it. */
internal class AdaCallAudio(
    private val audio: AudioManager,
    executor: Executor,
    private val onRoute: (label: String?, message: String?) -> Unit,
) : AutoCloseable {
    private val handler = Handler(Looper.getMainLooper())
    private val previousMode = audio.mode
    @Suppress("DEPRECATION")
    private val previousSpeaker = audio.isSpeakerphoneOn
    private var requested = AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
    private var confirmed: Int? = null
    private var closed = false
    private var hasFocus = false
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(callAudioAttributes)
        .setOnAudioFocusChangeListener { change ->
            if (!closed && change == AudioManager.AUDIOFOCUS_LOSS) {
                hasFocus = false
                onRoute(null, "Call audio was interrupted")
            }
        }
        .build()
    private val routeTimeout = Runnable {
        if (confirmed != requested) reportUnavailable()
    }
    private val listener = if (Build.VERSION.SDK_INT >= 31) {
        AudioManager.OnCommunicationDeviceChangedListener { device ->
            if (device?.type == requested) confirmRoute()
            else if (device?.type != confirmed) {
                confirmed = null
                onRoute(null, "Call audio output changed")
            }
        }
    } else null

    init {
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= 31 && listener != null) {
            audio.addOnCommunicationDeviceChangedListener(executor, listener)
        }
    }

    @Suppress("DEPRECATION")
    fun selectSpeaker(speaker: Boolean) {
        handler.removeCallbacks(routeTimeout)
        requested = if (speaker) AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        if (Build.VERSION.SDK_INT >= 31) {
            val device = audio.availableCommunicationDevices.firstOrNull { it.type == requested }
            if (device == null || !audio.setCommunicationDevice(device)) {
                reportUnavailable()
            } else if (audio.communicationDevice?.id == device.id) {
                confirmRoute()
            } else {
                onRoute(confirmed?.let(::label), "Switching audio output…")
                handler.postDelayed(routeTimeout, 2_000)
            }
        } else if (audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == requested }) {
            audio.isSpeakerphoneOn = speaker
            if (audio.isSpeakerphoneOn == speaker) confirmRoute() else reportUnavailable()
        } else {
            reportUnavailable()
        }
    }

    private fun confirmRoute() {
        if (closed) return
        handler.removeCallbacks(routeTimeout)
        confirmed = requested
        if (!hasFocus) hasFocus = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (hasFocus) onRoute(label(requested), null)
        else onRoute(null, "Call audio is in use")
    }

    private fun reportUnavailable() {
        if (requested == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) {
            if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice()
            else {
                @Suppress("DEPRECATION")
                audio.isSpeakerphoneOn = false
            }
            confirmed = null
            onRoute(null, "Earpiece unavailable. Turn on Speaker to listen.")
        } else {
            val previous = confirmed
            if (previous != null) requested = previous
            onRoute(previous?.let(::label), "Could not switch to Speaker")
        }
    }

    private fun label(type: Int) = if (type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) "Speaker" else "Earpiece"

    @Suppress("DEPRECATION")
    override fun close() {
        closed = true
        handler.removeCallbacks(routeTimeout)
        if (Build.VERSION.SDK_INT >= 31 && listener != null) {
            audio.removeOnCommunicationDeviceChangedListener(listener)
            audio.clearCommunicationDevice()
        } else {
            audio.isSpeakerphoneOn = previousSpeaker
        }
        audio.abandonAudioFocusRequest(focus)
        if (audio.mode == AudioManager.MODE_IN_COMMUNICATION) audio.mode = previousMode
    }
}
