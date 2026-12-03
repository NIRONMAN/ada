package dev.ada.mobile

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AdaCallActivity : ComponentActivity() {
    private var ringtone: Ringtone? = null
    private var speech: TextToSpeech? = null
    private var answered by mutableStateOf(false)
    private var speechStatus by mutableStateOf("")
    private var answering by mutableStateOf(false)
    private val alerts by lazy { AdaAlerts(this) }
    private val callId get() = intent.data?.lastPathSegment
    private val body get() = intent.getStringExtra(EXTRA_BODY).orEmpty()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        answered = savedInstanceState?.getBoolean("answered") == true
        if (body.isBlank() || (!answered && callId?.let { !alerts.hasCall(it) } == true)) {
            finish()
            return
        }
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(!answered)
            setTurnScreenOn(!answered)
        } else if (!answered) {
            @Suppress("DEPRECATION")
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        enableEdgeToEdge()
        if (answered) speechStatus = "Playback stopped."
        else lifecycleScope.launch {
            delay(60_000)
            if (!answered) finishCall()
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = Color(0xFF23162A),
                primary = Color(0xFFE3B8F0),
                secondary = Color(0xFFFFB5A5),
            )) {
                BackHandler { finishCall() }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        modifier = Modifier.safeDrawingPadding().fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(painterResource(R.drawable.ada_logo), contentDescription = null,
                                modifier = Modifier.size(88.dp))
                            Spacer(Modifier.height(24.dp))
                            Text(if (answered) "Ada message" else "Incoming Ada call",
                                style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(12.dp))
                            if (answered) {
                                Text(body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                                Spacer(Modifier.height(12.dp))
                                Text(speechStatus, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            } else {
                                Text(if (callId == null) "Call demo" else "Answer to hear your message")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        ) {
                            OutlinedButton(onClick = ::finishCall, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(if (answered) "End call" else "Decline")
                            }
                            if (!answered) {
                                Button(onClick = ::answer, enabled = !answering, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Answer")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (callId == null && !answered && !isFinishing) {
            ringtone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
                ?.also { it.play() }
        }
    }

    override fun onStop() {
        ringtone?.stop()
        ringtone = null
        if (answered) {
            speech?.stop()
            speech?.shutdown()
            speech = null
            if (!isChangingConfigurations) finish()
        }
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("answered", answered)
        super.onSaveInstanceState(outState)
    }

    private fun answer() {
        if (callId?.let { !alerts.hasCall(it) } == true) {
            finishCall()
            return
        }
        ringtone?.stop()
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard.isKeyguardLocked) {
            answering = true
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = startPlayback()
                override fun onDismissCancelled() { answering = false }
                override fun onDismissError() { answering = false }
            })
        } else {
            startPlayback()
        }
    }

    private fun startPlayback() {
        if (isFinishing || isDestroyed) return
        callId?.let(alerts::clearCall)
        answered = true
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(false)
        } else {
            @Suppress("DEPRECATION")
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        speechStatus = "Preparing voice…"
        speech = TextToSpeech(this) { status -> Handler(Looper.getMainLooper()).post {
            val engine = speech ?: return@post
            val voice = if (status == TextToSpeech.SUCCESS) {
                val language = resources.configuration.locales[0]
                engine.defaultVoice?.takeIf { !it.isNetworkConnectionRequired && it.locale.language == language.language }
                    ?: engine.voices?.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language == language.language }
            } else null
            if (voice == null || engine.setVoice(voice) != TextToSpeech.SUCCESS) {
                speechStatus = "No offline Android voice is available for your language."
                return@post
            }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = updateSpeechStatus("Reading aloud…")
                override fun onDone(utteranceId: String?) = updateSpeechStatus("Message read aloud.")
                @Deprecated("Required by Android for older speech engines")
                override fun onError(utteranceId: String?) = updateSpeechStatus("Android could not read the message aloud.")
            })
            if (engine.speak(body, TextToSpeech.QUEUE_FLUSH, null, "ada-call") == TextToSpeech.ERROR) {
                speechStatus = "Android could not read the message aloud."
            }
        } }
    }

    private fun updateSpeechStatus(status: String) = runOnUiThread { speechStatus = status }

    private fun finishCall() {
        callId?.let(alerts::clearCall)
        finish()
    }

    companion object {
        private const val EXTRA_BODY = "body"

        internal fun intent(context: Context, body: String, id: String? = null) =
            Intent(context, AdaCallActivity::class.java)
                .setData(id?.let { Uri.parse("ada-call:/$it") })
                .putExtra(EXTRA_BODY, body)
    }
}
