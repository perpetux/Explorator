package com.perpetux.explorator.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.perpetux.explorator.Fine
import com.perpetux.explorator.Modello
import com.perpetux.explorator.Trascinamento
import kotlin.math.abs

private val LATO = 92.dp
private val VENTAGLIO = listOf(0f, -8f, 7f)

/** I file sotto il dito: volano lì dai loro posti, si inclinano nel verso in cui vanno, sentono la linguetta e poi cadono o tornano. */
@Composable
fun Mazzetto(m: Modello, t: Trascinamento) {
    val c = LocalColori.current
    val volo = m.volo
    val raccolti = remember { Animatable(0f) }
    val caduta = remember { Animatable(0f) }
    var inclina by remember { mutableFloatStateOf(0f) }
    val presa by animateFloatAsState(if (m.presa) 1f else 0f, spring(.7f, Spring.StiffnessMedium))
    LaunchedEffect(volo) {
        when (volo?.fine) {
            null, Fine.ATTENDE -> raccolti.animateTo(1f, tween(220, easing = Posa))
            Fine.CADE -> { caduta.animateTo(1f, tween(240)); m.posato(volo) }
            Fine.TORNA -> { raccolti.animateTo(0f, tween(260, easing = Posa)); m.posato(volo) }
        }
    }
    LaunchedEffect(volo == null) {
        // Con le animazioni di Android spente il mazzetto segue il dito e basta.
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var x = m.dito.x
        while (volo == null || abs(inclina) > .1f) withFrameNanos {
            val passo = if (volo == null) m.dito.x - x else 0f
            x = m.dito.x
            inclina += ((passo * .9f).coerceIn(-14f, 14f) - inclina) * .16f
        }
    }
    for (i in t.prime.indices.reversed()) {
        val (voce, posto) = t.prime[i]
        Box(
            Modifier.graphicsLayer {
                val lato = LATO.toPx()
                // Sopra il dito, così si vede cosa c'è sotto.
                var centro = m.dito - Offset(0f, 54.dp.toPx())
                m.calamita?.let { centro = lerp(centro, Offset(it.center.x, it.top - 6.dp.toPx()), lerp(m.tiro.forza * .3f, .85f, presa)) }
                val meta = volo?.dove
                if (meta != null && !meta.chiave.toString().startsWith("pannello")) centro = lerp(centro, meta.posto.center, caduta.value)
                var grande = (1 - .35f * presa) * (1 - .75f * caduta.value)
                val r = raccolti.value
                if (posto != null) {
                    // Negli elenchi la figura è a sinistra della riga.
                    val alto = minOf(posto.width, posto.height)
                    val da = if (posto.width > 2.5f * posto.height) Offset(posto.left + alto / 2, posto.center.y) else posto.center
                    centro = lerp(da, centro, r)
                    grande *= lerp(alto / lato, 1f, r)
                }
                translationX = centro.x - lato / 2
                translationY = centro.y - lato / 2
                scaleX = grande
                scaleY = grande
                rotationZ = (3 + VENTAGLIO[i] + inclina) * r
                alpha = (1 - caduta.value * caduta.value) * if (posto == null || volo?.fine == Fine.TORNA) minOf(1f, r * 3) else 1f
            }.size(LATO).shadow(14.dp, RoundedCornerShape(10.dp)).border(3.dp, c.accento, RoundedCornerShape(10.dp)).background(c.superficie),
        ) {
            Anteprima(voce, Modifier.fillMaxSize())
            if (i == 0 && t.percorsi.size > 1) Text(
                "${t.percorsi.size}",
                Modifier.align(Alignment.TopEnd).padding(7.dp).background(c.ambra, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 1.dp),
                color = c.suAmbra, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            )
        }
    }
}
