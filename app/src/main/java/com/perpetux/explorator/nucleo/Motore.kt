package com.perpetux.explorator.nucleo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runInterruptible
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.InvalidPathException
import java.nio.file.NoSuchFileException

enum class Azione { COPIA, SPOSTA, CESTINA, ELIMINA }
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

enum class Motivo { SPARITO, SPAZIO, NEGATO, TROPPO_GRANDE, DENTRO_SE_STESSA, NOME, ALTRO }

/** [cartella] è dove il file doveva arrivare, per poter riprovare solo quello; [dettaglio] c'è se il motivo non è tra quelli noti. */
data class Errore(val percorso: String, val motivo: Motivo, val cartella: String = "", val dettaglio: String? = null)

/** [mancano]: byte che non ci stanno; in quel caso non è stato copiato niente. */
data class Esito(
    val errori: List<Errore>, val toccati: List<String> = emptyList(), val cestinati: List<String> = emptyList(), val mancano: Long = 0,
)

fun motivo(e: Exception): Motivo {
    val t = e.message.orEmpty()
    return when {
        "ENOSPC" in t || "No space left" in t -> Motivo.SPAZIO
        "EFBIG" in t || "File too large" in t -> Motivo.TROPPO_GRANDE
        e is AccessDeniedException || e is SecurityException || "EACCES" in t || "EPERM" in t || "ermission denied" in t || "not permitted" in t ||
            "EROFS" in t || "Read-only file system" in t -> Motivo.NEGATO
        e is InvalidPathException || "ENAMETOOLONG" in t || "File name too long" in t || "EINVAL" in t || "Invalid argument" in t -> Motivo.NOME
        e is NoSuchFileException || e is FileNotFoundException || "ENOENT" in t || "No such file" in t -> Motivo.SPARITO
        else -> Motivo.ALTRO
    }
}

private val DOPPIA = Regex("\\.tar\\.[A-Za-z0-9]{1,4}$", RegexOption.IGNORE_CASE)
private val SEMPLICE = Regex("\\.[^. ]{1,10}$")

/** Primo nome non ancora usato: "nome (1).est". Resta sotto i 255 byte ammessi, accorciando la parte prima del numero. */
fun nomeLibero(nome: String, cartella: Boolean, usato: (String) -> Boolean): String {
    val coda = if (cartella) "" else (DOPPIA.find(nome) ?: SEMPLICE.find(nome))?.takeIf { it.range.first > 0 }?.value.orEmpty()
    val base = nome.removeSuffix(coda)
    var n = 1
    while (true) {
        val fine = " (${n++})$coda"
        var b = base
        while (b.isNotEmpty() && (b + fine).toByteArray().size > 255) b = b.substring(0, b.offsetByCodePoints(b.length, -1))
        if (!usato(b + fine)) return b + fine
    }
}

/** Una voce dentro una cartella anch'essa scelta viene già con lei. */
fun senzaAnnidati(percorsi: List<String>): List<String> {
    val scelti = percorsi.toHashSet()
    return percorsi.distinct().filter { p -> generateSequence(p.substringBeforeLast('/', "")) { it.substringBeforeLast('/', "") }.takeWhile { it.isNotEmpty() }.none { it in scelti } }
}

/** Le voci scelte e tutte quelle che stanno tra la prima e l'ultima, nell'ordine in cui si vedono. */
fun traScelti(voci: List<String>, scelti: Set<String>): Set<String> {
    val prima = voci.indexOfFirst { it in scelti }
    return if (prima < 0) scelti else scelti + voci.subList(prima, voci.indexOfLast { it in scelti } + 1)
}

private val INDIRIZZO = Regex("https?://\\S+")

/** Ciò che ha detto il sistema o il sito, senza indirizzi. */
private fun dettaglio(e: Exception) = if (motivo(e) != Motivo.ALTRO) null
    else e.message?.replace(INDIRIZZO, "…")?.lineSequence()?.firstOrNull()?.removePrefix("ERROR: ")?.trim()?.take(200)?.ifEmpty { null }

private fun daSegnalare(e: Exception) = if (e is CancellationException || e is InterruptedException) throw e else motivo(e)

/** Richieste che rifanno solo ciò che non è riuscito. */
fun Richiesta.riprova(errori: List<Errore>): List<Richiesta> = when (azione) {
    Azione.COPIA -> errori.groupBy { it.cartella.ifEmpty { cartella } }.map { (c, e) -> copy(percorsi = e.map { it.percorso }, cartella = c) }
    // Negli altri casi ciò che è riuscito non c'è più: basta ripetere le voci scelte che hanno ancora qualcosa dentro.
    else -> listOf(copy(percorsi = percorsi.filter { p -> errori.any { (it.percorso + "/").startsWith("$p/") } }))
}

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
    private val errori = mutableListOf<Errore>()
    private val toccati = mutableListOf<String>()
    private val cestinati = mutableListOf<String>()
    /** Ciò che questa richiesta ha già portato a destinazione, o che era lì ed è tra le voci scelte: non va mai sostituito. */
    private val arrivati = HashSet<String>()
    private var a = Avanzamento()
    private var serve = 0L
    private var picco = 0L

    /** Ciò che è già stato fatto, utile anche se l'operazione viene annullata a metà. */
    val finora: Esito get() = Esito(errori.toList(), toccati.toList(), cestinati.toList())

    suspend fun esegui(): Esito {
        val radici = senzaAnnidati(r.percorsi).mapNotNull { p ->
            // Ciò che si voleva eliminare e non c'è più è già a posto.
            r.origine.voce(p) ?: null.also { if (r.azione != Azione.ELIMINA) errori += Errore(p, Motivo.SPARITO, r.cartella) }
        }
        if (r.azione == Azione.ELIMINA || r.azione == Azione.CESTINA) {
            a = a.copy(fileTotali = radici.size)
            for (v in radici) {
                segna(v.nome)
                if (if (r.azione == Azione.CESTINA) cestina(v) else elimina(v)) toccati += v.percorso
                a = a.copy(file = a.file + 1)
            }
            avanza(a)
            return finora
        }
        for (v in radici) if (giaLi(v)) arrivati += chiave(v.percorso)
        val daCopiare = radici.filter { v -> !(r.azione == Azione.SPOSTA && (giaLi(v) || diretto(v))) }
        for (v in daCopiare) misura(v, r.cartella, inRadice = true)
        val libero = r.arrivo.spazio(r.cartella)
        if (libero != null && serve + picco > libero) {
            return finora.copy(errori = errori + daCopiare.map { Errore(it.percorso, Motivo.SPAZIO, r.cartella) }, mancano = serve + picco - libero)
        }
        for (v in daCopiare) copia(v, r.cartella, inRadice = true)
        avanza(a)
        return finora
    }

    private val stessaFonte get() = r.origine === r.arrivo

    private fun stesso(a: String, b: String) = stessaFonte && r.arrivo.stesso(a, b)

    private fun giaLi(v: Voce) = stesso(r.arrivo.figlio(r.cartella, v.nome), v.percorso)

    // Senza distinguere le maiuscole: nel dubbio si tengono entrambi i file.
    private fun chiave(percorso: String) = percorso.lowercase()

    /** Vero se [percorso], o una cartella che lo contiene, è arrivato con questa richiesta. */
    private fun giaArrivato(percorso: String) = risali(chiave(percorso)).any { it in arrivati }

    private fun risali(percorso: String) = generateSequence(percorso) { p -> p.substringBeforeLast('/', "").ifEmpty { null } }

    private fun dentroSeStessa(v: Voce) =
        stessaFonte && v.cartella && risali(r.cartella).any { stesso(it, v.percorso) }

    private fun diretto(v: Voce): Boolean {
        if (!stessaFonte || dentroSeStessa(v)) return false
        val c = r.arrivo.figlio(r.cartella, v.nome)
        if (r.arrivo.voce(c) != null || !r.origine.spostaDiretto(v.percorso, r.cartella, v.nome)) return false
        toccati += v.percorso
        toccati += c
        arrivati += chiave(c)
        return true
    }

    /** [cartella] è dove arriverà [v], nulla se non esiste ancora e quindi non può contenere doppioni. */
    private suspend fun misura(v: Voce, cartella: String?, inRadice: Boolean = false) {
        respiro()
        val esistente = cartella?.let { r.arrivo.voce(r.arrivo.figlio(it, v.nome)) }
        if (!v.cartella) {
            val d = maxOf(0, v.dimensione)
            when {
                esistente != null && r.conflitto == Conflitto.SALTA -> Unit
                esistente == null || esistente.cartella || r.conflitto == Conflitto.TIENI_ENTRAMBI -> serve += d
                // Il vecchio file resta finché il nuovo non è completo.
                r.conflitto == Conflitto.SOSTITUISCI -> { serve += maxOf(0, d - esistente.dimensione); picco = maxOf(picco, minOf(d, esistente.dimensione)) }
                else -> Unit
            }
            if (r.origine.occupa) picco = maxOf(picco, d - r.origine.presi(v.percorso))
            a = a.copy(totale = a.totale + maxOf(0, v.dimensione), fileTotali = a.fileTotali + 1)
        } else if (!inRadice || !dentroSeStessa(v)) {
            // Un errore qui si ripresenta, e si segnala, durante la copia.
            val figli = try { r.origine.elenca(v.percorso) } catch (_: IOException) { emptyList() }
            for (f in figli) misura(f, esistente?.takeIf { it.cartella }?.percorso)
        }
    }

    /** Copia (o sposta) [v]; true se tutto il suo contenuto è arrivato. */
    private suspend fun copia(v: Voce, cartella: String, inRadice: Boolean = false): Boolean {
        respiro()
        segna(v.nome)
        try {
            if (inRadice && dentroSeStessa(v)) {
                errori += Errore(v.percorso, Motivo.DENTRO_SE_STESSA, cartella)
                return false
            }
            val bersaglio = r.arrivo.figlio(cartella, v.nome)
            val esistente = r.arrivo.voce(bersaglio)
            val seStesso = esistente != null && stesso(bersaglio, v.percorso)
            if (r.conflitto == Conflitto.SALTA && esistente != null && !seStesso && !(v.cartella && esistente.cartella)) {
                a = a.copy(fatti = a.fatti + maxOf(0, v.dimensione), file = a.file + 1)
                return false
            }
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
            val partenza = a.fatti
            val p = r.origine.prepara(v, respiro) { a = a.copy(fatti = partenza + it); avanza(a) }
            val posto = r.arrivo.figlio(cartella, p.nome)
            val gia = if (posto == bersaglio) esistente else r.arrivo.voce(posto)
            var nome = p.nome
            var sostituisci = false
            if (gia != null) when {
                seStesso || gia.cartella || r.conflitto != Conflitto.SOSTITUISCI || giaArrivato(posto) -> nome = libero(cartella, p)
                else -> sostituisci = true
            }
            val prima = if (r.azione == Azione.SPOSTA) r.origine.voce(v.percorso) else null
            val (arrivato, byte) = try { copiaFile(p, cartella, nome, sostituisci, partenza) } catch (e: Exception) {
                r.origine.consegnato(v.percorso, false)
                throw e
            }
            r.origine.consegnato(v.percorso, true)
            if (r.azione == Azione.SPOSTA) {
                if (!eliminabile(v, prima, arrivato, byte)) throw IOException(v.percorso)
                r.origine.elimina(v.percorso)
                toccati += v.percorso
            }
            a = a.copy(file = a.file + 1)
            return true
        } catch (e: Exception) {
            errori += Errore(v.percorso, daSegnalare(e), cartella, dettaglio(e))
            return false
        }
    }

    /** L'originale si elimina solo se non è cambiato mentre lo si copiava e la copia è un altro file, intero. */
    private fun eliminabile(v: Voce, prima: Voce?, arrivato: String, byte: Long): Boolean {
        val ora = r.origine.voce(v.percorso) ?: return false
        return prima != null && ora.dimensione == byte && ora.data == prima.data &&
            r.arrivo.voce(arrivato)?.dimensione == byte && !stesso(arrivato, v.percorso)
    }

    /** Restituisce il percorso d'arrivo e i byte scritti. */
    private suspend fun copiaFile(v: Voce, cartella: String, nome: String, sostituisci: Boolean, partenza: Long): Pair<String, Long> {
        // Ciò che si è già contato scaricando non torna indietro mentre si copia.
        val scaricati = a.fatti
        val s = r.arrivo.scrivi(cartella, nome, sostituisci)
        var confermato = false
        try {
            var letti = 0L
            r.origine.leggi(v.percorso).use { i ->
                val pezzo = ByteArray(256 * 1024)
                while (true) {
                    respiro()
                    val n = runInterruptible { i.read(pezzo) }
                    if (n < 0) break
                    s.flusso.write(pezzo, 0, n)
                    letti += n
                    a = a.copy(fatti = maxOf(scaricati, partenza + letti))
                    avanza(a)
                }
            }
            val ora = r.origine.voce(v.percorso)?.dimensione ?: -1
            if (ora >= 0 && ora != letti) throw IOException(v.percorso)
            val arrivato = s.conferma(v.data)
            confermato = true
            toccati += arrivato
            arrivati += chiave(arrivato)
            return arrivato to letti
        } finally {
            if (!confermato) {
                s.annulla()
                a = a.copy(fatti = partenza + maxOf(0, v.dimensione))
            }
        }
    }

    private fun libero(cartella: String, v: Voce) = nomeLibero(v.nome, v.cartella) { r.arrivo.voce(r.arrivo.figlio(cartella, it)) != null }

    private suspend fun cestina(v: Voce): Boolean {
        respiro()
        return try {
            cestinati += r.origine.cestina(v.percorso) ?: throw IOException(v.percorso)
            true
        } catch (e: Exception) {
            errori += Errore(v.percorso, daSegnalare(e), dettaglio = dettaglio(e))
            false
        }
    }

    private suspend fun elimina(v: Voce): Boolean {
        respiro()
        return try {
            var tutto = true
            if (v.cartella) for (f in r.origine.elenca(v.percorso)) if (!elimina(f)) tutto = false
            if (tutto) r.origine.elimina(v.percorso)
            tutto
        } catch (e: Exception) {
            errori += Errore(v.percorso, daSegnalare(e), dettaglio = dettaglio(e))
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
