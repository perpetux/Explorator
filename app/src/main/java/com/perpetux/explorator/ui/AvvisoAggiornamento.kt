package com.perpetux.explorator.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perpetux.explorator.Aggiornatore
import com.perpetux.explorator.Nuova
import com.perpetux.explorator.R

@Composable
fun AvvisoAggiornamento(a: Aggiornatore) = AnimatedVisibility(
    a.visibile, enter = fadeIn(tween(200)) + expandVertically(tween(240)), exit = fadeOut(tween(120)) + shrinkVertically(tween(180)),
) {
    val c = LocalColori.current
    // Resta l'ultima anche mentre l'avviso si chiude.
    val ultima = remember { arrayOfNulls<Nuova>(1) }
    a.nuova?.let { ultima[0] = it }
    val n = ultima[0] ?: return@AnimatedVisibility
    val forma = RoundedCornerShape(22.dp)
    val avanza = a.avanza
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(forma).background(c.superficie).border(1.dp, c.linea, forma)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        SegnoAggiornamento(avanza != null, a.pronto != null)
        Column(Modifier.weight(1f)) {
            Text("${n.versione} (${n.build})", color = c.testo, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (avanza != null) Progresso(avanza, Modifier.padding(top = 7.dp))
            else if (a.esito == Aggiornatore.Esito.ERRORE) Text(stringResource(R.string.senza_rete), color = c.secondario, fontSize = 12.5.sp)
        }
        if (avanza != null) Text("${(avanza * 100).toInt()}%", Modifier.padding(end = 12.dp), color = c.secondario, fontSize = 14.sp)
        else {
            Button({ a.aggiorna() }, colors = ButtonDefaults.buttonColors(c.accento, c.suAccento)) { Text(stringResource(R.string.aggiorna_ora)) }
            Tasto(Icone.chiudi, stringResource(R.string.chiudi)) { a.chiudi() }
        }
    }
}

/** La freccia cade nel cerchio finché scarica, poi diventa una spunta. */
@Composable
private fun SegnoAggiornamento(scarica: Boolean, fatto: Boolean) {
    val c = LocalColori.current
    Box(Modifier.size(38.dp).clip(CircleShape).background(c.ambra), Alignment.Center) {
        AnimatedContent(fatto, transitionSpec = { (scaleIn(tween(260), .4f) + fadeIn(tween(160))) togetherWith fadeOut(tween(100)) }, label = "") { ok ->
            if (ok) Icon(Icone.spunta, null, Modifier.size(22.dp), tint = c.suAmbra)
            else if (scarica) {
                val t by rememberInfiniteTransition(label = "").animateFloat(-1f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing)), label = "")
                Icon(Icone.giu, null, Modifier.size(22.dp).graphicsLayer { translationY = t * 30.dp.toPx() }, tint = c.suAmbra)
            } else Icon(Icone.giu, null, Modifier.size(22.dp), tint = c.suAmbra)
        }
    }
}
