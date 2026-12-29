package com.perpetux.explorator

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import androidx.core.content.ContextCompat
import com.perpetux.explorator.link.FonteLink
import com.perpetux.explorator.nucleo.Avanzamento
import com.perpetux.explorator.nucleo.Errore
import com.perpetux.explorator.nucleo.Esito
import com.perpetux.explorator.nucleo.Motivo
import com.perpetux.explorator.nucleo.Motore
import com.perpetux.explorator.nucleo.Richiesta
import com.perpetux.explorator.salva.FonteCondivisa
import com.perpetux.explorator.salva.avvisaSalvato
import com.perpetux.explorator.telegram.diTelegram
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class Lavoro(val id: Long, val richiesta: Richiesta) {
    val avanzamento = MutableStateFlow(Avanzamento())
    /** Finito, non annullato e senza errori. */
    @Volatile var riuscito = false
}

data class Finito(val richiesta: Richiesta, val esito: Esito, val annullata: Boolean = false)

/** Operazioni sui file, una alla volta. Sopravvive alla schermata grazie a [ServizioCoda]. */
class Coda(private val contesto: Context) {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prossimo = 0L
    private var inCorso: Job? = null

    val lavori = MutableStateFlow<List<Lavoro>>(emptyList())
    val pausa = MutableStateFlow(false)
    private val pref = contesto.getSharedPreferences("coda", Context.MODE_PRIVATE)
    /** L'app è stata chiusa con la coda in pausa. */
    private val eraInPausa = pref.getBoolean("pausa", false)
    private val esiti = Channel<Finito>(Channel.UNLIMITED)
    /** Se la schermata è chiusa gli esiti aspettano: si vedono alla riapertura. */
    val finiti = esiti.receiveAsFlow()

    /**
     * [concessioni]: file di altre app che il servizio deve poter leggere anche a schermata chiusa.
     * Falso se Android rifiuta il servizio (app in background): il lavoro prosegue comunque.
     */
    @Synchronized
    fun aggiungi(r: Richiesta, concessioni: ClipData? = null): Boolean {
        val l = Lavoro(prossimo++, r)
        (r.origine as? FonteLink)?.registra(r.percorsi, r.cartella, r.conflitto)
        lavori.update { it + l }
        if (inCorso == null) avvia()
        val i = Intent(contesto, ServizioCoda::class.java)
        if (concessioni != null) {
            i.clipData = concessioni
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching { ContextCompat.startForegroundService(contesto, i) }.isSuccess
    }

    init { ambito.launch { pausa.drop(1).collect { pref.edit().putBoolean("pausa", it).apply() } } }

    /** Uno scaricamento rimasto a metà: se era in pausa, ci resta. */
    fun riprendi(r: Richiesta) {
        if (eraInPausa && lavori.value.isEmpty()) pausa.value = true
        aggiungi(r)
    }

    @Synchronized
    fun annulla(l: Lavoro) {
        if (lavori.value.firstOrNull() === l) {
            pausa.value = false
            inCorso?.cancel()
        } else {
            lavori.update { it - l }
            (l.richiesta.origine as? FonteLink)?.let { ambito.launch { it.chiudi() } }
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    @Synchronized
    private fun avvia() {
        val l = lavori.value.firstOrNull()
        if (l == null) {
            inCorso = null
            // Una pausa toccata alla fine di un lavoro non deve fermare il prossimo.
            pausa.value = false
            return
        }
        // ATOMIC: anche se annullato prima di partire, il blocco finally viene eseguito.
        inCorso = ambito.launch(start = CoroutineStart.ATOMIC) {
            var fatto: Esito? = null
            var ultimo = 0L
            val motore = Motore(l.richiesta, respiro = {
                    if (pausa.value) pausa.first { !it }
                    currentCoroutineContext().ensureActive()
                }, avanza = {
                    // Al massimo dieci aggiornamenti al secondo.
                    val ora = System.nanoTime()
                    if (ora - ultimo > 100_000_000 || it.nome != l.avanzamento.value.nome && it.fileTotali < 50) {
                        ultimo = ora
                        l.avanzamento.value = it
                    }
                })
            try {
                fatto = motore.esegui()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fatto = motore.finora.copy(errori = l.richiesta.percorsi.map { Errore(it, Motivo.ALTRO, l.richiesta.cartella) })
            } finally {
                // Annullata: gli errori non interessano più, ciò che è stato toccato sì.
                val esito = fatto ?: motore.finora.copy(errori = emptyList())
                // La galleria di Android va avvisata di file comparsi e spariti.
                val daGalleria = esito.toccati.filterNot { diTelegram(it) || it.startsWith(contesto.cacheDir.path) }
                if (daGalleria.isNotEmpty()) {
                    MediaScannerConnection.scanFile(contesto, daGalleria.toTypedArray(), null, null)
                }
                val f = Finito(l.richiesta, esito, annullata = fatto == null)
                l.riuscito = fatto?.errori?.isEmpty() == true
                // Prima dell'esito: chi riprova registra di nuovo.
                (l.richiesta.origine as? FonteLink)?.chiudi()
                esiti.trySend(f)
                if (l.richiesta.origine is FonteCondivisa || l.richiesta.origine is FonteLink) runCatching { avvisaSalvato(contesto, f) }
                lavori.update { it - l }
                avvia()
            }
        }
    }
}
