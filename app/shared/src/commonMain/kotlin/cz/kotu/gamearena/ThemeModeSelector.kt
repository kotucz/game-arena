package cz.kotu.gamearena

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import gamearena.app.shared.generated.resources.Res
import gamearena.app.shared.generated.resources.arena_theme
import gamearena.app.shared.generated.resources.arena_theme_dark
import gamearena.app.shared.generated.resources.arena_theme_light
import gamearena.app.shared.generated.resources.arena_theme_system
import org.jetbrains.compose.resources.stringResource

@Composable
fun ThemeModeSelector(
    modifier: Modifier = Modifier,
    themeMode: AppThemeMode,
    onThemeModeChange: (AppThemeMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        TextButton(onClick = { expanded = true }) {
            Text(stringResource(Res.string.arena_theme, stringResource(themeMode.stringResource)))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            AppThemeMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(stringResource(mode.stringResource)) },
                    onClick = {
                        expanded = false
                        onThemeModeChange(mode)
                    },
                )
            }
        }
    }
}

private val AppThemeMode.stringResource
    get() = when (this) {
        AppThemeMode.SYSTEM -> Res.string.arena_theme_system
        AppThemeMode.LIGHT -> Res.string.arena_theme_light
        AppThemeMode.DARK -> Res.string.arena_theme_dark
    }