package com.perpetux.explorator.salva

import android.app.Application
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.icu.text.Collator
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.text.format.DateFormat
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.perpetux.explorator.App
import com.perpetux.explorator.Luogo
import com.perpetux.explorator.R
import com.perpetux.explorator.Tema
import com.perpetux.explorator.cercaLuoghi
import com.perpetux.explorator.locale.FonteLocale
import com.perpetux.explorator.nucleo.Azione
import com.perpetux.explorator.nucleo.Conflitto
import com.perpetux.explorator.nucleo.Richiesta
import com.perpetux.explorator.nucleo.Voce
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date

/** Stato del foglio «Salva in». */
class Salva(app: Application) : AndroidViewModel(app) {
    private val pref = app.getSharedPreferences("impostazioni", Context.MODE_PRIVATE)
    private val seEsiste = pref.getInt("esiste", 0)
    val tema = Tema.entries[pref.getInt("tema", 0)]

    /** Nullo finché si leggono nomi e dimensioni. */
    var elementi by mutableStateOf<List<Elemento>?>(null)
        private set
    /** Nome da dare quando il file è uno solo. */
    var nome by mutableStateOf(TextFieldValue())
    var luoghi by mutableStateOf<List<Luogo>>(emptyList())
        private set
    /** Cartelle proposte: ultime usate, poi le fonti fisse e i preferiti. */
    var proposte by mutableStateOf<List<String>>(emptyList())
        private set
    /** Dove si salverà. */
    var cartella by mutableStateOf<String?>(null)
    /** Si sta cercando un'altra cartella; vuoto per scegliere il volume. */
    var sfoglia by mutableStateOf<String?>(null)
        private set
    var cartelle by mutableStateOf<List<Voce>>(emptyList())
        private set
    var esistenti by mutableStateOf<List<String>>(emptyList())
        private set
    var parte by mutableStateOf(false)
        private set
    var finito by mutableStateOf(false)
        private set
    private var lettura: Job? = null

    fun leggi(i: Intent) {
        if (lettura != null) return
        lettura = viewModelScope.launch {
            val e = withContext(Dispatchers.IO) { trova(i) }
            e.singleOrNull()?.let { nome = TextFieldValue(it.nome) }
            elementi = e
        }
    }

    /** Toccando il campo si sceglie il nome senza l'estensione. */
    fun scegliNome() {
        val n = nome.text
        nome = nome.copy(selection = TextRange(0, n.lastIndexOf('.').let { if (it > 0) it else n.length }))
    }

    private fun trova(i: Intent): List<Elemento> {
        val app = getApplication<App>()
        val adesso = DateFormat.format("yyyy-MM-dd HH.mm.ss", Date())
        val uri = if (i.action == Intent.ACTION_SEND_MULTIPLE) IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else listOfNotNull(IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java))
        if (uri.isNotEmpty()) {
            val l = uri.filter { ammesso(app, it) }.distinct().map { u ->
                var n: String? = null
                var d = -1L
                val tipo = runCatching { app.contentResolver.getType(u) }.getOrNull() ?: i.type
                runCatching {
                    app.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).let { if (it >= 0) n = c.getString(it) }
                            c.getColumnIndex(OpenableColumns.SIZE).let { if (it >= 0 && !c.isNull(it)) d = c.getLong(it) }
                        }
                    }
                }
                val sicuro = nomeSicuro(n ?: u.lastPathSegment, "File $adesso")
                val est = MimeTypeMap.getSingleton().getExtensionFromMimeType(tipo)
                Elemento(if ('.' in sicuro || est == null) sicuro else "$sicuro.$est", u, null, d, tipo)
            }
            return nomiUnici(l.map { it.nome }).zip(l) { n, e -> e.copy(nome = n) }
        }
        val testo = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.ifBlank { null } ?: return emptyList()
        val link = soloLink(testo)
        val titolo = i.getStringExtra(Intent.EXTRA_SUBJECT)?.ifBlank { null }
            ?: link?.let { Uri.parse(it).host } ?: testo.trim().lineSequence().first()
        val contenuto = if (link != null) fileLink(link) else testo
        val n = nomeSicuro(titolo.take(60), app.getString(R.string.nota) + " $adesso") + if (link != null) ".url" else ".txt"
        return listOf(Elemento(n, null, contenuto, contenuto.toByteArray().size.toLong(), "text/plain"))
    }

    /** Con il permesso sui file si possono proporre le cartelle. */
    fun avvia() {
        viewModelScope.launch {
            val preferiti = pref.getString("preferiti", null)?.split('\n').orEmpty()
            val (l, p) = withContext(Dispatchers.IO) {
                val l = cercaLuoghi(getApplication(), preferiti)
                l to (recenti().filter { File(it).isDirectory } + l.filter { !it.volume }.map { it.percorso }).distinct()
            }
            luoghi = l
            proposte = p
            if (cartella == null) {
                val scaricati = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path
                cartella = recenti().firstOrNull { it in p } ?: scaricati.takeIf { it in p } ?: p.firstOrNull()
            }
        }
    }

    private fun recenti() = pref.getString(RECENTI, null)?.split('\n').orEmpty()

    private val volumi get() = luoghi.filter { it.volume }

    fun altra() = apri(volumi.singleOrNull()?.percorso.orEmpty())

    fun apri(c: String) {
        sfoglia = c
        cartella = c.ifEmpty { null }
        cartelle = emptyList()
        if (c.isEmpty()) return
        viewModelScope.launch {
            val v = withContext(Dispatchers.IO) {
                val ordine = Collator.getInstance()
                runCatching { FonteLocale.elenca(c) }.getOrDefault(emptyList())
                    .filter { it.cartella && !it.nome.startsWith(".") }.sortedWith { a, b -> ordine.compare(a.nome, b.nome) }
            }
            if (sfoglia == c) cartelle = v
        }
    }

    /** Torna alla cartella sopra, poi alle proposte; falso se si è già lì. */
    fun su(): Boolean {
        val s = sfoglia ?: return false
        if (s.isNotEmpty() && volumi.none { it.percorso == s }) apri(File(s).parent.orEmpty())
        else if (s.isNotEmpty() && volumi.size > 1) apri("")
        else {
            sfoglia = null
            cartella = proposte.firstOrNull()
        }
        return true
    }

    fun crea(n: String) {
        val dove = sfoglia?.ifEmpty { null } ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { FonteLocale.creaCartella(dove, nomeSicuro(n, n)) }.getOrNull() }?.let(::apri)
        }
    }

    val valido get() = !elementi.isNullOrEmpty() && cartella != null && !parte && (elementi!!.size > 1 || nome.text.isNotBlank())

    /** [conflitto] nullo: prima si guarda se i nomi ci sono già. */
    fun salva(conflitto: Conflitto? = null) {
        val dove = cartella ?: return
        val tutti = elementi ?: return
        if (!valido) return
        parte = true
        val e = tutti.singleOrNull()?.let { listOf(it.copy(nome = nomeSicuro(nome.text, it.nome))) } ?: tutti
        viewModelScope.launch {
            val gia = withContext(Dispatchers.IO) { e.map { it.nome }.filter { File(dove, it).exists() } }
            val scelto = conflitto ?: when {
                gia.isEmpty() || seEsiste == 1 -> Conflitto.TIENI_ENTRAMBI
                seEsiste == 2 -> Conflitto.SALTA
                else -> null
            }
            if (scelto == null) {
                esistenti = gia
                parte = false
                return@launch
            }
            esistenti = emptyList()
            pref.edit().putString(RECENTI, (listOf(dove) + recenti()).distinct().take(4).joinToString("\n")).apply()
            val app = getApplication<App>()
            val uri = e.mapNotNull { it.uri }
            val concessioni = uri.firstOrNull()?.let { u -> ClipData.newRawUri(null, u).apply { uri.drop(1).forEach { addItem(ClipData.Item(it)) } } }
            val r = Richiesta(Azione.COPIA, FonteCondivisa(app.contentResolver, e), e.map { it.nome }, FonteLocale, dove, scelto)
            // Il permesso di leggere vale finché vive questa schermata, a meno che non lo tenga il servizio.
            if (!app.coda.aggiungi(r, concessioni)) app.coda.lavori.first { l -> l.none { it.richiesta === r } }
            finito = true
        }
    }

    fun lascia() { esistenti = emptyList() }

    private companion object { const val RECENTI = "recenti" }
}
