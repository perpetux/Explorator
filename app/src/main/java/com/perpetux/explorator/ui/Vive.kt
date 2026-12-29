package com.perpetux.explorator.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.perpetux.explorator.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/** Due icone fatte delle stesse linee: ogni punto della prima ha il suo nella seconda. */
class Coppia(da: String, a: String) {
    val da = linee(da)
    val a = linee(a)
    private fun linee(s: String) = s.split('|').map { l -> l.trim().split(' ').map { p -> p.split(',').let { Offset(it[0].toFloat(), it[1].toFloat()) } } }
}

/** Le due barre della pausa si chiudono nel triangolo. */
val PausaRiprendi = Coppia("9,19 9,12 9,5 | 15,5 15,19", "8,19 8,5 19,12 | 19,12 8,19")

/** I quadrati in alto e in basso si schiacciano nelle righe; quella in mezzo si apre dal centro. */
val GrigliaElenco = Coppia(
    "4,4 11,4 11,11 4,11 4,4 | 13,4 20,4 20,11 13,11 13,4 | 4,13 11,13 11,20 4,20 4,13 | 13,13 20,13 20,20 13,20 13,13 | 12,12 12,12",
    "4,6 12,6 12,6 4,6 4,6 | 12,6 20,6 20,6 12,6 12,6 | 4,18 12,18 12,18 4,18 4,18 | 12,18 20,18 20,18 12,18 12,18 | 4,12 20,12",
)

/** L'icona che si trasforma nell'altra quando cambia [seconda]. */
@Composable
fun IconaViva(coppia: Coppia, seconda: Boolean, misura: Dp, colore: Color) {
    val t by animateFloatAsState(if (seconda) 1f else 0f, tween(260, easing = Posa))
    Canvas(Modifier.size(misura)) {
        val u = size.width / 24
        for ((i, linea) in coppia.da.withIndex()) {
            val punti = linea.mapIndexed { j, p -> lerp(p, coppia.a[i][j], t) * u }
            // Una linea ridotta a un punto non si disegna.
            for (j in 1 until punti.size) if ((punti[j] - punti[j - 1]).getDistance() > .2f * u) {
                drawLine(colore, punti[j - 1], punti[j], 1.7f * u, StrokeCap.Round)
            }
        }
    }
}

/** L'interruttore: il pallino si allunga verso dove va e poi si raccoglie. */
@Composable
fun Levetta(acceso: Boolean) {
    val c = LocalColori.current
    val sinistra by animateFloatAsState(if (acceso) 1f else 0f, tween(if (acceso) 280 else 150, easing = Posa))
    val destra by animateFloatAsState(if (acceso) 1f else 0f, tween(if (acceso) 150 else 280, easing = Posa))
    val fondo by animateColorAsState(if (acceso) c.accento else c.barra, tween(180))
    val bordo by animateColorAsState(if (acceso) c.accento else c.secondario, tween(180))
    val pallino by animateColorAsState(if (acceso) c.suAccento else c.secondario, tween(180))
    Canvas(Modifier.size(52.dp, 32.dp)) {
        val filo = 2.dp.toPx()
        drawRoundRect(bordo, cornerRadius = CornerRadius(size.height / 2))
        drawRoundRect(fondo, Offset(filo, filo), Size(size.width - 2 * filo, size.height - 2 * filo), CornerRadius(size.height / 2 - filo))
        val d = lerp(16.dp.toPx(), 24.dp.toPx(), minOf(sinistra, destra))
        val margine = (size.height - d) / 2
        val corsa = size.width - 2 * margine - d
        val x = margine + corsa * sinistra
        drawRoundRect(pallino, Offset(x, margine), Size(maxOf(d, corsa * (destra - sinistra) + d), d), CornerRadius(d / 2))
    }
}

/** Il campo dice di no con la testa ogni volta che cambia [volte]; a zero sta fermo. */
@Composable
fun Modifier.trema(volte: Int): Modifier {
    val x = remember { Animatable(0f) }
    val vibra = LocalHapticFeedback.current
    LaunchedEffect(volte) {
        if (volte == 0) return@LaunchedEffect
        vibra.performHapticFeedback(HapticFeedbackType.LongPress)
        x.snapTo(0f)
        x.animateTo(1f, tween(320, easing = LinearEasing))
    }
    return graphicsLayer { translationX = (sin(x.value * 6 * PI) * (1 - x.value) * 9.dp.toPx()).toFloat() }
}

private const val TENUTA = 900L

/** Per ciò che non si recupera: si tiene premuto finché il tasto è pieno. */
@Composable
private fun TieniPremuto(nome: String, azione: () -> Unit) {
    val c = LocalColori.current
    val vita = rememberCoroutineScope()
    val vibra = LocalHapticFeedback.current
    val fai by rememberUpdatedState(azione)
    val pieno = remember { Animatable(0f) }
    var fatto by remember { mutableStateOf(false) }
    // Un tocco breve non fa niente: il tasto dice come si usa.
    var breve by remember { mutableIntStateOf(0) }
    LaunchedEffect(breve) { if (breve > 0) { delay(1600); breve = 0 } }
    LaunchedEffect(fatto) {
        if (!fatto) return@LaunchedEffect
        vibra.performHapticFeedback(HapticFeedbackType.LongPress)
        fai()
    }
    val scritta = if (breve > 0) stringResource(R.string.tieni_premuto) else nome
    Row(
        Modifier.trema(breve).height(48.dp).clip(CircleShape).background(c.barra)
            .drawBehind { drawRect(c.accento, size = Size(size.width * pieno.value, size.height)) }
            // Chi usa un lettore di schermo ha già sentito la domanda: per lui basta il doppio tocco.
            .clearAndSetSemantics { contentDescription = nome; role = Role.Button; onClick { fatto = true; true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    if (fatto) return@awaitEachGesture
                    val sale = vita.launch { pieno.animateTo(1f, tween(TENUTA.toInt(), easing = LinearEasing)) }
                    val lasciato = withTimeoutOrNull(TENUTA) { waitForUpOrCancellation(); true }
                    if (lasciato == null) fatto = true else {
                        sale.cancel()
                        breve++
                        vita.launch { pieno.animateTo(0f, tween(180, easing = Posa)) }
                    }
                }
            }.padding(start = 16.dp, end = 20.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Icon(Icone.cest, null, Modifier.size(20.dp), tint = c.segno.takeIf { pieno.value < .15f } ?: c.suAccento)
        Text(scritta, color = if (pieno.value > .5f) c.suAccento else c.testo, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** «Elimina» nella barra: le lettere saltano nel cestino che sta sopra, poi i file vanno via. */
@Composable
fun RowScope.ComandoCestino(nome: String, azione: () -> Unit) {
    val c = LocalColori.current
    val tocco = remember { MutableInteractionSource() }
    val vita = rememberCoroutineScope()
    val cade = remember { Animatable(0f) }
    Column(
        Modifier.weight(1f).heightIn(min = 62.dp).cede(tocco, PICCOLA).clickable(tocco, LocalIndication.current, role = Role.Button) {
            if (!cade.isRunning) vita.launch {
                cade.animateTo(1f, tween(300, easing = LinearEasing))
                azione()
                cade.snapTo(0f)
            }
        }.padding(vertical = 8.dp),
        Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        // Quando arrivano le lettere il cestino si schiaccia un poco.
        Icon(
            Icone.cest, null,
            Modifier.graphicsLayer { transformOrigin = TransformOrigin(.5f, 1f); scaleY = 1 - .16f * sin(((cade.value - .4f) / .6f).coerceIn(0f, 1f) * PI).toFloat() }.size(22.dp),
            tint = c.testo,
        )
        if (cade.value == 0f) Text(nome, color = c.testo, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        else Row(Modifier.clearAndSetSemantics { contentDescription = nome }) {
            nome.forEachIndexed { i, lettera ->
                Text(
                    "$lettera",
                    Modifier.graphicsLayer {
                        val inizio = .45f * i / nome.length
                        val t = ((cade.value - inizio) / .55f).coerceIn(0f, 1f)
                        translationX = ((nome.length - 1) / 2f - i) * 6.dp.toPx() * t
                        // Salgono sopra il bordo e ricadono dentro.
                        translationY = (-24 * t - 16 * sin(t * PI)).toFloat().dp.toPx()
                        scaleX = 1 - .5f * t
                        scaleY = 1 - .5f * t
                        alpha = 1 - t * t * t
                    },
                    color = c.testo, fontSize = 12.sp, maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun SceltaElimina(titolo: String, chiudi: () -> Unit, elimina: () -> Unit) = AlertDialog(
    onDismissRequest = chiudi,
    title = { Text(titolo, maxLines = 3, overflow = TextOverflow.Ellipsis) },
    confirmButton = { TieniPremuto(stringResource(R.string.elimina)) { elimina(); chiudi() } },
    dismissButton = { TextButton(chiudi, Modifier.height(48.dp)) { Text(stringResource(R.string.annulla)) } },
)

/** Il posto delle voci mentre un canale si carica. */
@Composable
fun Sagome(griglia: Boolean, misura: Int) {
    val c = LocalColori.current
    val respiro by rememberInfiniteTransition().animateFloat(1f, .45f, infiniteRepeatable(tween(800), RepeatMode.Reverse))
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = respiro }) {
        val tondo = CornerRadius(7.dp.toPx())
        if (griglia) {
            val spazio = 6.dp.toPx()
            val margine = 10.dp.toPx()
            val colonne = (size.width / GRANDEZZE[misura].toPx()).toInt().coerceAtLeast(2)
            val lato = (size.width - 2 * margine - spazio * (colonne - 1)) / colonne
            val alto = lato / .84f
            for (i in 0 until colonne * 3) {
                drawRoundRect(c.barra, Offset(margine + i % colonne * (lato + spazio), 2.dp.toPx() + i / colonne * (alto + spazio)), Size(lato, alto), CornerRadius(12.dp.toPx()))
            }
        } else for (i in 0 until 8) {
            val y = (i * 54 + 7).dp.toPx()
            drawRoundRect(c.barra, Offset(14.dp.toPx(), y), Size(40.dp.toPx(), 40.dp.toPx()), tondo)
            drawRoundRect(c.barra, Offset(66.dp.toPx(), y + 6.dp.toPx()), Size(size.width * (.34f + .07f * (i * 5 % 4)), 11.dp.toPx()), tondo)
            drawRoundRect(c.barra, Offset(66.dp.toPx(), y + 25.dp.toPx()), Size(size.width * .22f, 8.dp.toPx()), tondo)
        }
    }
}

val GRANDEZZE = listOf(84.dp, 112.dp, 160.dp)
