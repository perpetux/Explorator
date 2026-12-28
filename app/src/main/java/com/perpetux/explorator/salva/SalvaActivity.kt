package com.perpetux.explorator.salva

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.perpetux.explorator.AttivitaFile
import com.perpetux.explorator.R
import com.perpetux.explorator.leggibile
import com.perpetux.explorator.nucleo.Conflitto
import com.perpetux.explorator.ui.ChiediNome
import com.perpetux.explorator.ui.Icone
import com.perpetux.explorator.ui.LocalColori
import com.perpetux.explorator.ui.Scelta
import com.perpetux.explorator.ui.Tasto
import com.perpetux.explorator.ui.TitoloFoglio
import kotlinx.coroutines.delay
import java.io.File

/** Dal menu Condividi di qualunque app: sceglie nome e cartella, poi copia in background. */
class SalvaActivity : AttivitaFile() {
    private val s: Salva by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        s.leggi(intent)
        mostra({ s.tema }) {
            LaunchedEffect(s.finito) { if (s.finito) finish() }
            if (!s.finito) FoglioSalva(s, permesso, ::chiediFile, ::finish)
        }
    }

    override fun pronta(appenaConcesso: Boolean) = s.avvia(intent.getStringExtra(CARTELLA))

    companion object {
        const val CARTELLA = "cartella"
        /** Come se [link] fosse stato condiviso da un'altra app, proponendo [cartella]. */
        fun apri(c: Context, link: String, cartella: String?) = c.startActivity(
            Intent(c, SalvaActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link).putExtra(CARTELLA, cartella),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FoglioSalva(s: Salva, permesso: Boolean, chiediFile: () -> Unit, chiudi: () -> Unit) {
    val foglio = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        chiudi, sheetState = foglio, containerColor = LocalColori.current.sfondo,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) { Contenuto(s, permesso, foglio, chiediFile, chiudi) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Contenuto(s: Salva, permesso: Boolean, foglio: SheetState, chiediFile: () -> Unit, chiudi: () -> Unit) {
    val c = LocalColori.current
    // Se il contenuto cresce mentre il foglio si apre, il foglio può fermarsi all'altezza di prima, coi tasti fuori dallo schermo.
    var altezza by remember { mutableIntStateOf(0) }
    LaunchedEffect(altezza) { if (altezza > 0) { delay(400); foglio.expand() } }
    BackHandler { if (!s.su()) chiudi() }
    Column(Modifier.onSizeChanged { altezza = it.height }.imePadding().padding(bottom = 12.dp)) {
        val e = s.elementi
        TitoloFoglio(stringResource(R.string.salva_in))
        if (e == null || s.parte) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(24.dp), color = c.segno)
        else if (e.isEmpty()) Text(stringResource(R.string.niente_da_salvare), Modifier.padding(20.dp), color = c.secondario)
        else {
            Cosa(s, e)
            SceltaLink(s)
            if (!permesso) Azione(R.string.permesso, true, chiediFile) else {
                Dove(s, Modifier.weight(1f, fill = false))
                Azione(R.string.salva, s.valido) { s.salva() }
            }
        }
    }
    if (s.esistenti.isNotEmpty()) Scelta(
        stringResource(R.string.esiste, s.esistenti.take(3).joinToString(", ") + if (s.esistenti.size > 3) "… (${s.esistenti.size})" else ""), s::lascia,
        R.string.tieni_entrambi to { s.salva(Conflitto.TIENI_ENTRAMBI) },
        R.string.sostituisci to { s.salva(Conflitto.SOSTITUISCI) },
        R.string.salta to { s.salva(Conflitto.SALTA) },
    )
}

@Composable
private fun Azione(nome: Int, attiva: Boolean, azione: () -> Unit) {
    val c = LocalColori.current
    Button(
        azione, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), attiva,
        colors = ButtonDefaults.buttonColors(c.accento, c.suAccento),
    ) { Text(stringResource(nome), Modifier.padding(vertical = 6.dp), fontSize = 16.sp) }
}

/** Ciò che si salva: il nome si può cambiare se il file è uno solo. */
@Composable
private fun Cosa(s: Salva, e: List<Elemento>) {
    val c = LocalColori.current
    val contesto = LocalContext.current
    val solo = e.singleOrNull()
    val peso = if (!s.soloLink || e.any { it.dimensione < 0 }) null else Formatter.formatShortFileSize(contesto, e.sumOf { it.dimensione })
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (solo?.uri != null && solo.tipo?.startsWith("image/") == true) AsyncImage(
            solo.uri, null, Modifier.size(56.dp).clip(RoundedCornerShape(9.dp)).background(c.superficie), contentScale = ContentScale.Crop,
        )
        if (!s.soloLink) s.trovato?.miniatura?.let {
            AsyncImage(it, null, Modifier.size(56.dp).clip(RoundedCornerShape(9.dp)).background(c.superficie), contentScale = ContentScale.Crop)
        }
        if (solo != null) OutlinedTextField(
            s.nome, { s.nome = it }, Modifier.weight(1f).onFocusChanged { if (it.isFocused) s.scegliNome() }, label = { Text(stringResource(R.string.nome)) }, singleLine = true,
            supportingText = peso?.let { { Text(it) } },
        ) else Column {
            Text(
                listOfNotNull(contesto.resources.getQuantityString(R.plurals.elementi, e.size, e.size), peso).joinToString(" · "),
                color = c.testo, fontSize = 16.sp, fontWeight = FontWeight.Medium,
            )
            Text(e.joinToString(", ") { it.nome }, color = c.secondario, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Dove(s: Salva, mod: Modifier) {
    val c = LocalColori.current
    val sfoglia = s.sfoglia
    var nuova by remember { mutableStateOf(false) }
    if (sfoglia != null) Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Tasto(Icone.ind, stringResource(R.string.indietro)) { s.su() }
        Text(
            if (sfoglia.isEmpty()) stringResource(R.string.sorgenti) else s.luoghi.leggibile(sfoglia), Modifier.weight(1f),
            color = c.testo, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.StartEllipsis,
        )
        if (sfoglia.isNotEmpty()) Tasto(Icone.piu, stringResource(R.string.nuova_cartella)) { nuova = true }
    }
    // Ogni cartella si guarda dall'inizio.
    LazyColumn(mod, remember(sfoglia) { LazyListState() }) {
        if (sfoglia == null) {
            items(s.proposte, key = { it }) { x ->
                val l = s.luoghi.firstOrNull { it.percorso == x }
                Cartella(
                    if (l == null || l.preferito) Icone.cart else l.icona, l?.nome ?: File(x).name,
                    s.luoghi.leggibile(File(x).parent.orEmpty()), x == s.cartella,
                ) { s.cartella = x }
            }
            item { Cartella(Icone.cerca, stringResource(R.string.altra_cartella), null, null) { s.altra() } }
        } else if (sfoglia.isEmpty()) items(s.luoghi.filter { it.volume }) { l -> Cartella(l.icona, l.nome, null, null) { s.apri(l.percorso) } }
        else items(s.cartelle, key = { it.percorso }) { v -> Cartella(Icone.cart, v.nome, null, null) { s.apri(v.percorso) } }
    }
    if (nuova) ChiediNome(R.string.nuova_cartella, R.string.crea, "", { nuova = false }) { s.crea(it) }
}

/** [scelta] nulla: toccarla apre qualcosa invece di sceglierla. */
@Composable
private fun Cartella(icona: ImageVector, nome: String, sotto: String?, scelta: Boolean?, tocca: () -> Unit) {
    val c = LocalColori.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 1.dp).clip(RoundedCornerShape(12.dp))
            .background(if (scelta == true) c.barra else c.sfondo)
            .then(if (scelta != null) Modifier.selectable(scelta, role = Role.RadioButton, onClick = tocca) else Modifier.clickable(role = Role.Button, onClick = tocca))
            .heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 5.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(icona, null, Modifier.size(23.dp), tint = c.segno)
        Column(Modifier.weight(1f)) {
            Text(nome, color = c.testo, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            if (sotto != null) Text(sotto, color = c.secondario, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis)
        }
        if (scelta == true) Icon(Icone.spunta, null, Modifier.size(22.dp), tint = c.segno)
        if (scelta == null) Icon(Icone.avanti, null, Modifier.size(18.dp), tint = c.secondario)
    }
}
