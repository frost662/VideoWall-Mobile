package com.frost662.videowall

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent

/** Opens the system live wallpaper chooser with this app's wallpaper preselected. */
fun openWallpaperChooser(activity: Activity) {
    val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
        WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
        ComponentName(activity, VideoWallpaperService::class.java)
    )
    try {
        activity.startActivity(intent)
    } catch (e: Exception) {
        activity.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
    }
}
