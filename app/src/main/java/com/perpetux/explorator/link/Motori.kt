package com.perpetux.explorator.link

import android.content.Context
import android.util.Log
import com.perpetux.explorator.BuildConfig
import com.yausername.youtubedl_common.utils.ZipUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** File da scaricare, con l'impronta dichiarata da chi lo pubblica. */
data class Pacchetto(val nome: String, val indirizzo: String, val impronta: String)

/** L'ultima versione di yt-dlp nella risposta di GitHub. */
fun leggiRilascio(r: JSONObject): Pair<String, Pacchetto> {
    val file = r.getJSONArray("assets")
    for (i in 0 until file.length()) {
        val f = file.getJSONObject(i)
        if (f.getString("name") != "yt-dlp") continue
        val u = f.getString("browser_download_url")
        val d = f.optString("digest")
        if (!u.startsWith("https://github.com/yt-dlp/yt-dlp/releases/") || !d.startsWith("sha256:")) throw IOException("yt-dlp")
        return r.getString("tag_name") to Pacchetto("yt-dlp", u, d.substring(7))
    }
    throw IOException("yt-dlp")
}

/** Il pacchetto valido per ogni processore nella risposta di PyPI. */
fun leggiPyPI(r: JSONObject): Pair<String, Pacchetto> {
    val file = r.getJSONArray("urls")
    for (i in 0 until file.length()) {
        val f = file.getJSONObject(i)
        val n = f.getString("filename")
        if (!n.endsWith("-none-any.whl")) continue
        val u = f.getString("url")
        if (!u.startsWith("https://files.pythonhosted.org/") || '/' in n) throw IOException(n)
        return r.getJSONObject("info").getString("version") to Pacchetto(n, u, f.getJSONObject("digests").getString("sha256"))
    }
    throw IOException("PyPI")
}

/** Ciò che serve di [Motori] a chi scarica. */
interface Esecutore {
    suspend fun esegui(vararg argomenti: String, riga: (JSONObject) -> Unit = {}): JSONObject
    suspend fun aggiornaPerErrore(): Boolean
}

/**
 * Python e i programmi che leggono le pagine. Python è nell'app; yt-dlp e gallery-dl si aggiornano da soli.
 * gallery-dl è GPL-2.0: non sta nell'app, lo scarica il telefono da PyPI e resta un programma a parte.
 * Una versione nuova prende il posto della vecchia solo se l'impronta è giusta e se parte.
 */
class Motori(private val c: Context) : Esecutore {
    private val base = File(c.noBackupFilesDir, "motori")
    private val lib = File(c.applicationInfo.nativeLibraryDir)
    private val pref = c.getSharedPreferences("motori", Context.MODE_PRIVATE)
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val apertura = Mutex()
    private val aggiornamento = Mutex()
    private val python = File(base, "python-${BuildConfig.VERSION_CODE}")
    private val script = File(base, "script-${BuildConfig.VERSION_CODE}")
    private var pronti = false
    private var galleria: Deferred<Boolean>? = null

    /** Valgono solo se più nuove di quelle della build. */
    private val numeroRegole get() = pref.getInt(REGOLE, 0).takeIf { it > Regole.INCLUSE && File(base, "regole-$it").isDirectory } ?: Regole.INCLUSE
    private val regole get() = numeroRegole.let { if (it > Regole.INCLUSE) File(base, "regole-$it") else script }

    val disponibili get() = File(lib, "libpython.so").exists()
    private val versioneYt: String? get() = pref.getString(YT, null)?.takeIf { File(base, "yt-dlp-$it").isFile }
    private val versioneGalleria: String? get() = pref.getString(GALLERIA, null)?.takeIf { File(base, "gallery-dl-$it").isDirectory }

    /** Al primo uso di ogni versione dell'app: qualche secondo per estrarre Python. */
    private suspend fun prepara() = withContext(Dispatchers.IO) {
        apertura.withLock {
            if (pronti) return@withLock
            if (!disponibili) throw IOException("Python")
            base.mkdirs()
            if (!python.isDirectory) estrai(python) { ZipUtils.unzip(File(lib, "libpython.zip.so"), it) }
            if (!script.isDirectory) estrai(script) { d ->
                for (n in listOf("ponte.py", "android_extractor.py", "instagram.js", "ripiego/certifi.py")) {
                    val f = File(d, n).apply { parentFile!!.mkdirs() }
                    c.assets.open("motori/$n").use { i -> f.outputStream().use { i.copyTo(it) } }
                }
                c.resources.openRawResource(com.yausername.youtubedl_android.R.raw.ytdlp).use { i -> File(d, "yt-dlp").outputStream().use { i.copyTo(it) } }
            }
            // Avanzi delle versioni precedenti: adesso nessuno li sta usando.
            val buoni = setOfNotNull(python.name, script.name, versioneYt?.let { "yt-dlp-$it" }, versioneGalleria?.let { "gallery-dl-$it" }, regole.name)
            base.listFiles()?.filter { it.name !in buoni }?.forEach { it.deleteRecursively() }
            pronti = true
        }
    }

    /** Ciò che resta di un'estrazione interrotta non deve sembrare completo. */
    private fun estrai(arrivo: File, fai: (File) -> Unit) {
        arrivo.deleteRecursively()
        val t = File(base, arrivo.name + ".nuovo").apply { deleteRecursively(); mkdirs() }
        try { fai(t) } catch (e: Exception) { throw IOException(arrivo.name, e) } catch (e: LinkageError) { throw IOException(arrivo.name, e) }
        if (!t.renameTo(arrivo)) throw IOException(arrivo.name)
    }

    suspend fun scriptInstagram(): String { prepara(); return File(regole, "instagram.js").readText() }

    /** Esegue ponte.py; [riga] riceve ogni riga, l'ultima è il risultato. Interrompere la coroutine chiude il programma. */
    override suspend fun esegui(vararg argomenti: String, riga: (JSONObject) -> Unit): JSONObject {
        prepara()
        return lancia(versioneYt?.let { File(base, "yt-dlp-$it") }, versioneGalleria?.let { File(base, "gallery-dl-$it") }, argomenti.asList(), regole, riga)
    }

    private suspend fun lancia(yt: File?, galleria: File?, argomenti: List<String>, regole: File = this.regole, riga: (JSONObject) -> Unit = {}): JSONObject = withContext(Dispatchers.IO) {
        val usr = File(python, "usr").path
        val certificati = "$usr/etc/tls/cert.pem"
        val percorsi = listOf(yt ?: File(script, "yt-dlp")) + galleria?.listFiles().orEmpty().sorted() + File(script, "ripiego")
        val p = ProcessBuilder(listOf(File(lib, "libpython.so").path, File(regole, "ponte.py").path) + argomenti)
            .directory(script).redirectError(File(c.cacheDir, "motori.log")).apply {
                environment().putAll(
                    mapOf(
                        "LD_LIBRARY_PATH" to "$usr/lib", "PYTHONHOME" to usr, "PYTHONPATH" to percorsi.joinToString(":") { it.path },
                        "PYTHONDONTWRITEBYTECODE" to "1", "PYTHONUTF8" to "1", "HOME" to usr, "TMPDIR" to c.cacheDir.path,
                        "SSL_CERT_FILE" to certificati, "REQUESTS_CA_BUNDLE" to certificati, "EXPLORATOR_JS" to File(lib, "libqjs.so").path,
                    ),
                )
            }.start()
        p.outputStream.close()
        var ultima: JSONObject? = null
        coroutineScope {
            val guardia = launch { try { awaitCancellation() } finally { p.destroyForcibly() } }
            try {
                p.inputStream.bufferedReader().useLines { righe ->
                    for (r in righe) runCatching { JSONObject(r) }.getOrNull()?.let { ultima = it; riga(it) }
                }
                p.waitFor()
            } finally { guardia.cancel() }
        }
        val u = ultima ?: throw IOException("motore fermo (${p.exitValue()})")
        // Il motivo per cui un sito non si legge, senza il link: serve a capire i guasti.
        (if (!u.isNull("errore")) u.getString("errore") else u.optString("error")).takeIf { it.isNotEmpty() }?.let { Log.w("Motori", it.replace(LINK, "…").take(400)) }
        if (!u.isNull("errore")) throw IOException(u.getString("errore"))
        u
    }

    /** Prima di leggere un link. Lo yt-dlp della build è vecchio: la prima volta conviene aspettare quello nuovo. */
    suspend fun aggiornaSeServe() {
        prepara()
        if (ora() - pref.getLong(QUANDO, 0) < GIORNO && versioneYt != null && versioneGalleria != null) return
        aggiornaGalleria()
        aggiornaRegole()
        aggiornaYt()
    }

    /** Un sito non si legge più: forse c'è già una versione che lo sa fare. Vero se un motore è cambiato e conviene riprovare. */
    override suspend fun aggiornaPerErrore(): Boolean {
        val arrivata = synchronized(this) { galleria }?.takeIf { it.isActive }?.await() == true
        if (ora() - pref.getLong(QUANDO, 0) < ORA) return arrivata
        val g = aggiornaGalleria()
        return aggiornaRegole() or aggiornaYt() or g.await() or arrivata
    }

    private suspend fun aggiornaRegole(): Boolean = aggiornamento.withLock {
        prova {
            val r = leggiRegole(prendi("$NOSTRE/regole.json"), String(prendi("$NOSTRE/regole.firma")))
            if (r.numero <= numeroRegole) return@prova false
            val d = File(base, "regole-${r.numero}")
            withContext(Dispatchers.IO) { estrai(d) { x -> for ((n, t) in r.file) File(x, n).writeText(t) } }
            if (runCatching { lancia(null, null, listOf("versioni", "yt"), d) }.isFailure) { d.deleteRecursively(); return@prova false }
            pref.edit().putInt(REGOLE, r.numero).commit()
        }
    }

    private suspend fun prendi(u: String) = withContext(Dispatchers.IO) { apri(u).inputStream.use { it.readBytes() } }

    private suspend fun aggiornaYt(): Boolean = aggiornamento.withLock {
        prova {
            val (versione, p) = leggiRilascio(chiedi("https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"))
            pref.edit().putLong(QUANDO, ora()).apply()
            if (versione == versioneYt) return@prova false
            val f = File(base, "yt-dlp-${sicura(versione)}")
            scarica(p, f)
            if (runCatching { lancia(f, null, listOf("versioni", "yt")) }.getOrNull()?.isNull("yt-dlp") != false) { f.delete(); return@prova false }
            pref.edit().putString(YT, versione).commit()
        }
    }

    @Synchronized
    private fun aggiornaGalleria(): Deferred<Boolean> = galleria?.takeIf { it.isActive } ?: ambito.async {
        prova {
            val (versione, primo) = leggiPyPI(chiedi("https://pypi.org/pypi/gallery-dl/json"))
            if (versione == versioneGalleria) return@prova false
            val altri = listOf("requests", "urllib3", "idna", "certifi", "charset-normalizer").map { leggiPyPI(chiedi("https://pypi.org/pypi/$it/json")).second }
            val d = File(base, "gallery-dl-${sicura(versione)}").apply { deleteRecursively(); mkdirs() }
            val buona = runCatching {
                for (p in altri + primo) scarica(p, File(d, p.nome))
                !lancia(null, d, listOf("versioni", "gallery")).isNull("gallery-dl")
            }.getOrDefault(false)
            if (!buona) { d.deleteRecursively(); return@prova false }
            pref.edit().putString(GALLERIA, versione).commit()
        }
    }.also { galleria = it }

    private suspend fun prova(azione: suspend () -> Boolean) = try { azione() } catch (_: IOException) { false } catch (_: JSONException) { false }

    private fun sicura(v: String) = v.also { if (!Regex("[0-9A-Za-z][0-9A-Za-z._-]{0,39}").matches(it)) throw IOException(it) }

    private fun apri(u: String) = (URL(u).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "Explorator")
        if (responseCode != 200) throw IOException("$responseCode")
    }

    private suspend fun chiedi(u: String) = withContext(Dispatchers.IO) { JSONObject(apri(u).inputStream.bufferedReader().use { it.readText() }) }

    private suspend fun scarica(p: Pacchetto, arrivo: File) = withContext(Dispatchers.IO) {
        val t = File(arrivo.path + ".nuovo")
        val h = MessageDigest.getInstance("SHA-256")
        apri(p.indirizzo).inputStream.use { i ->
            t.outputStream().use { o ->
                val b = ByteArray(64 * 1024)
                var n = i.read(b)
                while (n >= 0) { h.update(b, 0, n); o.write(b, 0, n); n = i.read(b) }
            }
        }
        val impronta = h.digest().joinToString("") { "%02x".format(it) }
        if (!impronta.equals(p.impronta, true) || !t.renameTo(arrivo)) { t.delete(); throw IOException("impronta ${p.nome}") }
    }

    private fun ora() = System.currentTimeMillis()

    private companion object {
        val LINK = Regex("https?://\\S+")
        const val YT = "yt"
        const val GALLERIA = "galleria"
        const val REGOLE = "regole"
        const val NOSTRE = "https://github.com/perpetux/Explorator/releases/download/regole"
        const val QUANDO = "quando"
        const val ORA = 3_600_000L
        const val GIORNO = 24 * ORA
    }
}
