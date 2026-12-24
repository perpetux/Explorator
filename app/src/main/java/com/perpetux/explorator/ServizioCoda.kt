package com.perpetux.explorator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.perpetux.explorator.nucleo.frazione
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

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CANALE, getString(R.string.trasferimenti), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        ServiceCompat.startForeground(this, 1, notifica(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        giro?.cancel()
        giro = ambito.launch {
            val coda = (application as App).coda
            while (coda.lavori.value.isNotEmpty()) {
                getSystemService(NotificationManager::class.java).notify(1, notifica())
                delay(1000)
            }
            ServiceCompat.stopForeground(this@ServizioCoda, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(id)
        }
        return START_NOT_STICKY
    }

    // Android 15: dopo sei ore al giorno il servizio deve fermarsi.
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    override fun onDestroy() {
        ambito.cancel()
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

    private companion object { const val CANALE = "coda" }
}
