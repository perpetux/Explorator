package com.perpetux.explorator.ui

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perpetux.explorator.Luogo
import com.perpetux.explorator.Modello
import com.perpetux.explorator.Pannello
import com.perpetux.explorator.R
import java.io.File

/** Tutte le fonti per gruppi: nel foglio e nella pagina di un pannello ancora vuoto. */
@Composable
fun ElencoFonti(m: Modello, p: Pannello, scelta: () -> Unit = {}) {
    val qui = p.cartella?.let { m.fonte(it) }
    var preferito by remember { mutableStateOf<Luogo?>(null) }
    fun vai(l: Luogo) { m.vai(p, l.percorso); scelta() }
    Column(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp)) {
        for (l in m.luoghi) if (l.volume) Volume(l, l == qui) { vai(l) }
        Tessere(m.luoghi.filter { !it.volume && !it.preferito }, qui, ::vai)
        val preferiti = m.luoghi.filter { it.preferito }
        if (preferiti.isNotEmpty()) {
            Text(stringResource(R.string.preferiti), Modifier.padding(start = 4.dp, top = 8.dp), color = LocalColori.current.secondario, fontSize = 13.sp)
            Tessere(preferiti, qui, ::vai) { preferito = it }
        }
        Cestino(m) { scelta(); m.apriCestino() }
    }
    preferito?.let { FoglioPreferito(m, it) { preferito = null } }
}

@Composable
private fun Volume(l: Luogo, qui: Boolean, vai: () -> Unit) {
    val c = LocalColori.current
    val contesto = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(if (qui) c.barra else c.superficie)
            .clickable(role = Role.Button, onClick = vai).semantics { selected = qui }.padding(16.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(l.icona, null, Modifier.size(26.dp), tint = c.segno)
        Column(Modifier.weight(1f)) {
            Text(l.nome, color = c.testo, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (l.totale > 0) {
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

@Composable
private fun Tessere(luoghi: List<Luogo>, qui: Luogo?, vai: (Luogo) -> Unit, tieni: ((Luogo) -> Unit)? = null) = BoxWithConstraints {
    val c = LocalColori.current
    val perRiga = (maxWidth / 104.dp).toInt().coerceIn(2, 6)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (riga in luoghi.chunked(perRiga)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (l in riga) Column(
                Modifier.weight(1f).height(74.dp).clip(RoundedCornerShape(15.dp)).background(if (l == qui) c.barra else c.superficie)
                    .combinedClickable(role = Role.Button, onLongClick = tieni?.let { { it(l) } }) { vai(l) }.semantics { selected = l == qui }
                    .padding(horizontal = 8.dp),
                Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Icon(if (l.preferito) Icone.cart else l.icona, null, Modifier.size(24.dp), tint = c.segno)
                Text(l.nome, color = c.testo, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
            repeat(perRiga - riga.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Cestino(m: Modello, apri: () -> Unit) {
    val c = LocalColori.current
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(15.dp)).background(c.superficie)
            .clickable(role = Role.Button, onClick = apri).padding(horizontal = 16.dp, vertical = 14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(Icone.cest, null, Modifier.size(24.dp), tint = c.segno)
        Text(stringResource(R.string.cestino), Modifier.weight(1f), color = c.testo, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        if (m.cestinati.isNotEmpty()) Text("${m.cestinati.size}", color = c.secondario, fontSize = 15.sp)
    }
}

@Composable
fun FoglioFonti(m: Modello) {
    val p = m.scegliFonte ?: return
    Foglio({ m.scegliFonte = null }) {
        Column(Modifier.verticalScroll(rememberScrollState())) { ElencoFonti(m, p) { m.scegliFonte = null } }
    }
}

/** I due pannelli in basso. Toccare l'altro ci passa; toccare quello aperto ne cambia la fonte; trascinarci sopra porta lì i file. */
@Composable
fun BarraPannelli(m: Modello) = Barra {
    Row(Modifier.weight(1f).padding(horizontal = 6.dp), Arrangement.spacedBy(6.dp)) {
        for (p in m.pannelli) Linguetta(m, p, Modifier.weight(1f))
    }
}

@Composable
private fun Linguetta(m: Modello, p: Pannello, mod: Modifier) {
    val c = LocalColori.current
    val cartella = p.cartella
    val aperta = m.attivo == p.numero
    val fonte = cartella?.let { m.fonte(it) }
    val inFonte = fonte != null && fonte.percorso == cartella
    val sopra = m.trascinamento.let { it != null && it.da !== p && cartella != null && m.bersaglio == cartella }
    val colore = if (aperta) c.suAccento else c.testo
    val cambia = stringResource(R.string.cambia_fonte)
    val forma = RoundedCornerShape(14.dp)
    Row(
        mod.destinazione(m, "linguetta${p.numero}", cartella).heightIn(min = 50.dp).clip(forma).background(if (aperta) c.accento else c.barra)
            .border(3.dp, if (sopra) c.segno else c.barra.copy(alpha = 0f), forma)
            // Non Role.Tab: a una scheda già scelta il lettore di schermo toglie il tocco, che qui cambia la fonte.
            .selectable(aperta, role = Role.Button) { if (!aperta) m.attivo = p.numero else if (cartella != null) m.scegliFonte = p }
            .padding(start = 11.dp, end = 7.dp),
        Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
    ) {
        Icon(if (fonte == null) Icone.fonti else if (fonte.preferito) Icone.cart else fonte.icona, null, Modifier.size(21.dp), tint = colore)
        Column(Modifier.weight(1f)) {
            Text(
                if (cartella == null) stringResource(R.string.sorgenti) else if (inFonte) fonte!!.nome else File(cartella).name,
                color = colore, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            )
            // Nella radice di una fonte basta il suo nome.
            if (fonte != null && !inFonte) Text(
                fonte.nome, color = if (aperta) c.suAccento else c.secondario, fontSize = 11.5.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (aperta && cartella != null) Icon(Icone.giuPiccolo, null, Modifier.size(18.dp).semantics { contentDescription = cambia }, tint = colore)
    }
}

/** Nei pannelli affiancati la fonte si cambia dalla testata di ciascuno. */
@Composable
fun TastoFonte(m: Modello, p: Pannello, cartella: String) {
    val c = LocalColori.current
    val cambia = stringResource(R.string.cambia_fonte)
    val fonte = m.fonte(cartella)
    Row(
        Modifier.padding(end = 10.dp).height(44.dp).clip(RoundedCornerShape(13.dp)).background(c.superficie)
            .clickable(role = Role.Button) { m.scegliFonte = p }.semantics { contentDescription = cambia }.padding(start = 10.dp, end = 6.dp),
        Arrangement.spacedBy(3.dp), Alignment.CenterVertically,
    ) {
        Icon(if (fonte == null || fonte.preferito) Icone.cart else fonte.icona, null, Modifier.size(21.dp), tint = c.segno)
        Icon(Icone.giuPiccolo, null, Modifier.size(16.dp), tint = c.secondario)
    }
}
