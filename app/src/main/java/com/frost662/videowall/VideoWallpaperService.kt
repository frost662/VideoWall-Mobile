package com.frost662.videowall

import android.content.SharedPreferences
import android.media.MediaPlayer
import android.net.Uri
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

class VideoWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = VideoEngine()

    private inner class VideoEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {

        private val store = PlaylistStore(this@VideoWallpaperService)
        private var surface: SurfaceHolder? = null
        private var player: MediaPlayer? = null
        private var prepared = false
        private var visible = false
        private var items: List<Uri> = emptyList()
        private var index = 0
        private var failStreak = 0

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(false)
            items = store.items.map { Uri.parse(it) }
            store.prefs.registerOnSharedPreferenceChangeListener(this)
        }

        override fun onDestroy() {
            store.prefs.unregisterOnSharedPreferenceChangeListener(this)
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

        override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
            val newItems = store.items.map { Uri.parse(it) }
            if (newItems != items) {
                items = newItems
                index = 0
                playCurrent()
            } else {
                applySettings()
            }
        }

        private fun playCurrent() {
            releasePlayer()
            val target = surface ?: return
            if (items.isEmpty()) return

            val mp = MediaPlayer()
            try {
                mp.setDataSource(this@VideoWallpaperService, items[index])
                mp.setSurface(target.surface)
                // A single video loops by itself; a playlist moves to the next item.
                mp.isLooping = items.size == 1
                mp.setOnPreparedListener {
                    prepared = true
                    failStreak = 0
                    applySettings()
                    updatePlayback()
                }
                mp.setOnCompletionListener { advance() }
                mp.setOnErrorListener { _, _, _ ->
                    onPlaybackFailed()
                    true
                }
                player = mp
                mp.prepareAsync()
            } catch (e: Exception) {
                mp.release()
                onPlaybackFailed()
            }
        }

        private fun advance() {
            if (items.isEmpty()) return
            index = (index + 1) % items.size
            playCurrent()
        }

        // Skip broken files, but stop once every item in the playlist has failed.
        private fun onPlaybackFailed() {
            failStreak++
            if (failStreak < items.size) advance()
        }

        private fun updatePlayback() {
            val mp = player ?: return
            if (!prepared) return
            runCatching {
                if (visible) {
                    if (!mp.isPlaying) mp.start()
                } else {
                    if (mp.isPlaying) mp.pause()
                }
            }
        }

        private fun applySettings() {
            val mp = player ?: return
            if (!prepared) return
            runCatching {
                val volume = if (store.muted) 0f else 1f
                mp.setVolume(volume, volume)
                mp.setVideoScalingMode(
                    if (store.fillMode) MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                    else MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT
                )
            }
        }

        private fun releasePlayer() {
            player?.let { runCatching { it.release() } }
            player = null
            prepared = false
        }
    }
}
