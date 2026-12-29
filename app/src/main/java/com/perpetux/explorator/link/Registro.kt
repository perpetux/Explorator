package com.perpetux.explorator.link

import com.perpetux.explorator.nucleo.Conflitto
import com.perpetux.explorator.locale.FonteLocale
import com.perpetux.explorator.nucleo.Azione
import com.perpetux.explorator.nucleo.Richiesta
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Ciò che serve per ricominciare uno scaricamento dopo che l'app è stata chiusa. */
class Ripresa(val voci: List<DaScaricare>, val dentro: String?, val percorsi: List<String>, val cartella: String, val conflitto: Conflitto, val fatti: Set<Int>)

/**
 * Cartella di uno scaricamento: che cosa prendere, quali file sono già arrivati e, in una cartella per file, i pezzi scaricati.
 * Vive finché il lavoro non finisce o non viene annullato; ciò che si trova all'avvio è rimasto a metà.
 */
class Registro(val cartella: File) {
    private val lavoro = File(cartella, "lavoro.json")
    private val fatti = File(cartella, "fatti")
    private val prove = File(cartella, "prove")

    fun posto(i: Int) = File(cartella, i.toString())

    fun scrivi(r: Ripresa) {
        cartella.mkdirs()
        fatti.writeText(r.fatti.joinToString("") { "$it\n" })
        val j = JSONObject().put("voci", JSONArray(r.voci.map { it.json() })).put("dentro", r.dentro)
            .put("percorsi", JSONArray(r.percorsi)).put("cartella", r.cartella).put("conflitto", r.conflitto.name)
        sostituisci(lavoro, j.toString())
    }

    /** Nullo se manca o è rovinato. */
    fun leggi(): Ripresa? = runCatching {
        val j = JSONObject(lavoro.readText())
        // Una riga scritta a metà non ha l'a capo: "12" non deve diventare "1".
        val f = if (fatti.exists()) fatti.readText().substringBeforeLast('\n', "").lineSequence().mapNotNull { it.toIntOrNull() }.toSet() else emptySet()
        Ripresa(
            j.getJSONArray("voci").let { a -> (0 until a.length()).map { daScaricare(a.getJSONObject(it)) } }, j.testo("dentro"),
            j.getJSONArray("percorsi").let { a -> (0 until a.length()).map { a.getString(it) } }, j.getString("cartella"), Conflitto.valueOf(j.getString("conflitto")), f,
        )
    }.getOrNull()

    fun fatto(i: Int) { if (cartella.isDirectory) runCatching { fatti.appendText("$i\n") } }

    /**
     * Falso se l'app si è già chiusa più volte senza che questo lavoro andasse avanti: forse è lui a farla chiudere.
     * Da chiamare una volta a ogni ripresa.
     */
    fun riprovabile(): Boolean {
        val stato = "${leggi()?.fatti?.size} ${cartella.listFiles().orEmpty().filter { it.isDirectory }.sumOf(::scaricati)}"
        val prima = runCatching { prove.readText().split(' ', limit = 2) }.getOrNull()
        val n = if (prima?.getOrNull(1) == stato) (prima[0].toIntOrNull() ?: 0) + 1 else 1
        runCatching { sostituisci(prove, "$n $stato") }
        return n <= PROVE
    }

    val vecchio get() = System.currentTimeMillis() - lavoro.lastModified() > SETTIMANA

    fun togli() { cartella.deleteRecursively() }

    private companion object {
        const val PROVE = 3
        const val SETTIMANA = 7L * 24 * 3_600_000
    }
}

/**
 * La richiesta che completa uno scaricamento rimasto a metà; nullo se per ora, o per sempre, non si può.
 * [interrotto]: ci si è arresi.
 */
fun riprendi(g: Registro, motori: Esecutore, interrotto: () -> Unit): Richiesta? {
    val r = g.leggi() ?: return null.also { g.togli() }
    // Una scheda può essere stata tolta: si aspetta che torni, ma non per sempre.
    if (!File(r.cartella).let { it.isDirectory && it.canWrite() }) return null.also { if (g.vecchio) { g.togli(); interrotto() } }
    val fonte = FonteLink(r.voci, r.dentro, g, motori, r.fatti)
    val mancano = r.percorsi.filter { fonte.voce(it) != null && !fonte.arrivato(it) }
    if (mancano.isEmpty() || r.fatti.size == r.voci.size) return null.also { g.togli() }
    if (!g.riprovabile()) return null.also { g.togli(); interrotto() }
    return Richiesta(Azione.COPIA, fonte, mancano, FonteLocale, r.cartella, r.conflitto)
}

/** Chi legge trova il testo vecchio o quello nuovo, mai uno a metà. */
internal fun sostituisci(f: File, testo: String) {
    val t = File(f.path + ".nuovo")
    t.outputStream().use { it.write(testo.toByteArray()); it.fd.sync() }
    if (!t.renameTo(f)) throw IOException(f.name)
}

private fun JSONObject.testo(k: String) = if (isNull(k)) null else getString(k)
private fun JSONObject.mappa(k: String) = getJSONObject(k).let { o -> o.keys().asSequence().associateWith { o.getString(it) } }

private fun DaScaricare.json(): JSONObject {
    val j = JSONObject().put("nome", nome).put("byte", byte)
    when (come) {
        is Come.Diretto -> j.put("indirizzo", come.indirizzo).put("intestazioni", JSONObject(come.intestazioni))
            .put("audio", come.audio).put("intestazioniAudio", JSONObject(come.intestazioniAudio)).put("unione", come.unione)
        is Come.Ytdlp -> j.put("link", come.link).put("formato", come.formato).put("unione", come.unione).put("estensione", come.estensione)
            .put("altezza", come.altezza).put("soloAudio", come.audio)
    }
    brano?.let { b ->
        j.put("brano", JSONObject().put("titolo", b.titolo).put("artista", b.artista).put("album", b.album).put("traccia", b.traccia).put("copertina", b.copertina))
    }
    return j
}

private fun daScaricare(j: JSONObject) = DaScaricare(
    j.getString("nome"), j.getLong("byte"),
    if (j.has("link")) Come.Ytdlp(j.getString("link"), j.testo("formato"), j.testo("unione"), j.testo("estensione"), j.getInt("altezza"), j.getBoolean("soloAudio"))
    else Come.Diretto(j.getString("indirizzo"), j.mappa("intestazioni"), j.testo("audio"), j.mappa("intestazioniAudio"), j.testo("unione")),
    if (j.isNull("brano")) null else j.getJSONObject("brano").let { b ->
        Brano(b.getString("titolo"), b.testo("artista"), b.testo("album"), b.getInt("traccia"), b.testo("copertina"))
    },
)
