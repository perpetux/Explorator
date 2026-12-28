package com.perpetux.explorator.telegram

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.perpetux.explorator.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class ErroreTelegram(val codice: Int, messaggio: String) : IOException(messaggio) {
    /** Secondi da aspettare quando Telegram chiede di rallentare. */
    val attesa: Int? get() = if (codice == 429) Regex("\\d+").findAll(message.orEmpty()).lastOrNull()?.value?.toIntOrNull() else null
}

enum class Accesso { SPENTO, AVVIO, NUMERO, CODICE, PASSWORD, ALTRO, PRONTO, CHIUDE }

fun richiesta(tipo: String, vararg campi: Pair<String, Any?>) = JSONObject().put("@type", tipo).apply {
    for ((k, v) in campi) put(k, v ?: JSONObject.NULL)
}

/**
 * Telegram con l'account dell'utente. TDLib si accende solo quando serve e si spegne quando l'app resta in secondo piano.
 * Le funzioni che chiedono qualcosa aspettano la risposta: non vanno chiamate dal filo principale.
 */
class Telegram(private val contesto: Context, private val filo: Filo?) {
    private class Attesa { val fatto = CountDownLatch(1); @Volatile var risposta: JSONObject? = null }

    private val pref = contesto.getSharedPreferences("telegram", Context.MODE_PRIVATE)
    private val attese = ConcurrentHashMap<String, Attesa>()
    private val conta = AtomicLong()
    private val file = ConcurrentHashMap<Int, JSONObject>()
    private val seguiti = ConcurrentHashMap<Int, Int>()
    private var lettore: Thread? = null
    @Volatile private var client = 0
    @Volatile private var uscito = false

    val disponibile get() = filo != null
    val accesso = MutableStateFlow(Accesso.SPENTO)
    /** Vero se l'utente ha fatto l'accesso, anche con TDLib spenta. */
    val collegato = MutableStateFlow(filo != null && pref.getBoolean("collegato", false))
    var suUscita: () -> Unit = {}

    @Synchronized
    fun avvia() {
        val f = filo ?: throw ErroreTelegram(0, "")
        if (client != 0) return
        uscito = false
        accesso.value = Accesso.AVVIO
        client = f.nuovo()
        if (lettore == null) lettore = Thread({ ascolta(f) }, "telegram").apply { isDaemon = true; start() }
        f.manda(client, richiesta("getOption", "name" to "version").toString())
    }

    private fun ascolta(f: Filo) {
        while (true) {
            val r = f.ricevi(10.0)
            if (r == null) {
                synchronized(this) { if (client == 0) { lettore = null; return } }
                continue
            }
            // All'avvio arrivano migliaia di aggiornamenti: si leggono solo quelli che servono.
            if ("\"@extra\"" !in r && !r.startsWith("{\"@type\":\"updateAuthorizationState\"") && !r.startsWith("{\"@type\":\"updateFile\"")) continue
            try { gestisci(JSONObject(r)) } catch (_: Exception) { }
        }
    }

    private fun gestisci(o: JSONObject) {
        val extra = o.optString("@extra")
        if (extra.isNotEmpty()) {
            attese.remove(extra)?.let { it.risposta = o; it.fatto.countDown() }
            return
        }
        if (o.optInt("@client_id", client) != client) return
        when (o.optString("@type")) {
            "updateFile" -> o.getJSONObject("file").let { if (seguiti.containsKey(it.getInt("id"))) file[it.getInt("id")] = it }
            "updateAuthorizationState" -> stato(o.getJSONObject("authorization_state").getString("@type"))
        }
    }

    private fun stato(s: String) {
        when (s) {
            "authorizationStateWaitTdlibParameters" -> { manda(parametri()); return }
            "authorizationStateLoggingOut" -> { uscito = true; accesso.value = Accesso.CHIUDE }
            "authorizationStateClosing" -> accesso.value = Accesso.CHIUDE
            "authorizationStateClosed" -> {
                synchronized(this) { client = 0; accesso.value = Accesso.SPENTO }
                attese.values.forEach { it.fatto.countDown() }
                attese.clear()
                if (uscito) { suUscita(); segnaCollegato(false) }
            }
            "authorizationStateReady" -> {
                // Le miniature non devono crescere senza limite.
                manda(opzione("storage_max_files_size", 150L * 1024 * 1024))
                manda(opzione("storage_max_time_from_last_access", 7L * 86_400))
                manda(richiesta("setOption", "name" to "use_storage_optimizer", "value" to richiesta("optionValueBoolean", "value" to true)))
                segnaCollegato(true)
                accesso.value = Accesso.PRONTO
            }
            "authorizationStateWaitPhoneNumber" -> { segnaCollegato(false); accesso.value = Accesso.NUMERO }
            "authorizationStateWaitCode" -> accesso.value = Accesso.CODICE
            "authorizationStateWaitPassword" -> accesso.value = Accesso.PASSWORD
            else -> accesso.value = Accesso.ALTRO
        }
    }

    private fun opzione(nome: String, valore: Long) =
        richiesta("setOption", "name" to nome, "value" to richiesta("optionValueInteger", "value" to valore.toString()))

    private fun segnaCollegato(si: Boolean) {
        collegato.value = si
        pref.edit().putBoolean("collegato", si).apply()
    }

    private fun parametri() = richiesta(
        "setTdlibParameters",
        "use_test_dc" to false,
        "database_directory" to File(cartella, "dati").path,
        "files_directory" to File(cartella, "file").path,
        "database_encryption_key" to chiaveDati(),
        "use_file_database" to true, "use_chat_info_database" to true, "use_message_database" to true, "use_secret_chats" to false,
        "api_id" to filo!!.id, "api_hash" to filo.chiave,
        "system_language_code" to Locale.getDefault().language,
        "device_model" to "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        "system_version" to "Android ${Build.VERSION.RELEASE}",
        "application_version" to "Explorator ${BuildConfig.VERSION_NAME}",
    )

    private val cartella get() = File(contesto.noBackupFilesDir, "telegram")

    private fun chiaveDati() = Cassaforte(pref).chiave(persa = { cartella.deleteRecursively() })

    fun manda(q: JSONObject) { val c = client; if (c != 0) filo?.manda(c, q.toString()) }

    /** Risposta di TDLib. Se Telegram chiede di aspettare poco si aspetta, altrimenti lo decide chi ha chiesto. */
    fun chiedi(q: JSONObject, secondi: Long = 60): JSONObject {
        var volte = 0
        while (true) {
            try { return una(q, secondi) } catch (e: ErroreTelegram) {
                val s = e.attesa
                if (s == null || s > 60 || ++volte > 3) throw e
                Thread.sleep(s * 1000L + 500)
            }
        }
    }

    private fun una(q: JSONObject, secondi: Long): JSONObject {
        val extra = "e${conta.incrementAndGet()}"
        val a = Attesa()
        attese[extra] = a
        try {
            val c = client
            if (c == 0) throw ErroreTelegram(0, "spento")
            filo!!.manda(c, q.put("@extra", extra).toString())
            if (!a.fatto.await(secondi, TimeUnit.SECONDS)) throw ErroreTelegram(0, "nessuna risposta")
        } finally { attese.remove(extra) }
        val r = a.risposta ?: throw ErroreTelegram(0, "chiuso")
        if (r.optString("@type") == "error") throw ErroreTelegram(r.optInt("code"), r.optString("message"))
        return r
    }

    /** Accende TDLib se è spenta e aspetta che la sessione sia pronta. */
    fun aspettaPronto(secondi: Long = 25) {
        val fine = System.nanoTime() + secondi * 1_000_000_000
        while (true) {
            avvia()
            when (accesso.value) {
                Accesso.PRONTO -> return
                Accesso.NUMERO, Accesso.CODICE, Accesso.PASSWORD, Accesso.ALTRO -> throw ErroreTelegram(401, "accesso non fatto")
                else -> Unit
            }
            if (System.nanoTime() > fine) throw ErroreTelegram(0, "avvio lento")
            Thread.sleep(50)
        }
    }

    // Accesso
    fun numero(n: String) { chiedi(richiesta("setAuthenticationPhoneNumber", "phone_number" to n, "settings" to null)) }
    fun codice(c: String) { chiedi(richiesta("checkAuthenticationCode", "code" to c)) }
    fun password(p: String) { chiedi(richiesta("checkAuthenticationPassword", "password" to p)) }
    fun esci() { aspettaPronto(); chiedi(richiesta("logOut")) }
    /** Chiude un accesso lasciato a metà; al prossimo si ricomincia dal numero. */
    fun lasciaAccesso() { if (accesso.value in listOf(Accesso.CODICE, Accesso.PASSWORD, Accesso.ALTRO)) manda(richiesta("logOut")) else spegni() }

    private fun spegni() = manda(richiesta("close"))

    // In secondo piano TDLib terrebbe aperta la connessione: dopo un minuto si spegne, a meno che stia servendo.
    private val orologio = Handler(Looper.getMainLooper())
    fun inSecondoPiano(occupato: () -> Boolean) {
        orologio.removeCallbacksAndMessages(null)
        orologio.postDelayed({ if (occupato()) inSecondoPiano(occupato) else if (accesso.value == Accesso.PRONTO) spegni() }, 60_000)
    }
    fun inPrimoPiano() = orologio.removeCallbacksAndMessages(null)

    // File
    /** Da qui in poi [statoFile] conosce l'andamento del file [id]; finito, chiamare [lascia]. */
    @Synchronized
    fun segui(f: JSONObject) { val id = f.getInt("id"); seguiti[id] = (seguiti[id] ?: 0) + 1; file[id] = f }
    @Synchronized
    fun lascia(id: Int) {
        val n = (seguiti[id] ?: 1) - 1
        if (n > 0) seguiti[id] = n else { seguiti.remove(id); file.remove(id) }
    }
    fun statoFile(id: Int): JSONObject? = file[id]
    fun altriSeguono(id: Int) = (seguiti[id] ?: 0) > 1

    fun messaggio(chat: Long, id: Long): JSONObject = chiedi(richiesta("getMessage", "chat_id" to chat, "message_id" to id), 30)
}

fun JSONArray.oggetti(): List<JSONObject> = List(length()) { getJSONObject(it) }
