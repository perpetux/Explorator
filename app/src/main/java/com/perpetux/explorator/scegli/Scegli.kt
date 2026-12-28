package com.perpetux.explorator.scegli

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.perpetux.explorator.memoriaInterna
import com.perpetux.explorator.Luogo
import com.perpetux.explorator.Ordine
import com.perpetux.explorator.Tema
import com.perpetux.explorator.cercaLuoghi
import com.perpetux.explorator.fotocamera
import com.perpetux.explorator.locale.FonteLocale
import com.perpetux.explorator.nucleo.Voce
import com.perpetux.explorator.ordinate
import com.perpetux.explorator.osservaVolumi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

fun tipo(nome: String): String? = MimeTypeMap.getSingleton().getMimeTypeFromExtension(nome.substringAfterLast('.', "").lowercase())

/** Stato della schermata con cui un'altra app chiede uno o più file. */
class Scegli(app: Application) : AndroidViewModel(app) {
    private val pref = app.getSharedPreferences("impostazioni", Context.MODE_PRIVATE)
    private val ordini = app.getSharedPreferences("ordini", Context.MODE_PRIVATE)
    private val viste = app.getSharedPreferences("viste", Context.MODE_PRIVATE)
    val tema = Tema.entries[pref.getInt("tema", 0)]
    val nascosti = pref.getBoolean("nascosti", false)
    val misura = pref.getInt("misura", 1)
    val anteprime = pref.getBoolean("anteprime", true)
    val nomiFotocamera = pref.getBoolean("nomiFotocamera", false)

    private var tipi = emptyList<String>()
    /** L'altra app accetta più file insieme. */
    var piu = false
        private set

    var luoghi by mutableStateOf<List<Luogo>>(emptyList())
        private set
    /** Nulla: elenco delle fonti. */
    var cartella by mutableStateOf<String?>(null)
        private set
    /** Fonte da cui si è entrati: da lì, indietro torna all'elenco. */
    private var fonte: String? = null
    var voci by mutableStateOf<List<Voce>>(emptyList())
        private set
    /** Ci sono file, ma non del tipo chiesto. */
    var esclusi by mutableStateOf(false)
        private set
    var carica by mutableStateOf(false)
        private set
    var errore by mutableStateOf(false)
        private set
    var griglia by mutableStateOf(false)
        private set
    /** Nell'ordine in cui sono stati toccati, anche da cartelle diverse. */
    var scelti by mutableStateOf<List<String>>(emptyList())
        private set
    private var lettura: Job? = null
    private val scorrimenti = HashMap<String, LazyGridState>()
    fun scorrimento(c: String) = scorrimenti.getOrPut(c) { LazyGridState() }

    private val smetti = osservaVolumi(app) { avvia() }
    override fun onCleared() = smetti()

    fun richiesta(i: Intent) {
        tipi = tipiChiesti(i.type, i.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.filterNotNull().orEmpty(), MimeTypeMap.getSingleton()::hasMimeType)
        piu = i.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
    }

    /** Appena dato il permesso, per qualche istante Android può mostrare un elenco incompleto: si rilegge. */
    fun avvia(appenaConcesso: Boolean = false) {
        viewModelScope.launch {
            for (t in if (appenaConcesso) listOf(0L, 600L, 1800L) else listOf(0L)) {
                delay(t)
                luoghi = withContext(Dispatchers.IO) { cercaLuoghi(getApplication(), pref.getString("preferiti", null)?.split('\n').orEmpty()) }
                leggi()
            }
        }
    }

    fun entra(l: Luogo) {
        fonte = l.percorso
        apri(l.percorso)
    }

    fun apri(c: String?) {
        cartella = c
        voci = emptyList()
        esclusi = false
        errore = false
        if (c != null) griglia = viste.getBoolean(c, pref.getBoolean("griglia", false) || fotocamera(c) || tipi.all { it.startsWith("image/") || it.startsWith("video/") })
        leggi()
    }

    fun cambiaVista() {
        griglia = !griglia
        cartella?.let { viste.edit().putBoolean(it, griglia).apply() }
    }

    private fun leggi() {
        lettura?.cancel()
        carica = false
        val c = cartella ?: return
        lettura = viewModelScope.launch {
            carica = voci.isEmpty()
            try {
                val o = ordini.getInt(c, pref.getInt("ordine", 0))
                val (tutte, buone) = withContext(Dispatchers.IO) {
                    val t = FonteLocale.elenca(c).filter { nascosti || !it.nome.startsWith(".") }
                    t to ordinate(Ordine.entries[o / 2], o % 2 == 1, t.filter { it.cartella || adatto(tipi, tipo(it.nome)) })
                }
                voci = buone
                esclusi = buone.size < tutte.size
                errore = false
            } catch (_: IOException) {
                voci = emptyList()
                // Cartella sparita (eliminata, scheda tolta): si torna alle fonti. Se manca anche la memoria interna è
                // un'interruzione di Android: quando torna, osservaVolumi fa rileggere.
                if (withContext(Dispatchers.IO) { File(c).exists() || !memoriaInterna.canRead() }) errore = true else apri(null)
            }
            carica = false
        }
    }

    /** Falso se si è già all'elenco delle fonti. */
    fun su(): Boolean {
        val c = cartella ?: return false
        apri(if (c == fonte) null else File(c).parent)
        return true
    }

    fun tocca(v: Voce) { scelti = if (v.percorso in scelti) scelti - v.percorso else scelti + v.percorso }
    fun lascia() { scelti = emptyList() }

    /** Consegna i file che ci sono ancora; se ne manca qualcuno si resta qui. */
    fun consegna(percorsi: List<String>, dai: (List<String>) -> Unit) {
        viewModelScope.launch {
            val ci = withContext(Dispatchers.IO) { percorsi.filter { File(it).isFile } }
            if (ci.size == percorsi.size) dai(ci) else {
                scelti = scelti.filter { it in ci }
                leggi()
            }
        }
    }
}
