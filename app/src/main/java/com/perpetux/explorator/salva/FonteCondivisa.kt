package com.perpetux.explorator.salva

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.perpetux.explorator.nucleo.Fonte
import com.perpetux.explorator.nucleo.Scrittura
import com.perpetux.explorator.nucleo.Voce
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/** Un file ([uri]) o un testo arrivato da un'altra app. [dimensione] è -1 se non è dichiarata. */
data class Elemento(val nome: String, val uri: Uri?, val testo: String?, val dimensione: Long, val tipo: String?)

/** Ciò che un'altra app ha condiviso: si può solo leggere, e il percorso di ogni voce è il suo nome. */
class FonteCondivisa(private val risolutore: ContentResolver, elementi: List<Elemento>) : Fonte {
    private val voci = elementi.associateBy { it.nome }
    private val letti = ConcurrentHashMap.newKeySet<String>()

    override fun elenca(cartella: String) = emptyList<Voce>()

    // La dimensione dichiarata serve per lo spazio ma può essere sbagliata: dopo la lettura non fa più fede.
    override fun voce(percorso: String) =
        voci[percorso]?.let { Voce(it.nome, it.nome, false, if (it.nome in letti) -1 else it.dimensione, 0) }

    override fun figlio(cartella: String, nome: String) = nome

    override fun leggi(percorso: String): InputStream {
        val e = voci[percorso] ?: throw FileNotFoundException(percorso)
        letti += percorso
        if (e.testo != null) return e.testo.byteInputStream()
        val d = risolutore.openAssetFileDescriptor(e.uri!!, "r") ?: throw FileNotFoundException(percorso)
        return Intero(d.createInputStream(), d.length)
    }

    private fun no(): Nothing = throw IOException("sola lettura")
    override fun scrivi(cartella: String, nome: String, sostituisci: Boolean): Scrittura = no()
    override fun creaCartella(cartella: String, nome: String): String = no()
    override fun rinomina(percorso: String, nome: String): String = no()
    override fun elimina(percorso: String): Unit = no()
}

/** Un'altra app non deve farci leggere i nostri file privati spacciandoli per suoi. */
fun ammesso(c: Context, u: Uri): Boolean {
    if (u.scheme != ContentResolver.SCHEME_CONTENT) return false
    val a = u.authority?.substringAfterLast('@') ?: return false
    if (a == c.packageName || a.startsWith(c.packageName + ".")) return false
    return c.packageManager.resolveContentProvider(a, 0)?.packageName != c.packageName
}
