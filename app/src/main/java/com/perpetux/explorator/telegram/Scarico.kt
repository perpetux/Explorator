package com.perpetux.explorator.telegram

import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile

/**
 * File di Telegram letto mentre TDLib lo scarica. Una lettura interrotta riprende da dove era arrivata;
 * una completata toglie la copia di TDLib, che altrimenti occuperebbe il posto due volte.
 */
class Scarico(private val t: Telegram, file: JSONObject) : InputStream() {
    private val id = file.getInt("id")
    private val giaQui = file.optJSONObject("local")?.optBoolean("is_downloading_completed") == true
    private var aperto: RandomAccessFile? = null
    private var pos = 0L
    private var chiuso = false

    init {
        t.segui(file)
        try { chiediFile() } catch (e: Throwable) { t.lascia(id); throw e }
    }

    private fun chiediFile() {
        val f = t.chiedi(richiesta("downloadFile", "file_id" to id, "priority" to 16, "offset" to 0, "limit" to 0, "synchronous" to false), 30)
        t.segui(f)
        t.lascia(id)
    }

    override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 255 }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        var arrivati = -1L
        var fermoDa = System.nanoTime()
        var richiesto = fermoDa
        while (true) {
            val f = t.statoFile(id) ?: throw IOException("file chiuso")
            val qui = f.getJSONObject("local")
            val finito = qui.optBoolean("is_downloading_completed")
            val pronti = if (finito) f.optLong("size") else if (qui.optLong("download_offset") == 0L) qui.optLong("downloaded_prefix_size") else 0
            if (finito && pos >= pronti) return -1
            if (pos < pronti) {
                try {
                    val r = aperto ?: RandomAccessFile(qui.getString("path"), "r").also { aperto = it }
                    r.seek(pos)
                    val n = r.read(b, off, minOf(len.toLong(), pronti - pos).toInt())
                    if (n > 0) { pos += n; return n }
                } catch (_: IOException) { }
                // Alla fine del download TDLib sposta il file: si riapre dal posto nuovo.
                runCatching { aperto?.close() }
                aperto = null
            }
            val ora = System.nanoTime()
            if (pronti != arrivati) { arrivati = pronti; fermoDa = ora }
            if (ora - fermoDa > 90_000_000_000) throw IOException("Telegram fermo")
            // Rete caduta o TDLib riaccesa: si richiede, riparte da dove era.
            if (ora - richiesto > 15_000_000_000 && !qui.optBoolean("is_downloading_active")) { chiediFile(); richiesto = System.nanoTime() }
            Thread.sleep(60)
        }
    }

    override fun close() {
        if (chiuso) return
        chiuso = true
        runCatching { aperto?.close() }
        val f = t.statoFile(id)
        val altri = t.altriSeguono(id)
        t.lascia(id)
        if (altri || giaQui || f == null) return
        val finito = f.getJSONObject("local").optBoolean("is_downloading_completed")
        t.manda(if (finito) richiesta("deleteFile", "file_id" to id) else richiesta("cancelDownloadFile", "file_id" to id, "only_if_pending" to false))
    }
}
