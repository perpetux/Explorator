package com.perpetux.explorator

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

/** Cerca da solo all'apertura e al ritorno dopo mezz'ora; scarica solo quando lo chiede l'utente. */
class Aggiornatore(private val contesto: Context, private val ambito: CoroutineScope) {
    enum class Esito { AGGIORNATA, ERRORE }

    var nuova by mutableStateOf<Nuova?>(null)
        private set
    var cerca by mutableStateOf(false)
        private set
    /** Da 0 a 1 mentre scarica. */
    var avanza by mutableStateOf<Float?>(null)
        private set
    var pronto by mutableStateOf<File?>(null)
        private set
    var esito by mutableStateOf<Esito?>(null)
        private set
    /** L'avviso chiuso non torna finché l'app resta aperta, salvo una build ancora più nuova. */
    private var chiusa by mutableStateOf(0)
    private var ultimo = 0L

    val visibile get() = nuova.let { it != null && it.build != chiusa }

    fun chiudi() { chiusa = nuova?.build ?: 0 }

    /** Senza rete non dice niente. */
    fun apertura() {
        val ora = SystemClock.elapsedRealtime()
        if (ultimo != 0L && ora - ultimo < MEZZORA) return
        ultimo = ora
        controlla(false)
    }

    fun controlla(chiesto: Boolean = true) {
        if (cerca || avanza != null) return
        cerca = true
        if (chiesto) esito = null
        ambito.launch {
            try {
                val n = Aggiornamento.cerca(contesto)
                if (n != nuova) { nuova = n; pronto = null }
                esito = if (chiesto && n == null) Esito.AGGIORNATA else null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (chiesto) esito = Esito.ERRORE
            } finally {
                cerca = false
            }
        }
    }

    fun aggiorna() {
        val n = nuova ?: return
        if (avanza != null) return
        esito = null
        ambito.launch {
            try {
                val f = pronto?.takeIf { it.exists() } ?: run {
                    avanza = 0f
                    Aggiornamento.scarica(contesto, n) { avanza = it.coerceIn(0f, 1f) }
                }
                pronto = f
                avanza = null
                Aggiornamento.installa(contesto, f)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                esito = Esito.ERRORE
            } finally {
                avanza = null
            }
        }
    }

    private companion object { const val MEZZORA = 30 * 60_000L }
}
