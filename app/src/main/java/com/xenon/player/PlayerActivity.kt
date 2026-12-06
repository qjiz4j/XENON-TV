package com.xenon.player

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.PlayerView

@UnstableApi
class PlayerActivity : AppCompatActivity() {

    private lateinit var playerView: PlayerView
    private lateinit var titleView: TextView
    private lateinit var hintView: TextView
    private var player: ExoPlayer? = null

    private val handler = Handler(Looper.getMainLooper())
    private var startIndex = 0
    private var startPos = -1L
    private val prefs by lazy { getSharedPreferences("xenon_pos", MODE_PRIVATE) }

    private val saver = object : Runnable {
        override fun run() {
            savePosition()
            handler.postDelayed(this, 5000)
        }
    }
    private val hideHint = Runnable { hintView.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)
        playerView = findViewById(R.id.player_view)
        titleView = findViewById(R.id.title)
        hintView = findViewById(R.id.hint)
        startIndex = intent.getIntExtra("index", 0)

        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { vis ->
            titleView.visibility = if (vis == View.VISIBLE) View.VISIBLE else View.GONE
            if (vis == View.VISIBLE) {
                // Put TV focus on the play/pause button so left/right/OK work right away
                playerView.findViewById<View>(androidx.media3.ui.R.id.exo_play_pause)?.requestFocus()
            }
        })
        playerView.controllerShowTimeoutMs = 4000
        hideSystemBars()
    }

    override fun onStart() {
        super.onStart()
        initPlayer()
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun key(i: Int) = Playlist.items.getOrNull(i)?.uri.toString()

    private fun initPlayer() {
        val items = Playlist.items
        if (items.isEmpty()) { finish(); return }
        if (startIndex !in items.indices) startIndex = 0

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(30_000, 60_000, 1_500, 3_000)
            .build()
        val renderers = DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

        val p = ExoPlayer.Builder(this, renderers)
            .setLoadControl(loadControl)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        p.setSeekParameters(SeekParameters.CLOSEST_SYNC) // smoother, faster seeking
        p.setMediaItems(items.map {
            MediaItem.Builder()
                .setUri(it.uri)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(it.title).build())
                .build()
        })
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                titleView.text = mediaItem?.mediaMetadata?.title ?: ""
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    val k = key(p.currentMediaItemIndex)
                    prefs.edit().remove(k).remove("$k#d").remove("$k#t").apply()
                    finish()
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(this@PlayerActivity, R.string.play_error, Toast.LENGTH_LONG).show()
                if (p.hasNextMediaItem()) { p.seekToNextMediaItem(); p.prepare(); p.play() }
            }
        })

        playerView.player = p
        val savedPos = if (startPos >= 0) startPos else prefs.getLong(key(startIndex), 0L)
        p.seekTo(startIndex, if (savedPos > 5_000) savedPos else 0L)
        titleView.text = items[startIndex].title
        p.prepare()
        p.playWhenReady = true
        player = p
        handler.postDelayed(saver, 5000)
    }

    private fun savePosition() {
        val p = player ?: return
        val idx = p.currentMediaItemIndex
        val pos = p.currentPosition
        val dur = p.duration
        val e = prefs.edit()
        val k = key(idx)
        if (dur != C.TIME_UNSET && pos > dur - 10_000) {
            e.remove(k).remove("$k#d").remove("$k#t")
        } else {
            e.putLong(k, pos).putLong("$k#t", System.currentTimeMillis())
            if (dur != C.TIME_UNSET) e.putLong("$k#d", dur)
        }
        e.apply()
    }

    private fun releasePlayer() {
        handler.removeCallbacks(saver)
        val p = player ?: return
        savePosition()
        startIndex = p.currentMediaItemIndex
        startPos = p.currentPosition
        p.release()
        player = null
        playerView.player = null
    }

    private fun showHint(text: String) {
        hintView.text = text
        hintView.visibility = View.VISIBLE
        handler.removeCallbacks(hideHint)
        handler.postDelayed(hideHint, 800)
    }

    private fun seekBy(deltaMs: Long) {
        val p = player ?: return
        var target = p.currentPosition + deltaMs
        if (target < 0) target = 0
        val dur = p.duration
        if (dur != C.TIME_UNSET && target > dur - 500) target = dur - 500
        p.seekTo(target)
        val secs = deltaMs / 1000
        showHint(if (secs > 0) "⏩ +${secs}s" else "⏪ ${secs}s")
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val p = player
        if (p != null && event.action == KeyEvent.ACTION_DOWN && !playerView.isControllerFullyVisible) {
            // Controller hidden: remote works like a classic player
            val step = if (event.repeatCount > 3) 30_000L else 10_000L
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { seekBy(-step); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { seekBy(step); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (p.isPlaying) p.pause() else p.play()
                    playerView.showController()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    playerView.showController()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_NEXT -> { if (p.hasNextMediaItem()) p.seekToNextMediaItem(); return true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { if (p.hasPreviousMediaItem()) p.seekToPreviousMediaItem(); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
