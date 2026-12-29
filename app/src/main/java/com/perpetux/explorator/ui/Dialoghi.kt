package com.perpetux.explorator.ui

import android.content.ClipboardManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import com.perpetux.explorator.link.linkNel
import com.perpetux.explorator.salva.SalvaActivity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perpetux.explorator.Appunti
import com.perpetux.explorator.Modello
import com.perpetux.explorator.Ordine
import com.perpetux.explorator.Pannello
import com.perpetux.explorator.R
import com.perpetux.explorator.nucleo.Azione
import com.perpetux.explorator.nucleo.Conflitto
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun Scelta(titolo: String, chiudi: () -> Unit, vararg scelte: Pair<Int, () -> Unit>) = AlertDialog(
    onDismissRequest = chiudi,
    title = { Text(titolo, maxLines = 3, overflow = TextOverflow.Ellipsis) },
    confirmButton = {
        Column(horizontalAlignment = Alignment.End) {
            for ((nome, azione) in scelte) TextButton({ azione(); chiudi() }) { Text(stringResource(nome)) }
            TextButton(chiudi) { Text(stringResource(R.string.annulla)) }
        }
    },
)

@Composable
fun Dialoghi(m: Modello) {
    FoglioFalliti(m)
    m.rilascio?.let { (t, dove) ->
        val nome = m.luoghi.firstOrNull { it.percorso == dove }?.nome ?: m.nome(dove)
        Scelta(
            m.plurale(R.plurals.elementi, t.percorsi.size) + " → " + nome, { m.rispondi(null) },
            R.string.copia to { m.rispondi(Azione.COPIA) },
            R.string.sposta to { m.rispondi(Azione.SPOSTA) },
        )
    }
    m.conflitto?.let {
        val nomi = m.esistenti.take(3).joinToString(", ") + if (m.esistenti.size > 3) "… (${m.esistenti.size})" else ""
        Scelta(
            stringResource(R.string.esiste, nomi), { m.risolvi(null) },
            R.string.tieni_entrambi to { m.risolvi(Conflitto.TIENI_ENTRAMBI) },
            R.string.sostituisci to { m.risolvi(Conflitto.SOSTITUISCI) },
            R.string.salta to { m.risolvi(Conflitto.SALTA) },
        )
    }
}

@Composable
fun ChiediNome(titolo: Int, conferma: Int, iniziale: String, chiudi: () -> Unit, fatto: (String) -> Unit) {
    val punto = iniziale.lastIndexOf('.').let { if (it > 0) it else iniziale.length }
    var testo by remember { mutableStateOf(TextFieldValue(iniziale, TextRange(0, punto))) }
    val fuoco = remember { FocusRequester() }
    val nome = testo.text.trim()
    val valido = nome.isNotEmpty() && '/' !in nome && nome != "." && nome != ".."
    var volte by remember { mutableIntStateOf(0) }
    fun ok() { if (valido) { chiudi(); if (nome != iniziale.trim()) fatto(nome) } else volte++ }
    LaunchedEffect(Unit) { fuoco.requestFocus() }
    AlertDialog(
        onDismissRequest = chiudi,
        title = { Text(stringResource(titolo)) },
        text = {
            OutlinedTextField(
                testo, { testo = it }, Modifier.fillMaxWidth().trema(volte).focusRequester(fuoco), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { ok() },
            )
        },
        confirmButton = { TextButton({ ok() }, enabled = valido) { Text(stringResource(conferma)) } },
        dismissButton = { TextButton(chiudi) { Text(stringResource(R.string.annulla)) } },
    )
}

/** Se negli appunti c'è un indirizzo è già scritto. */
@Composable
private fun ChiediLink(chiudi: () -> Unit, fatto: (String) -> Unit) {
    val contesto = LocalContext.current
    var testo by remember {
        val a = contesto.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
        mutableStateOf(a?.let(::linkNel).orEmpty())
    }
    val buono = linkNel(testo)
    var volte by remember { mutableIntStateOf(0) }
    fun ok() { if (buono == null) volte++ else { chiudi(); fatto(buono) } }
    AlertDialog(
        onDismissRequest = chiudi,
        title = { Text(stringResource(R.string.scarica_link)) },
        text = {
            OutlinedTextField(
                testo, { testo = it }, Modifier.fillMaxWidth().trema(volte), singleLine = true, placeholder = { Text("https://") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions { ok() },
            )
        },
        confirmButton = { TextButton({ ok() }, enabled = buono != null) { Text(stringResource(R.string.cerca)) } },
        dismissButton = { TextButton(chiudi) { Text(stringResource(R.string.annulla)) } },
    )
}

@Composable
private fun Titolo(nome: Int) = Text(
    stringResource(nome), Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp),
    color = LocalColori.current.secondario, fontSize = 13.sp,
)

/** Scelte alternative in fila, tutte visibili insieme. */
@Composable
fun Fila(contenuto: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp).background(LocalColori.current.barra, RoundedCornerShape(14.dp)).padding(4.dp),
    content = contenuto,
)

@Composable
fun RowScope.Opzione(nome: String, scelta: Boolean, icona: ImageVector? = null, ruolo: Role = Role.RadioButton, gira: Float = 0f, azione: () -> Unit) {
    val c = LocalColori.current
    val colore = if (scelta) c.suAccento else c.testo
    Row(
        Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(11.dp)).background(if (scelta) c.accento else c.barra)
            .selectable(scelta, role = ruolo, onClick = azione),
        Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (icona != null) Icon(icona, null, Modifier.size(17.dp).graphicsLayer { rotationZ = gira }, tint = colore)
        Text(nome, color = colore, fontSize = 13.5.sp, maxLines = 1)
    }
}

@Composable
fun Comandi(nome: Int, icona: ImageVector, azione: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = azione).heightIn(min = 52.dp).padding(horizontal = 20.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Icon(icona, null, Modifier.size(22.dp), tint = LocalColori.current.segno)
    Text(stringResource(nome), color = LocalColori.current.testo, fontSize = 16.sp)
}

val ordini = listOf(
    Ordine.NOME to R.string.nome, Ordine.DATA to R.string.data, Ordine.DIMENSIONE to R.string.dimensione, Ordine.TIPO to R.string.tipo,
)

/** Scegliere di nuovo lo stesso ordine lo inverte. */
@Composable
fun FilaOrdine(ordine: Ordine, inverso: Boolean, scegli: (Ordine) -> Unit) {
    val gira by animateFloatAsState(if (inverso) 180f else 0f, tween(260, easing = Posa))
    Fila { for ((o, nome) in ordini) Opzione(stringResource(nome), ordine == o, if (ordine == o) Icone.giu else null, Role.Button, gira) { scegli(o) } }
}

@Composable
fun Interruttore(nome: Int, acceso: Boolean, cambia: () -> Unit) {
    val c = LocalColori.current
    Row(
        Modifier.fillMaxWidth().toggleable(acceso, role = Role.Switch) { cambia() }.heightIn(min = 56.dp).padding(horizontal = 16.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Text(stringResource(nome), Modifier.weight(1f), color = c.testo, fontSize = 16.sp)
        Levetta(acceso)
    }
}

/** Aggiungere un preferito pianta la puntina, toglierlo la stacca; poi il foglio si chiude. */
@Composable
private fun Fissa(gia: Boolean, fatto: () -> Unit) {
    val c = LocalColori.current
    val su = remember { Animatable(if (gia) 0f else 1f) }
    val vita = rememberCoroutineScope()
    var va by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) {
            if (!va) vita.launch {
                va = true
                su.animateTo(if (gia) 1f else 0f, if (gia) tween(180, easing = Posa) else spring(.45f, Spring.StiffnessMedium, .02f))
                fatto()
            }
        }.heightIn(min = 52.dp).padding(horizontal = 20.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp).graphicsLayer { translationY = -4.dp.toPx() * su.value; rotationZ = 28 * su.value; transformOrigin = TransformOrigin(.5f, .86f) }) {
            Icon(Icone.puntinaPiena, null, Modifier.size(22.dp).graphicsLayer { alpha = (1 - su.value).coerceIn(0f, 1f) }, tint = c.ambra)
            Icon(Icone.puntina, null, Modifier.size(22.dp), tint = c.segno)
        }
        Text(stringResource(if (gia) R.string.togli_preferito else R.string.aggiungi_preferito), color = c.testo, fontSize = 16.sp)
    }
}

/** Comandi della cartella aperta. [vista]: nei pannelli stretti il tasto griglia/elenco non sta nella testata. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuPannello(m: Modello, p: Pannello, vista: Boolean) {
    val c = LocalColori.current
    var aperto by remember { mutableStateOf(false) }
    var nuova by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf(false) }
    val contesto = LocalContext.current
    Tasto(Icone.menu, stringResource(R.string.menu)) { aperto = true }
    if (aperto) ModalBottomSheet(
        { aperto = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.sfondo,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            if (p.cartella?.let { m.fonteDi(it).solaLettura } == false) Comandi(R.string.nuova_cartella, Icone.piu) { aperto = false; nuova = true }
            Comandi(R.string.scarica_link, Icone.scarica) { aperto = false; link = true }
            Comandi(R.string.seleziona_tutto, Icone.tutto) { aperto = false; p.selezione = p.voci.mapTo(HashSet()) { it.percorso } }
            p.cartella?.let { x ->
                val gia = x in m.preferiti
                // Le fonti fisse ci sono sempre: aggiungerle ai preferiti non avrebbe effetto.
                if (gia || m.luoghi.none { it.percorso == x }) Fissa(gia) { aperto = false; m.cambiaPreferito(x) }
            }
            if (vista) {
                Titolo(R.string.vista)
                Fila {
                    Opzione(stringResource(R.string.elenco), !p.griglia, Icone.elenco) { m.scegliGriglia(p, false) }
                    Opzione(stringResource(R.string.griglia), p.griglia, Icone.griglia) { m.scegliGriglia(p, true) }
                }
            }
            Titolo(R.string.ordina)
            FilaOrdine(p.ordine, p.inverso) { m.scegliOrdine(p, it) }
            Spacer(Modifier.height(8.dp))
            Comandi(R.string.impostazioni, Icone.imp) { aperto = false; m.apriImpostazioni() }
        }
    }
    if (nuova) ChiediNome(R.string.nuova_cartella, R.string.crea, "", { nuova = false }) { m.creaCartella(p, it) }
    if (link) ChiediLink({ link = false }) { SalvaActivity.apri(contesto, it, p.cartella?.takeIf { x -> !m.fonteDi(x).solaLettura }) }
}

@Composable
fun BarraAzioni(m: Modello, p: Pannello, due: Boolean) {
    val contesto = LocalContext.current
    var rinomina by remember { mutableStateOf<String?>(null) }
    var elimina by remember { mutableStateOf<List<String>?>(null) }
    // Finché la barra scende si vedono ancora i comandi di prima.
    val ultima = remember { arrayOf(p.selezione) }
    if (p.selezione.isNotEmpty()) ultima[0] = p.selezione
    val scelti = ultima[0].toList()
    val altra = m.pannelli[1 - p.numero].cartella?.takeIf { due && it != p.cartella && !m.fonteDi(it).solaLettura }
    val ferma = p.cartella?.let { m.fonteDi(it).solaLettura } == true
    // Con l'altro pannello aperto si va dritti lì; altrimenti si sceglie dove incollare.
    fun porta(a: Azione) {
        if (altra != null) m.chiedi(a, scelti, altra) else { m.appunti = Appunti(a, scelti); p.selezione = emptySet() }
    }
    Barra {
        Comando(Icone.copia, stringResource(R.string.copia)) { porta(Azione.COPIA) }
        if (!ferma) Comando(Icone.sposta, stringResource(R.string.sposta)) { porta(Azione.SPOSTA) }
        if (!ferma && scelti.size == 1) Comando(Icone.matita, stringResource(R.string.rinomina)) { rinomina = scelti[0] }
        if (p.voci.none { it.cartella && it.percorso in ultima[0] }) {
            Comando(Icone.condividi, stringResource(R.string.condividi)) { m.condividi(contesto, scelti) }
        }
        if (!ferma && m.usaCestino) ComandoCestino(stringResource(R.string.elimina)) { m.elimina(scelti) }
        else if (!ferma) Comando(Icone.cest, stringResource(R.string.elimina)) { elimina = scelti }
    }
    rinomina?.let { r ->
        ChiediNome(R.string.rinomina, R.string.rinomina, File(r).name, { rinomina = null }) { m.rinomina(r, it) }
    }
    elimina?.let { e ->
        SceltaElimina(m.plurale(R.plurals.elimina_n, e.size), { elimina = null }) { m.elimina(e) }
    }
}
