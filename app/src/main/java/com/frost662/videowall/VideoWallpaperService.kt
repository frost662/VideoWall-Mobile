package com.frost662.videowall

import android.content.SharedPreferences
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import kotlin.random.Random

class VideoWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = VideoEngine()

    private inner class VideoEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {

        private val prefs = Prefs(this@VideoWallpaperService)
        private val handler = Handler(Looper.getMainLooper())
        private val switchTask = Runnable { advance() }

        private var surface: SurfaceHolder? = null
        private var player: MediaPlayer? = null
        private var prepared = false
        private var visible = false
        private var failStreak = 0

        private var items: List<VideoItem> = emptyList()
        private var index = 0
        private var fill = true
        private var muted = false
        private var shuffle = false
        private var timerMode = false
        private var timerMs = 15 * 60_000L
        private var pauseHidden = true

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(false)
            loadSettings()
            items = prefs.items
            prefs.sp.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onDestroy() {
            prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
            releasePlayer()
            super.onDestroy()
        }

        override fun onSurfaceCreated(surfaceHolder: SurfaceHolder) {
            super.onSurfaceCreated(surfaceHolder)
            surface = surfaceHolder
            playCurrent()
        }

        override fun onSurfaceDestroyed(surfaceHolder: SurfaceHolder) {
            releasePlayer()
            surface = null
            super.onSurfaceDestroyed(surfaceHolder)
        }

        // Called with false when the screen turns off or the wallpaper is covered.
        override fun onVisibilityChanged(isVisible: Boolean) {
            visible = isVisible
            updatePlayback()
        }

        override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
            loadSettings()
            val latest = prefs.items
            if (latest != items) {
                items = latest
                index = 0
                playCurrent()
            } else {
                applySettings()
                scheduleSwitch()
                updatePlayback()
            }
        }

        private fun loadSettings() {
            fill = prefs.scaleFill
            muted = prefs.muted
            shuffle = prefs.shuffle
            timerMode = prefs.timerMode
            timerMs = prefs.timerMinutes * 60_000L
            pauseHidden = prefs.pauseWhenHidden
        }

        private fun playCurrent() {
            releasePlayer()
            val target = surface ?: return
            if (items.isEmpty()) return

            val item = items[index]
            val mp = MediaPlayer()
            try {
                if (item.isCached) {
                    mp.setDataSource(item.path)
                } else {
                    mp.setDataSource(this@VideoWallpaperService, Uri.parse(item.path))
                }
                mp.setSurface(target.surface)
                mp.setOnPreparedListener {
                    prepared = true
                    failStreak = 0
                    applySettings()
                    updatePlayback()
                    scheduleSwitch()
                }
                mp.setOnCompletionListener {
                    // With a timer, the timer decides when to switch; the video loops until then.
                    if (!timerMode) advance()
                }
                mp.setOnErrorListener { _, _, _ ->
                    onPlaybackFailed()
                    true
                }
                player = mp
                mp.prepareAsync()
            } catch (e: Exception) {
                // Missing or unreadable file: skip to the next item.
                mp.release()
                onPlaybackFailed()
            }
        }

        private fun advance() {
            if (items.size <= 1) return
            index = nextIndex()
            playCurrent()
        }

        private fun nextIndex(): Int {
            if (!shuffle) return (index + 1) % items.size
            var next = index
            while (next == index) {
                next = Random.nextInt(items.size)
            }
            return next
        }

        // Skip broken files, but stop once every item in the playlist has failed in a row.
        private fun onPlaybackFailed() {
            failStreak++
            if (failStreak < items.size) advance()
        }

        private fun scheduleSwitch() {
            handler.removeCallbacks(switchTask)
            if (timerMode && items.size > 1 && prepared) {
                handler.postDelayed(switchTask, timerMs)
            }
        }

        private fun updatePlayback() {
            val mp = player ?: return
            if (!prepared) return
            val shouldPlay = visible || !pauseHidden
            runCatching {
                if (shouldPlay && !mp.isPlaying) {
                    mp.start()
                } else if (!shouldPlay && mp.isPlaying) {
                    mp.pause()
                }
            }
        }

        private fun applySettings() {
            val mp = player ?: return
            if (!prepared) return
            runCatching {
                val volume = if (muted) 0f else 1f
                mp.setVolume(volume, volume)
                mp.setVideoScalingMode(
                    if (fill) MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                    else MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT
                )
                mp.isLooping = items.size == 1 || timerMode
            }
        }

        private fun releasePlayer() {
            handler.removeCallbacks(switchTask)
            player?.let { runCatching { it.release() } }
            player = null
            prepared = false
        }
    }
}
