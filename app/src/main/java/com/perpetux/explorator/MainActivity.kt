package com.perpetux.explorator

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.perpetux.explorator.ui.Benvenuto
import com.perpetux.explorator.ui.Guida
import com.perpetux.explorator.ui.Schermata

class MainActivity : AttivitaFile() {
    private val m: Modello by viewModels()
    private val notifiche = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) cartella(intent)
        mostra({ m.tema }) { if (m.guida) Guida(m::finisciGuida) else if (permesso) Schermata(m, ::chiediNotifiche) else Benvenuto(::chiediFile) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        cartella(intent)
    }

    override fun pronta(appenaConcesso: Boolean) = m.avvia(appenaConcesso)

    override fun onStart() {
        super.onStart()
        (application as App).telegram.telegram.inPrimoPiano()
        m.aggiornatore.apertura()
    }

    override fun onStop() {
        super.onStop()
        val app = application as App
        app.telegram.telegram.inSecondoPiano { app.coda.lavori.value.isNotEmpty() }
    }

    private fun cartella(i: Intent) { i.getStringExtra(CARTELLA)?.let(m::mostra) }

    /** Alla prima operazione: serve solo per vedere l'avanzamento nella tendina. */
    private fun chiediNotifiche() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && m.primaVoltaNotifiche()
        ) notifiche.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object { const val CARTELLA = "cartella" }
}
