package com.perpetux.explorator.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perpetux.explorator.Lavoro
import com.perpetux.explorator.Modello
import com.perpetux.explorator.Pannello
import com.perpetux.explorator.R
import com.perpetux.explorator.nucleo.frazione
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun Benvenuto(chiedi: () -> Unit) {
    val c = LocalColori.current
    Column(
        Modifier.fillMaxSize().background(c.sfondo).safeDrawingPadding(),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Marchio(112.dp)
        Spacer(Modifier.height(14.dp))
        Text("Explorator", color = c.testo, fontFamily = Titoli, fontWeight = FontWeight(750), fontSize = 40.sp)
        Spacer(Modifier.height(28.dp))
        Button(chiedi, colors = ButtonDefaults.buttonColors(c.accento, c.suAccento)) {
            Text(stringResource(R.string.permesso), Modifier.padding(vertical = 6.dp), fontSize = 16.sp)
        }
    }
}

/** L'icona dell'app senza fondo; di notte ha le masse schiarite. */
@Composable
fun Marchio(misura: Dp) = Image(
    painterResource(if (LocalColori.current == Scuro) R.drawable.marchio_notte else R.drawable.marchio), null, Modifier.size(misura),
)

/** Rende l'elemento una destinazione del trascinamento finché è sullo schermo. */
@Composable
fun Modifier.destinazione(m: Modello, chiave: Any, cartella: String?): Modifier {
    DisposableEffect(chiave, cartella) { onDispose { m.bersagli.remove(chiave) } }
    return if (cartella == null || m.fonteDi(cartella).solaLettura) this
    else onGloballyPositioned { m.bersagli[chiave] = it to cartella }
}

@Composable
fun Tasto(icona: ImageVector, nome: String, m: Modifier = Modifier, azione: () -> Unit) =
    TastoCon(nome, m, azione) { Icon(icona, null, Modifier.size(22.dp), tint = LocalColori.current.testo) }

/** Un tasto la cui icona si trasforma. */
@Composable
fun TastoVivo(coppia: Coppia, seconda: Boolean, nome: String, azione: () -> Unit) =
    TastoCon(nome, Modifier, azione) { IconaViva(coppia, seconda, 22.dp, LocalColori.current.testo) }

@Composable
private fun TastoCon(nome: String, m: Modifier, azione: () -> Unit, icona: @Composable () -> Unit) {
    val tocco = remember { MutableInteractionSource() }
    Box(
        m.size(48.dp).cede(tocco, PICCOLA).clip(RoundedCornerShape(14.dp)).clickable(tocco, LocalIndication.current, role = Role.Button, onClick = azione)
            .semantics { contentDescription = nome },
        Alignment.Center,
    ) { icona() }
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
                VistaPannello(m, m.pannelli[0], due, affiancati, fondo, Modifier.weight(m.divisione).then(alto))
                BarraCentrale(m) { m.divisione = (m.divisione + it / larghezza).coerceIn(.25f, .75f) }
                VistaPannello(m, m.pannelli[1], due, affiancati, fondo, Modifier.weight(1 - m.divisione).then(alto))
            } else if (due) Column(Modifier.fillMaxSize().then(alto)) {
                VistaPannello(m, m.pannelli[0], due, affiancati, 8.dp, Modifier.weight(m.divisioneV))
                Divisorio(m) { m.divisioneV = (m.divisioneV + it / altezza).coerceIn(.25f, .7f) }
                VistaPannello(m, m.pannelli[1], due, affiancati, fondo, Modifier.weight(1 - m.divisioneV))
            } else VistaPannello(m, m.pannelli[m.attivo], due, affiancati, fondo, alto)

            val scelta = m.pannelli[m.attivo].selezione.isNotEmpty() && m.inMano == null
            // La barra è fissa: il suo fondo arriva fino al bordo dello schermo.
            if (scelta || m.appunti != null || !affiancati) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsBottomHeight(WindowInsets.safeDrawing).background(c.sfondo),
            )
            Column(
                Modifier.align(Alignment.BottomCenter).onSizeChanged { coperto = it.height }
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            ) {
                if (!m.cestino && !m.impostazioni) SnackbarHost(avvisi)
                AvvisoAggiornamento(m.aggiornatore)
                Trasferimento(m)
                val p = m.pannelli[m.attivo]
                AnimatedContent(
                    scelta, contentAlignment = Alignment.BottomCenter,
                    // La barra delle azioni sale sopra le linguette e scende scoprendole.
                    transitionSpec = {
                        val passo = tween<IntOffset>(220, easing = Posa)
                        val t = if (targetState) slideInVertically(passo) { it } togetherWith ExitTransition.KeepUntilTransitionsFinished
                        else EnterTransition.None togetherWith slideOutVertically(passo) { it }
                        t.targetContentZIndex = if (targetState) 1f else 0f
                        t using SizeTransform(clip = false) { _, _ -> snap() }
                    },
                ) { azioni ->
                    val esce = transition.targetState != EnterExitState.Visible
                    // Mentre esce non risponde: i comandi varrebbero per una selezione che non c'è più.
                    Column(
                        if (!esce) Modifier else Modifier.pointerInput(Unit) {
                            awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
                        },
                    ) {
                        if (azioni) BarraAzioni(m, p, due) else {
                            // Con qualcosa da incollare si deve poter ancora cambiare pannello e fonte.
                            if (m.appunti != null) BarraIncolla(m, p)
                            if (!affiancati) BarraPannelli(m)
                        }
                    }
                }
            }
        }
        m.inMano?.let { key(it) { Mazzetto(m, it) } }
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
    FoglioFonti(m)
    FoglioAccesso(m)
    FoglioChat(m)
    AvvisoPubblicita(m)
    Dialoghi(m)
}

/** Divisorio dei pannelli affiancati: si trascina per ridimensionarli, si tocca per scambiarli. */
@Composable
private fun BarraCentrale(m: Modello, sposta: (Float) -> Unit) {
    val c = LocalColori.current
    val nome = stringResource(R.string.scambia)
    Box(
        Modifier.width(36.dp).fillMaxHeight().background(c.barra)
            .draggable(rememberDraggableState(sposta), Orientation.Horizontal, onDragStopped = { m.salvaDivisione() }),
        Alignment.Center,
    ) {
        Box(
            Modifier.size(36.dp, 56.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { m.scambia() }
                .semantics { contentDescription = nome },
            Alignment.Center,
        ) { Icon(Icone.scambia, null, Modifier.size(20.dp), tint = c.testo) }
    }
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
fun Barra(mod: Modifier = Modifier, sotto: DrawScope.() -> Unit = {}, contenuto: @Composable RowScope.() -> Unit) {
    val c = LocalColori.current
    Column(mod.fillMaxWidth().background(c.sfondo).drawBehind(sotto)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.linea))
        Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(horizontal = 6.dp), Arrangement.SpaceAround, Alignment.CenterVertically, contenuto)
    }
}

/** Il lavoro in corso, se dura abbastanza da leggerlo; alla fine la spunta. */
@Composable
fun Trasferimento(m: Modello) {
    val lavori by m.coda.lavori.collectAsState()
    val primo = lavori.firstOrNull()
    var ultimo by remember { mutableStateOf<Lavoro?>(null) }
    var vista by remember { mutableStateOf(false) }
    LaunchedEffect(primo == null) {
        if (primo != null) {
            delay(400)
            vista = true
        } else {
            if (ultimo?.riuscito == true) delay(650)
            vista = false
            ultimo = null
        }
    }
    if (!vista) return
    if (primo != null) SideEffect { ultimo = primo }
    val l = primo ?: ultimo?.takeIf { it.riuscito } ?: return
    key(l) { SchedaLavoro(m, l, lavori.size, primo == null) }
}

@Composable
private fun SchedaLavoro(m: Modello, l: Lavoro, quanti: Int, finito: Boolean) {
    val c = LocalColori.current
    val a by l.avanzamento.collectAsState()
    val pausa by m.coda.pausa.collectAsState()
    // Gli aggiornamenti arrivano dieci volte al secondo: in mezzo la barra scorre.
    val f by animateFloatAsState(if (finito) 1f else a.frazione(), tween(if (finito) 160 else 220, easing = LinearEasing))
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
                    "${((if (finito) 1f else a.frazione()) * 100).toInt()}%" + if (quanti > 1) " · " + m.plurale(R.plurals.in_attesa, quanti - 1) else "",
                    Modifier.padding(start = 12.dp), color = c.secondario, fontSize = 13.sp,
                )
            }
            Progresso(f, Modifier.padding(top = 7.dp))
        }
        Spacer(Modifier.width(6.dp))
        if (finito) {
            val arriva = remember { Animatable(0f) }
            LaunchedEffect(Unit) { arriva.animateTo(1f, spring(.5f, Spring.StiffnessMedium)) }
            Box(Modifier.size(96.dp, 48.dp).padding(end = 11.dp), Alignment.CenterEnd) {
                Icon(
                    Icone.spunta, null,
                    Modifier.graphicsLayer { scaleX = arriva.value; scaleY = arriva.value }.size(26.dp).background(c.ambra, CircleShape).padding(4.dp), tint = c.suAmbra,
                )
            }
        } else {
            TastoVivo(PausaRiprendi, pausa, stringResource(if (pausa) R.string.riprendi else R.string.pausa)) { m.coda.pausa.value = !pausa }
            Tasto(Icone.chiudi, stringResource(R.string.annulla)) { m.coda.annulla(l) }
        }
    }
}

@Composable
fun Progresso(f: Float, mod: Modifier = Modifier) {
    val c = LocalColori.current
    Box(mod.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(c.traccia)) {
        Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(c.ambra, RoundedCornerShape(3.dp)))
    }
}

@Composable
fun RowScope.Comando(icona: ImageVector, nome: String, azione: () -> Unit) {
    val c = LocalColori.current
    val tocco = remember { MutableInteractionSource() }
    Column(
        Modifier.weight(1f).heightIn(min = 62.dp).cede(tocco, PICCOLA).clickable(tocco, LocalIndication.current, role = Role.Button, onClick = azione).padding(vertical = 8.dp),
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
    if (p.cartella?.let { !m.fonteDi(it).solaLettura } == true) Comando(Icone.incolla, stringResource(R.string.incolla)) { m.incolla(p) }
    Comando(Icone.chiudi, stringResource(R.string.annulla)) { m.appunti = null }
}
