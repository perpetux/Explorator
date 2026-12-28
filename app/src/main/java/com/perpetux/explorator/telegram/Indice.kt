package com.perpetux.explorator.telegram

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

enum class TipoChat { CANALE, GRUPPO, SALVATI }

data class Chat(val id: Long, val nome: String, val tipo: TipoChat, val forum: Boolean, val ordine: Int, val aperta: Long, val pubblico: Boolean = false)

/**
 * Fin dove si è letto di una chat per un tipo di file. [cima]: messaggio più recente già letto. [fondo]: da dove continuare
 * verso i più vecchi, 0 se sono finiti, -1 se non si è mai cominciato. [scarto]: totale di Telegram che non torna nemmeno rileggendo.
 */
data class Segno(val cima: Long = 0, val fondo: Long = -1, val scarto: Int = -1)

/** Elenco dei file delle chat già visto: si apre subito e senza rete, poi si leggono solo le novità. */
class Indice(c: Context) : SQLiteOpenHelper(c, "telegram-indice", null, 1) {
    override fun onConfigure(db: SQLiteDatabase) { db.enableWriteAheadLogging() }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE chat(id INTEGER PRIMARY KEY, nome TEXT NOT NULL, tipo INTEGER NOT NULL, forum INTEGER NOT NULL, ordine INTEGER NOT NULL, aperta INTEGER NOT NULL, pubblico INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE argomento(chat INTEGER, id INTEGER, nome TEXT NOT NULL, data INTEGER NOT NULL, PRIMARY KEY(chat, id))")
        db.execSQL("CREATE TABLE segno(chat INTEGER, filtro INTEGER, cima INTEGER NOT NULL, fondo INTEGER NOT NULL, scarto INTEGER NOT NULL, PRIMARY KEY(chat, filtro))")
        db.execSQL(
            "CREATE TABLE file(chat INTEGER, messaggio INTEGER, filtro INTEGER NOT NULL, argomento INTEGER NOT NULL, nome TEXT NOT NULL, " +
                "peso INTEGER NOT NULL, data INTEGER NOT NULL, salvabile INTEGER NOT NULL, PRIMARY KEY(chat, messaggio)) WITHOUT ROWID",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, da: Int, a: Int) = Unit

    private fun <T> righe(sql: String, vararg a: Any, leggi: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, a.map { it.toString() }.toTypedArray()).use { c -> buildList { while (c.moveToNext()) add(leggi(c)) } }

    private fun insieme(cosa: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try { cosa(db); db.setTransactionSuccessful() } finally { db.endTransaction() }
    }

    private fun chat(c: Cursor) = Chat(c.getLong(0), c.getString(1), TipoChat.entries[c.getInt(2)], c.getInt(3) == 1, c.getInt(4), c.getLong(5), c.getInt(6) == 1)
    fun chat(): List<Chat> = righe("SELECT id, nome, tipo, forum, ordine, aperta, pubblico FROM chat ORDER BY ordine", leggi = ::chat)
    fun chat(id: Long): Chat? = righe("SELECT id, nome, tipo, forum, ordine, aperta, pubblico FROM chat WHERE id=?", id, leggi = ::chat).firstOrNull()

    /** Sostituisce l'elenco delle chat; di quelle sparite si dimentica tutto. */
    fun salvaChat(nuove: List<Chat>) = insieme { db ->
        val prima = chat()
        for (x in prima.map { it.id } - nuove.mapTo(HashSet()) { it.id }) for (t in listOf("argomento", "segno", "file")) db.delete(t, "chat=?", arrayOf("$x"))
        db.delete("chat", null, null)
        val aperte = prima.associate { it.id to it.aperta }
        for (n in nuove) db.insertOrThrow("chat", null, ContentValues().apply {
            put("id", n.id); put("nome", n.nome); put("tipo", n.tipo.ordinal); put("forum", n.forum); put("ordine", n.ordine); put("aperta", aperte[n.id] ?: 0); put("pubblico", n.pubblico)
        })
    }

    fun segnaAperta(chat: Long) = writableDatabase.execSQL("UPDATE chat SET aperta=? WHERE id=?", arrayOf<Any>(System.currentTimeMillis(), chat))

    fun argomenti(chat: Long): List<Triple<Int, String, Long>> =
        righe("SELECT id, nome, data FROM argomento WHERE chat=?", chat) { Triple(it.getInt(0), it.getString(1), it.getLong(2)) }

    fun salvaArgomenti(chat: Long, nuovi: List<Triple<Int, String, Long>>) = insieme { db ->
        db.delete("argomento", "chat=?", arrayOf("$chat"))
        for ((id, nome, data) in nuovi) db.execSQL("INSERT OR REPLACE INTO argomento VALUES(?,?,?,?)", arrayOf<Any>(chat, id, nome, data))
    }

    fun segno(chat: Long, filtro: Int): Segno = righe("SELECT cima, fondo, scarto FROM segno WHERE chat=? AND filtro=?", chat, filtro) {
        Segno(it.getLong(0), it.getLong(1), it.getInt(2))
    }.firstOrNull() ?: Segno()

    /** Tutti i tipi di file della chat letti fino in fondo almeno una volta. */
    fun completa(chat: Long, filtri: Int) = righe("SELECT COUNT(*) FROM segno WHERE chat=? AND fondo=0", chat) { it.getInt(0) }[0] == filtri

    fun segna(chat: Long, filtro: Int, s: Segno) =
        writableDatabase.execSQL("INSERT OR REPLACE INTO segno VALUES(?,?,?,?,?)", arrayOf<Any>(chat, filtro, s.cima, s.fondo, s.scarto))

    private val campi = "messaggio, argomento, nome, peso, data, salvabile"
    private fun allegato(c: Cursor) = Allegato(c.getLong(0), c.getInt(1), c.getString(2), c.getLong(3), c.getLong(4), c.getInt(5) == 1)

    fun file(chat: Long, argomento: Int?): List<Allegato> =
        if (argomento == null) righe("SELECT $campi FROM file WHERE chat=? ORDER BY messaggio", chat, leggi = ::allegato)
        else righe("SELECT $campi FROM file WHERE chat=? AND argomento=? ORDER BY messaggio", chat, argomento, leggi = ::allegato)

    fun file(chat: Long, messaggio: Long): Allegato? = righe("SELECT $campi FROM file WHERE chat=? AND messaggio=?", chat, messaggio, leggi = ::allegato).firstOrNull()

    fun quanti(chat: Long, argomento: Int): Int = righe("SELECT COUNT(*) FROM file WHERE chat=? AND argomento=?", chat, argomento) { it.getInt(0) }[0]
    fun quantiFiltro(chat: Long, filtro: Int): Int = righe("SELECT COUNT(*) FROM file WHERE chat=? AND filtro=?", chat, filtro) { it.getInt(0) }[0]

    fun salvaFile(chat: Long, filtro: Int, nuovi: List<Allegato>) = insieme { db ->
        for (a in nuovi) db.execSQL(
            "INSERT OR REPLACE INTO file VALUES(?,?,?,?,?,?,?,?)",
            arrayOf<Any>(chat, a.messaggio, filtro, a.argomento, a.nome, a.peso, a.data, if (a.salvabile) 1 else 0),
        )
    }

    /** Toglie i file che nella chat non ci sono più. */
    fun tieni(chat: Long, filtro: Int, visti: Set<Long>) = insieme { db ->
        for (m in righe("SELECT messaggio FROM file WHERE chat=? AND filtro=?", chat, filtro) { it.getLong(0) }) {
            if (m !in visti) db.delete("file", "chat=? AND messaggio=?", arrayOf("$chat", "$m"))
        }
    }

    fun togli(chat: Long, messaggio: Long) { writableDatabase.delete("file", "chat=? AND messaggio=?", arrayOf("$chat", "$messaggio")) }

    fun svuota() = insieme { db -> for (t in listOf("chat", "argomento", "segno", "file")) db.delete(t, null, null) }
}
