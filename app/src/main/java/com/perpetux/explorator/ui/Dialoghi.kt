package com.perpetux.explorator.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
private fun VoceMenu(nome: Int, icona: ImageVector? = null, scelta: Boolean = false, azione: () -> Unit) = DropdownMenuItem(
    text = { Text(stringResource(nome)) },
    onClick = azione,
    leadingIcon = icona?.let { { Icon(it, null, Modifier.size(20.dp)) } },
    trailingIcon = if (scelta) ({ Icon(Icone.spunta, stringResource(R.string.selezionato), Modifier.size(20.dp)) }) else null,
)

@Composable
private fun Gruppo(nome: Int) {
    HorizontalDivider()
    Text(
        stringResource(nome), Modifier.padding(start = 12.dp, top = 10.dp, bottom = 2.dp),
        color = LocalColori.current.secondario, fontSize = 12.5.sp,
    )
}

@Composable
fun MenuPannello(m: Modello, p: Pannello) {
    var aperto by remember { mutableStateOf(false) }
    var nuova by remember { mutableStateOf(false) }
    Box {
        Tasto(Icone.menu, stringResource(R.string.menu)) { aperto = true }
        DropdownMenu(aperto, { aperto = false }) {
            if (p.cartella != null) {
                VoceMenu(R.string.nuova_cartella, Icone.piu) { aperto = false; nuova = true }
                VoceMenu(if (p.griglia) R.string.elenco else R.string.griglia, if (p.griglia) Icone.elenco else Icone.griglia) {
                    aperto = false; m.cambiaGriglia(p)
                }
                VoceMenu(R.string.seleziona_tutto, Icone.tutto) {
                    aperto = false; p.selezione = p.voci.mapTo(HashSet()) { it.percorso }
                }
                Gruppo(R.string.ordina)
                for ((o, nome) in listOf(
                    Ordine.NOME to R.string.nome, Ordine.DATA to R.string.data,
                    Ordine.DIMENSIONE to R.string.dimensione, Ordine.TIPO to R.string.tipo,
                )) VoceMenu(nome, scelta = m.ordine == o) { aperto = false; m.scegliOrdine(o) }
                HorizontalDivider()
                VoceMenu(R.string.nascosti, scelta = m.nascosti) { aperto = false; m.cambiaNascosti() }
            }
            Gruppo(R.string.tema)
            for ((t, nome) in listOf(
                Tema.SISTEMA to R.string.tema_sistema, Tema.CHIARO to R.string.tema_chiaro, Tema.SCURO to R.string.tema_scuro,
            )) VoceMenu(nome, scelta = m.tema == t) { aperto = false; m.scegliTema(t) }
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
