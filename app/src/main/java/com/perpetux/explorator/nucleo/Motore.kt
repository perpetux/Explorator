package com.perpetux.explorator.nucleo

import java.io.IOException

enum class Azione { COPIA, SPOSTA, ELIMINA }
enum class Conflitto { SOSTITUISCI, TIENI_ENTRAMBI, SALTA }

data class Richiesta(
    val azione: Azione,
    val origine: Fonte,
    val percorsi: List<String>,
    val arrivo: Fonte = origine,
    val cartella: String = "",
    val conflitto: Conflitto = Conflitto.TIENI_ENTRAMBI,
)

data class Avanzamento(
    val nome: String = "",
    val fatti: Long = 0,
    val totale: Long = 0,
    val file: Int = 0,
    val fileTotali: Int = 0,
)

data class Esito(val errori: List<String>, val toccati: List<String>)

/**
 * Esegue una richiesta. Un file rimasto indietro non ferma gli altri e finisce negli errori.
 * Nello spostamento l'originale si elimina solo dopo che la copia è completa e della dimensione giusta.
 * [respiro] viene chiamata di continuo: può aspettare (pausa) o lanciare un'eccezione (annulla).
 */
class Motore(
    private val r: Richiesta,
    private val respiro: suspend () -> Unit,
    private val avanza: (Avanzamento) -> Unit,
) {
    private val errori = mutableListOf<String>()
    private val toccati = mutableListOf<String>()
    private var a = Avanzamento()

    /** Ciò che è già stato fatto, utile anche se l'operazione viene annullata a metà. */
    val toccatiFinora: List<String> get() = toccati

    suspend fun esegui(): Esito {
        val radici = r.percorsi.mapNotNull { p -> r.origine.voce(p) ?: null.also { errori += p } }
        if (r.azione == Azione.ELIMINA) {
            a = a.copy(fileTotali = radici.size)
            for (v in radici) {
                segna(v.nome)
                if (elimina(v)) toccati += v.percorso
                a = a.copy(file = a.file + 1)
            }
            avanza(a)
            return Esito(errori, toccati)
        }
        val daCopiare = radici.filter { v -> !(r.azione == Azione.SPOSTA && (giaLi(v) || diretto(v))) }
        for (v in daCopiare) misura(v)
        for (v in daCopiare) copia(v, r.cartella, inRadice = true)
        avanza(a)
        return Esito(errori, toccati)
    }

    private val stessaFonte get() = r.origine === r.arrivo

    private fun giaLi(v: Voce) = stessaFonte && r.arrivo.figlio(r.cartella, v.nome) == v.percorso

    private fun dentroSeStessa(v: Voce) =
        stessaFonte && v.cartella && (r.cartella + "/").startsWith(v.percorso.trimEnd('/') + "/")

    private fun diretto(v: Voce): Boolean {
        if (!stessaFonte || dentroSeStessa(v)) return false
        val c = r.arrivo.figlio(r.cartella, v.nome)
        if (r.arrivo.voce(c) != null || !r.origine.spostaDiretto(v.percorso, r.cartella, v.nome)) return false
        toccati += v.percorso
        toccati += c
        return true
    }

    private suspend fun misura(v: Voce) {
        respiro()
        if (!v.cartella) {
            a = a.copy(totale = a.totale + maxOf(0, v.dimensione), fileTotali = a.fileTotali + 1)
        } else if (!dentroSeStessa(v)) {
            // Un errore qui si ripresenta, e si segnala, durante la copia.
            val figli = try { r.origine.elenca(v.percorso) } catch (_: IOException) { emptyList() }
            for (f in figli) misura(f)
        }
    }

    /** Copia (o sposta) [v]; true se tutto il suo contenuto è arrivato. */
    private suspend fun copia(v: Voce, cartella: String, inRadice: Boolean = false): Boolean {
        respiro()
        segna(v.nome)
        try {
            if (inRadice && dentroSeStessa(v)) throw IOException(v.percorso)
            val bersaglio = r.arrivo.figlio(cartella, v.nome)
            val esistente = r.arrivo.voce(bersaglio)
            val seStesso = stessaFonte && bersaglio == v.percorso
            if (v.cartella) {
                val dentro = when {
                    esistente == null -> r.arrivo.creaCartella(cartella, v.nome)
                    esistente.cartella && !seStesso -> bersaglio
                    else -> r.arrivo.creaCartella(cartella, libero(cartella, v))
                }
                var tutto = true
                for (f in r.origine.elenca(v.percorso)) if (!copia(f, dentro)) tutto = false
                if (r.azione == Azione.SPOSTA && tutto) r.origine.elimina(v.percorso)
                return tutto
            }
            var nome = v.nome
            var sostituisci = false
            if (esistente != null) when {
                seStesso || esistente.cartella || r.conflitto == Conflitto.TIENI_ENTRAMBI -> nome = libero(cartella, v)
                r.conflitto == Conflitto.SALTA -> {
                    a = a.copy(fatti = a.fatti + maxOf(0, v.dimensione), file = a.file + 1)
                    return false
                }
                else -> sostituisci = true
            }
            copiaFile(v, cartella, nome, sostituisci)
            if (r.azione == Azione.SPOSTA) {
                r.origine.elimina(v.percorso)
                toccati += v.percorso
            }
            a = a.copy(file = a.file + 1)
            return true
        } catch (e: IOException) {
            errori += v.percorso
            return false
        }
    }

    private suspend fun copiaFile(v: Voce, cartella: String, nome: String, sostituisci: Boolean) {
        val partenza = a.fatti
        val s = r.arrivo.scrivi(cartella, nome, sostituisci)
        var confermato = false
        try {
            var letti = 0L
            r.origine.leggi(v.percorso).use { i ->
                val pezzo = ByteArray(256 * 1024)
                while (true) {
                    respiro()
                    val n = i.read(pezzo)
                    if (n < 0) break
                    s.flusso.write(pezzo, 0, n)
                    letti += n
                    a = a.copy(fatti = partenza + letti)
                    avanza(a)
                }
            }
            val ora = r.origine.voce(v.percorso)?.dimensione ?: -1
            if (ora >= 0 && ora != letti) throw IOException(v.percorso)
            toccati += s.conferma(v.data)
            confermato = true
        } finally {
            if (!confermato) {
                s.annulla()
                a = a.copy(fatti = partenza + maxOf(0, v.dimensione))
            }
        }
    }

    private fun libero(cartella: String, v: Voce): String {
        val punto = if (v.cartella) -1 else v.nome.lastIndexOf('.')
        val base = if (punto > 0) v.nome.substring(0, punto) else v.nome
        val coda = if (punto > 0) v.nome.substring(punto) else ""
        var n = 1
        while (true) {
            val nome = "$base ($n)$coda"
            if (r.arrivo.voce(r.arrivo.figlio(cartella, nome)) == null) return nome
            n++
        }
    }

    private suspend fun elimina(v: Voce): Boolean {
        respiro()
        return try {
            var tutto = true
            if (v.cartella) for (f in r.origine.elenca(v.percorso)) if (!elimina(f)) tutto = false
            if (tutto) r.origine.elimina(v.percorso)
            tutto
        } catch (e: IOException) {
            errori += v.percorso
            false
        }
    }

    private fun segna(nome: String) {
        a = a.copy(nome = nome)
        avanza(a)
    }
}

fun Avanzamento.frazione(): Float = when {
    totale > 0 -> (fatti.toFloat() / totale).coerceIn(0f, 1f)
    fileTotali > 0 -> file.toFloat() / fileTotali
    else -> 0f
}
