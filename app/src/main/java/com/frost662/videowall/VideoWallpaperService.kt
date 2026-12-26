package com.frost662.videowall

import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.BatteryManager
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
        private var selection: Pair<String?, Boolean> = Pair(null, false)
        private var fill = true
        private var volume = 1f
        private var speed = 1f
        private var shuffle = false
        private var timerMode = false
        private var timerMs = 15 * 60_000L
        private var pauseHidden = true
        private var pauseLowBattery = false

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(false)
            loadSettings()
            items = effectiveItems()
            index = startIndex()
            selection = currentSelection()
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
            val latest = effectiveItems()
            val sel = currentSelection()
            if (latest != items || sel != selection) {
                // The playlist or the chosen starting video changed: restart from that video.
                items = latest
                selection = sel
                index = startIndex()
                playCurrent()
            } else {
                applySettings()
                scheduleSwitch()
                updatePlayback()
            }
        }

        private fun loadSettings() {
            fill = prefs.scaleFill
            volume = prefs.volume.coerceIn(0, 100) / 100f
            speed = prefs.speed
            shuffle = prefs.shuffle
            timerMode = prefs.timerMode
            timerMs = prefs.timerMinutes * 60_000L
            pauseHidden = prefs.pauseWhenHidden
            pauseLowBattery = prefs.pauseLowBattery
        }

        private fun currentSelection(): Pair<String?, Boolean> = Pair(prefs.wallpaperId, prefs.wallpaperOnly)

        /** The videos to play: the whole playlist, or just the chosen video in "only" mode. */
        private fun effectiveItems(): List<VideoItem> {
            val all = prefs.items
            val id = prefs.wallpaperId ?: return all
            if (!prefs.wallpaperOnly) return all
            val only = all.find { it.id == id } ?: return all
            return listOf(only)
        }

        /** Position of the chosen starting video within [items]. */
        private fun startIndex(): Int {
            val id = prefs.wallpaperId ?: return 0
            return items.indexOfFirst { it.id == id }.coerceAtLeast(0)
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

        private fun batteryLow(): Boolean {
            if (!pauseLowBattery) return false
            val battery = this@VideoWallpaperService.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            ) ?: return false
            val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val state = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            if (level < 0 || scale <= 0) return false
            val charging = state == BatteryManager.BATTERY_STATUS_CHARGING ||
                state == BatteryManager.BATTERY_STATUS_FULL
            return !charging && level * 100 / scale <= 20
        }

        private fun updatePlayback() {
            val mp = player ?: return
            if (!prepared) return
            val shouldPlay = (visible || !pauseHidden) && !batteryLow()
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
                mp.setVolume(volume, volume)
                mp.setVideoScalingMode(
                    if (fill) MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                    else MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT
                )
                mp.isLooping = items.size == 1 || timerMode
                mp.playbackParams = PlaybackParams().setSpeed(speed)
            }
            updatePlayback()
        }

        private fun releasePlayer() {
            handler.removeCallbacks(switchTask)
            player?.let { runCatching { it.release() } }
            player = null
            prepared = false
        }
    }
}
