package com.perpetux.explorator

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.hypot

/** Quanto una linguetta tira i file trascinati: [forza] da 0 a 1, [presa] quando li ha agganciati. */
data class Tiro(val forza: Float = 0f, val presa: Boolean = false)

private const val SENTE = 90f
private const val AGGANCIA = 40f
// Più lontano di dove aggancia: sul confine il dito che trema non deve prendere e lasciare di continuo.
private const val STACCA = 58f

fun distanza(r: Rect, p: Offset) = hypot(maxOf(r.left - p.x, 0f, p.x - r.right), maxOf(r.top - p.y, 0f, p.y - r.bottom))

/** [suCartella]: il dito è su una cartella dell'elenco, che vince sulla linguetta vicina; [dp] è la densità dello schermo. */
fun calamita(dito: Offset, linguetta: Rect, eraPresa: Boolean, suCartella: Boolean, dp: Float): Tiro {
    val d = distanza(linguetta, dito) / dp
    if (d > 0 && suCartella || d >= SENTE) return Tiro()
    val f = ((SENTE - d) / (SENTE - AGGANCIA)).coerceIn(0f, 1f)
    return Tiro(f * f, d <= if (eraPresa) STACCA else AGGANCIA)
}

/** 1 se da [prima] a [dopo] si entra, -1 se si torna verso le fonti (nullo), 0 se si resta. */
fun verso(prima: String?, dopo: String?) = when {
    prima == dopo -> 0
    dopo == null || prima != null && prima.startsWith("$dopo/") -> -1
    else -> 1
}

/** Dove porta «indietro»: da una cartella aperta dalle fonti si torna alle fonti (nullo), dalle altre a quella sopra. */
fun sopra(cartella: String, entrata: String?, volume: String?): String? =
    if (cartella == entrata || cartella == volume) null else cartella.substringBeforeLast('/').ifEmpty { null }
