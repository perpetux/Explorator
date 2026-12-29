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

/** Stile Carta con accento albicocca. [ambra] solo per scelto, fatto e avanzamento. [segno] è l'accento per icone e testi, abbastanza scuro da leggersi sul chiaro. */
data class Colori(
    val sfondo: Color, val testo: Color, val secondario: Color, val superficie: Color, val barra: Color,
    val traccia: Color, val accento: Color, val suAccento: Color, val segno: Color, val linea: Color,
    val ambra: Color = Color(0xFFF5A800), val suAmbra: Color = Color(0xFF1F1C18),
)

val Chiaro = Colori(
    Color(0xFFF7F3EC), Color(0xFF1F1C18), Color(0xFF6A6257), Color(0xFFFFFCF6), Color(0xFFEBE4D7),
    Color(0xFFD5CBB8), Color(0xFFFFAB7A), Color(0xFF3A1800), Color(0xFFA8431A), Color(0xFFE2DACB),
)
val Scuro = Colori(
    Color(0xFF181512), Color(0xFFF7F3EC), Color(0xFFB0A696), Color(0xFF24201B), Color(0xFF322C25),
    Color(0xFF4A4238), Color(0xFFFFB488), Color(0xFF3A1800), Color(0xFFFFB488), Color(0xFF39322A),
)

val LocalColori = staticCompositionLocalOf { Chiaro }

@OptIn(ExperimentalTextApi::class)
private fun archivo(peso: Int) = Font(
    R.font.archivo, FontWeight(peso),
    variationSettings = FontVariation.Settings(FontVariation.weight(peso), FontVariation.width(100f)),
)

private val Archivo = FontFamily(archivo(400), archivo(500), archivo(600))
val Titoli = FontFamily(archivo(750))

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
