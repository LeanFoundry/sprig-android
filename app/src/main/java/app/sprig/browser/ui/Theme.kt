package app.sprig.browser.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.sprig.browser.Theme

private val SprigGreen = Color(0xFF2F7D4F)
private val SprigGreenDark = Color(0xFF5CC48A)

/** Private tabs get a purple toolbar so they are never mistaken for normal ones. */
val PrivateBar = Color(0xFF3B2A5C)
val OnPrivateBar = Color(0xFFF1EAFF)

fun isDark(theme: Theme, system: Boolean) = when (theme) {
    Theme.SYSTEM -> system
    Theme.LIGHT -> false
    Theme.DARK -> true
}

@Composable
fun SprigTheme(theme: Theme, content: @Composable () -> Unit) {
    val dark = isDark(theme, isSystemInDarkTheme())
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dark -> dynamicDarkColorScheme(context)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicLightColorScheme(context)
        dark -> darkColorScheme(primary = SprigGreenDark)
        else -> lightColorScheme(primary = SprigGreen)
    }
    MaterialTheme(colorScheme = colors, content = content)
}
