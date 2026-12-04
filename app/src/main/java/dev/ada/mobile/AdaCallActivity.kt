package dev.ada.mobile

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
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
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AdaCallActivity : ComponentActivity() {
    private var ringtone: Ringtone? = null
    private var speech: TextToSpeech? = null
    private var answered by mutableStateOf(false)
    private var answerOnFocus = false
    private var speechStatus by mutableStateOf("")
    private var answering by mutableStateOf(false)
    private var speakerOn by mutableStateOf(false)
    private var outputLabel by mutableStateOf<String?>(null)
    private var routeMessage by mutableStateOf<String?>(null)
    private var audioRoute: AdaCallAudio? = null
    private var speechStarted = false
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
        applyAdaSystemBars(darkTheme = true)
        answerOnFocus = savedInstanceState == null && callId != null && intent.action == ACTION_ANSWER
        if (answered) speechStatus = "Playback stopped"
        else lifecycleScope.launch {
            delay(60_000)
            if (!answered) finishCall()
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = Color(0xFF23162A),
                primary = Color(0xFFE3B8F0),
                secondary = Color(0xFFFFB5A5),
            ), typography = AdaTypography) {
                BackHandler { finishCall() }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    var showMessage by remember { mutableStateOf(false) }
                    Column(
                        modifier = Modifier.safeDrawingPadding().fillMaxSize().padding(horizontal = 24.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(Modifier.height(24.dp))
                            Text(
                                if (answered) "Voice message" else "Incoming call",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(18.dp))
                            Box(
                                Modifier.size(136.dp).background(Color(0xFF3C2744), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Surface(shape = CircleShape, color = Color(0xFF502459)) {
                                    Image(painterResource(R.drawable.ada_logo), contentDescription = null,
                                        modifier = Modifier.size(104.dp))
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                            Text("Ada", style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                            if (answered) {
                                Text(
                                    routeMessage ?: speechStatus,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    textAlign = TextAlign.Center,
                                )
                                outputLabel?.let {
                                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                }
                                TextButton(onClick = { showMessage = !showMessage }) {
                                    Text(if (showMessage) "Hide message" else "Show message")
                                }
                                if (showMessage) {
                                    Text(body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            if (answered) {
                                CallControl(
                                    "Speaker", R.drawable.ic_ada_call_speaker,
                                    if (speakerOn) Color(0xFFE3B8F0) else Color(0xFF4A3752),
                                    if (speakerOn) Color(0xFF23162A) else Color.White,
                                    modifier = Modifier.semantics { stateDescription = if (speakerOn) "On" else "Off" },
                                    enabled = audioRoute != null,
                                    onClick = { audioRoute?.selectSpeaker(!speakerOn) },
                                )
                                CallControl("End call", R.drawable.ic_ada_call_end, Color(0xFFD64353), onClick = ::finishCall)
                            } else {
                                CallControl("Decline", R.drawable.ic_ada_call_end, Color(0xFFD64353), onClick = ::finishCall)
                                CallControl("Answer", R.drawable.ic_ada_call_answer, Color(0xFF19794D), enabled = !answering, onClick = ::answer)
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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || answered || isFinishing) return
        if (callId?.let { !alerts.hasCall(it) } == true) {
            finish()
        } else if (answerOnFocus) {
            answerOnFocus = false
            answer()
        }
    }

    override fun onStop() {
        ringtone?.stop()
        ringtone = null
        if (answered) {
            stopSpeech()
            audioRoute?.close()
            audioRoute = null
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
        if (callId?.let { !alerts.hasCall(it) } == true) {
            finish()
            return
        }
        callId?.let(alerts::clearCall)
        answered = true
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(false)
        } else {
            @Suppress("DEPRECATION")
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        volumeControlStream = AudioManager.STREAM_VOICE_CALL
        audioRoute = AdaCallAudio(
            getSystemService(AudioManager::class.java), ContextCompat.getMainExecutor(this),
        ) { route, message ->
            outputLabel = route
            routeMessage = message
            speakerOn = route == "Speaker"
            if (route != null && !speechStarted) {
                speechStarted = true
                speakMessage()
            } else if (route == null && speechStarted) {
                stopSpeech()
                speechStarted = false
            }
        }.also { it.selectSpeaker(false) }
    }

    private fun speakMessage() {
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
            if (engine.setAudioAttributes(callAudioAttributes) != TextToSpeech.SUCCESS) {
                speechStatus = "Android could not prepare call audio."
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

    private fun stopSpeech() {
        speech?.stop()
        speech?.shutdown()
        speech = null
    }

    private fun updateSpeechStatus(status: String) = runOnUiThread { speechStatus = status }

    private fun finishCall() {
        callId?.let(alerts::clearCall)
        finish()
    }

    companion object {
        internal const val ACTION_ANSWER = "dev.ada.mobile.action.ANSWER_CALL"
        private const val EXTRA_BODY = "body"

        internal fun intent(context: Context, body: String, id: String? = null) =
            Intent(context, AdaCallActivity::class.java)
                .setData(id?.let { Uri.parse("ada-call:/$it") })
                .putExtra(EXTRA_BODY, body)
    }
}

@Composable
private fun CallControl(
    label: String,
    @DrawableRes icon: Int,
    color: Color,
    contentColor: Color = Color.White,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(
            onClick = onClick,
            modifier = modifier.size(68.dp),
            enabled = enabled,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = color, contentColor = contentColor),
        ) {
            Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clearAndSetSemantics { })
    }
}
