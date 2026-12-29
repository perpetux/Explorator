package com.perpetux.explorator.ui

import android.media.MediaMetadataRetriever
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameOption
import coil.request.videoFramePercent
import com.perpetux.explorator.Modello
import com.perpetux.explorator.Pannello
import com.perpetux.explorator.R
import com.perpetux.explorator.fotocamera
import com.perpetux.explorator.locale.Cestino
import com.perpetux.explorator.nucleo.Voce
import com.perpetux.explorator.telegram.Miniatura
import com.perpetux.explorator.telegram.diTelegram
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private val IMMAGINI = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")
private val VIDEO = setOf("mp4", "mkv", "webm", "mov", "3gp", "avi", "m4v")
private val AUDIO = setOf("mp3", "flac", "ogg", "opus", "m4a", "wav", "aac", "m4b")
private val ARCHIVI = setOf("zip", "7z", "rar", "tar", "gz", "xz", "bz2", "zst", "apk")
private val TESTI = setOf("pdf", "txt", "md", "doc", "docx", "xls", "xlsx", "odt", "ods", "csv", "epub", "ppt", "pptx")

private fun icona(v: Voce) = when {
    v.cartella -> Icone.cart
    v.estensione in IMMAGINI -> Icone.img
    v.estensione in VIDEO -> Icone.vid
    v.estensione in AUDIO -> Icone.aud
    v.estensione in ARCHIVI -> Icone.zip
    v.estensione in TESTI -> Icone.doc
    else -> Icone.file
}

/** Falso: al posto delle anteprime si vedono le icone del tipo. */
val LocalAnteprime = staticCompositionLocalOf { true }

private fun foto(v: Voce) = !v.cartella && (v.estensione in IMMAGINI || v.estensione in VIDEO)
private fun pdf(v: Voce) = !v.cartella && v.estensione == "pdf"


@Composable
fun VistaPannello(m: Modello, p: Pannello, due: Boolean, affiancati: Boolean, fondo: Dp, mod: Modifier) {
    val c = LocalColori.current
    val attivo = m.attivo == p.numero
    val cartella = p.cartella
    val sopra = cartella != null && m.bersaglio == cartella && m.inMano?.da !== p
    val luce by animateFloatAsState(if (sopra) 1f else 0f, tween(160))
    Column(
        mod.fillMaxSize()
            // Toccare un pannello, in qualunque punto, lo rende attivo.
            .pointerInput(p) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    m.attivo = p.numero
                }
            }
            .destinazione(m, "pannello${p.numero}", cartella)
            .drawWithContent {
                drawContent()
                if (luce > 0) {
                    drawRect(c.accento, alpha = .16f * luce)
                    val filo = 3.dp.toPx()
                    drawRect(c.segno, Offset(filo / 2, filo / 2), Size(size.width - filo, size.height - filo), luce, Stroke(filo))
                }
            },
    ) {
        val vivo = !due || attivo
        if (cartella == null) Column(Modifier.entrata(p, true)) { Fonti(m, p, vivo, fondo) } else {
            Testata(m, p, cartella, vivo, affiancati)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val vuoto = when {
                    p.carica -> null
                    p.errore -> R.string.non_leggibile
                    p.voci.isEmpty() -> if (p.cerca.isNullOrBlank()) R.string.vuota else R.string.nessun_risultato
                    else -> null
                }
                if (p.carica && diTelegram(cartella)) Sagome(p.griglia, m.misura) else if (p.carica) CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.segno)
                Box(Modifier.fillMaxSize().entrata(p, !p.carica)) {
                    if (vuoto != null) Text(stringResource(vuoto), Modifier.align(Alignment.Center), color = c.secondario)
                    if (p.voci.isNotEmpty()) Voci(m, p, cartella, fondo)
                }
                if (p.arriva && !p.carica) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = c.segno, trackColor = c.sfondo)
            }
        }
    }
}

/** Nella griglia le cartelle sono tessere basse e larghe, i file quadrati: due misure sulla stessa griglia. */
@Composable
fun GrigliaVoci(voci: List<Voce>, griglia: Boolean, misura: Int, stato: LazyGridState, fondo: Dp, coda: (@Composable () -> Unit)? = null, cella: @Composable (Voce, MutableInteractionSource) -> Unit) = BoxWithConstraints {
    // Le voci scivolano quando l'elenco cambia, non quando cambiano la vista o la larghezza: lì volerebbero tutte.
    var ferme by remember(griglia, misura, maxWidth) { mutableStateOf(true) }
    LaunchedEffect(griglia, misura, maxWidth) { delay(300); ferme = false }
    val perFile = (maxWidth / GRANDEZZE[misura]).toInt().coerceAtLeast(2)
    val perCartella = (maxWidth / 165.dp).toInt().coerceAtLeast(1)
    val spazio = if (griglia) 6.dp else 0.dp
    LazyVerticalGrid(
        GridCells.Fixed(if (griglia) perFile * perCartella else 1),
        state = stato,
        contentPadding = if (griglia) PaddingValues(start = 10.dp, end = 10.dp, top = 2.dp, bottom = fondo) else PaddingValues(bottom = fondo),
        horizontalArrangement = Arrangement.spacedBy(spazio),
        verticalArrangement = Arrangement.spacedBy(spazio),
    ) {
        // Le cartelle vengono sempre prime; i file cominciano su una riga nuova anche se le cartelle sono dispari.
        val cartelle = voci.takeWhile { it.cartella }
        val file = voci.drop(cartelle.size)
        fun parte(alcune: List<Voce>) = items(
            alcune, key = { it.percorso }, contentType = { if (!griglia) 0 else if (it.cartella) 1 else 2 },
            span = { GridItemSpan(if (!griglia) 1 else if (it.cartella) perFile else perCartella) },
        ) {
            val tocco = remember { MutableInteractionSource() }
            Box(
                Modifier.animateItem(null, if (ferme) null else tween(260, easing = Posa), if (ferme) null else tween(140))
                    .cede(tocco, if (griglia) MEDIA else LARGA),
                propagateMinConstraints = true,
            ) { cella(it, tocco) }
        }
        parte(cartelle)
        if (griglia && cartelle.isNotEmpty() && file.isNotEmpty()) item("confine", span = { GridItemSpan(maxLineSpan) }) {}
        parte(file)
        if (coda != null) item("coda", span = { GridItemSpan(maxLineSpan) }) { coda() }
    }
}

@Composable
private fun Voci(m: Modello, p: Pannello, cartella: String, fondo: Dp) {
    // Tra le foto della fotocamera i nomi sono solo date e numeri: lì si vedono solo le immagini.
    val nomi = m.nomiFotocamera || !fotocamera(cartella) || !p.cerca.isNullOrBlank() || !m.anteprime
    // Dopo l'ultimo file, e non in mezzo ai risultati di una ricerca o mentre l'elenco cresce.
    val annuncio = p.annuncio?.takeIf { !p.arriva && p.cerca.isNullOrBlank() }
    GrigliaVoci(p.voci, p.griglia, m.misura, p.scorrimento(cartella), fondo, annuncio?.let { { VistaAnnuncio(m, it, fondo) } }) { v, tocco ->
        // Al posto di ciò che si trascina resta un'impronta.
        val impronta by animateFloatAsState(if (m.inMano.let { it != null && it.da === p && v.percorso in it.percorsi }) .35f else 1f, tween(160))
        Box(Modifier.graphicsLayer { alpha = impronta }, propagateMinConstraints = true) {
            VistaVoce(v, p.griglia, v.percorso in p.selezione, nomi, evidenzia(m, v), Modifier.gesti(m, p, v, tocco)) { sotto(m, p, v, it) }
        }
    }
}

/** Una voce in elenco o in griglia; [sotto] è la seconda riga, più corta nelle tessere. */
@Composable
fun VistaVoce(v: Voce, griglia: Boolean, scelto: Boolean, nomi: Boolean, sopra: Boolean, gesti: Modifier, sotto: @Composable (Boolean) -> String) =
    if (!griglia) Riga(v, scelto, sopra, gesti, sotto(false)) else if (v.cartella) Tessera(v, scelto, sopra, gesti, sotto(true)) else Riquadro(v, scelto, nomi, gesti)

/** Tocco: apre, o seleziona se c'è già una selezione. Pressione lunga: seleziona e poi trascina. */
@Composable
private fun Modifier.gesti(m: Modello, p: Pannello, v: Voce, tocco: MutableInteractionSource): Modifier {
    val contesto = LocalContext.current
    val vibra = LocalHapticFeedback.current
    val scelto = v.percorso in p.selezione
    val coordinate = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val attuale by rememberUpdatedState(v)
    DisposableEffect(p, v.percorso) { onDispose { p.celle.remove(v.percorso) } }
    val base = if (v.cartella) destinazione(m, "voce${p.numero}" to v.percorso, v.percorso) else this
    return base
        .onGloballyPositioned { coordinate[0] = it; p.celle[v.percorso] = it }
        .semantics {
            selected = scelto
            onLongClick { m.seleziona(p, attuale); true }
        }
        .clickable(tocco, LocalIndication.current) {
            when {
                p.selezione.isNotEmpty() -> m.seleziona(p, v)
                v.cartella -> m.vai(p, v.percorso)
                else -> m.apri(contesto, v)
            }
        }
        .pointerInput(p, v.percorso) {
            var percorsa = Offset.Zero
            var eraScelto = false
            detectDragGesturesAfterLongPress(
                onDragStart = { o ->
                    vibra.performHapticFeedback(HapticFeedbackType.LongPress)
                    percorsa = Offset.Zero
                    eraScelto = v.percorso in p.selezione
                    p.selezione += v.percorso
                    coordinate[0]?.takeIf { it.isAttached }?.let { m.dito = it.localToRoot(o) }
                },
                onDrag = { cambio, d ->
                    cambio.consume()
                    percorsa += d
                    if (m.trascinamento == null && percorsa.getDistance() > 14.dp.toPx()) m.prendi(p, attuale)
                    if (m.muovi(m.dito + d, density)) vibra.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
                onDragEnd = {
                    if (m.trascinamento != null) m.lascia() else if (eraScelto) p.selezione -= v.percorso
                },
                onDragCancel = { m.riporta() },
            )
        }
}

@Composable
private fun evidenzia(m: Modello, v: Voce) =
    v.cartella && m.bersaglio == v.percorso && m.inMano.let { it != null && v.percorso !in it.percorsi }

@Composable
private fun Riga(v: Voce, scelto: Boolean, sopra: Boolean, gesti: Modifier, sotto: String) {
    val c = LocalColori.current
    Row(
        gesti.fillMaxWidth()
            .background(if (sopra) c.accento.copy(alpha = .45f) else if (scelto) c.barra else c.sfondo)
            .heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 6.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(7.dp)).background(c.superficie), Alignment.Center) {
            Anteprima(v, Modifier.fillMaxSize())
            Scatta(scelto) { s ->
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = s().coerceIn(0f, 1f) }.background(c.ambra), Alignment.Center) {
                    Icon(Icone.spunta, null, Modifier.size(24.dp).graphicsLayer { scaleX = s(); scaleY = s() }, tint = c.suAmbra)
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(v.nome, color = c.testo, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(sotto, color = c.secondario, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis)
        }
    }
}

@Composable
private fun sotto(m: Modello, p: Pannello, v: Voce, breve: Boolean): String =
    if (!p.cerca.isNullOrBlank()) m.leggibile(File(v.percorso).parent.orEmpty()).removePrefix(m.leggibile(p.cartella.orEmpty())).ifEmpty { "/" }
    else descrizione(v, m.nascosti, breve, if (diTelegram(v.percorso)) m.telegram::quanti else null)

/** Peso e data di un file, contenuto e data di una cartella; [quanti] li conta se la cartella non è sul telefono. */
@Composable
fun descrizione(v: Voce, nascosti: Boolean, breve: Boolean, quanti: ((String) -> Int)? = null): String {
    val contesto = LocalContext.current
    val data = remember(v.data) {
        if (v.data <= 0) "–" else DateUtils.formatDateTime(contesto, v.data, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
    if (!v.cartella) return Formatter.formatShortFileSize(contesto, maxOf(0, v.dimensione)) + " · " + data
    val n by produceState(-1, v, nascosti) {
        value = withContext(Dispatchers.IO) {
            if (quanti != null) quanti(v.percorso) else File(v.percorso).list()?.count { it != Cestino.NOME && (nascosti || !it.startsWith(".")) } ?: -1
        }
    }
    return if (n < 0) data else contesto.resources.getQuantityString(R.plurals.elementi, n, n) + if (breve) "" else " · $data"
}

/** Permette di andare a capo dopo trattini e trattini bassi, e tra minuscola e maiuscola, mai a metà parola. */
private fun acapo(nome: String) = nome.replace(Regex("(?<=[_-])|(?<=\\p{Ll})(?=\\p{Lu})"), "\u200B")

/** Mostra [cosa] quando si sceglie una voce, con un piccolo scatto, e la toglie in fretta; riceve quanto è comparsa. */
@Composable
private fun Scatta(scelto: Boolean, cosa: @Composable (() -> Float) -> Unit) {
    val s = animateFloatAsState(if (scelto) 1f else 0f, if (scelto) spring(.5f, Spring.StiffnessMedium) else tween(110))
    val resta by remember { derivedStateOf { s.value > .01f } }
    if (scelto || resta) cosa { s.value }
}

/** Un bordo dentro la voce: [w] di spessore, a [dentro] dal margine. */
private fun DrawScope.anello(colore: Color, w: Float, dentro: Float, raggio: Float, alfa: Float) = drawRoundRect(
    colore, Offset(dentro + w / 2, dentro + w / 2), Size(size.width - 2 * dentro - w, size.height - 2 * dentro - w),
    CornerRadius(maxOf(0f, raggio - dentro - w / 2)), Stroke(w), alfa,
)

@Composable
private fun Spunta(scelto: Boolean, quanto: () -> Float, mod: Modifier = Modifier) {
    val c = LocalColori.current
    Icon(
        Icone.spunta, if (scelto) stringResource(R.string.selezionato) else null,
        mod.graphicsLayer { scaleX = quanto(); scaleY = quanto() }.size(26.dp).background(c.ambra, CircleShape).border(2.dp, Scuro.sfondo, CircleShape).padding(5.dp),
        tint = c.suAmbra,
    )
}

@Composable
private fun Tessera(v: Voce, scelto: Boolean, sopra: Boolean, gesti: Modifier, sotto: String) {
    val c = LocalColori.current
    val forma = RoundedCornerShape(14.dp)
    val bordo = animateFloatAsState(if (scelto) 1f else 0f, tween(200, easing = Posa))
    Row(
        // La forma ritaglia anche l'effetto del tocco, quindi sta prima dei gesti.
        Modifier.clip(forma).then(gesti).background(if (sopra) c.accento.copy(alpha = .45f) else c.superficie)
            .drawBehind { bordo.value.let { if (it > 0) anello(c.ambra, lerp(8f, 2f, it).dp.toPx(), 0f, 14.dp.toPx(), it) } }
            .fillMaxWidth().heightIn(min = 62.dp).padding(start = 12.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), Alignment.Center) {
            Segno(v, 28.dp, Modifier.graphicsLayer { alpha = 1 - bordo.value })
            Scatta(scelto) { Spunta(scelto, it) }
        }
        Column(Modifier.weight(1f)) {
            Text(v.nome, color = c.testo, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(sotto, color = c.secondario, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Riquadro(v: Voce, scelto: Boolean, nomi: Boolean, gesti: Modifier) {
    val c = LocalColori.current
    val forma = RoundedCornerShape(12.dp)
    val foto = foto(v)
    Box(Modifier.clip(forma).then(gesti).aspectRatio(if (nomi) .84f else 1f).background(c.superficie)) {
        if (foto && !nomi) Anteprima(v, Modifier.fillMaxSize()) else if (foto || pdf(v)) Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Anteprima(v, Modifier.fillMaxSize())
                if (v.estensione in VIDEO) SegnoVideo(Modifier.align(Alignment.BottomEnd))
            }
            Text(
                acapo(v.nome), Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 6.dp),
                color = c.testo, fontSize = 12.sp, lineHeight = 14.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        } else Column(Modifier.fillMaxSize().padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Segno(v, 26.dp)
                if (!scelto && v.estensione.length in 1..5) Text(
                    v.estensione.uppercase(), color = c.segno, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(acapo(v.nome), color = c.testo, fontSize = 12.5.sp, lineHeight = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (!nomi && v.estensione in VIDEO) SegnoVideo(Modifier.align(Alignment.BottomEnd))
        Scatta(scelto) { s ->
            // Doppio bordo: si vede su qualsiasi foto, anche arancione. Si stringe da fuori mentre arriva la spunta.
            Box(
                Modifier.matchParentSize().drawBehind {
                    val a = s().coerceIn(0f, 1f)
                    val w = lerp(16f, 4f, a).dp.toPx()
                    anello(c.ambra, w, 0f, 12.dp.toPx(), a)
                    anello(Scuro.sfondo, 2.dp.toPx(), w, 12.dp.toPx(), a)
                },
            )
            Spunta(scelto, s, Modifier.align(Alignment.TopEnd).padding(9.dp))
        }
    }
}

@Composable
private fun SegnoVideo(mod: Modifier) = Icon(
    Icone.riprendi, null,
    mod.padding(6.dp).size(24.dp).background(Scuro.sfondo.copy(alpha = .8f), CircleShape).padding(4.dp), tint = Scuro.testo,
)

/** Icona del tipo; la cartella è piena, così si distingue subito dai file. */
@Composable
private fun Segno(v: Voce, misura: Dp, mod: Modifier = Modifier) {
    val c = LocalColori.current
    Box(mod) {
        if (v.cartella) Icon(Icone.cartPiena, null, Modifier.size(misura), tint = c.accento)
        Icon(icona(v), null, Modifier.size(misura), tint = if (v.cartella && c == Scuro) c.sfondo.copy(alpha = 0f) else c.segno)
    }
}

@Composable
fun Anteprima(v: Voce, mod: Modifier) {
    val contesto = LocalContext.current
    val segno: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Segno(v, 24.dp) }
    }
    if (LocalAnteprime.current && (foto(v) || pdf(v))) SubcomposeAsyncImage(
        remember(v) {
            // Il primo fotogramma di un video è spesso nero, e senza OPTION_CLOSEST Android torna a quello.
            ImageRequest.Builder(contesto).data(if (diTelegram(v.percorso)) Miniatura(v.percorso) else File(v.percorso)).videoFramePercent(.15)
                .videoFrameOption(MediaMetadataRetriever.OPTION_CLOSEST).build()
        },
        v.nome, mod, contentScale = ContentScale.Crop,
        alignment = if (pdf(v)) Alignment.TopCenter else Alignment.Center, loading = { segno() }, error = { segno() },
    ) else Box(mod) { segno() }
}

@Composable
private fun Testata(m: Modello, p: Pannello, cartella: String, vivo: Boolean, affiancati: Boolean) = BoxWithConstraints {
    // Affiancati, il nome della cartella deve comunque leggersi.
    val stretta = maxWidth < if (affiancati) 390.dp else 300.dp
    val c = LocalColori.current
    val cerca = p.cerca
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 4.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (cerca != null) {
            Tasto(Icone.ind, stringResource(R.string.chiudi)) { m.cercaIn(p, null) }
            val fuoco = remember { FocusRequester() }
            LaunchedEffect(Unit) { fuoco.requestFocus() }
            BasicTextField(
                cerca, { m.cercaIn(p, it) }, Modifier.weight(1f).focusRequester(fuoco),
                textStyle = TextStyle(c.testo, 18.sp), singleLine = true, cursorBrush = SolidColor(c.segno),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                decorationBox = { campo ->
                    if (cerca.isEmpty()) Text(stringResource(R.string.cerca), color = c.secondario, fontSize = 18.sp)
                    campo()
                },
            )
            Spacer(Modifier.width(16.dp))
            return@Row
        }
        val volume = m.volume(cartella)
        val radice = volume?.percorso == cartella
        val scelta = p.selezione.isNotEmpty()
        if (scelta) Tasto(Icone.chiudi, stringResource(R.string.chiudi)) { p.selezione = emptySet() }
        else Tasto(Icone.ind, stringResource(R.string.indietro)) { m.su(p) }
        if (affiancati && !scelta) TastoFonte(m, p, cartella)
        var percorso by remember { mutableStateOf(false) }
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                .clickable(!scelta, stringResource(R.string.percorso), Role.Button) { percorso = true }.padding(vertical = 4.dp),
        ) {
            Percorso(m, p, cartella, percorso) { percorso = false }
            Text(
                m.nome(cartella), color = if (vivo) c.testo else c.secondario, fontFamily = Titoli,
                fontWeight = FontWeight(750), fontSize = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val genitore = File(cartella).parent.orEmpty()
            Text(
                when {
                    p.selezione.isNotEmpty() -> m.plurale(R.plurals.selezionati, p.selezione.size)
                    radice || volume == null -> m.plurale(R.plurals.elementi, p.voci.size)
                    else -> m.leggibile(genitore)
                },
                color = if (vivo) c.segno else c.secondario, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis,
            )
        }
        if (scelta) {
            var dettagli by remember { mutableStateOf<List<Voce>?>(null) }
            if (p.selezione.size > 1 && !stretta) Tasto(Icone.intervallo, stringResource(R.string.intervallo)) { m.intervallo(p) }
            Tasto(Icone.tutto, stringResource(R.string.seleziona_tutto)) { p.selezione = p.voci.mapTo(HashSet()) { it.percorso } }
            Tasto(Icone.info, stringResource(R.string.dettagli)) { dettagli = p.voci.filter { it.percorso in p.selezione } }
            dettagli?.let { FoglioDettagli(m, it) { dettagli = null } }
            return@Row
        }
        Tasto(Icone.cerca, stringResource(R.string.cerca)) { m.cercaIn(p, "") }
        // Il tasto mostra la vista a cui si passa.
        if (!stretta) TastoVivo(GrigliaElenco, p.griglia, stringResource(if (p.griglia) R.string.elenco else R.string.griglia)) { m.scegliGriglia(p, !p.griglia) }
        MenuPannello(m, p, stretta)
    }
}

/** Le cartelle attraversate, una per riga: si toccano meglio dei pezzi di una scritta piccola. */
@Composable
private fun Percorso(m: Modello, p: Pannello, cartella: String, aperto: Boolean, chiudi: () -> Unit) {
    val c = LocalColori.current
    val contesto = LocalContext.current
    DropdownMenu(aperto, chiudi, shape = RoundedCornerShape(16.dp), containerColor = c.superficie) {
        m.antenati(cartella).forEachIndexed { i, x ->
            DropdownMenuItem(
                { Text(m.nome(x), color = if (x == cartella) c.segno else c.testo, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
                { chiudi(); if (x != cartella) m.vai(p, x) }, Modifier.padding(start = (i.coerceAtMost(6) * 10).dp),
                leadingIcon = { Icon(if (i == 0) m.volume(x)?.icona ?: Icone.cart else Icone.cart, null, Modifier.size(20.dp), tint = c.segno) },
            )
        }
        if (!diTelegram(cartella)) DropdownMenuItem(
            { Text(stringResource(R.string.copia_percorso), color = c.testo) }, { chiudi(); m.copiaTesto(contesto, cartella) },
            leadingIcon = { Icon(Icone.copia, null, Modifier.size(20.dp), tint = c.segno) },
        )
    }
}

@Composable
private fun Fonti(m: Modello, p: Pannello, vivo: Boolean, fondo: Dp) {
    val c = LocalColori.current
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 18.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Marchio(34.dp)
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.sorgenti), Modifier.weight(1f), color = if (vivo) c.testo else c.secondario, fontFamily = Titoli, fontWeight = FontWeight(750), fontSize = 28.sp)
        Tasto(Icone.imp, stringResource(R.string.impostazioni)) { m.apriImpostazioni() }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = fondo)) { ElencoFonti(m, p) }
}
