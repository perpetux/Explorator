package com.perpetux.explorator.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.perpetux.explorator.R
import kotlinx.coroutines.launch

/** [disegno] riceve il tempo da 0 a 1; a 1 deve bastare da fermo, perché con le animazioni spente si vede solo quello. */
private class Pagina(val titolo: Int, val testo: Int, val disegno: @Composable (Float) -> Unit)

private val pagine = listOf(
    Pagina(R.string.guida_pannelli, R.string.guida_pannelli_testo) { DuePannelli(it) },
    Pagina(R.string.guida_scelta, R.string.guida_scelta_testo) { Trascina(it) },
    Pagina(R.string.guida_telegram, R.string.guida_telegram_testo) { DaTelegram(it) },
    Pagina(R.string.guida_link, R.string.guida_link_testo) { DaLink(it) },
)

/** I gesti da conoscere, al primo avvio o dalle impostazioni. */
@Composable
fun Guida(fine: () -> Unit) {
    val c = LocalColori.current
    val stato = rememberPagerState { pagine.size }
    val ambito = rememberCoroutineScope()
    val ultima = stato.currentPage == pagine.lastIndex
    BackHandler { if (stato.currentPage == 0) fine() else ambito.launch { stato.animateScrollToPage(stato.currentPage - 1) } }
    Column(Modifier.fillMaxSize().background(c.sfondo).safeDrawingPadding()) {
        TextButton(fine, Modifier.align(Alignment.End).padding(horizontal = 8.dp, vertical = 4.dp)) {
            Text(stringResource(R.string.salta), color = c.secondario, fontSize = 16.sp)
        }
        HorizontalPager(stato, Modifier.weight(1f)) { i -> VistaPagina(pagine[i], i == stato.currentPage) }
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 8.dp, bottom = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(Modifier.clearAndSetSemantics { contentDescription = "${stato.currentPage + 1}/${pagine.size}" }, Arrangement.spacedBy(7.dp)) {
                for (i in pagine.indices) {
                    val qui = i == stato.currentPage
                    val largo by animateDpAsState(if (qui) 24.dp else 8.dp, label = "")
                    Box(Modifier.size(largo, 8.dp).background(if (qui) c.segno else c.traccia, CircleShape))
                }
            }
            Button({ if (ultima) fine() else ambito.launch { stato.animateScrollToPage(stato.currentPage + 1) } }, colors = ButtonDefaults.buttonColors(c.accento, c.suAccento)) {
                Text(stringResource(if (ultima) R.string.guida_inizia else R.string.guida_avanti), Modifier.padding(horizontal = 6.dp, vertical = 6.dp), fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun VistaPagina(p: Pagina, attiva: Boolean) = BoxWithConstraints(Modifier.fillMaxSize()) {
    if (maxWidth > maxHeight) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Disegno(p, attiva, Modifier.weight(1f).fillMaxHeight())
        Testi(p, Modifier.weight(1f))
    } else Column(Modifier.fillMaxSize()) {
        Disegno(p, attiva, Modifier.weight(1f).fillMaxWidth())
        Testi(p, Modifier.fillMaxWidth().heightIn(min = 190.dp))
    }
}

@Composable
private fun Testi(p: Pagina, mod: Modifier) = Column(mod.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp)) {
    val c = LocalColori.current
    Text(
        stringResource(p.titolo), Modifier.semantics { heading() }, color = c.testo,
        fontFamily = Titoli, fontWeight = FontWeight(680), fontSize = 30.sp, lineHeight = 34.sp,
    )
    Spacer(Modifier.height(10.dp))
    Text(stringResource(p.testo), color = c.secondario, fontSize = 17.sp, lineHeight = 24.sp)
}

private val LARGO = 280.dp
private val ALTO = 260.dp

/** Le figure sono disegnate su [LARGO]×[ALTO] e si adattano allo spazio. */
@Composable
private fun Disegno(p: Pagina, attiva: Boolean, mod: Modifier) = BoxWithConstraints(mod.clearAndSetSemantics {}, Alignment.Center) {
    val misura = minOf(maxWidth / LARGO, maxHeight / ALTO, 1.35f)
    // Solo la pagina che si guarda si muove.
    val t = if (attiva) {
        val giro = rememberInfiniteTransition(label = "")
        giro.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "").value
    } else .07f
    Box(Modifier.requiredSize(LARGO, ALTO).scale(misura).alpha(fase(t, 0f, .06f))) { p.disegno(t) }
}

/** Quanto è avanti, da 0 a 1, ciò che succede fra [da] e [a]. */
private fun fase(t: Float, da: Float, a: Float) = FastOutSlowInEasing.transform(((t - da) / (a - da)).coerceIn(0f, 1f))

@Composable
private fun Tessera(x: Dp, y: Dp, lato: Dp, icona: ImageVector, mod: Modifier = Modifier, scelta: Float = 0f, fondo: Color = LocalColori.current.superficie, misura: Float = 1f) {
    val c = LocalColori.current
    Box(
        mod.offset(x, y).size(lato).scale(misura).background(fondo, RoundedCornerShape(13.dp)).border(3.dp, c.accento.copy(alpha = scelta), RoundedCornerShape(13.dp)),
        Alignment.Center,
    ) {
        Icon(icona, null, Modifier.size(lato * .38f), tint = c.segno)
        if (scelta > 0) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).scale(scelta).background(c.accento, CircleShape), Alignment.Center) {
            Icon(Icone.spunta, null, Modifier.size(14.dp), tint = c.suAccento)
        }
    }
}

/** Le due linguette in basso; [quale] va da 0 (sinistra aperta) a 1. */
@Composable
private fun Linguette(quale: Float, sinistra: ImageVector, destra: ImageVector, sopra: Float = 0f) {
    val c = LocalColori.current
    Box(Modifier.offset(0.dp, 196.dp).size(LARGO, 64.dp).background(c.barra, RoundedCornerShape(20.dp))) {
        Box(Modifier.offset(lerp(6.dp, 143.dp, quale), 6.dp).size(131.dp, 52.dp).background(c.accento, RoundedCornerShape(14.dp)))
        Box(Modifier.offset(143.dp, 6.dp).size(131.dp, 52.dp).border(3.dp, c.segno.copy(alpha = sopra), RoundedCornerShape(14.dp)))
        for ((i, icona) in listOf(sinistra, destra).withIndex()) Box(Modifier.offset(if (i == 0) 6.dp else 143.dp, 6.dp).size(131.dp, 52.dp), Alignment.Center) {
            Icon(icona, null, Modifier.size(24.dp), tint = lerp(c.testo, c.suAccento, if (i == 0) 1 - quale else quale))
        }
    }
}

/** Il dito che tocca. */
@Composable
private fun Dito(x: Dp, y: Dp, forza: Float) {
    val c = LocalColori.current
    Box(Modifier.offset(x - 22.dp, y - 22.dp).size(44.dp).scale(1.5f - .5f * forza).alpha(forza).background(c.segno.copy(alpha = .28f), CircleShape).border(2.dp, c.segno, CircleShape))
}

@Composable
private fun DuePannelli(t: Float) {
    val quale = fase(t, .3f, .42f)
    for (r in 0..1) for (k in 0..2) {
        Tessera(96.dp * k, 96.dp * r, 88.dp, Icone.cart, Modifier.alpha(1 - quale))
        Tessera(96.dp * k, 96.dp * r, 88.dp, Icone.img, Modifier.alpha(quale))
    }
    Linguette(quale, Icone.tel, Icone.sd)
    Dito(208.dp, 228.dp, fase(t, .16f, .28f) * (1 - fase(t, .46f, .56f)))
}

@Composable
private fun Trascina(t: Float) {
    val scelta = fase(t, .2f, .28f)
    val via = fase(t, .4f, .66f)
    for (r in 0..1) for (k in 0..2) if (r != 0 || k != 0) Tessera(96.dp * k, 96.dp * r, 88.dp, if ((r + k) % 2 == 0) Icone.doc else Icone.img)
    Linguette(0f, Icone.tel, Icone.sd, via)
    val x = lerp(0.dp, 164.dp, via)
    val y = lerp(0.dp, 158.dp, via)
    Tessera(x, y, 88.dp, Icone.doc, scelta = scelta, fondo = LocalColori.current.barra, misura = 1 - .25f * via)
    Dito(x + 44.dp, y + 52.dp, fase(t, .08f, .2f) * (1 - fase(t, .74f, .84f)))
}

@Composable
private fun DaTelegram(t: Float) {
    val c = LocalColori.current
    Box(Modifier.size(LARGO, 104.dp).background(c.superficie, RoundedCornerShape(18.dp))) {
        Icon(Icone.aereo, null, Modifier.offset(20.dp, 34.dp).size(36.dp), tint = c.segno)
        for ((i, icona) in listOf(Icone.vid, Icone.aud, Icone.doc).withIndex()) Tessera(84.dp + 62.dp * i, 24.dp, 56.dp, icona, fondo = c.barra)
    }
    Box(Modifier.offset(0.dp, 156.dp).size(LARGO, 104.dp).background(c.superficie, RoundedCornerShape(18.dp))) {
        Icon(Icone.tel, null, Modifier.offset(20.dp, 34.dp).size(36.dp), tint = c.segno)
    }
    for ((i, icona) in listOf(Icone.vid, Icone.aud, Icone.doc).withIndex()) {
        val giu = fase(t, .16f + .14f * i, .4f + .14f * i)
        Tessera(84.dp + 62.dp * i, lerp(24.dp, 180.dp, giu), 56.dp, icona, Modifier.alpha(if (giu > 0) 1f else 0f), fase(t, .4f + .14f * i, .46f + .14f * i), c.barra)
    }
}

@Composable
private fun DaLink(t: Float) {
    val c = LocalColori.current
    val premi = fase(t, .1f, .2f) * (1 - fase(t, .3f, .38f))
    Row(
        Modifier.size(LARGO, 64.dp).background(c.barra, RoundedCornerShape(20.dp)).padding(start = 20.dp, end = 6.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Text("https://", Modifier.weight(1f), color = c.testo, fontSize = 18.sp, maxLines = 1)
        Box(Modifier.size(52.dp).background(c.accento, RoundedCornerShape(14.dp)), Alignment.Center) { Icon(Icone.condividi, null, Modifier.size(24.dp), tint = c.suAccento) }
    }
    Dito(248.dp, 32.dp, premi)
    for ((i, x) in listOf(Icone.vid to "MP4", Icone.aud to "MP3", Icone.img to "JPG").withIndex()) {
        val giu = fase(t, .3f + .1f * i, .52f + .1f * i)
        Column(
            Modifier.offset(96.dp * i, lerp(70.dp, 116.dp, giu)).alpha(giu).size(88.dp, 116.dp).background(c.superficie, RoundedCornerShape(13.dp)),
            Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            Icon(x.first, null, Modifier.size(34.dp), tint = c.segno)
            Text(x.second, color = c.testo, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
