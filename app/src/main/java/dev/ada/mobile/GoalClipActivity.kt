package dev.ada.mobile

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.ComponentActivity

class GoalClipActivity : ComponentActivity() {
    private var video: VideoView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = intent.getStringExtra("coaching_session")
        if (session != null) {
            val now = java.time.ZonedDateTime.now()
            if (intent.getLongExtra("coaching_expires", 0) <= now.toEpochSecond() ||
                !GoalSharing(this).accepts(session, now)
            ) {
                finish()
                return
            }
        }
        val clip = GoalsStore(this).clip
        if (clip == null) {
            finish()
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.apply {
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        }
        val view = VideoView(this)
        video = view
        setContentView(android.widget.FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            addView(view, android.widget.FrameLayout.LayoutParams(-1, -1, android.view.Gravity.CENTER))
        })
        view.setMediaController(MediaController(this))
        view.setOnErrorListener { _, _, _ ->
            android.widget.Toast.makeText(this, "Ada couldn’t open this clip. Choose it again in Goals.", android.widget.Toast.LENGTH_LONG).show()
            finish()
            true
        }
        view.setVideoURI(Uri.parse(clip))
        view.seekTo(savedInstanceState?.getInt("position") ?: 0)
        view.start()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("position", video?.currentPosition ?: 0)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        video?.stopPlayback()
        super.onDestroy()
    }

    override fun onPause() {
        video?.pause()
        super.onPause()
    }
}
