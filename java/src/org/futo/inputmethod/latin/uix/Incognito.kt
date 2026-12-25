package org.futo.inputmethod.latin.uix

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import org.futo.inputmethod.latin.settings.Settings

object IncognitoMode {
    @JvmStatic
    fun isEnabled(context: Context): Boolean {
        return PreferenceUtils.getDefaultSharedPreferences(context)
            .getBoolean(Settings.PREF_INCOGNITO, false)
    }

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        PreferenceUtils.getDefaultSharedPreferences(context)
            .edit()
            .putBoolean(Settings.PREF_INCOGNITO, enabled)
            .apply()
    }
}

@Composable
fun rememberIncognitoEnabled(): Boolean {
    val context = LocalContext.current
    val prefs = remember(context) {
        PreferenceUtils.getDefaultSharedPreferences(context)
    }
    var enabled by remember(prefs) {
        mutableStateOf(prefs.getBoolean(Settings.PREF_INCOGNITO, false))
    }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
            if (key == Settings.PREF_INCOGNITO) {
                enabled = sharedPreferences.getBoolean(Settings.PREF_INCOGNITO, false)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    return enabled
}
