package br.rafael.figurinhas

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

// cores do whatsapp: verde de destaque, fundo branco ou azul quase preto, cinzas azulados
private val Claro = lightColorScheme(
    primary = Color(0xFF1DAA61), onPrimary = Color.White, primaryContainer = Color(0xFFD9FDD3), onPrimaryContainer = Color(0xFF0A3A1D),
    secondary = Color(0xFF1DAA61), onSecondary = Color.White, secondaryContainer = Color(0xFFD9FDD3), onSecondaryContainer = Color(0xFF0A3A1D),
    background = Color.White, onBackground = Color(0xFF111B21),
    surface = Color.White, onSurface = Color(0xFF111B21),
    surfaceVariant = Color(0xFFF0F2F5), onSurfaceVariant = Color(0xFF5B6B75),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F8FA),
    surfaceContainer = Color(0xFFF7F8FA), surfaceContainerHigh = Color(0xFFF0F2F5), surfaceContainerHighest = Color(0xFFE9EDEF),
    outline = Color(0xFFD1D7DB), outlineVariant = Color(0xFFE9EDEF),
    error = Color(0xFFC4002F), errorContainer = Color(0xFFFFE5EA), onErrorContainer = Color(0xFF5C0016)
)
private val Escuro = darkColorScheme(
    primary = Color(0xFF21C063), onPrimary = Color(0xFF0B141A), primaryContainer = Color(0xFF103529), onPrimaryContainer = Color(0xFFD9FDD3),
    secondary = Color(0xFF21C063), onSecondary = Color(0xFF0B141A), secondaryContainer = Color(0xFF103529), onSecondaryContainer = Color(0xFFD9FDD3),
    background = Color(0xFF0B141A), onBackground = Color(0xFFE9EDEF),
    surface = Color(0xFF0B141A), onSurface = Color(0xFFE9EDEF),
    surfaceVariant = Color(0xFF202C33), onSurfaceVariant = Color(0xFF93A2AB),
    surfaceContainerLowest = Color(0xFF0B141A), surfaceContainerLow = Color(0xFF111B21),
    surfaceContainer = Color(0xFF111B21), surfaceContainerHigh = Color(0xFF202C33), surfaceContainerHighest = Color(0xFF2A3942),
    outline = Color(0xFF2A3942), outlineVariant = Color(0xFF1F2C34),
    error = Color(0xFFF15C6D), errorContainer = Color(0xFF3B1A20), onErrorContainer = Color(0xFFFFD9DE)
)

@Composable
fun Tema(conteudo: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Escuro else Claro) {
        // o espaco entre letras padrao do material deixa o texto aberto demais
        CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(letterSpacing = 0.sp), content = conteudo)
    }
}
