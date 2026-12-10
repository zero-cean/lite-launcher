package com.litelauncher.system

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import com.litelauncher.core.QuickSettingsMath
import com.litelauncher.model.QuickSettingsState

class QuickSettingsController(private val context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)

    fun readState(): QuickSettingsState {
        val cr = context.contentResolver
        val rawBrightness = runCatching {
            Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
        }.getOrDefault(128)
        val autoBrightness = runCatching {
            Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) ==
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        }.getOrDefault(false)

        val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val isMuted = (audioManager?.isStreamMute(AudioManager.STREAM_MUSIC) == true) || curVol == 0

        return QuickSettingsState(
            brightnessPercent = QuickSettingsMath.brightnessRawToPercent(rawBrightness),
            autoBrightness = autoBrightness,
            canWriteBrightness = Settings.System.canWrite(context),
            volumePercent = QuickSettingsMath.volumeIndexToPercent(curVol, maxVol),
            isMuted = isMuted
        )
    }

    fun setBrightnessPercent(percent: Int): Boolean {
        if (!Settings.System.canWrite(context)) return false
        val cr = context.contentResolver
        val raw = QuickSettingsMath.brightnessPercentToRaw(percent)
        return runCatching {
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, raw)
            true
        }.getOrDefault(false)
    }

    fun toggleAutoBrightness(): Boolean {
        if (!Settings.System.canWrite(context)) return false
        val current = readState().autoBrightness
        val nextMode = if (current) {
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        } else {
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        }
        return runCatching {
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, nextMode)
            true
        }.getOrDefault(false)
    }

    fun setVolumePercent(percent: Int) {
        val am = audioManager ?: return
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val idx = QuickSettingsMath.volumePercentToIndex(percent, maxVol)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0) }
    }

    fun toggleMute() {
        val am = audioManager ?: return
        val currentlyMuted = readState().isMuted
        val direction = if (currentlyMuted) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE
        runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0) }
    }

    fun openWriteSettingsPermission() {
        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        runCatching { context.startActivity(intent) }
    }

    fun openWifiPanel() {
        val panelIntent = Intent(Settings.Panel.ACTION_WIFI)
        val started = runCatching { context.startActivity(panelIntent); true }.getOrDefault(false)
        if (!started) {
            runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
        }
    }

    fun openBluetoothSettings() {
        runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    }

    fun openDndSettings() {
        val started = runCatching {
            context.startActivity(Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS))
            true
        }.getOrDefault(false)
        if (!started) {
            runCatching { context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        }
    }

    fun openDeviceSettings() {
        runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }
}
