package com.perpetux.explorator.salva

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.text.format.Formatter
import coil.compose.AsyncImage
import com.perpetux.explorator.R
import com.perpetux.explorator.ui.Icone
import com.perpetux.explorator.ui.Interruttore
import com.perpetux.explorator.ui.LocalColori

/** Qualità offerte per un elenco di video; 0 è la migliore, -1 solo audio. */
val QUALITA = listOf(0, 1080, 720, 480, -1)

/** Ciò che si può scaricare dal link: qualità, elementi, sottotitoli, oppure solo il collegamento. */
@Composable
fun SceltaLink(s: Salva) {
    val c = LocalColori.current
    val contesto = LocalContext.current
    if (s.cercando) {
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), color = c.segno, trackColor = c.barra)
        return
    }
    if (s.vuoto) Text(stringResource(R.string.solo_collegamento), Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = c.segno, fontSize = 14.sp)
    val t = s.trovato ?: return
    val collegamento = stringResource(R.string.collegamento)
    if (t.formati.isNotEmpty()) {
        val nomi = t.formati.map { f ->
            listOfNotNull(if (f.audio) stringResource(R.string.audio) else null, f.nome, f.byte.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(contesto, it) }).joinToString(" · ")
        }
        Menu(nomi + collegamento, if (s.soloLink) nomi.size else s.formato) { s.scegliFormato(it) }
    } else {
        val quanti = "${s.scelti.size}/${t.oggetti.size}"
        Menu(listOf(quanti, collegamento), if (s.soloLink) 1 else 0) { s.scegliFormato(if (it == 1) -1 else 0) }
        if (!s.soloLink) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.End) {
                TextButton({ s.scegliTutti() }) { Text(stringResource(if (s.scelti.size == t.oggetti.size) R.string.deseleziona_tutto else R.string.seleziona_tutto)) }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(t.oggetti) { i, o ->
                    val scelto = i in s.scelti
                    Column(
                        Modifier.width(92.dp).toggleable(scelto, role = Role.Checkbox) { s.tocca(i) }.semantics { contentDescription = o.nome },
                    ) {
                        Box(
                            Modifier.size(92.dp).clip(RoundedCornerShape(11.dp)).background(c.superficie)
                                .border(if (scelto) 3.dp else 0.dp, if (scelto) c.accento else c.superficie, RoundedCornerShape(11.dp)),
                            Alignment.Center,
                        ) {
                            Icon(if (o.tipo == "audio") Icone.aud else if (o.tipo == "video") Icone.vid else Icone.img, null, Modifier.size(26.dp), tint = c.secondario)
                            AsyncImage(o.miniatura, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                            if (scelto) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).background(c.accento, RoundedCornerShape(11.dp)), Alignment.Center) {
                                Icon(Icone.spunta, null, Modifier.size(16.dp), tint = c.suAccento)
                            }
                        }
                        Text(o.nome, Modifier.padding(top = 3.dp), color = c.secondario, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (t.daScegliere) {
                val migliore = stringResource(R.string.migliore)
                val audio = stringResource(R.string.audio)
                Menu(QUALITA.map { if (it == 0) migliore else if (it < 0) audio else "${it}p" }, QUALITA.indexOf(s.qualita)) { s.qualita = QUALITA[it] }
            }
        }
    }
    if (!s.soloLink && s.sottotitolo != null) Interruttore(R.string.sottotitoli, s.conSottotitoli) { s.conSottotitoli = !s.conSottotitoli }
}

@Composable
private fun Menu(voci: List<String>, scelta: Int, scegli: (Int) -> Unit) {
    val c = LocalColori.current
    var aperto by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.barra).clickable(role = Role.DropdownList) { aperto = true }
                .heightIn(min = 48.dp).padding(horizontal = 14.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            Text(voci[scelta], Modifier.weight(1f), color = c.testo, fontSize = 15.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icone.giuPiccolo, null, Modifier.size(20.dp), tint = c.secondario)
        }
        DropdownMenu(aperto, { aperto = false }, containerColor = c.superficie) {
            voci.forEachIndexed { i, v ->
                DropdownMenuItem({ Text(v, color = if (i == scelta) c.segno else c.testo) }, { aperto = false; scegli(i) })
            }
        }
    }
}
