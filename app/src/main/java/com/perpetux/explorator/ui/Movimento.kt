package com.perpetux.explorator.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.perpetux.explorator.Pannello
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Parte svelta e si posa piano: la stessa curva delle altre app della famiglia. */
val Posa = CubicBezierEasing(.2f, .8f, .2f, 1f)

const val LARGA = .98f
const val MEDIA = .965f
const val PICCOLA = .92f

/** Cede sotto il dito e torna; un tocco veloce arriva comunque in fondo, altrimenti non si vedrebbe. */
@Composable
fun Modifier.cede(tocco: InteractionSource, quanto: Float): Modifier {
    val scala = remember { Animatable(1f) }
    LaunchedEffect(tocco, quanto) {
        var giu: Job? = null
        var su: Job? = null
        tocco.interactions.collect {
            when (it) {
                is PressInteraction.Press -> { su?.cancel(); giu = launch { scala.animateTo(quanto, tween(90)) } }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    val prima = giu
                    su = launch { prima?.join(); scala.animateTo(1f, tween(220, easing = Posa)) }
                }
            }
        }
    }
    return graphicsLayer { scaleX = scala.value; scaleY = scala.value }
}

/** Il contenuto di una cartella entra da destra aprendola e da sinistra tornando indietro, quando c'è qualcosa da mostrare. */
@Composable
fun Modifier.entrata(p: Pannello, pronta: Boolean): Modifier {
    val passaggio = p.passaggio
    val x = remember(passaggio) { Animatable(if (passaggio.verso == 0) 1f else 0f) }
    LaunchedEffect(passaggio, pronta) { if (pronta) x.animateTo(1f, tween(240, easing = Posa)) }
    return graphicsLayer {
        translationX = (1 - x.value) * passaggio.verso * 56.dp.toPx()
        alpha = x.value
    }
}
