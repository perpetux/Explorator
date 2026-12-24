package com.perpetux.explorator.ui

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.perpetux.explorator.Modello
import com.perpetux.explorator.Pannello
import com.perpetux.explorator.R
import com.perpetux.explorator.Trascinamento
import com.perpetux.explorator.nucleo.Voce
import kotlinx.coroutines.Dispatchers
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

private fun conAnteprima(v: Voce) = !v.cartella && (v.estensione in IMMAGINI || v.estensione in VIDEO)

@Composable
fun VistaPannello(m: Modello, p: Pannello, due: Boolean, mod: Modifier) {
    val c = LocalColori.current
    val attivo = m.attivo == p.numero
    val cartella = p.cartella
    val sopra = m.trascinamento != null && cartella != null && m.bersaglio == cartella && m.trascinamento?.da !== p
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
            .border(if (sopra) 3.dp else 0.dp, if (sopra) c.segno else c.sfondo.copy(alpha = 0f)),
    ) {
        if (due) Box(Modifier.fillMaxWidth().height(3.dp).background(if (attivo) c.segno else c.sfondo))
        if (cartella == null) Fonti(m, p) else {
            Testata(m, p, cartella)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val vuoto = when {
                    p.carica -> null
                    p.errore -> R.string.non_leggibile
                    p.voci.isEmpty() -> if (p.cerca.isNullOrBlank()) R.string.vuota else R.string.nessun_risultato
                    else -> null
                }
                if (p.carica) CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.segno)
                if (vuoto != null) Text(stringResource(vuoto), Modifier.align(Alignment.Center), color = c.secondario)
                if (p.voci.isNotEmpty()) Voci(m, p, cartella)
            }
        }
    }
}

@Composable
private fun Voci(m: Modello, p: Pannello, cartella: String) {
    LazyVerticalGrid(
        if (p.griglia) GridCells.Adaptive(104.dp) else GridCells.Fixed(1),
        state = p.scorrimento(cartella),
        contentPadding = if (p.griglia) PaddingValues(4.dp) else PaddingValues(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(if (p.griglia) 4.dp else 0.dp),
    ) {
        items(p.voci, key = { it.percorso }, contentType = { p.griglia }) { v ->
            val gesti = Modifier.gesti(m, p, v)
            if (p.griglia) Riquadro(m, p, v, gesti) else Riga(m, p, v, gesti)
        }
    }
}

/** Tocco: apre, o seleziona se c'è già una selezione. Pressione lunga: seleziona e poi trascina. */
@Composable
private fun Modifier.gesti(m: Modello, p: Pannello, v: Voce): Modifier {
    val contesto = LocalContext.current
    val vibra = LocalHapticFeedback.current
    val scelto = v.percorso in p.selezione
    val coordinate = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val attuale by rememberUpdatedState(v)
    val base = if (v.cartella) destinazione(m, "voce${p.numero}" to v.percorso, v.percorso) else this
    return base
        .onGloballyPositioned { coordinate[0] = it }
        .semantics {
            selected = scelto
            onLongClick { m.seleziona(p, attuale); true }
        }
        .clickable {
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
                    m.dito += d
                    if (m.trascinamento == null && percorsa.getDistance() > 14.dp.toPx()) {
                        // Prima la voce toccata: è quella che si vede sotto il dito.
                        m.trascinamento = Trascinamento(p, listOf(v.percorso) + (p.selezione - v.percorso), attuale)
                    }
                },
                onDragEnd = {
                    val t = m.trascinamento
                    val dove = m.bersaglio
                    m.trascinamento = null
                    if (t == null) {
                        if (eraScelto) p.selezione -= v.percorso
                    } else if (dove != null && dove !in t.percorsi && t.percorsi.any { File(it).parent != dove }) {
                        m.rilascio = t to dove
                    }
                },
                onDragCancel = { m.trascinamento = null },
            )
        }
}

@Composable
private fun evidenzia(m: Modello, v: Voce) =
    m.trascinamento.let { it != null && v.cartella && v.percorso !in it.percorsi && m.bersaglio == v.percorso }

@Composable
private fun Riga(m: Modello, p: Pannello, v: Voce, gesti: Modifier) {
    val c = LocalColori.current
    val scelto = v.percorso in p.selezione
    val sopra = evidenzia(m, v)
    Row(
        gesti.fillMaxWidth()
            .background(if (sopra) c.accento.copy(alpha = .45f) else if (scelto) c.barra else c.sfondo)
            .heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 6.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(7.dp)).background(c.superficie), Alignment.Center) {
            if (scelto) Box(Modifier.fillMaxSize().background(c.accento), Alignment.Center) {
                Icon(Icone.spunta, null, Modifier.size(24.dp), tint = c.suAccento)
            } else Anteprima(v, Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f)) {
            Text(v.nome, color = c.testo, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(sotto(m, p, v), color = c.secondario, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis)
        }
    }
}

@Composable
private fun sotto(m: Modello, p: Pannello, v: Voce): String {
    if (!p.cerca.isNullOrBlank()) return File(v.percorso).parent.orEmpty().removePrefix(p.cartella.orEmpty()).ifEmpty { "/" }
    val contesto = LocalContext.current
    val data = remember(v.data) {
        DateUtils.formatDateTime(contesto, v.data, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
    if (!v.cartella) return Formatter.formatShortFileSize(contesto, v.dimensione) + " · " + data
    val n by produceState(-1, v, m.nascosti) {
        value = withContext(Dispatchers.IO) { File(v.percorso).list()?.count { m.nascosti || !it.startsWith(".") } ?: -1 }
    }
    return if (n < 0) data else m.plurale(R.plurals.elementi, n) + " · " + data
}

@Composable
private fun Riquadro(m: Modello, p: Pannello, v: Voce, gesti: Modifier) {
    val c = LocalColori.current
    val scelto = v.percorso in p.selezione
    val forma = RoundedCornerShape(6.dp)
    val foto = conAnteprima(v)
    Box(gesti.aspectRatio(1f).clip(forma).background(if (evidenzia(m, v)) c.accento.copy(alpha = .45f) else c.superficie)) {
        if (foto) Anteprima(v, Modifier.fillMaxSize()) else Column(Modifier.fillMaxSize().padding(10.dp), Arrangement.SpaceBetween) {
            Icon(icona(v), null, Modifier.size(26.dp), tint = c.segno)
            Text(v.nome, color = c.testo, fontSize = 12.5.sp, lineHeight = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (foto && v.estensione in VIDEO) Icon(
            Icone.riprendi, null,
            Modifier.align(Alignment.BottomEnd).padding(6.dp).size(24.dp).background(Scuro.sfondo.copy(alpha = .8f), CircleShape).padding(4.dp),
            tint = Scuro.testo,
        )
        if (scelto) {
            // Doppio bordo: si vede su qualsiasi foto, anche arancione.
            Box(Modifier.matchParentSize().border(4.dp, c.accento, forma).padding(4.dp).border(2.dp, Scuro.sfondo, RoundedCornerShape(3.dp)))
            Icon(
                Icone.spunta, stringResource(R.string.selezionato),
                Modifier.align(Alignment.TopEnd).padding(9.dp).size(26.dp).background(c.accento, CircleShape)
                    .border(2.dp, Scuro.sfondo, CircleShape).padding(5.dp),
                tint = c.suAccento,
            )
        }
    }
}

@Composable
fun Anteprima(v: Voce, mod: Modifier) {
    val c = LocalColori.current
    val segno: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Icon(icona(v), null, Modifier.size(24.dp), tint = c.segno) }
    }
    if (conAnteprima(v)) SubcomposeAsyncImage(
        File(v.percorso), v.nome, mod, contentScale = ContentScale.Crop, loading = { segno() }, error = { segno() },
    ) else Box(mod) { segno() }
}

@Composable
private fun Testata(m: Modello, p: Pannello, cartella: String) {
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
        Tasto(Icone.ind, stringResource(R.string.indietro)) { m.su(p) }
        Column(Modifier.weight(1f)) {
            Text(
                if (radice) volume!!.nome else File(cartella).name, color = c.testo, fontFamily = Titoli,
                fontWeight = FontWeight(680), fontSize = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val genitore = File(cartella).parent.orEmpty()
            Text(
                when {
                    p.selezione.isNotEmpty() -> m.plurale(R.plurals.selezionati, p.selezione.size)
                    radice || volume == null -> m.plurale(R.plurals.elementi, p.voci.size)
                    else -> volume.nome + genitore.removePrefix(volume.percorso)
                },
                color = c.secondario, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis,
            )
        }
        Tasto(Icone.cerca, stringResource(R.string.cerca)) { m.cercaIn(p, "") }
        MenuPannello(m, p)
    }
}

@Composable
private fun Fonti(m: Modello, p: Pannello) {
    val c = LocalColori.current
    val contesto = LocalContext.current
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 18.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.sorgenti), Modifier.weight(1f), color = c.testo, fontFamily = Titoli, fontWeight = FontWeight(680), fontSize = 25.sp)
        MenuPannello(m, p)
    }
    LazyColumn(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        items(m.luoghi, key = { it.percorso }) { l ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(c.superficie)
                    .clickable { m.vai(p, l.percorso) }.padding(16.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                Icon(l.icona, null, Modifier.size(26.dp), tint = c.segno)
                Column(Modifier.weight(1f)) {
                    Text(l.nome, color = c.testo, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    if (l.volume && l.totale > 0) {
                        val usato = l.totale - l.libero
                        Text(
                            stringResource(R.string.spazio, Formatter.formatShortFileSize(contesto, usato), Formatter.formatShortFileSize(contesto, l.totale)),
                            color = c.secondario, fontSize = 13.sp,
                        )
                        Progresso(usato.toFloat() / l.totale, Modifier.padding(top = 9.dp))
                    }
                }
            }
        }
    }
}
