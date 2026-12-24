package com.perpetux.explorator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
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
import com.perpetux.explorator.Tema
import com.perpetux.explorator.nucleo.Azione
import com.perpetux.explorator.nucleo.Conflitto
import java.io.File

@Composable
private fun Scelta(titolo: String, chiudi: () -> Unit, vararg scelte: Pair<Int, () -> Unit>) = AlertDialog(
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
    m.rilascio?.let { (t, dove) ->
        val nome = m.luoghi.firstOrNull { it.percorso == dove }?.nome ?: File(dove).name
        Scelta(
            m.plurale(R.plurals.elementi, t.percorsi.size) + " → " + nome, { m.rilascio = null },
            R.string.copia to { m.chiedi(Azione.COPIA, t.percorsi, dove) },
            R.string.sposta to { m.chiedi(Azione.SPOSTA, t.percorsi, dove) },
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
    fun ok() { if (valido) { chiudi(); if (nome != iniziale) fatto(nome) } }
    LaunchedEffect(Unit) { fuoco.requestFocus() }
    AlertDialog(
        onDismissRequest = chiudi,
        title = { Text(stringResource(titolo)) },
        text = {
            OutlinedTextField(
                testo, { testo = it }, Modifier.fillMaxWidth().focusRequester(fuoco), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { ok() },
            )
        },
        confirmButton = { TextButton(::ok, enabled = valido) { Text(stringResource(conferma)) } },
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
private fun Fila(contenuto: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp).background(LocalColori.current.barra, RoundedCornerShape(14.dp)).padding(4.dp),
    content = contenuto,
)

@Composable
private fun RowScope.Opzione(nome: Int, scelta: Boolean, icona: ImageVector? = null, azione: () -> Unit) {
    val c = LocalColori.current
    val colore = if (scelta) c.suAccento else c.testo
    Row(
        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(11.dp)).background(if (scelta) c.accento else c.barra)
            .selectable(scelta, role = Role.RadioButton, onClick = azione),
        Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (icona != null) Icon(icona, null, Modifier.size(17.dp), tint = colore)
        Text(stringResource(nome), color = colore, fontSize = 13.5.sp, maxLines = 1)
    }
}

@Composable
private fun Comandi(nome: Int, icona: ImageVector, azione: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = azione).heightIn(min = 52.dp).padding(horizontal = 20.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Icon(icona, null, Modifier.size(22.dp), tint = LocalColori.current.segno)
    Text(stringResource(nome), color = LocalColori.current.testo, fontSize = 16.sp)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuPannello(m: Modello, p: Pannello) {
    val c = LocalColori.current
    var aperto by remember { mutableStateOf(false) }
    var nuova by remember { mutableStateOf(false) }
    Tasto(Icone.menu, stringResource(R.string.menu)) { aperto = true }
    if (aperto) ModalBottomSheet(
        { aperto = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.sfondo,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            if (p.cartella == null) {
                // Il tema riguarda tutta l'app: sta nella schermata delle fonti.
                Titolo(R.string.tema)
                Fila {
                    Opzione(R.string.tema_sistema, m.tema == Tema.SISTEMA) { m.scegliTema(Tema.SISTEMA) }
                    Opzione(R.string.tema_chiaro, m.tema == Tema.CHIARO) { m.scegliTema(Tema.CHIARO) }
                    Opzione(R.string.tema_scuro, m.tema == Tema.SCURO) { m.scegliTema(Tema.SCURO) }
                }
                return@Column
            }
            Comandi(R.string.nuova_cartella, Icone.piu) { aperto = false; nuova = true }
            Comandi(R.string.seleziona_tutto, Icone.tutto) { aperto = false; p.selezione = p.voci.mapTo(HashSet()) { it.percorso } }
            Titolo(R.string.vista)
            Fila {
                Opzione(R.string.elenco, !p.griglia, Icone.elenco) { m.scegliGriglia(p, false) }
                Opzione(R.string.griglia, p.griglia, Icone.griglia) { m.scegliGriglia(p, true) }
            }
            Titolo(R.string.ordina)
            Fila {
                for ((o, nome) in listOf(
                    Ordine.NOME to R.string.nome, Ordine.DATA to R.string.data,
                    Ordine.DIMENSIONE to R.string.dimensione, Ordine.TIPO to R.string.tipo,
                )) Opzione(nome, p.ordine == o, if (p.ordine != o) null else if (p.inverso) Icone.su else Icone.giu) { m.scegliOrdine(p, o) }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).toggleable(m.nascosti, role = Role.Switch) { m.cambiaNascosti() }
                    .heightIn(min = 56.dp).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.nascosti), Modifier.weight(1f), color = c.testo, fontSize = 16.sp)
                Switch(
                    m.nascosti, null,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = c.accento, checkedThumbColor = c.suAccento,
                        uncheckedTrackColor = c.barra, uncheckedThumbColor = c.secondario, uncheckedBorderColor = c.secondario,
                    ),
                )
            }
        }
    }
    if (nuova) ChiediNome(R.string.nuova_cartella, R.string.crea, "", { nuova = false }) { m.creaCartella(p, it) }
}

@Composable
fun BarraAzioni(m: Modello, p: Pannello, due: Boolean) {
    val contesto = LocalContext.current
    var rinomina by remember { mutableStateOf<String?>(null) }
    var elimina by remember { mutableStateOf<List<String>?>(null) }
    val scelti = p.selezione.toList()
    val altra = m.pannelli[1 - p.numero].cartella?.takeIf { due && it != p.cartella }
    // Con l'altro pannello aperto si va dritti lì; altrimenti si sceglie dove incollare.
    fun porta(a: Azione) {
        if (altra != null) m.chiedi(a, scelti, altra) else { m.appunti = Appunti(a, scelti); p.selezione = emptySet() }
    }
    Barra {
        Comando(Icone.copia, stringResource(R.string.copia)) { porta(Azione.COPIA) }
        Comando(Icone.sposta, stringResource(R.string.sposta)) { porta(Azione.SPOSTA) }
        if (scelti.size == 1) Comando(Icone.matita, stringResource(R.string.rinomina)) { rinomina = scelti[0] }
        if (p.voci.none { it.cartella && it.percorso in p.selezione }) {
            Comando(Icone.condividi, stringResource(R.string.condividi)) { m.condividi(contesto, scelti) }
        }
        Comando(Icone.cest, stringResource(R.string.elimina)) { elimina = scelti }
    }
    rinomina?.let { r ->
        ChiediNome(R.string.rinomina, R.string.rinomina, File(r).name, { rinomina = null }) { m.rinomina(r, it) }
    }
    elimina?.let { e ->
        Scelta(m.plurale(R.plurals.elimina_n, e.size), { elimina = null }, R.string.elimina to { m.elimina(e) })
    }
}
