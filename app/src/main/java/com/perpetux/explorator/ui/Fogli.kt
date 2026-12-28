package com.perpetux.explorator.ui

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.SecureFlagPolicy
import com.perpetux.explorator.Luogo
import com.perpetux.explorator.Modello
import com.perpetux.explorator.R
import com.perpetux.explorator.nucleo.Azione
import com.perpetux.explorator.nucleo.Motivo
import com.perpetux.explorator.nucleo.Voce
import com.perpetux.explorator.salva.FonteCondivisa
import com.perpetux.explorator.telegram.diTelegram
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Foglio(chiudi: () -> Unit, segreto: Boolean = false, contenuto: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    chiudi, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = LocalColori.current.sfondo,
    // Un foglio segreto non finisce in schermate, registrazioni e app recenti.
    properties = ModalBottomSheetProperties(securePolicy = if (segreto) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit),
) { Column(Modifier.padding(bottom = 12.dp), content = contenuto) }

@Composable
fun TitoloFoglio(testo: String) = Text(
    testo, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = LocalColori.current.testo, fontFamily = Titoli,
    fontWeight = FontWeight(750), fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
)

/** Ciò che non è riuscito, con il motivo; si può riprovare solo quello. */
@Composable
fun FoglioFalliti(m: Modello) {
    val c = LocalColori.current
    val contesto = LocalContext.current
    val f = m.falliti.firstOrNull() ?: return
    val errori = f.esito.errori
    key(f) {
        var sicuro by remember { mutableStateOf(false) }
        if (sicuro) Scelta(m.plurale(R.plurals.elimina_n, errori.size), { sicuro = false }, R.string.elimina to { m.eliminaFalliti(f) })
        Foglio({ m.chiudiFalliti(f) }) {
            TitoloFoglio(m.plurale(R.plurals.falliti, errori.size))
            if (f.esito.mancano > 0) Text(
                stringResource(R.string.mancano, Formatter.formatShortFileSize(contesto, f.esito.mancano)),
                Modifier.padding(horizontal = 20.dp), color = c.segno, fontSize = 15.sp,
            )
            LazyColumn(Modifier.weight(1f, fill = false).padding(top = 8.dp)) {
                items(errori) { e ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp)) {
                        Text(m.nome(e.percorso), color = c.testo, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        Text(
                            listOfNotNull(stringResource(motivo(e.motivo)), File(e.percorso).parent?.let(m::leggibile)).joinToString(" · "),
                            color = c.secondario, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                        )
                        e.dettaglio?.let { Text(it, color = c.secondario, fontSize = 12.5.sp, maxLines = 4, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.End, Alignment.CenterVertically) {
                TextButton({ m.chiudiFalliti(f) }) { Text(stringResource(R.string.chiudi)) }
                if (f.richiesta.azione == Azione.CESTINA) TextButton({ sicuro = true }) { Text(stringResource(R.string.elimina_sempre)) }
                Spacer(Modifier.width(8.dp))
                // I file di altre app si possono leggere una volta sola: vanno condivisi di nuovo.
                if (f.richiesta.origine !is FonteCondivisa) Button({ m.riprova(f) }, colors = ButtonDefaults.buttonColors(c.accento, c.suAccento)) { Text(stringResource(R.string.riprova)) }
            }
        }
    }
}

private fun motivo(x: Motivo) = when (x) {
    Motivo.SPARITO -> R.string.non_trovato
    Motivo.SPAZIO -> R.string.spazio_finito
    Motivo.NEGATO -> R.string.negato
    Motivo.TROPPO_GRANDE -> R.string.troppo_grande
    Motivo.DENTRO_SE_STESSA -> R.string.dentro_se_stessa
    Motivo.NOME -> R.string.nome_non_ammesso
    Motivo.ALTRO -> R.string.errore
}

@Composable
fun FoglioDettagli(m: Modello, voci: List<Voce>, chiudi: () -> Unit) {
    val contesto = LocalContext.current
    val s by produceState<Modello.Somma?>(null, voci) { m.somma(voci) { value = it } }
    val sola = voci.singleOrNull()
    Foglio(chiudi) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            TitoloFoglio(sola?.nome ?: m.plurale(R.plurals.elementi, voci.size))
            s?.let {
                Dato(R.string.dimensione, Formatter.formatFileSize(contesto, it.byte) + if (it.finita) "" else "…")
                if (sola?.cartella != false) Dato(
                    R.string.contenuto, m.plurale(R.plurals.n_file, it.file) + " · " + m.plurale(R.plurals.cartelle, it.cartelle),
                )
            }
            if (sola != null) {
                if (sola.estensione.isNotEmpty()) Dato(R.string.tipo, sola.estensione.uppercase())
                if (sola.data > 0) Dato(R.string.modificato, DateUtils.formatDateTime(contesto, sola.data, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME))
                Dato(R.string.percorso, if (diTelegram(sola.percorso)) m.leggibile(sola.percorso) else sola.percorso)
                if (!diTelegram(sola.percorso)) Comandi(R.string.copia_percorso, Icone.copia) { m.copiaTesto(contesto, sola.percorso); chiudi() }
            }
        }
    }
}

@Composable
private fun Dato(nome: Int, valore: String) = Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp)) {
    Text(stringResource(nome), Modifier.width(96.dp), color = LocalColori.current.secondario, fontSize = 14.5.sp)
    Text(valore, Modifier.weight(1f), color = LocalColori.current.testo, fontSize = 14.5.sp)
}

@Composable
fun FoglioPreferito(m: Modello, l: Luogo, chiudi: () -> Unit) = Foglio(chiudi) {
    TitoloFoglio(l.nome)
    Comandi(R.string.sposta_su, Icone.su) { m.spostaPreferito(l.percorso, -1) }
    Comandi(R.string.sposta_giu, Icone.giu) { m.spostaPreferito(l.percorso, 1) }
    Comandi(R.string.togli_preferito, Icone.stella) { m.cambiaPreferito(l.percorso); chiudi() }
}
