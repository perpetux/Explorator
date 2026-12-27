package com.perpetux.explorator

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.icu.text.Collator
import android.icu.text.RuleBasedCollator
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.perpetux.explorator.locale.Cestinato
import com.perpetux.explorator.locale.Cestino
import com.perpetux.explorator.locale.FonteLocale
import com.perpetux.explorator.nucleo.Azione
import com.perpetux.explorator.nucleo.Conflitto
import com.perpetux.explorator.nucleo.Richiesta
import com.perpetux.explorator.nucleo.Voce
import com.perpetux.explorator.nucleo.riprova
import com.perpetux.explorator.nucleo.senzaAnnidati
import com.perpetux.explorator.nucleo.traScelti
import com.perpetux.explorator.salva.SalvaActivity
import com.perpetux.explorator.salva.leggiLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.Normalizer

enum class Ordine { NOME, DATA, DIMENSIONE, TIPO }
enum class Tema { SISTEMA, CHIARO, SCURO }
enum class Sezione { ASPETTO, CARTELLE, PANNELLI, TRASFERIMENTI, CESTINO, INFORMAZIONI }

/** Messaggio in basso; con [azione] ha un tasto. */
class Avviso(val testo: String, val azione: Int? = null, val fai: () -> Unit = {})

data class Appunti(val azione: Azione, val percorsi: List<String>)

class Trascinamento(val da: Pannello, val percorsi: List<String>, val prima: Voce)

/** Un pannello; [cartella] nulla vuol dire schermata delle fonti. */
class Pannello(val numero: Int) {
    var cartella by mutableStateOf<String?>(null)
    var voci by mutableStateOf<List<Voce>>(emptyList())
    var carica by mutableStateOf(false)
    var errore by mutableStateOf(false)
    var selezione by mutableStateOf<Set<String>>(emptySet())
    var cerca by mutableStateOf<String?>(null)
    var griglia by mutableStateOf(false)
    var ordine by mutableStateOf(Ordine.NOME)
    var inverso by mutableStateOf(false)
    var lavoro: Job? = null
    private val scorrimenti = HashMap<String, LazyGridState>()
    /** I risultati di una ricerca hanno il loro scorrimento: chiudendola si torna dov'era la cartella. */
    fun scorrimento(p: String) = scorrimenti.getOrPut(if (cerca.isNullOrBlank()) p else "$p\u0000") { LazyGridState() }
}

fun fotocamera(cartella: String) = (cartella + "/")
    .startsWith(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM).path + "/")

/** Le cartelle prima dei file. */
fun ordinate(ordine: Ordine, inverso: Boolean, v: List<Voce>): List<Voce> {
    // file2 viene prima di file10.
    val c = Collator.getInstance().also { (it as? RuleBasedCollator)?.numericCollation = true }
    val chiavi = v.associateWith { c.getCollationKey(it.nome) }
    val nome = compareBy<Voce> { chiavi[it] }
    val poi = when (ordine) {
        Ordine.NOME -> nome
        Ordine.DATA -> compareByDescending<Voce> { it.data }.then(nome)
        Ordine.DIMENSIONE -> compareByDescending<Voce> { it.dimensione }.then(nome)
        Ordine.TIPO -> compareBy<Voce> { it.estensione }.then(nome)
    }
    return v.sortedWith(compareByDescending<Voce> { it.cartella }.then(if (inverso) poi.reversed() else poi))
}

class Modello(app: Application) : AndroidViewModel(app) {
    private val pref = app.getSharedPreferences("impostazioni", Context.MODE_PRIVATE)
    private val ordini = app.getSharedPreferences("ordini", Context.MODE_PRIVATE)
    private val viste = app.getSharedPreferences("viste", Context.MODE_PRIVATE)
    val coda = (app as App).coda
    val messaggi = MutableSharedFlow<Avviso>(extraBufferCapacity = 8)

    val pannelli = listOf(Pannello(0), Pannello(1))
    var attivo by mutableIntStateOf(0)
    var luoghi by mutableStateOf<List<Luogo>>(emptyList())
    var appunti by mutableStateOf<Appunti?>(null)
    var conflitto by mutableStateOf<Richiesta?>(null)
    var esistenti by mutableStateOf<List<String>>(emptyList())

    var tema by mutableStateOf(Tema.entries[pref.getInt("tema", 0)])
        private set
    var nascosti by mutableStateOf(pref.getBoolean("nascosti", false))
        private set
    var dueInVerticale by mutableStateOf(pref.getBoolean("due", false))
        private set
    var grigliaBase by mutableStateOf(pref.getBoolean("griglia", false))
        private set
    var ordineBase by mutableStateOf(Ordine.entries[pref.getInt("ordine", 0) / 2])
        private set
    var inversoBase by mutableStateOf(pref.getInt("ordine", 0) % 2 == 1)
        private set
    /** Tessere della griglia: 0 piccole, 1 medie, 2 grandi. */
    var misura by mutableIntStateOf(pref.getInt("misura", 1))
        private set
    var anteprime by mutableStateOf(pref.getBoolean("anteprime", true))
        private set
    var nomiFotocamera by mutableStateOf(pref.getBoolean("nomiFotocamera", false))
        private set
    var riapri by mutableStateOf(pref.getBoolean("riapri", true))
        private set
    /** Dopo un trascinamento: 0 chiede, 1 copia, 2 sposta. */
    var alRilascio by mutableIntStateOf(pref.getInt("rilascio", 0))
        private set
    /** Se il nome c'è già: 0 chiede, 1 tiene entrambi, 2 salta. */
    var seEsiste by mutableIntStateOf(pref.getInt("esiste", 0))
        private set
    /** Cartelle con una vista o un ordine scelti apposta. */
    var personalizzate by mutableIntStateOf(0)
        private set
    var usaCestino by mutableStateOf(pref.getBoolean("cestino", true))
        private set
    /** Giorni dopo i quali il cestino si svuota da solo; 0 mai. */
    var giorniCestino by mutableIntStateOf(pref.getInt("giorniCestino", 30))
        private set
    var cestinati by mutableStateOf<List<Cestinato>>(emptyList())
        private set
    var cestino by mutableStateOf(false)
        private set
    var falliti by mutableStateOf<List<Finito>>(emptyList())
        private set
    var preferiti by mutableStateOf(pref.getString("preferiti", null)?.split('\n').orEmpty())
        private set
    /** Pannello a cui si sta scegliendo la fonte. */
    var scegliFonte by mutableStateOf<Pannello?>(null)
    var impostazioni by mutableStateOf(false)
        private set
    /** Sezione aperta delle impostazioni; nulla vuol dire l'elenco delle sezioni. */
    var sezione by mutableStateOf<Sezione?>(null)
    var divisione by mutableFloatStateOf(pref.getFloat("divisione", .5f))
    var divisioneV by mutableFloatStateOf(pref.getFloat("divisioneV", .5f))

    var trascinamento by mutableStateOf<Trascinamento?>(null)
    var dito by mutableStateOf(Offset.Zero)
    var rilascio by mutableStateOf<Pair<Trascinamento, String>?>(null)
    /** Cartelle su cui si può lasciare; vince la più piccola sotto il dito. */
    val bersagli = HashMap<Any, Pair<Rect, String>>()
    /** Vero se il dito è sul pannello [p] o sulla sua linguetta. */
    fun suDiSe(p: Pannello) = listOf("pannello${p.numero}", "linguetta${p.numero}").any { bersagli[it]?.first?.contains(dito) == true }
    val bersaglio: String?
        get() = bersagli.values.filter { it.first.contains(dito) }
            .minByOrNull { it.first.width * it.first.height }?.second

    private val smetti = osservaVolumi(app) { viewModelScope.launch { aggiornaLuoghi(); aggiorna() } }
    override fun onCleared() = smetti()

    init {
        viewModelScope.launch {
            coda.finiti.collect { f ->
                if (f.esito.errori.isNotEmpty()) falliti += f
                val buttati = f.esito.cestinati
                if (buttati.isNotEmpty()) {
                    messaggi.tryEmit(Avviso(plurale(R.plurals.nel_cestino, buttati.size), R.string.annulla_azione) { ripristina(buttati) })
                }
                val r = f.richiesta
                // Di ciò che arriva da altre app dice già la notifica.
                if (r.origine === FonteLocale && (r.azione == Azione.COPIA || r.azione == Azione.SPOSTA) && !f.annullata && f.esito.errori.isEmpty() && r.conflitto != Conflitto.SALTA) {
                    val quanti = plurale(if (r.azione == Azione.COPIA) R.plurals.copiati else R.plurals.spostati, senzaAnnidati(r.percorsi).size)
                    val visibile = pannelli[attivo].cartella == r.cartella
                    val dove = luoghi.firstOrNull { it.percorso == r.cartella }?.nome ?: File(r.cartella).name
                    messaggi.tryEmit(if (visibile) Avviso(quanti) else Avviso("$quanti → $dove", R.string.apri) { vai(pannelli[attivo], r.cartella) })
                }
                aggiornaLuoghi()
                aggiorna()
            }
        }
    }

    fun plurale(id: Int, n: Int) = getApplication<App>().resources.getQuantityString(id, n, n)
    private fun testo(id: Int) = getApplication<App>().getString(id)
    private fun avvisa(t: String) { messaggi.tryEmit(Avviso(t)) }

    private var avviato = false
    /** Appena dato il permesso, per qualche istante Android può mostrare un elenco incompleto: si rilegge. */
    fun avvia(appenaConcesso: Boolean = false) {
        if (appenaConcesso) viewModelScope.launch { for (t in listOf(600L, 1800L)) { delay(t); aggiornaLuoghi(); aggiorna() } }
        viewModelScope.launch {
            aggiornaLuoghi()
            if (!avviato) {
                avviato = true
                svuotaVecchi()
                if (riapri) for (p in pannelli) pref.getString("cartella${p.numero}", null)
                    ?.takeIf { File(it).isDirectory }?.let { vai(p, it) }
            } else aggiorna()
            apriRichiesta()
        }
    }

    /** Cartella chiesta da una notifica: si apre appena le fonti sono note. */
    private var richiesta: String? = null
    fun mostra(cartella: String) {
        richiesta = cartella
        if (avviato) apriRichiesta()
    }
    private fun apriRichiesta() {
        val c = richiesta ?: return
        richiesta = null
        if (volume(c) == null || !File(c).isDirectory) return
        cestino = false
        impostazioni = false
        vai(pannelli[attivo], c)
    }

    /** Le notifiche si chiedono una volta sola. */
    fun primaVoltaNotifiche(): Boolean {
        if (pref.getBoolean("chiesteNotifiche", false)) return false
        pref.edit().putBoolean("chiesteNotifiche", true).apply()
        return true
    }

    private suspend fun aggiornaLuoghi() {
        luoghi = withContext(Dispatchers.IO) { cercaLuoghi(getApplication(), preferiti) }
        cestinati = withContext(Dispatchers.IO) { Cestino.elenca() }
    }

    private fun svuotaVecchi() {
        if (giorniCestino == 0) return
        val limite = System.currentTimeMillis() - giorniCestino * 86_400_000L
        val vecchi = cestinati.filter { it.quando < limite }.map { it.id }
        if (vecchi.isNotEmpty()) eliminaPerSempre(vecchi)
    }

    fun volume(percorso: String) = luoghi.volume(percorso)

    /** Fonte da cui si è arrivati a [cartella]: la più vicina, preferiti compresi. */
    fun fonte(cartella: String) = luoghi.filter { (cartella + "/").startsWith(it.percorso + "/") }.maxByOrNull { it.percorso.length }

    fun leggibile(percorso: String) = luoghi.leggibile(percorso)

    /** Cartelle da attraversare per arrivare a [cartella], dalla radice del volume. */
    fun antenati(cartella: String): List<String> {
        val radice = volume(cartella)?.percorso ?: return emptyList()
        return generateSequence(cartella) { File(it).parent.takeIf { _ -> it != radice } }.toList().reversed()
    }

    fun vai(p: Pannello, cartella: String?) {
        p.selezione = emptySet()
        p.cerca = null
        p.voci = emptyList()
        p.cartella = cartella
        pref.edit().putString("cartella${p.numero}", cartella).apply()
        if (cartella != null) {
            leggiVista(p, cartella)
        }
        leggi(p)
    }

    /** Vista e ordine: quelli scelti per la cartella, altrimenti quelli predefiniti. */
    private fun leggiVista(p: Pannello, cartella: String) {
        val o = ordini.getInt(cartella, codice(ordineBase, inversoBase))
        p.ordine = Ordine.entries[o / 2]
        p.inverso = o % 2 == 1
        p.griglia = viste.getBoolean(cartella, grigliaBase || fotocamera(cartella))
    }

    private fun codice(o: Ordine, inverso: Boolean) = o.ordinal * 2 + if (inverso) 1 else 0

    fun scambia() {
        val (a, b) = pannelli.map { it.cartella }
        vai(pannelli[0], b)
        vai(pannelli[1], a)
    }

    fun aggiorna() { for (p in pannelli) leggi(p) }

    fun cercaIn(p: Pannello, testo: String?) {
        // Con i risultati ancora a video la cartella perderebbe il punto in cui si era.
        if (!p.cerca.isNullOrBlank() && testo.isNullOrBlank()) p.voci = emptyList()
        p.cerca = testo
        p.selezione = emptySet()
        leggi(p, attesa = 250, daCapo = !testo.isNullOrBlank())
    }

    private fun leggi(p: Pannello, attesa: Long = 0, daCapo: Boolean = false) {
        p.lavoro?.cancel()
        val cartella = p.cartella ?: return
        val filtro = p.cerca?.trim().orEmpty()
        p.lavoro = viewModelScope.launch {
            if (filtro.isNotEmpty()) delay(attesa)
            p.carica = p.voci.isEmpty()
            try {
                val v = withContext(Dispatchers.IO) {
                    ordinate(p.ordine, p.inverso, if (filtro.isEmpty()) FonteLocale.elenca(cartella).filter(::visibile) else trova(cartella, filtro))
                }
                p.voci = v
                // Con un ordine nuovo si riparte dall'alto, non dal file che si stava guardando.
                if (daCapo) p.scorrimento(cartella).requestScrollToItem(0)
                p.errore = false
                val ci = v.mapTo(HashSet()) { it.percorso }
                p.selezione = p.selezione.filterTo(HashSet()) { it in ci }
            } catch (_: IOException) {
                p.voci = emptyList()
                p.selezione = emptySet()
                // Cartella sparita (eliminata, scheda tolta): si sale alla prima che c'è, o alle fonti.
                val sparita = withContext(Dispatchers.IO) { !File(cartella).exists() }
                // Quando si toglie una scheda Android smonta anche la memoria interna, a volte per più di dieci secondi:
                // quella torna sempre e si aspetta; una scheda può non tornare.
                val radice = volume(cartella)?.percorso
                val interna = radice == Environment.getExternalStorageDirectory().path
                var tentativi = 0
                if (sparita && radice != null) while (interna || tentativi++ < 8) {
                    if (withContext(Dispatchers.IO) { File(radice).canRead() }) break
                    p.errore = true
                    p.carica = false
                    delay(300)
                }
                if (sparita && withContext(Dispatchers.IO) { File(cartella).exists() }) {
                    leggi(p)
                    return@launch
                }
                if (sparita) {
                    val c = withContext(Dispatchers.IO) { generateSequence(File(cartella).parentFile) { it.parentFile }.firstOrNull { it.isDirectory } }
                    vai(p, c?.path?.takeIf { volume(it) != null })
                    return@launch
                }
                p.errore = true
            }
            p.carica = false
        }
    }

    private fun visibile(v: Voce) = nascosti || !v.nome.startsWith(".")

    private suspend fun trova(radice: String, filtro: String): List<Voce> {
        val trovati = mutableListOf<Voce>()
        val cercato = semplice(filtro)
        val daVedere = ArrayDeque(listOf(radice))
        while (daVedere.isNotEmpty() && trovati.size < 1000) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val voci = try { FonteLocale.elenca(daVedere.removeFirst()) } catch (_: IOException) { continue }
            for (v in voci) if (visibile(v)) {
                if (semplice(v.nome).contains(cercato, ignoreCase = true)) trovati += v
                if (v.cartella) daVedere += v.percorso
            }
        }
        return trovati
    }

    /** Senza accenti: "caffe" trova "Caffè", comunque sia scritto nel nome. */
    private fun semplice(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(ACCENTI, "")

    // Impostazioni
    fun apriImpostazioni() {
        personalizzate = (ordini.all.keys + viste.all.keys).size
        sezione = null
        impostazioni = true
    }
    fun chiudiImpostazioni() { impostazioni = false }

    /** Le cartelle aperte seguono subito i nuovi valori predefiniti. */
    private fun rileggiViste() {
        for (p in pannelli) p.cartella?.let { leggiVista(p, it) }
        aggiorna()
    }
    fun scegliGrigliaBase(si: Boolean) { grigliaBase = si; pref.edit().putBoolean("griglia", si).apply(); rileggiViste() }
    fun scegliOrdineBase(o: Ordine) {
        inversoBase = ordineBase == o && !inversoBase
        ordineBase = o
        pref.edit().putInt("ordine", codice(o, inversoBase)).apply()
        rileggiViste()
    }
    fun dimenticaViste() {
        ordini.edit().clear().apply()
        viste.edit().clear().apply()
        personalizzate = 0
        rileggiViste()
    }
    fun scegliMisura(i: Int) { misura = i; pref.edit().putInt("misura", i).apply() }
    fun cambiaAnteprime() { anteprime = !anteprime; pref.edit().putBoolean("anteprime", anteprime).apply() }
    fun cambiaNomiFotocamera() { nomiFotocamera = !nomiFotocamera; pref.edit().putBoolean("nomiFotocamera", nomiFotocamera).apply() }
    fun cambiaRiapri() { riapri = !riapri; pref.edit().putBoolean("riapri", riapri).apply() }
    fun cambiaCestino() { usaCestino = !usaCestino; pref.edit().putBoolean("cestino", usaCestino).apply() }
    fun scegliGiorniCestino(g: Int) { giorniCestino = g; pref.edit().putInt("giorniCestino", g).apply() }
    fun scegliRilascio(i: Int) { alRilascio = i; pref.edit().putInt("rilascio", i).apply() }
    fun scegliSeEsiste(i: Int) { seEsiste = i; pref.edit().putInt("esiste", i).apply() }

    fun scegliTema(t: Tema) { tema = t; pref.edit().putInt("tema", t.ordinal).apply() }
    /** Vale per la cartella aperta; scegliere di nuovo lo stesso ordine lo inverte. */
    fun scegliOrdine(p: Pannello, o: Ordine) {
        p.inverso = p.ordine == o && !p.inverso
        p.ordine = o
        p.cartella?.let { ordini.edit().putInt(it, codice(o, p.inverso)).apply() }
        leggi(p, daCapo = true)
    }
    fun cambiaNascosti() { nascosti = !nascosti; pref.edit().putBoolean("nascosti", nascosti).apply(); aggiorna() }
    fun cambiaDue() { dueInVerticale = !dueInVerticale; pref.edit().putBoolean("due", dueInVerticale).apply() }
    fun salvaDivisione() { pref.edit().putFloat("divisione", divisione).putFloat("divisioneV", divisioneV).apply() }
    fun scegliGriglia(p: Pannello, si: Boolean) {
        p.griglia = si
        p.cartella?.let { viste.edit().putBoolean(it, p.griglia).apply() }
    }

    fun seleziona(p: Pannello, v: Voce) {
        p.selezione = if (v.percorso in p.selezione) p.selezione - v.percorso else p.selezione + v.percorso
    }

    /** Aggiunge ciò che sta tra la prima e l'ultima voce scelta. */
    fun intervallo(p: Pannello) { p.selezione = traScelti(p.voci.map { it.percorso }, p.selezione) }

    fun apriCestino() { cestino = true; viewModelScope.launch { aggiornaLuoghi() } }
    fun chiudiCestino() { cestino = false }

    fun cambiaPreferito(percorso: String) = salvaPreferiti(if (percorso in preferiti) preferiti - percorso else preferiti + percorso)
    fun spostaPreferito(percorso: String, di: Int) {
        val l = preferiti.toMutableList()
        // Un preferito che ora non c'è (scheda tolta) non si vede: si scambia con il vicino visibile.
        val visti = l.filter { p -> luoghi.any { it.percorso == p } }
        val vicino = visti.getOrNull(visti.indexOf(percorso) + di)
        if (percorso !in visti || vicino == null) return
        val i = l.indexOf(percorso)
        val j = l.indexOf(vicino)
        l[i] = vicino
        l[j] = percorso
        salvaPreferiti(l)
    }
    private fun salvaPreferiti(l: List<String>) {
        preferiti = l
        pref.edit().putString("preferiti", l.joinToString("\n").ifEmpty { null }).apply()
        viewModelScope.launch { aggiornaLuoghi() }
    }

    class Somma(val byte: Long, val file: Int, val cartelle: Int, val finita: Boolean)

    /** Dimensione vera, cartelle comprese; [mostra] riceve anche i totali parziali. */
    suspend fun somma(voci: List<Voce>, mostra: (Somma) -> Unit) = withContext(Dispatchers.IO) {
        var byte = 0L
        var file = 0
        var cartelle = 0
        var ultimo = System.nanoTime()
        val daVedere = ArrayDeque(voci)
        while (daVedere.isNotEmpty()) {
            ensureActive()
            val v = daVedere.removeLast()
            if (!v.cartella) { byte += maxOf(0, v.dimensione); file++ } else {
                if (v !in voci) cartelle++
                daVedere += try { FonteLocale.elenca(v.percorso) } catch (_: IOException) { emptyList() }
            }
            if (System.nanoTime() - ultimo > 200_000_000) {
                ultimo = System.nanoTime()
                mostra(Somma(byte, file, cartelle, false))
            }
        }
        mostra(Somma(byte, file, cartelle, true))
    }

    fun copiaTesto(c: Context, testo: String) =
        c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, testo))

    /** Tasto Indietro; false se non c'è più niente da chiudere. */
    fun indietro(): Boolean {
        val p = pannelli[attivo]
        val c = p.cartella
        when {
            p.selezione.isNotEmpty() -> p.selezione = emptySet()
            p.cerca != null -> cercaIn(p, null)
            c == null -> return false
            else -> su(p)
        }
        return true
    }

    fun su(p: Pannello) {
        val c = p.cartella ?: return
        vai(p, if (luoghi.any { it.volume && it.percorso == c }) null else File(c).parent)
    }

    // Operazioni
    fun rilascia(t: Trascinamento, dove: String) = when (alRilascio) {
        1 -> chiedi(Azione.COPIA, t.percorsi, dove)
        2 -> chiedi(Azione.SPOSTA, t.percorsi, dove)
        else -> rilascio = t to dove
    }

    fun chiedi(azione: Azione, percorsi: List<String>, cartella: String) {
        val r = Richiesta(azione, FonteLocale, percorsi, FonteLocale, cartella)
        viewModelScope.launch {
            // Copiare un file dove si trova già ne crea un doppione, senza domande.
            val gia = withContext(Dispatchers.IO) {
                percorsi.map { File(cartella, File(it).name) }.filter { it.path !in percorsi && it.exists() }.map { it.name }
            }
            when {
                gia.isEmpty() -> coda.aggiungi(r)
                seEsiste == 1 -> coda.aggiungi(r.copy(conflitto = Conflitto.TIENI_ENTRAMBI))
                seEsiste == 2 -> coda.aggiungi(r.copy(conflitto = Conflitto.SALTA))
                else -> { esistenti = gia; conflitto = r }
            }
        }
        pannelli.forEach { it.selezione = emptySet() }
    }

    fun risolvi(c: Conflitto?) {
        val r = conflitto ?: return
        conflitto = null
        if (c != null) coda.aggiungi(r.copy(conflitto = c))
    }

    fun incolla(p: Pannello) {
        val a = appunti ?: return
        chiedi(a.azione, a.percorsi, p.cartella ?: return)
        appunti = null
    }

    fun elimina(percorsi: List<String>) {
        coda.aggiungi(Richiesta(if (usaCestino) Azione.CESTINA else Azione.ELIMINA, FonteLocale, percorsi))
        pannelli.forEach { it.selezione = emptySet() }
    }
    fun eliminaPerSempre(percorsi: List<String>) = coda.aggiungi(Richiesta(Azione.ELIMINA, FonteLocale, percorsi))

    fun ripristina(id: List<String>) {
        viewModelScope.launch {
            val tornati = withContext(Dispatchers.IO) { id.mapNotNull { try { Cestino.ripristina(it) } catch (_: Exception) { null } } }
            if (tornati.size < id.size) avvisa(testo(R.string.errore)) else avvisa(plurale(R.plurals.ripristinati, tornati.size))
            if (tornati.isNotEmpty()) MediaScannerConnection.scanFile(getApplication(), tornati.toTypedArray(), null, null)
            aggiornaLuoghi()
            aggiorna()
        }
    }

    /** Ciò che non entra nel cestino (memoria piena) si può eliminare davvero. */
    fun eliminaFalliti(f: Finito) { falliti -= f; eliminaPerSempre(f.esito.errori.map { it.percorso }) }
    fun chiudiFalliti(f: Finito) { falliti -= f }
    fun riprova(f: Finito) {
        falliti -= f
        for (r in f.richiesta.riprova(f.esito.errori)) if (r.percorsi.isNotEmpty()) coda.aggiungi(r)
    }

    fun creaCartella(p: Pannello, nome: String) = tenta { FonteLocale.creaCartella(p.cartella!!, nome) }
    fun rinomina(percorso: String, nome: String) = tenta {
        val nuovo = FonteLocale.rinomina(percorso, nome)
        MediaScannerConnection.scanFile(getApplication(), arrayOf(percorso, nuovo), null, null)
        viewModelScope.launch { segui(percorso, nuovo) }
    }

    /** Dopo una rinomina tutto ciò che indicava la cartella, o qualcosa al suo interno, punta al nome nuovo. */
    private fun segui(vecchio: String, nuovo: String) {
        fun String.spostato() = if (this == vecchio || startsWith("$vecchio/")) nuovo + removePrefix(vecchio) else this
        for (x in listOf(ordini, viste)) {
            val e = x.edit()
            for ((k, v) in x.all) if (k.spostato() != k) {
                e.remove(k)
                if (v is Int) e.putInt(k.spostato(), v) else if (v is Boolean) e.putBoolean(k.spostato(), v)
            }
            e.apply()
        }
        if (preferiti.any { it.spostato() != it }) salvaPreferiti(preferiti.map { it.spostato() })
        appunti = appunti?.let { a -> a.copy(percorsi = a.percorsi.map { it.spostato() }) }
        for (p in pannelli) p.cartella?.let { if (it.spostato() != it) vai(p, it.spostato()) }
    }

    private fun tenta(cosa: () -> Unit) {
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { cosa() } } catch (_: Exception) { avvisa(testo(R.string.errore)) }
            pannelli.forEach { it.selezione = emptySet() }
            aggiorna()
        }
    }

    private fun uri(percorso: String) =
        FileProvider.getUriForFile(getApplication(), "${BuildConfig.APPLICATION_ID}.file", File(percorso))

    private fun mime(nome: String) =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(nome.substringAfterLast('.', "").lowercase()) ?: "*/*"

    fun apri(c: Context, v: Voce) {
        try {
            if (v.estensione == "url" && v.dimensione in 1..8192) leggiLink(File(v.percorso).readText())?.let {
                c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)))
                return
            }
            c.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri(v.percorso), mime(v.nome))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION),
            )
        } catch (_: ActivityNotFoundException) {
            avvisa(testo(R.string.nessuna_app))
        } catch (_: Exception) {
            avvisa(testo(R.string.errore))
        }
    }

    fun condividi(c: Context, percorsi: List<String>) {
        try {
            val u = ArrayList(percorsi.map(::uri))
            val tipi = percorsi.map { mime(it.substringAfterLast('/')) }.distinct()
            val i = if (u.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, u[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, u)
            i.type = tipi.singleOrNull() ?: tipi.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
            i.clipData = ClipData.newRawUri(null, u[0]).apply { u.drop(1).forEach { addItem(ClipData.Item(it)) } }
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // Salvare in Explorator un file che è già in Explorator non serve.
            c.startActivity(Intent.createChooser(i, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(c, SalvaActivity::class.java))))
        } catch (_: Exception) {
            avvisa(testo(R.string.errore))
        }
    }
}

private val ACCENTI = Regex("\\p{Mn}+")
