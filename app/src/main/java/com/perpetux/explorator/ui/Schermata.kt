package com.perpetux.explorator.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perpetux.explorator.Modello
import com.perpetux.explorator.Pannello
import com.perpetux.explorator.R
import com.perpetux.explorator.nucleo.frazione
import kotlinx.coroutines.launch

@Composable
fun Benvenuto(chiedi: () -> Unit) {
    val c = LocalColori.current
    Column(
        Modifier.fillMaxSize().background(c.sfondo).safeDrawingPadding(),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Text("Explorator", color = c.testo, fontFamily = Titoli, fontWeight = FontWeight(680), fontSize = 40.sp)
        Spacer(Modifier.height(28.dp))
        Button(chiedi, colors = ButtonDefaults.buttonColors(c.accento, c.suAccento)) {
            Text(stringResource(R.string.permesso), Modifier.padding(vertical = 6.dp), fontSize = 16.sp)
        }
    }
}

/** Rende l'elemento una destinazione del trascinamento finché è sullo schermo. */
@Composable
fun Modifier.destinazione(m: Modello, chiave: Any, cartella: String?): Modifier {
    DisposableEffect(chiave, cartella) { onDispose { m.bersagli.remove(chiave) } }
    return if (cartella == null) this
    else onGloballyPositioned { m.bersagli[chiave] = it.boundsInRoot() to cartella }
}

@Composable
fun Tasto(icona: ImageVector, nome: String, m: Modifier = Modifier, azione: () -> Unit) {
    Box(
        m.size(48.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = azione)
            .semantics { contentDescription = nome },
        Alignment.Center,
    ) { Icon(icona, null, Modifier.size(22.dp), tint = LocalColori.current.testo) }
}

@Composable
fun Schermata(m: Modello, chiediNotifiche: () -> Unit) = CompositionLocalProvider(LocalAnteprime provides m.anteprime) {
    val c = LocalColori.current
    val attivita = LocalActivity.current
    val attivitaRisorse by rememberUpdatedState(LocalContext.current)
    val avvisi = remember { SnackbarHostState() }
    val lavori by m.coda.lavori.collectAsState()
    LaunchedEffect(Unit) { m.messaggi.collect { avvisi.currentSnackbarData?.dismiss()
            // Un avviso nuovo sostituisce il precedente senza aspettare che scada.
            launch {
                val r = avvisi.showSnackbar(
                    it.testo, it.azione?.let(attivitaRisorse::getString), duration = if (it.azione != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
                if (r == SnackbarResult.ActionPerformed) it.fai()
            }
        }
    }
    LaunchedEffect(lavori.isNotEmpty()) { if (lavori.isNotEmpty()) chiediNotifiche() }
    BackHandler { if (!m.indietro()) attivita?.moveTaskToBack(true) }

    BoxWithConstraints(Modifier.fillMaxSize().background(c.sfondo)) {
        val affiancati = maxWidth >= 600.dp
        val larghezza = constraints.maxWidth.toFloat()
        val altezza = constraints.maxHeight.toFloat()
        val due = affiancati || m.dueInVerticale
        val alto = Modifier.statusBarsPadding()
        // Spazio coperto dalle barre: gli elenchi ci scorrono sotto ma possono sempre salire oltre.
        var coperto by remember { mutableIntStateOf(0) }
        val fondo = with(LocalDensity.current) { coperto.toDp() } + 8.dp
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            if (affiancati) Row(Modifier.fillMaxSize()) {
                VistaPannello(m, m.pannelli[0], due, fondo, Modifier.weight(m.divisione).then(alto))
                BarraCentrale(m) { m.divisione = (m.divisione + it / larghezza).coerceIn(.25f, .75f) }
                VistaPannello(m, m.pannelli[1], due, fondo, Modifier.weight(1 - m.divisione).then(alto))
            } else if (due) Column(Modifier.fillMaxSize().then(alto)) {
                VistaPannello(m, m.pannelli[0], due, 8.dp, Modifier.weight(m.divisioneV))
                Divisorio(m) { m.divisioneV = (m.divisioneV + it / altezza).coerceIn(.25f, .7f) }
                VistaPannello(m, m.pannelli[1], due, fondo, Modifier.weight(1 - m.divisioneV))
            } else VistaPannello(m, m.pannelli[m.attivo], due, fondo, alto)

            Column(
                Modifier.align(Alignment.BottomCenter).onSizeChanged { coperto = it.height }
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            ) {
                if (!m.cestino && !m.impostazioni) SnackbarHost(avvisi)
                if (lavori.isNotEmpty()) Trasferimento(m, lavori.size)
                val p = m.pannelli[m.attivo]
                when {
                    p.selezione.isNotEmpty() -> BarraAzioni(m, p, due)
                    m.appunti != null -> BarraIncolla(m, p)
                    !affiancati -> BarraFonti(m)
                }
            }
        }
        m.trascinamento?.let { Fantasma(m) }
        AnimatedVisibility(
            m.impostazioni, enter = fadeIn(tween(160)) + slideInHorizontally(tween(220)) { it / 8 },
            exit = fadeOut(tween(120)) + slideOutHorizontally(tween(180)) { it / 8 },
        ) { Impostazioni(m, affiancati) }
        AnimatedVisibility(
            m.cestino, enter = fadeIn(tween(160)) + slideInHorizontally(tween(220)) { it / 8 },
            exit = fadeOut(tween(120)) + slideOutHorizontally(tween(180)) { it / 8 },
        ) { VistaCestino(m) }
        // Sopra il cestino e le impostazioni gli avvisi si vedono comunque.
        if (m.cestino || m.impostazioni) SnackbarHost(avvisi, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
    }
    Dialoghi(m)
}

@Composable
private fun Fantasma(m: Modello) {
    val c = LocalColori.current
    val t = m.trascinamento ?: return
    Box(
        Modifier.graphicsLayer { translationX = m.dito.x - 46.dp.toPx(); translationY = m.dito.y - 100.dp.toPx() }
            .rotate(3f).size(92.dp).shadow(14.dp, RoundedCornerShape(10.dp))
            .border(3.dp, c.accento, RoundedCornerShape(10.dp)).background(c.superficie),
    ) {
        Anteprima(t.prima, Modifier.fillMaxSize())
        if (t.percorsi.size > 1) Text(
            "${t.percorsi.size}",
            Modifier.align(Alignment.TopEnd).padding(7.dp).background(c.accento, RoundedCornerShape(6.dp))
                .padding(horizontal = 7.dp, vertical = 1.dp),
            color = c.suAccento, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
        )
    }
}

@Composable
private fun IconeFonti(m: Modello) {
    val c = LocalColori.current
    val p = m.pannelli[m.attivo]
    val qui = p.cartella?.let { x ->
        m.luoghi.filter { (x + "/").startsWith(it.percorso + "/") }.maxByOrNull { it.percorso.length }
    }
    for (l in m.luoghi) {
        val sopra = m.trascinamento != null && m.bersaglio == l.percorso
        Box(
            Modifier.destinazione(m, "fonte" to l.percorso, l.percorso).size(48.dp).clip(RoundedCornerShape(13.dp))
                .background(if (l == qui) c.accento else c.barra)
                .border(if (sopra) 3.dp else 0.dp, if (sopra) c.segno else c.barra.copy(alpha = 0f), RoundedCornerShape(13.dp))
                .clickable(role = Role.Button) { m.vai(p, l.percorso) }.semantics { contentDescription = l.nome },
            Alignment.Center,
        ) {
            // I preferiti si distinguono dalle iniziali: con la stessa icona sarebbero tutti uguali.
            if (l.preferito) Text(
                l.nome.trimStart('.').take(2).replaceFirstChar { it.uppercase() }, color = if (l == qui) c.suAccento else c.testo,
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            ) else Icon(l.icona, null, Modifier.size(22.dp), tint = if (l == qui) c.suAccento else c.testo)
        }
    }
}

@Composable
private fun BarraCentrale(m: Modello, sposta: (Float) -> Unit) {
    val c = LocalColori.current
    Column(
        Modifier.width(60.dp).fillMaxHeight().background(c.barra).statusBarsPadding()
            .draggable(rememberDraggableState(sposta), Orientation.Horizontal, onDragStopped = { m.salvaDivisione() })
            .verticalScroll(rememberScrollState()),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) { IconeFonti(m) }
}

/** Maniglia tra i due pannelli in verticale. */
@Composable
private fun Divisorio(m: Modello, sposta: (Float) -> Unit) {
    val c = LocalColori.current
    Box(
        Modifier.fillMaxWidth().height(20.dp).background(c.superficie)
            .draggable(rememberDraggableState(sposta), Orientation.Vertical, onDragStopped = { m.salvaDivisione() }),
        Alignment.Center,
    ) { Box(Modifier.size(36.dp, 4.dp).background(c.traccia, RoundedCornerShape(2.dp))) }
}

@Composable
fun Barra(contenuto: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)
            .shadow(8.dp, RoundedCornerShape(20.dp)).background(LocalColori.current.barra).heightIn(min = 60.dp),
        Arrangement.SpaceAround, Alignment.CenterVertically, contenuto,
    )
}

@Composable
private fun BarraFonti(m: Modello) = Barra {
    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), Arrangement.spacedBy(10.dp)) {
        IconeFonti(m)
    }
    Tasto(Icone.due, stringResource(R.string.due_pannelli)) { m.cambiaDue() }
    Spacer(Modifier.width(8.dp))
}

@Composable
fun Trasferimento(m: Modello, quanti: Int) {
    val c = LocalColori.current
    val l = m.coda.lavori.collectAsState().value.firstOrNull() ?: return
    val a by l.avanzamento.collectAsState()
    val pausa by m.coda.pausa.collectAsState()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).shadow(8.dp, RoundedCornerShape(16.dp))
            .background(c.superficie).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row {
                Text(
                    if (pausa) stringResource(R.string.in_pausa) else a.nome, Modifier.weight(1f), color = c.testo,
                    fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                )
                Text(
                    "${(a.frazione() * 100).toInt()}%" + if (quanti > 1) " · " + m.plurale(R.plurals.in_attesa, quanti - 1) else "",
                    Modifier.padding(start = 12.dp), color = c.secondario, fontSize = 13.sp,
                )
            }
            Progresso(a.frazione(), Modifier.padding(top = 7.dp))
        }
        Spacer(Modifier.width(6.dp))
        Tasto(if (pausa) Icone.riprendi else Icone.pausa, stringResource(if (pausa) R.string.riprendi else R.string.pausa)) {
            m.coda.pausa.value = !pausa
        }
        Tasto(Icone.chiudi, stringResource(R.string.annulla)) { m.coda.annulla(l) }
    }
}

@Composable
fun Progresso(f: Float, mod: Modifier = Modifier) {
    val c = LocalColori.current
    Box(mod.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(c.traccia)) {
        Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(c.segno, RoundedCornerShape(3.dp)))
    }
}

@Composable
fun RowScope.Comando(icona: ImageVector, nome: String, azione: () -> Unit) {
    val c = LocalColori.current
    Column(
        Modifier.weight(1f).heightIn(min = 62.dp).clickable(role = Role.Button, onClick = azione).padding(vertical = 8.dp),
        Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Icon(icona, null, Modifier.size(22.dp), tint = c.testo)
        Text(nome, color = c.testo, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BarraIncolla(m: Modello, p: Pannello) = Barra {
    val n = m.appunti?.percorsi?.size ?: 0
    Text(
        m.plurale(R.plurals.elementi, n), Modifier.weight(1f).padding(start = 18.dp),
        color = LocalColori.current.testo, fontSize = 15.sp,
    )
    if (p.cartella != null) Comando(Icone.incolla, stringResource(R.string.incolla)) { m.incolla(p) }
    Comando(Icone.chiudi, stringResource(R.string.annulla)) { m.appunti = null }
}
