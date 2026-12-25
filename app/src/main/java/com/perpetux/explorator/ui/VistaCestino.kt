package com.perpetux.explorator.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perpetux.explorator.Modello
import androidx.compose.runtime.collectAsState
import com.perpetux.explorator.R
import com.perpetux.explorator.locale.Cestinato
import com.perpetux.explorator.nucleo.Voce
import java.io.File

/** Toccare sceglie; le azioni compaiono in basso, come nelle cartelle. */
@Composable
fun VistaCestino(m: Modello) {
    val c = LocalColori.current
    val contesto = LocalContext.current
    var scelti by remember { mutableStateOf(emptySet<String>()) }
    var elimina by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(m.cestinati) { scelti = scelti.intersect(m.cestinati.mapTo(HashSet()) { it.id }) }
    BackHandler { if (scelti.isNotEmpty()) scelti = emptySet() else m.chiudiCestino() }
    Surface(Modifier.fillMaxSize(), color = c.sfondo) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 4.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Tasto(Icone.ind, stringResource(R.string.indietro)) { m.chiudiCestino() }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.cestino), color = c.testo, fontFamily = Titoli, fontWeight = FontWeight(680), fontSize = 21.sp)
                    Text(
                        if (scelti.isEmpty()) m.plurale(R.plurals.elementi, m.cestinati.size) else m.plurale(R.plurals.selezionati, scelti.size),
                        color = c.segno, fontSize = 12.5.sp,
                    )
                }
                if (m.cestinati.isNotEmpty()) Tasto(Icone.tutto, stringResource(R.string.seleziona_tutto)) {
                    scelti = if (scelti.size == m.cestinati.size) emptySet() else m.cestinati.mapTo(HashSet()) { it.id }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (m.cestinati.isEmpty()) Text(stringResource(R.string.cestino_vuoto), Modifier.align(Alignment.Center), color = c.secondario)
                else LazyColumn(Modifier.fillMaxSize()) {
                    items(m.cestinati, key = { it.id }) { x ->
                        val scelto = x.id in scelti
                        Row(
                            Modifier.fillMaxWidth().background(if (scelto) c.barra else c.sfondo)
                                .toggleable(scelto) { scelti = if (scelto) scelti - x.id else scelti + x.id }
                                .heightIn(min = 58.dp).padding(horizontal = 14.dp, vertical = 6.dp),
                            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(40.dp).clip(RoundedCornerShape(7.dp)).background(c.superficie), Alignment.Center) {
                                if (scelto) Box(Modifier.fillMaxSize().background(c.accento), Alignment.Center) {
                                    Icon(Icone.spunta, null, Modifier.size(24.dp), tint = c.suAccento)
                                } else Anteprima(remember(x) { voce(x) }, Modifier.fillMaxSize())
                            }
                            Column(Modifier.weight(1f)) {
                                Text(x.file.name, color = c.testo, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                                Text(
                                    DateUtils.formatDateTime(contesto, x.quando, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH) +
                                        " · " + m.leggibile(File(x.origine).parent.orEmpty()),
                                    color = c.secondario, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                                )
                            }
                        }
                    }
                }
            }
            val lavori by m.coda.lavori.collectAsState()
            if (lavori.isNotEmpty()) Trasferimento(m, lavori.size)
            if (m.cestinati.isNotEmpty()) Barra {
                if (scelti.isEmpty()) Comando(Icone.cest, stringResource(R.string.svuota)) { elimina = m.cestinati.map { it.id } } else {
                    Comando(Icone.ripristina, stringResource(R.string.recupera)) { m.ripristina(scelti.toList()) }
                    Comando(Icone.cest, stringResource(R.string.elimina)) { elimina = scelti.toList() }
                }
            }
        }
    }
    elimina?.let { e -> Scelta(m.plurale(R.plurals.elimina_n, e.size), { elimina = null }, R.string.elimina to { m.eliminaPerSempre(e) }) }
}

private fun voce(x: Cestinato) = Voce(x.file.path, x.file.name, x.file.isDirectory, x.file.length(), x.file.lastModified())
