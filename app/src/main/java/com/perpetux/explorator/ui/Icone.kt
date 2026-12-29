package com.perpetux.explorator.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private fun icona(tracciato: String, spessore: Float = 1.7f) = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).addPath(
    pathData = PathParser().parsePathString(tracciato).toNodes(),
    stroke = SolidColor(Color.Black),
    strokeLineWidth = spessore,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round,
).build()

/** Interno pieno della cartella: sta sotto il contorno [Icone.cart]. */
private fun pieno(tracciato: String) = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).addPath(pathData = PathParser().parsePathString(tracciato).toNodes(), fill = SolidColor(Color.Black)).build()

object Icone {
    val cartPiena = pieno("M3 6.5h6l2 2.5h10v10H3z")
    val giu = icona("M12 5v14M7 14l5 5 5-5")
    val su = icona("M12 19V5M7 10l5-5 5 5")
    val cart = icona("M3 6.5h6l2 2.5h10v10H3z")
    val img = icona("M4 5h16v14H4zM4 16l5-5 4 4 2-2 5 4M15.5 9h.01")
    val vid = icona("M4 6h16v12H4zM10 9.5v5l4.5-2.5z")
    val aud = icona("M9 18V6l10-2v12M9 18a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0M19 16a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0")
    val doc = icona("M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6")
    val zip = icona("M6 3h12v18H6zM12 3v3M12 8v2M12 12v2M10.5 16h3v2.500h-3z")
    val tel = icona("M7 2.500h10v19H7zM11 18.500h2")
    val aereo = icona("M3 11.500 21 4l-3.500 16-6-4.500L9 19v-5.500L21 4")
    val srv = icona("M4 4h16v6.500H4zM4 13.500h16V20H4zM7.500 7.200h.01M7.500 16.800h.01")
    val nas = icona("M5 3h14v18H5zM5 16h14M9 6.500v6M15 6.500v6M8.500 18.500h.01")
    val cerca = icona("M10.500 4a6.500 6.500 0 1 1 0 13 6.500 6.500 0 0 1 0-13M15.500 15.500 20 20")
    val menu = icona("M12 5.5h.01M12 12h.01M12 18.5h.01", 3f)
    val imp = icona("M4 7h8.500M17.500 7H20M4 17h2.500M11.500 17H20M17.500 7a2.500 2.500 0 1 1-5 0 2.500 2.500 0 0 1 5 0M11.500 17a2.500 2.500 0 1 1-5 0 2.500 2.500 0 0 1 5 0")
    val aspetto = icona("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M12 3v18M12 7.500h7.500M12 12h9M12 16.500h7.500")
    val info = icona("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M12 11v5.500M12 7.500h.01")
    val avanti = icona("M9 6l6 6-6 6")
    val puntina = icona("M9 4h6l-.8 6.500 3.300 3.500h-11l3.300-3.500zM12 14v6.500")
    val puntinaPiena = pieno("M9 4h6l-.8 6.500 3.300 3.500h-11l3.300-3.500z")
    val ripristina = icona("M5 9h9a5 5 0 0 1 0 10H8M8.500 5.500 5 9l3.500 3.500")
    val giuPiccolo = icona("M7 10l5 5 5-5")
    val fonti = icona("M4 5h16v5H4zM4 14h16v5H4zM7 7.500h.01M7 16.500h.01")
    val scambia = icona("M4 9h15M15 5l4 4-4 4M20 15H5M9 11l-4 4 4 4")
    val gruppo = icona("M9 5a3 3 0 1 1 0 6 3 3 0 0 1 0-6M3 19c0-3.500 2.700-5.500 6-5.500s6 2 6 5.500M16 5.300a3 3 0 0 1 0 5.400M17.500 13.800c2.200.7 3.500 2.500 3.500 5.200")
    val segnalibro = icona("M7 4h10v16l-5-4-5 4z")
    val piu = icona("M12 5v14M5 12h14")
    val copia = icona("M8 8h12v12H8zM16 8V4H4v12h4")
    val sposta = icona("M4 12h15M13 6l6 6-6 6")
    val cest = icona("M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13")
    val matita = icona("M4 20l1-4L16 5l3 3L8 19z")
    val ind = icona("M19 12H5M11 6l-6 6 6 6")
    val usb = icona("M8 10h8v10H8zM10 10V4h4v6M11 6.500h.01M13 6.500h.01")
    val intervallo = icona("M5 4h14M5 20h14M12 7.500v9M9 10l3-3 3 3M9 14l3 3 3-3")
    val sd = icona("M7 3h8l3 3v15H7zM10 6v3M13 6v3")
    val spunta = icona("M5 12.5l4.5 4.5L19 7.5")
    val chiudi = icona("M6 6l12 12M18 6L6 18")
    val pausa = icona("M9 5v14M15 5v14")
    val riprendi = icona("M8 5l11 7-11 7z")
    val griglia = icona("M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z")
    val elenco = icona("M4 6h16M4 12h16M4 18h16")
    val due = icona("M3 5h18v14H3zM3 12h18")
    val condividi = icona("M12 15V4M8 7.5L12 4l4 3.5M5 12v8h14v-8")
    val incolla = icona("M8 5H5v16h14V5h-3M9 3h6v4H9z")
    val scarica = icona("M12 4v11M7.5 11l4.5 4.5L16.500 11M5 20h14")
    val tutto = icona("M4 4h16v16H4zM8 12.5l3 3 5.500-6.500")
    val file = icona("M6 3h8l4 4v14H6zM14 3v4h4")
}
