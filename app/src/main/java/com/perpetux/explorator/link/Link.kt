package com.perpetux.explorator.link

import android.content.Context
import android.webkit.MimeTypeMap
import com.perpetux.explorator.nucleo.Richiesta
import com.perpetux.explorator.salva.avvisaInterrotto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URI

/** Cerca ciò che si può scaricare da un link: file diretto, motori di UniDown, pagina di Instagram. */
class Link(private val c: Context) {
    private val motori = Motori(c)
    private val cartella = File(c.noBackupFilesDir, "scaricamenti")

    fun fonte(voci: List<DaScaricare>, dentro: String?) =
        FonteLink(voci, dentro, Registro(File(cartella, "${System.currentTimeMillis()}-${System.nanoTime()}")), motori)

    /** Scaricamenti rimasti a metà, dal più vecchio: da leggere all'avvio, prima che ne partano di nuovi. */
    fun rimasti(): List<Registro> = cartella.listFiles().orEmpty().sortedBy { it.name }.map(::Registro)

    fun riprendi(g: Registro): Richiesta? = riprendi(g, motori) { avvisaInterrotto(c) }

    /** Nullo se dal link non si scarica niente. */
    suspend fun cerca(link: String): Trovato? {
        // Un file vero si riconosce subito, senza accendere i motori.
        diretto(link)?.let { return it }
        if (!motori.disponibili) return null
        return try {
            motori.aggiornaSeServe()
            val primo = try { analizza(link) } catch (_: IOException) { null }
            primo ?: if (motori.aggiornaPerErrore()) analizza(link) else null
        } catch (_: IOException) { null }
    }

    private suspend fun diretto(link: String): Trovato? {
        val s = try { sonda(link) } catch (_: IOException) { return null }
        if (s.tipo.isEmpty() || s.tipo.startsWith("text/html") || s.tipo == "application/xhtml+xml" || "mpegurl" in s.tipo || "dash+xml" in s.tipo) return null
        val est = s.nome.substringAfterLast('.', "").takeIf { it.length in 1..8 } ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(s.tipo).orEmpty()
        return Trovato(s.nome.removeSuffix(".$est"), null, listOf(Formato(est.uppercase(), est, s.byte, false, 0, Come.Diretto(link))), emptyList(), emptyList())
    }

    private suspend fun analizza(link: String): Trovato? {
        val r = motori.esegui("analizza", link)
        if (r.optBoolean("ok")) return leggiTrovato(r.getJSONObject("data"), link, Lame.disponibile).takeIf { !it.vuoto }
        val sito = runCatching { URI(link).host }.getOrNull().orEmpty().lowercase()
        if (r.optBoolean("needs_webview") || sito == "instagram.com" || sito.endsWith(".instagram.com")) {
            val pagina = leggiInstagram(c, link, motori.scriptInstagram()) ?: return null
            val f = withContext(Dispatchers.IO) { File.createTempFile("instagram", null, c.cacheDir).apply { writeText(pagina) } }
            val i = try { motori.esegui("instagram", link, f.path) } finally { f.delete() }
            return if (i.optBoolean("ok")) leggiTrovato(i.getJSONObject("data"), link, Lame.disponibile).takeIf { !it.vuoto } else null
        }
        return r.optString("redirect_direct_url").ifEmpty { null }?.let { diretto(it) }
    }
}
