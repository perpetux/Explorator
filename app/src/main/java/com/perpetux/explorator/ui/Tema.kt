package com.perpetux.explorator.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.perpetux.explorator.R

/** Tavolozza Albicocca. [segno] è l'accento per icone e testi, abbastanza scuro da leggersi sul chiaro. */
data class Colori(
    val sfondo: Color, val testo: Color, val secondario: Color, val superficie: Color, val barra: Color,
    val traccia: Color, val accento: Color, val suAccento: Color, val segno: Color,
)

val Chiaro = Colori(
    Color(0xFFFBF6F4), Color(0xFF2A1F2D), Color(0xFF6D5C69), Color(0xFFF1E7E6), Color(0xFFE8D9DC),
    Color(0xFFD8C5CA), Color(0xFFFFAB7A), Color(0xFF3A1800), Color(0xFFA8431A),
)
val Scuro = Colori(
    Color(0xFF1C1620), Color(0xFFF3EBEE), Color(0xFFB5A6B3), Color(0xFF2A222F), Color(0xFF3A2F40),
    Color(0xFF4B3E51), Color(0xFFFFB488), Color(0xFF3A1800), Color(0xFFFFB488),
)

val LocalColori = staticCompositionLocalOf { Chiaro }

@OptIn(ExperimentalTextApi::class)
private fun archivo(peso: Int, larghezza: Float = 100f) = Font(
    R.font.archivo, FontWeight(peso),
    variationSettings = FontVariation.Settings(FontVariation.weight(peso), FontVariation.width(larghezza)),
)

private val Archivo = FontFamily(archivo(400), archivo(500), archivo(600))
val Titoli = FontFamily(archivo(680, 88f))

@Composable
fun TemaExplorator(scuro: Boolean, contenuto: @Composable () -> Unit) {
    val c = if (scuro) Scuro else Chiaro
    val base = if (scuro) darkColorScheme() else lightColorScheme()
    val schema = base.copy(
        primary = c.segno, onPrimary = c.sfondo, background = c.sfondo, onBackground = c.testo,
        surface = c.sfondo, onSurface = c.testo, onSurfaceVariant = c.secondario, outline = c.secondario,
        surfaceContainer = c.superficie, surfaceContainerHigh = c.superficie, surfaceContainerHighest = c.barra,
        inverseSurface = c.testo, inverseOnSurface = c.sfondo, inversePrimary = if (scuro) Chiaro.segno else Chiaro.accento, secondaryContainer = c.accento,
        onSecondaryContainer = c.suAccento,
    )
    val t = Typography()
    fun TextStyle.a() = copy(fontFamily = Archivo)
    CompositionLocalProvider(LocalColori provides c) {
        MaterialTheme(
            schema,
            typography = Typography(
                headlineSmall = t.headlineSmall.a(), titleLarge = t.titleLarge.a(), titleMedium = t.titleMedium.a(),
                bodyLarge = t.bodyLarge.a(), bodyMedium = t.bodyMedium.a(), bodySmall = t.bodySmall.a(),
                labelLarge = t.labelLarge.a(), labelMedium = t.labelMedium.a(), labelSmall = t.labelSmall.a(),
            ),
            content = contenuto,
        )
    }
}
