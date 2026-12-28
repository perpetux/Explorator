package com.perpetux.explorator.salva

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.perpetux.explorator.memoriaInterna
import com.perpetux.explorator.Finito
import com.perpetux.explorator.MainActivity
import com.perpetux.explorator.R
import com.perpetux.explorator.ServizioCoda
import com.perpetux.explorator.nucleo.Conflitto
import java.io.File

/** Il foglio è già chiuso quando la copia finisce: l'esito si dice con un messaggio breve e una notifica. */
fun avvisaSalvato(c: Context, f: Finito) {
    val r = f.richiesta
    // Annullato da chi lo ha avviato, o saltato perché c'era già: niente da dire.
    if (f.annullata || f.esito.errori.isEmpty() && f.esito.toccati.isEmpty() && r.conflitto == Conflitto.SALTA) return
    val n = f.esito.errori.size
    val testo = if (n > 0) c.resources.getQuantityString(R.plurals.falliti, n, n) else c.getString(R.string.salvato_in, nome(c, r.cartella))
    Handler(Looper.getMainLooper()).post { Toast.makeText(c, testo, Toast.LENGTH_SHORT).show() }
    avviso(c, testo, if (n > 0) null else r.percorsi.joinToString(", "), r.cartella)
}

private fun nome(c: Context, cartella: String) =
    if (cartella == memoriaInterna.path) c.getString(R.string.telefono) else File(cartella).name

fun avvisaInterrotto(c: Context) = avviso(c, c.getString(R.string.salvataggio_interrotto), null, null)

private fun avviso(c: Context, titolo: String, sotto: String?, cartella: String?) {
    ServizioCoda.canale(c)
    val i = Intent(c, MainActivity::class.java).putExtra(MainActivity.CARTELLA, cartella)
    val apri = PendingIntent.getActivity(c, cartella.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    c.getSystemService(NotificationManager::class.java).notify(
        2, NotificationCompat.Builder(c, ServizioCoda.CANALE).setSmallIcon(R.drawable.notifica).setContentTitle(titolo).setContentText(sotto)
            .setContentIntent(apri).setAutoCancel(true).build(),
    )
}
