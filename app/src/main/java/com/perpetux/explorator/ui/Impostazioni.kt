package com.perpetux.explorator.ui

import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perpetux.explorator.Aggiornamento
import com.perpetux.explorator.BuildConfig
import com.perpetux.explorator.Modello
import com.perpetux.explorator.Nuova
import com.perpetux.explorator.R
import com.perpetux.explorator.Sezione
import com.perpetux.explorator.Tema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val CODICE = "https://github.com/perpetux/Explorator"

private val Sezione.titolo
    get() = when (this) {
        Sezione.ASPETTO -> R.string.aspetto
        Sezione.CARTELLE -> R.string.elenchi
        Sezione.PANNELLI -> R.string.pannelli
        Sezione.TRASFERIMENTI -> R.string.copia_sposta
        Sezione.CESTINO -> R.string.cestino
        Sezione.TELEGRAM -> R.string.telegram
        Sezione.INFORMAZIONI -> R.string.informazioni
    }

private val Sezione.icona: ImageVector
    get() = when (this) {
        Sezione.ASPETTO -> Icone.aspetto
        Sezione.CARTELLE -> Icone.griglia
        Sezione.PANNELLI -> Icone.due
        Sezione.TRASFERIMENTI -> Icone.copia
        Sezione.CESTINO -> Icone.cest
        Sezione.TELEGRAM -> Icone.aereo
        Sezione.INFORMAZIONI -> Icone.info
    }

private val temi = listOf(R.string.tema_sistema, R.string.tema_chiaro, R.string.tema_scuro)
private val misure = listOf(R.string.piccola, R.string.media, R.string.grande)
private val giorni = listOf(0, 7, 30)
private val rilasci = listOf(R.string.chiedi, R.string.copia, R.string.sposta)
private val conflitti = listOf(R.string.chiedi, R.string.tieni_entrambi, R.string.salta)

/** Sul telefono: elenco delle sezioni, poi la sezione. Su schermo largo: le due cose affiancate. */
@Composable
fun Impostazioni(m: Modello, largo: Boolean) {
    val c = LocalColori.current
    val aperta = m.sezione ?: if (largo) Sezione.ASPETTO else null
    // Una lambda, non un riferimento a funzione: Compose non si accorgerebbe che [largo] è cambiato.
    val chiudi = { if (m.sezione != null && !largo) m.sezione = null else m.chiudiImpostazioni() }
    BackHandler(onBack = chiudi)
    Surface(Modifier.fillMaxSize(), color = c.sfondo) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))) {
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Tasto(Icone.ind, stringResource(R.string.indietro), azione = chiudi)
                Text(
                    stringResource(if (largo || aperta == null) R.string.impostazioni else aperta.titolo),
                    color = c.testo, fontFamily = Titoli, fontWeight = FontWeight(680), fontSize = 23.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (largo) Row(Modifier.fillMaxSize()) {
                Pagina(Modifier.width(300.dp)) { Sezioni(m, aperta) }
                key(aperta) { Pagina(Modifier.weight(1f)) { Contenuto(m, aperta!!) } }
            } else key(aperta) { Pagina(Modifier.fillMaxWidth()) { if (aperta == null) Sezioni(m, null) else Contenuto(m, aperta) } }
        }
    }
}

@Composable
private fun Pagina(mod: Modifier, contenuto: @Composable ColumnScope.() -> Unit) = Column(
    mod.fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 16.dp)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)).widthIn(max = 640.dp),
    Arrangement.spacedBy(10.dp), content = contenuto,
)

@Composable
private fun Sezioni(m: Modello, aperta: Sezione?) {
    val c = LocalColori.current
    val si = stringResource(R.string.due_pannelli)
    for (s in Sezione.entries) if (s != Sezione.TELEGRAM || m.telegram.telegram.disponibile) {
        // Sotto il titolo i valori scelti, così spesso non serve entrare.
        val valori = when (s) {
            Sezione.ASPETTO -> listOfNotNull(stringResource(temi[m.tema.ordinal]), nomeLingua(LocalContext.current))
            Sezione.CARTELLE -> listOf(
                stringResource(if (m.grigliaBase) R.string.griglia else R.string.elenco), stringResource(ordini.first { it.first == m.ordineBase }.second),
            )
            Sezione.PANNELLI -> listOf(if (m.dueInVerticale) si else stringResource(R.string.un_pannello))
            Sezione.TRASFERIMENTI -> listOf(stringResource(rilasci[m.alRilascio]), stringResource(conflitti[m.seEsiste])).distinct()
            Sezione.CESTINO -> listOf(
                if (!m.usaCestino) stringResource(R.string.spento) else if (m.giorniCestino == 0) stringResource(R.string.mai) else m.plurale(R.plurals.giorni, m.giorniCestino),
            )
            Sezione.TELEGRAM -> listOf(stringResource(if (m.collegato) R.string.collegato else R.string.non_collegato))
            Sezione.INFORMAZIONI -> listOf(BuildConfig.VERSION_NAME)
        }
        val qui = s == aperta
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (qui) c.barra else c.superficie)
                .clickable(role = Role.Button) { m.sezione = s }.semantics { selected = qui }.padding(horizontal = 16.dp, vertical = 14.dp),
            Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            Icon(s.icona, null, Modifier.size(24.dp), tint = c.segno)
            Column(Modifier.weight(1f)) {
                Text(stringResource(s.titolo), color = c.testo, fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold)
                Text(valori.joinToString(" · "), color = c.secondario, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icone.avanti, null, Modifier.size(18.dp), tint = c.secondario)
        }
    }
}

@Composable
private fun Contenuto(m: Modello, s: Sezione) = when (s) {
    Sezione.ASPETTO -> Aspetto(m)
    Sezione.CARTELLE -> Cartelle(m)
    Sezione.PANNELLI -> Riquadro {
        Interruttore(R.string.due_in_verticale, m.dueInVerticale) { m.cambiaDue() }
        Interruttore(R.string.riapri, m.riapri) { m.cambiaRiapri() }
        Azione(R.string.pareggia, "${(m.divisione * 100).toInt()}% · ${(m.divisioneV * 100).toInt()}%", attiva = m.divisione != .5f || m.divisioneV != .5f) {
            m.divisione = .5f; m.divisioneV = .5f; m.salvaDivisione()
        }
    }
    Sezione.TRASFERIMENTI -> Riquadro {
        Scelte(R.string.al_rilascio, rilasci, m.alRilascio, m::scegliRilascio)
        Scelte(R.string.se_esiste, conflitti, m.seEsiste, m::scegliSeEsiste)
    }
    Sezione.CESTINO -> Riquadro {
        Interruttore(R.string.usa_cestino, m.usaCestino) { m.cambiaCestino() }
        Etichetta(R.string.svuota_dopo)
        Fila { for (g in giorni) Opzione(if (g == 0) stringResource(R.string.mai) else m.plurale(R.plurals.giorni, g), m.giorniCestino == g) { m.scegliGiorniCestino(g) } }
        Azione(R.string.apri_cestino, m.plurale(R.plurals.elementi, m.cestinati.size)) { m.chiudiImpostazioni(); m.apriCestino() }
    }
    Sezione.TELEGRAM -> Riquadro {
        var conferma by remember { mutableStateOf(false) }
        if (m.collegato) Azione(R.string.esci_telegram) { conferma = true }
        else Azione(R.string.accedi) { m.chiudiImpostazioni(); m.accesso = m.pannelli[m.attivo] }
        if (conferma) Scelta(stringResource(R.string.esci_telegram) + "?", { conferma = false }, R.string.esci to { m.esciTelegram() })
    }
    Sezione.INFORMAZIONI -> Informazioni(m)
}

@Composable
private fun Aspetto(m: Modello) {
    val contesto = LocalContext.current
    Riquadro {
        Scelte(R.string.tema, temi, m.tema.ordinal) { m.scegliTema(Tema.entries[it]) }
        if (Build.VERSION.SDK_INT >= 33) {
            Etichetta(R.string.lingua)
            val ora = lingua(contesto)
            Fila {
                Opzione(stringResource(R.string.tema_sistema), ora == "") { scegliLingua(contesto, "") }
                Opzione("Italiano", ora == "it") { scegliLingua(contesto, "it") }
                Opzione("English", ora == "en") { scegliLingua(contesto, "en") }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun Cartelle(m: Modello) {
    var conferma by remember { mutableStateOf(false) }
    Riquadro {
        Etichetta(R.string.vista_base)
        Fila {
            Opzione(stringResource(R.string.elenco), !m.grigliaBase, Icone.elenco) { m.scegliGrigliaBase(false) }
            Opzione(stringResource(R.string.griglia), m.grigliaBase, Icone.griglia) { m.scegliGrigliaBase(true) }
        }
        Etichetta(R.string.ordine_base)
        FilaOrdine(m.ordineBase, m.inversoBase) { m.scegliOrdineBase(it) }
        Azione(
            R.string.dimentica, m.plurale(R.plurals.cartelle, m.personalizzate), attiva = m.personalizzate > 0,
        ) { conferma = true }
    }
    Riquadro {
        Scelte(R.string.misura_griglia, misure, m.misura, m::scegliMisura)
        Interruttore(R.string.anteprime, m.anteprime) { m.cambiaAnteprime() }
        Interruttore(R.string.nomi_fotocamera, m.nomiFotocamera) { m.cambiaNomiFotocamera() }
        Interruttore(R.string.nascosti, m.nascosti) { m.cambiaNascosti() }
    }
    if (conferma) Scelta(stringResource(R.string.dimentica) + "?", { conferma = false }, R.string.ripristina to { m.dimenticaViste() })
}

@Composable
private fun Informazioni(m: Modello) {
    val contesto = LocalContext.current
    fun apri(i: Intent) { try { contesto.startActivity(i) } catch (_: Exception) {} }
    fun pagina(u: String) = apri(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
    val app = Uri.parse("package:${BuildConfig.APPLICATION_ID}")
    Aggiorna()
    Riquadro {
        Azione(R.string.guida) { m.guida = true }
        Azione(R.string.versione, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") { pagina("$CODICE/releases") }
        Azione(R.string.codice, "GitHub") { pagina(CODICE) }
        Azione(R.string.licenza, "GPL-3.0") { pagina("$CODICE/blob/main/LICENSE") }
        Azione(R.string.segnala, "GitHub") { pagina("$CODICE/issues") }
    }
    Riquadro {
        if (Build.VERSION.SDK_INT >= 30) Azione(R.string.accesso_file) { apri(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, app)) }
        Azione(R.string.notifiche) {
            apri(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, BuildConfig.APPLICATION_ID))
        }
    }
}

/** Un tocco cerca, il secondo scarica e installa. */
@Composable
private fun Aggiorna() {
    val contesto = LocalContext.current
    val ambito = rememberCoroutineScope()
    var stato by remember { mutableStateOf<String?>(null) }
    var nuova by remember { mutableStateOf<Nuova?>(null) }
    var occupato by remember { mutableStateOf(false) }
    val cerco = stringResource(R.string.cerco)
    val aggiornata = stringResource(R.string.aggiornata)
    val errore = stringResource(R.string.senza_rete)
    fun lancia(cosa: suspend () -> Unit) {
        if (occupato) return
        occupato = true
        ambito.launch {
            try { cosa() } catch (e: CancellationException) { throw e } catch (_: Exception) { stato = errore } finally { occupato = false }
        }
    }
    Riquadro {
        val n = nuova
        if (n == null) Azione(R.string.cerca_aggiornamenti, stato.orEmpty(), attiva = !occupato) {
            lancia { stato = cerco; nuova = Aggiornamento.cerca(); stato = if (nuova == null) aggiornata else null }
        } else Azione(R.string.installa, stato ?: "${n.versione} (${n.build})", attiva = !occupato) {
            lancia {
                val f = Aggiornamento.scarica(contesto, n) { stato = "${(it * 100).toInt()}%" }
                stato = null
                Aggiornamento.installa(contesto, f)
            }
        }
    }
}

// Lingua dell'app: la conserva Android (dalla 13), non l'app.
private fun lingua(c: Context): String =
    if (Build.VERSION.SDK_INT < 33) "" else c.getSystemService(LocaleManager::class.java).applicationLocales.let { if (it.isEmpty) "" else it[0].language }

private fun scegliLingua(c: Context, l: String) {
    if (Build.VERSION.SDK_INT >= 33) c.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(l)
}

private fun nomeLingua(c: Context) = when (lingua(c)) { "it" -> "Italiano"; "en" -> "English"; else -> null }

@Composable
private fun Riquadro(contenuto: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(LocalColori.current.superficie).padding(vertical = 6.dp),
    content = contenuto,
)

@Composable
private fun Etichetta(nome: Int) = Text(
    stringResource(nome), Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp), color = LocalColori.current.testo, fontSize = 16.sp,
)

@Composable
private fun Scelte(nome: Int, voci: List<Int>, scelta: Int, scegli: (Int) -> Unit) {
    Etichetta(nome)
    Fila { voci.forEachIndexed { i, v -> Opzione(stringResource(v), i == scelta) { scegli(i) } } }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun Azione(nome: Int, valore: String = "", attiva: Boolean = true, azione: () -> Unit) {
    val c = LocalColori.current
    Row(
        Modifier.fillMaxWidth().clickable(attiva, role = Role.Button, onClick = azione).heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Text(stringResource(nome), Modifier.weight(1f), color = if (attiva) c.testo else c.secondario, fontSize = 16.sp)
        Text(valore, color = c.secondario, fontSize = 14.sp)
        if (attiva) Icon(Icone.avanti, null, Modifier.size(16.dp), tint = c.secondario)
    }
}
