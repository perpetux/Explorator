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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.perpetux.explorator.locale.Cestinato
import com.perpetux.explorator.locale.Cestino
import com.perpetux.explorator.locale.FonteLocale
import com.perpetux.explorator.nucleo.Azione
import com.perpetux.explorator.nucleo.Fonte
import com.perpetux.explorator.nucleo.Conflitto
import com.perpetux.explorator.nucleo.Richiesta
import com.perpetux.explorator.nucleo.Voce
import com.perpetux.explorator.nucleo.attendiCartella
import com.perpetux.explorator.nucleo.riprova
import com.perpetux.explorator.nucleo.senzaAnnidati
import com.perpetux.explorator.nucleo.traScelti
import com.perpetux.explorator.link.FonteLink
import com.perpetux.explorator.salva.FonteCondivisa
import com.perpetux.explorator.salva.SalvaActivity
import com.perpetux.explorator.salva.leggiLink
import com.perpetux.explorator.telegram.Annuncio
import com.perpetux.explorator.telegram.Chat
import com.perpetux.explorator.telegram.TipoChat
import com.perpetux.explorator.telegram.diTelegram
import com.perpetux.explorator.telegram.messaggioDi
import com.perpetux.explorator.telegram.nomeDi
import com.perpetux.explorator.telegram.percorsoChat
import com.perpetux.explorator.ui.Icone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.Normalizer

enum class Ordine { NOME, DATA, DIMENSIONE, TIPO }
enum class Tema { SISTEMA, CHIARO, SCURO }
enum class Sezione { ASPETTO, CARTELLE, PANNELLI, TRASFERIMENTI, CESTINO, TELEGRAM, INFORMAZIONI }

/** Messaggio in basso; con [azione] ha un tasto. */
class Avviso(val testo: String, val azione: Int? = null, val fai: () -> Unit = {})

data class Appunti(val azione: Azione, val percorsi: List<String>)

/** [prime] sono le voci che si vedono nel mazzetto, con il posto da cui partono se erano sullo schermo. */
class Trascinamento(val da: Pannello, val percorsi: List<String>, val prime: List<Pair<Voce, Rect?>>)

/** Una cartella su cui si può lasciare, e dove si trova. */
class Meta(val chiave: Any, val posto: Rect, val cartella: String)

enum class Fine { ATTENDE, CADE, TORNA }
/** I file lasciati andare, finché si vedono: aspettano una risposta, cadono in [dove] o tornano al loro posto. */
class Volo(val t: Trascinamento, val dove: Meta?, val fine: Fine)

/** L'ultimo cambio di cartella: 1 si è entrati, -1 si è tornati indietro. */
class Passaggio(val verso: Int)

/** Un pannello; [cartella] nulla vuol dire schermata delle fonti. */
class Pannello(val numero: Int) {
    var cartella by mutableStateOf<String?>(null)
    /** La cartella aperta dalle fonti: da lì si torna alle fonti e non alla cartella sopra. */
    var entrata: String? = null
    var passaggio by mutableStateOf(Passaggio(0))
    /** I file sullo schermo: da lì partono quelli trascinati insieme. */
    val celle = HashMap<String, LayoutCoordinates>()
    var voci by mutableStateOf<List<Voce>>(emptyList())
    var carica by mutableStateOf(false)
    /** Messaggio sponsorizzato del canale aperto. */
    var annuncio by mutableStateOf<Annuncio?>(null)
    var errore by mutableStateOf(false)
    /** Si vede già qualcosa, ma la fonte sta ancora mandando il resto. */
    var arriva by mutableStateOf(false)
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
    .startsWith(File(memoriaInterna, Environment.DIRECTORY_DCIM).path + "/")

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
    val telegram = (app as App).telegram
    val aggiornatore = Aggiornatore(app, viewModelScope)
    val messaggi = MutableSharedFlow<Avviso>(extraBufferCapacity = 8)

    val pannelli = listOf(Pannello(0), Pannello(1))
    private var ilAttivo by mutableIntStateOf(pref.getInt("attivo", 0).coerceIn(0, 1))
    /** Pannello che si sta guardando: si ritrova anche se Android chiude l'app. */
    var attivo: Int
        get() = ilAttivo
        set(n) { if (n != ilAttivo) { ilAttivo = n; pref.edit().putInt("attivo", n).apply() } }
    var luoghi by mutableStateOf<List<Luogo>>(emptyList())
    /** Canali e gruppi di Telegram, nell'ordine di Telegram; [chatRecenti] parte dalle ultime aperte. */
    var chat by mutableStateOf<List<Luogo>>(emptyList())
        private set
    var chatRecenti by mutableStateOf<List<Luogo>>(emptyList())
        private set
    var collegato by mutableStateOf(telegram.telegram.collegato.value)
        private set
    /** Pannello per cui si sta accedendo a Telegram, o scegliendo una chat. */
    var accesso by mutableStateOf<Pannello?>(null)
    var scegliChat by mutableStateOf<Pannello?>(null)
    /** Si vede da sola una volta, poi solo dalle impostazioni. */
    var guida by mutableStateOf(!pref.getBoolean("guidaVista", false))
    fun finisciGuida() { guida = false; pref.edit().putBoolean("guidaVista", true).apply() }

    var avvisoPubblicita by mutableStateOf(false)
        private set
    private var annuncioVisto: Pair<Long, Long>? = null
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
    var volo by mutableStateOf<Volo?>(null)
        private set
    /** I file trascinati, anche mentre cadono o tornano al loro posto. */
    val inMano get() = trascinamento ?: volo?.t
    /** La linguetta dell'altro pannello attira i file che le passano vicino. */
    var tiro by mutableStateOf(Tiro())
        private set
    var calamita: Rect? = null
        private set
    val presa by derivedStateOf { tiro.presa }
    /** Dove sono appena arrivati dei file. */
    var arrivati by mutableStateOf<String?>(null)
        private set

    /** Cartelle su cui si può lasciare; vince la più piccola sotto il dito. */
    val bersagli = HashMap<Any, Pair<LayoutCoordinates, String>>()
    private fun mete() = bersagli.mapNotNull { (k, v) -> if (v.first.isAttached) Meta(k, v.first.boundsInRoot(), v.second) else null }
    var meta by mutableStateOf<Meta?>(null)
        private set
    val bersaglio by derivedStateOf { if (trascinamento == null && volo?.dove == null) null else meta?.cartella }

    fun prendi(p: Pannello, v: Voce) {
        volo = null
        tiro = Tiro()
        // Prima la voce toccata: è quella che si vede sotto il dito.
        val percorsi = listOf(v.percorso) + (p.selezione - v.percorso)
        val voci = if (percorsi.size == 1) emptyMap() else p.voci.associateBy { it.percorso }
        val altre = percorsi.drop(1).mapNotNull { voci[it] }.sortedByDescending { it.percorso in p.celle }.take(2)
        trascinamento = Trascinamento(p, percorsi, (listOf(v) + altre).map { it to p.celle[it.percorso]?.takeIf { c -> c.isAttached }?.boundsInRoot() })
    }

    /** Segue il dito; vero quando la linguetta ha appena agganciato i file. */
    fun muovi(dove: Offset, dp: Float): Boolean {
        dito = dove
        val t = trascinamento ?: return false
        val tutte = mete()
        val linguetta = tutte.firstOrNull { it.chiave == "linguetta${1 - t.da.numero}" }
        // Le cartelle passano sotto la barra: lì contano solo le linguette.
        val sotto = tutte.filter { dove in it.posto && !(linguetta != null && it.chiave is Pair<*, *> && dove.y > linguetta.posto.top - 14 * dp) }
            .minByOrNull { it.posto.width * it.posto.height }
        calamita = linguetta?.posto
        val prima = presa
        tiro = if (linguetta == null) Tiro() else calamita(dove, linguetta.posto, prima, sotto?.chiave is Pair<*, *>, dp)
        meta = if (tiro.presa) linguetta else sotto
        return tiro.presa && !prima
    }

    fun lascia() {
        val t = trascinamento ?: return
        val dove = meta
        val suDiSe = dove?.chiave == "pannello${t.da.numero}" || dove?.chiave == "linguetta${t.da.numero}"
        if (dove == null || suDiSe || dove.cartella in t.percorsi || t.percorsi.all { File(it).parent == dove.cartella }) return riporta()
        val azione = when {
            // Da una fonte che non si può modificare si può solo copiare: niente da chiedere.
            fonteDi(t.percorsi[0]).solaLettura || alRilascio == 1 -> Azione.COPIA
            alRilascio == 2 -> Azione.SPOSTA
            else -> null
        }
        volo = Volo(t, dove, if (azione == null) Fine.ATTENDE else Fine.CADE)
        trascinamento = null
        if (azione == null) rilascio = t to dove.cartella else chiedi(azione, t.percorsi, dove.cartella)
    }

    fun riporta() {
        volo = trascinamento?.let { Volo(it, null, Fine.TORNA) }
        trascinamento = null
        tiro = Tiro()
    }

    /** Risposta a «copia o sposta?»; nulla se si è annullato. */
    fun rispondi(azione: Azione?) {
        val (t, dove) = rilascio ?: return
        rilascio = null
        volo = volo?.let { Volo(t, it.dove, if (azione == null) Fine.TORNA else Fine.CADE) }
        if (azione != null) chiedi(azione, t.percorsi, dove)
    }

    fun posato(v: Volo) {
        if (volo !== v) return
        volo = null
        tiro = Tiro()
    }

    private val smetti = osservaVolumi(app) { viewModelScope.launch { aggiornaLuoghi(); aggiorna() } }
    override fun onCleared() = smetti()

    /** Cosa fare quando sono arrivati i file scaricati in una cartella provvisoria. */
    private val attesi = HashMap<String, () -> Unit>()
    private val argomenti = HashMap<String, String>()

    init {
        viewModelScope.launch {
            telegram.telegram.collegato.collect {
                collegato = it
                if (!it) for (p in pannelli) if (p.cartella?.let(::diTelegram) == true) vai(p, null)
                aggiornaLuoghi()
            }
        }
        viewModelScope.launch {
            coda.finiti.collect { f ->
                if (f.esito.errori.isNotEmpty()) falliti += f
                attesi.remove(f.richiesta.cartella)?.let { if (f.esito.errori.isEmpty()) it() }
                val buttati = f.esito.cestinati
                if (buttati.isNotEmpty()) {
                    messaggi.tryEmit(Avviso(plurale(R.plurals.nel_cestino, buttati.size), R.string.annulla_azione) { ripristina(buttati) })
                }
                val r = f.richiesta
                if (!f.annullata && f.esito.errori.isEmpty() && (r.azione == Azione.COPIA || r.azione == Azione.SPOSTA)) launch {
                    arrivati = r.cartella
                    delay(1500)
                    arrivati = null
                }
                // Di ciò che arriva da altre app dice già la notifica; i file scaricati solo per aprirli non sono una copia da annunciare.
                if (r.origine !is FonteCondivisa && r.origine !is FonteLink && !r.cartella.startsWith(provvisori.path) && (r.azione == Azione.COPIA || r.azione == Azione.SPOSTA) && !f.annullata && f.esito.errori.isEmpty() && r.conflitto != Conflitto.SALTA) {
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
                withContext(Dispatchers.IO) { provvisori.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86_400_000 }?.forEach { it.deleteRecursively() } }
                if (riapri) for (p in pannelli) pref.getString("cartella${p.numero}", null)
                    ?.takeIf { if (diTelegram(it)) collegato else File(it).isDirectory }?.let { p.entrata = pref.getString("entrata${p.numero}", null); vai(p, it) }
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
        luoghi = withContext(Dispatchers.IO) { 
            cercaLuoghi(getApplication(), preferiti) { p ->
                if (diTelegram(p) && collegato && telegram.esiste(p)) Luogo(p, nome(p), Icone.aereo, preferito = true) else null
            }
        }
        cestinati = withContext(Dispatchers.IO) { Cestino.elenca() }
        val c = withContext(Dispatchers.IO) { if (collegato) telegram.chat() else emptyList() }
        chat = c.map(::luogo)
        chatRecenti = c.sortedByDescending { it.aperta }.map(::luogo)
    }

    private fun luogo(c: Chat) = Luogo(
        percorsoChat(c.id), if (c.tipo == TipoChat.SALVATI) testo(R.string.salvati) else c.nome,
        when (c.tipo) { TipoChat.CANALE -> Icone.aereo; TipoChat.GRUPPO -> Icone.gruppo; TipoChat.SALVATI -> Icone.segnalibro }, volume = true,
    )

    /** Rilegge le chat da Telegram; falso se non ci riesce. */
    suspend fun aggiornaChat(): Boolean {
        val bene = try { runInterruptible(Dispatchers.IO) { telegram.aggiornaChat() }; true } catch (_: IOException) { false }
        aggiornaLuoghi()
        return bene
    }

    fun fonteDi(percorso: String): Fonte = if (diTelegram(percorso)) telegram else FonteLocale

    private fun svuotaVecchi() {
        if (giorniCestino == 0) return
        val limite = System.currentTimeMillis() - giorniCestino * 86_400_000L
        val vecchi = cestinati.filter { it.quando < limite }.map { it.id }
        if (vecchi.isNotEmpty()) eliminaPerSempre(vecchi)
    }

    fun volume(percorso: String) = (if (diTelegram(percorso)) chat else luoghi).volume(percorso)

    /** Fonte da cui si è arrivati a [cartella]: la più vicina, preferiti compresi. */
    fun fonte(cartella: String) = (luoghi + if (diTelegram(cartella)) chat else emptyList()).filter { (cartella + "/").startsWith(it.percorso + "/") }.maxByOrNull { it.percorso.length }

    /** Percorso come lo legge una persona: il volume per nome. */
    fun leggibile(percorso: String) = antenati(percorso).joinToString("/") { nome(it) }.ifEmpty { percorso }

    /** Nome da mostrare per un file o una cartella di qualsiasi fonte. */
    fun nome(percorso: String): String {
        volume(percorso)?.let { if (it.percorso == percorso) return it.nome }
        if (!diTelegram(percorso) || messaggioDi(percorso) != null) return nomeDi(percorso)
        return synchronized(argomenti) { argomenti[percorso] ?: telegram.nome(percorso)?.also { argomenti[percorso] = it } } ?: ""
    }

    /** Cartelle da attraversare per arrivare a [cartella], dalla radice del volume. */
    fun antenati(cartella: String): List<String> {
        val radice = volume(cartella)?.percorso ?: return emptyList()
        return generateSequence(cartella) { File(it).parent.takeIf { _ -> it != radice } }.toList().reversed()
    }

    /** [daFonti]: aperta dall'elenco delle fonti, che è dove si torna. */
    fun vai(p: Pannello, cartella: String?, daFonti: Boolean = false) {
        p.passaggio = Passaggio(verso(p.cartella, cartella))
        p.entrata = if (daFonti) cartella else p.entrata?.takeIf { cartella != null && "$cartella/".startsWith("$it/") }
        p.selezione = emptySet()
        p.cerca = null
        p.voci = emptyList()
        p.annuncio = null
        p.cartella = cartella
        pref.edit().putString("cartella${p.numero}", cartella).putString("entrata${p.numero}", p.entrata).apply()
        if (cartella != null) {
            leggiVista(p, cartella)
        }
        leggi(p)
        if (cartella != null && diTelegram(cartella)) viewModelScope.launch {
            withContext(Dispatchers.IO) { telegram.segnaAperta(cartella) }
            aggiornaLuoghi()
            if (!withContext(Dispatchers.IO) { telegram.conAnnunci(cartella) }) return@launch
            if (!pref.getBoolean("avvisoPubblicita", false)) avvisoPubblicita = true
            // Senza annuncio il canale si apre lo stesso.
            val a = try { runInterruptible(Dispatchers.IO) { telegram.annuncio(cartella) } } catch (_: IOException) { null }
            if (p.cartella == cartella) p.annuncio = a
        }
    }

    fun lettoAvvisoPubblicita() {
        avvisoPubblicita = false
        pref.edit().putBoolean("avvisoPubblicita", true).apply()
    }

    fun vistoAnnuncio(a: Annuncio) {
        val quale = a.chat to a.messaggio
        if (annuncioVisto == quale) return
        annuncioVisto = quale
        viewModelScope.launch(Dispatchers.IO) { telegram.visto(a) }
    }

    fun apriAnnuncio(c: Context, a: Annuncio) {
        viewModelScope.launch(Dispatchers.IO) { telegram.toccato(a) }
        try { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.indirizzo))) } catch (_: Exception) { avvisa(testo(R.string.errore)) }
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
        val (x, y) = pannelli
        x.entrata = y.entrata.also { y.entrata = x.entrata }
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
            val fonte = fonteDi(cartella)
            p.carica = p.voci.isEmpty()
            p.arriva = fonte.solaLettura
            var primo = daCapo
            try {
                channelFlow {
                    send(
                        if (filtro.isNotEmpty()) withContext(Dispatchers.IO) { trova(cartella, filtro) }
                        else runInterruptible(Dispatchers.IO) { fonte.segui(cartella) { trySend(it) } },
                    )
                    // Se arrivano pezzi più in fretta di quanto si riesca a ordinarli, conta solo l'ultimo.
                }.buffer(Channel.CONFLATED).map { ordinate(p.ordine, p.inverso, it.filter(::visibile)) }.flowOn(Dispatchers.Default).collect { v ->
                    p.voci = v
                    // Con un ordine nuovo si riparte dall'alto, non dal file che si stava guardando.
                    if (primo) p.scorrimento(cartella).requestScrollToItem(0)
                    primo = false
                    p.errore = false
                    if (v.isNotEmpty()) p.carica = false
                    val ci = v.mapTo(HashSet()) { it.percorso }
                    p.selezione = p.selezione.filterTo(HashSet()) { it in ci }
                }
            } catch (_: IOException) {
                if (fonte.solaLettura && p.voci.isNotEmpty()) avvisa(testo(R.string.senza_rete)) else {
                    p.voci = emptyList()
                    p.selezione = emptySet()
                    // Cartella sparita (eliminata, scheda tolta): si sale alla prima che c'è, o alle fonti.
                    val sparita = fonte === FonteLocale && withContext(Dispatchers.IO) { !File(cartella).exists() }
                    if (sparita) {
                        val radice = volume(cartella)?.percorso
                        val dove = if (radice == null) null else {
                            p.errore = true
                            p.carica = false
                            attendiCartella(
                                cartella, radice, radice == memoriaInterna.path,
                                { withContext(Dispatchers.IO) { File(it).canRead() } }, { withContext(Dispatchers.IO) { File(it).isDirectory } },
                            )
                        }
                        p.arriva = false
                        if (dove == cartella) leggi(p) else vai(p, dove)
                        return@launch
                    }
                    p.errore = true
                }
            }
            p.carica = false
            p.arriva = false
        }
    }

    private fun visibile(v: Voce) = nascosti || !v.nome.startsWith(".")

    private suspend fun trova(radice: String, filtro: String): List<Voce> {
        val trovati = mutableListOf<Voce>()
        val cercato = semplice(filtro)
        val daVedere = ArrayDeque(listOf(radice))
        while (daVedere.isNotEmpty() && trovati.size < 1000) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val voci = try { runInterruptible { fonteDi(radice).elenca(daVedere.removeFirst()) } } catch (_: IOException) { continue }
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
                daVedere += try { fonteDi(v.percorso).elenca(v.percorso) } catch (_: IOException) { emptyList() }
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
        vai(p, sopra(c, p.entrata, volume(c)?.percorso))
    }

    // Operazioni
    fun chiedi(azione: Azione, percorsi: List<String>, cartella: String) {
        val da = fonteDi(percorsi.firstOrNull() ?: return)
        val a = fonteDi(cartella)
        if (a.solaLettura) return
        val r = Richiesta(if (da.solaLettura) Azione.COPIA else azione, da, percorsi, a, cartella)
        viewModelScope.launch {
            // Copiare un file dove si trova già ne crea un doppione, senza domande.
            val gia = withContext(Dispatchers.IO) {
                percorsi.map { File(cartella, nome(it)) }.filter { it.path !in percorsi && it.exists() }.map { it.name }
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
        for (p in pannelli) p.cartella?.let { if (it.spostato() != it) { p.entrata = p.entrata?.spostato(); vai(p, it.spostato()) } }
    }

    fun esciTelegram() = tenta { telegram.telegram.esci() }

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

    private val provvisori get() = File(getApplication<App>().cacheDir, "aperti")

    /** Porta i file sul telefono, in una cartella provvisoria, e poi li passa a [poi]. */
    private fun scarica(percorsi: List<String>, poi: (List<String>) -> Unit) {
        val dove = File(provvisori, percorsi.hashCode().toUInt().toString())
        val file = percorsi.map { File(dove, nome(it)) }
        viewModelScope.launch {
            val gia = withContext(Dispatchers.IO) {
                dove.mkdirs()
                file.zip(percorsi).all { (f, p) -> f.exists() && (telegram.voce(p)?.dimensione ?: -1).let { it < 0 || it == f.length() } }
            }
            if (gia) return@launch poi(file.map { it.path })
            attesi[dove.path] = { if (file.all { it.exists() }) poi(file.map { it.path }) }
            coda.aggiungi(Richiesta(Azione.COPIA, telegram, percorsi, FonteLocale, dove.path, Conflitto.SOSTITUISCI))
        }
    }

    private fun lancia(c: Context, i: Intent) = c.startActivity(if (c is Application) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else i)

    fun apri(c: Context, v: Voce) {
        if (diTelegram(v.percorso)) return scarica(listOf(v.percorso)) { apri(getApplication(), v.copy(percorso = it[0])) }
        try {
            if (v.estensione == "url" && v.dimensione in 1..8192) leggiLink(File(v.percorso).readText())?.let {
                lancia(c, Intent(Intent.ACTION_VIEW, Uri.parse(it)))
                return
            }
            lancia(
                c, Intent(Intent.ACTION_VIEW).setDataAndType(uri(v.percorso), mime(v.nome))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION),
            )
        } catch (_: ActivityNotFoundException) {
            avvisa(testo(R.string.nessuna_app))
        } catch (_: Exception) {
            avvisa(testo(R.string.errore))
        }
    }

    fun condividi(c: Context, percorsi: List<String>) {
        if (percorsi.any(::diTelegram)) return scarica(percorsi) { condividi(getApplication(), it) }
        try {
            val u = ArrayList(percorsi.map(::uri))
            val tipi = percorsi.map { mime(it.substringAfterLast('/')) }.distinct()
            val i = if (u.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, u[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, u)
            i.type = tipi.singleOrNull() ?: tipi.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
            i.clipData = ClipData.newRawUri(null, u[0]).apply { u.drop(1).forEach { addItem(ClipData.Item(it)) } }
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // Salvare in Explorator un file che è già in Explorator non serve.
            lancia(
                c, Intent.createChooser(i, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(c, SalvaActivity::class.java))),
            )
        } catch (_: Exception) {
            avvisa(testo(R.string.errore))
        }
    }
}

private val ACCENTI = Regex("\\p{Mn}+")
