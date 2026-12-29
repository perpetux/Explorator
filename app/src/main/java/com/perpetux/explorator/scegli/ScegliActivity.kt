package com.perpetux.explorator.scegli

import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.viewModels
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.perpetux.explorator.AttivitaFile
import com.perpetux.explorator.R
import com.perpetux.explorator.fotocamera
import com.perpetux.explorator.leggibile
import com.perpetux.explorator.nucleo.Voce
import com.perpetux.explorator.ui.GrigliaElenco
import com.perpetux.explorator.ui.GrigliaVoci
import com.perpetux.explorator.ui.Icone
import com.perpetux.explorator.ui.LocalAnteprime
import com.perpetux.explorator.ui.LocalColori
import com.perpetux.explorator.ui.Tasto
import com.perpetux.explorator.ui.TastoVivo
import com.perpetux.explorator.ui.Tessere
import com.perpetux.explorator.ui.Titoli
import com.perpetux.explorator.ui.VistaVoce
import com.perpetux.explorator.ui.Volume
import com.perpetux.explorator.ui.descrizione
import java.io.File

/** Un'altra app chiede dei file: si sceglie tra le fonti di Explorator e si torna da lei. */
class ScegliActivity : AttivitaFile() {
    private val s: Scegli by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        s.richiesta(intent)
        mostra({ s.tema }) {
            CompositionLocalProvider(LocalAnteprime provides s.anteprime) { Schermo(s, permesso, ::chiediFile, ::finish, ::consegna) }
        }
    }

    override fun pronta(appenaConcesso: Boolean) = s.avvia(appenaConcesso)

    /** L'altra app riceve il permesso di leggere solo questi file. */
    private fun consegna(percorsi: List<String>) {
        val uri = percorsi.map { FileProvider.getUriForFile(this, "$packageName.file", File(it)) }
        val i = Intent().addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (uri.size == 1) i.data = uri[0]
        else i.clipData = ClipData(null, percorsi.map { tipo(it) ?: "application/octet-stream" }.distinct().toTypedArray(), ClipData.Item(uri[0]))
            .apply { uri.drop(1).forEach { addItem(ClipData.Item(it)) } }
        setResult(RESULT_OK, i)
        finish()
    }
}

@Composable
private fun Schermo(s: Scegli, permesso: Boolean, chiediFile: () -> Unit, chiudi: () -> Unit, consegna: (List<String>) -> Unit) {
    val c = LocalColori.current
    val cartella = s.cartella
    BackHandler { if (!s.su()) chiudi() }
    Column(Modifier.fillMaxSize().background(c.sfondo).safeDrawingPadding()) {
        Testata(s, cartella, chiudi)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (!permesso) Button(chiediFile, Modifier.align(Alignment.Center), colors = ButtonDefaults.buttonColors(c.accento, c.suAccento)) {
                Text(stringResource(R.string.permesso), Modifier.padding(vertical = 6.dp), fontSize = 16.sp)
            } else if (cartella == null) Fonti(s) else {
                if (s.carica) CircularProgressIndicator(Modifier.align(Alignment.Center), color = c.segno)
                else if (s.voci.isEmpty()) Text(
                    stringResource(if (s.errore) R.string.non_leggibile else if (s.esclusi) R.string.nessun_adatto else R.string.vuota),
                    Modifier.align(Alignment.Center), color = c.secondario,
                )
                val nomi = s.nomiFotocamera || !fotocamera(cartella) || !s.anteprime
                GrigliaVoci(s.voci, s.griglia, s.misura, s.scorrimento(cartella), 12.dp) { v, tocco ->
                    val scelto = v.percorso in s.scelti
                    VistaVoce(v, s.griglia, scelto, nomi, false, Modifier.tocco(s, v, scelto, tocco, LocalIndication.current, consegna)) { descrizione(v, s.nascosti, it) }
                }
            }
        }
        if (s.scelti.isNotEmpty()) Row(
            Modifier.fillMaxWidth().background(c.barra).padding(start = 4.dp, end = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Tasto(Icone.chiudi, stringResource(R.string.annulla)) { s.lascia() }
            Text(pluralStringResource(R.plurals.selezionati, s.scelti.size, s.scelti.size), Modifier.weight(1f), color = c.testo, fontSize = 16.sp)
            Button({ s.consegna(s.scelti, consegna) }, colors = ButtonDefaults.buttonColors(c.accento, c.suAccento)) { Text(stringResource(R.string.scegli), fontSize = 16.sp) }
        }
    }
}

/** Un file solo: toccarlo basta. Se l'altra app ne accetta di più, si segnano e si conferma. */
private fun Modifier.tocco(s: Scegli, v: Voce, scelto: Boolean, tocco: MutableInteractionSource, segno: Indication, consegna: (List<String>) -> Unit) = when {
    v.cartella -> clickable(tocco, segno, role = Role.Button) { s.apri(v.percorso) }
    s.piu -> toggleable(scelto, tocco, segno, role = Role.Checkbox) { s.tocca(v) }
    else -> clickable(tocco, segno, role = Role.Button) { s.consegna(listOf(v.percorso), consegna) }
}

@Composable
private fun Testata(s: Scegli, cartella: String?, chiudi: () -> Unit) {
    val c = LocalColori.current
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 4.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (cartella == null) Tasto(Icone.chiudi, stringResource(R.string.chiudi), azione = chiudi)
        else Tasto(Icone.ind, stringResource(R.string.indietro)) { s.su() }
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            val titolo = stringResource(if (s.piu) R.string.scegli_piu else R.string.scegli_uno)
            val volume = s.luoghi.firstOrNull { it.volume && it.percorso == cartella }
            Text(
                if (cartella == null) titolo else volume?.nome ?: File(cartella).name, color = c.testo, fontFamily = Titoli,
                fontWeight = FontWeight(750), fontSize = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (cartella != null) Text(
                if (volume != null) titolo else s.luoghi.leggibile(File(cartella).parent.orEmpty()),
                color = c.segno, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis,
            )
        }
        // Il tasto mostra la vista a cui si passa.
        if (cartella != null) TastoVivo(GrigliaElenco, s.griglia, stringResource(if (s.griglia) R.string.elenco else R.string.griglia)) { s.cambiaVista() }
    }
}

@Composable
private fun Fonti(s: Scegli) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp),
) {
    for (l in s.luoghi) if (l.volume) Volume(l, false) { s.entra(l) }
    Tessere(s.luoghi.filter { !it.volume && !it.preferito }, null, s::entra)
    val preferiti = s.luoghi.filter { it.preferito }
    if (preferiti.isNotEmpty()) {
        Text(stringResource(R.string.preferiti), Modifier.padding(start = 4.dp, top = 8.dp), color = LocalColori.current.secondario, fontSize = 13.sp)
        Tessere(preferiti, null, s::entra)
    }
}
