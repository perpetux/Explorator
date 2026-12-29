package com.perpetux.explorator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.perpetux.explorator.link.FonteLink
import com.perpetux.explorator.nucleo.frazione
import com.perpetux.explorator.salva.FonteCondivisa
import com.perpetux.explorator.salva.avvisaInterrotto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Tiene viva l'app e mostra l'avanzamento finché la coda ha lavoro. */
class ServizioCoda : Service() {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var giro: Job? = null
    private val sveglia by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "explorator:coda").apply { setReferenceCounted(false) }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        canale(this)
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        try {
            ServiceCompat.startForeground(this, 1, notifica(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (_: Exception) {
            // Tempo giornaliero finito e app in background: il lavoro prosegue finché Android lo permette.
            stopSelf()
            return START_NOT_STICKY
        }
        // Android ha chiuso l'app a metà e riconsegna la richiesta: i file di altre app però sono persi.
        val lavori = (application as App).coda.lavori.value
        if (flags and START_FLAG_REDELIVERY != 0 && lavori.none { it.richiesta.origine is FonteCondivisa }) avvisaInterrotto(this)
        giro?.cancel()
        giro = ambito.launch {
            val coda = (application as App).coda
            while (coda.lavori.value.isNotEmpty()) {
                getSystemService(NotificationManager::class.java).notify(1, notifica())
                // A schermo spento il processore si fermerebbe; in pausa può farlo.
                if (coda.pausa.value) sveglia.release() else sveglia.acquire(10_000)
                delay(1000)
            }
            ServiceCompat.stopForeground(this@ServizioCoda, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(id)
        }
        // Con START_NOT_STICKY i permessi sui file di altre app finirebbero subito.
        // Gli scaricamenti si riprendono da soli quando l'app riparte: conviene che Android la riapra.
        return if (i?.clipData != null) START_REDELIVER_INTENT else if (lavori.any { it.richiesta.origine is FonteLink }) START_STICKY else START_NOT_STICKY
    }

    // Android 15: dopo sei ore al giorno il servizio deve fermarsi. La coda resta in pausa, si riprende dall'app.
    override fun onTimeout(startId: Int, fgsType: Int) {
        (application as App).coda.pausa.value = true
        stopSelf()
    }

    override fun onDestroy() {
        ambito.cancel()
        sveglia.release()
        super.onDestroy()
    }

    private fun notifica(): Notification {
        val l = (application as App).coda.lavori.value.firstOrNull()
        val a = l?.avanzamento?.value
        val apri = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CANALE)
            .setSmallIcon(R.drawable.notifica)
            .setContentTitle(a?.nome?.ifEmpty { null } ?: getString(R.string.trasferimenti))
            .setProgress(1000, a?.let { (it.frazione() * 1000).toInt() } ?: 0, a == null || a.fileTotali == 0)
            .setContentIntent(apri)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        const val CANALE = "coda"
        fun canale(c: Context) = c.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CANALE, c.getString(R.string.trasferimenti), NotificationManager.IMPORTANCE_LOW),
        )
    }
}
