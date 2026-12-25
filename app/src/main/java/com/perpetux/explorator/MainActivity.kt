package com.perpetux.explorator

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.perpetux.explorator.ui.Benvenuto
import com.perpetux.explorator.ui.Schermata
import com.perpetux.explorator.ui.TemaExplorator

class MainActivity : ComponentActivity() {
    private val m: Modello by viewModels()
    private var permesso by mutableStateOf(false)
    private val chiedi = registerForActivityResult(ActivityResultContracts.RequestPermission()) { si ->
        // Rifiutato per sempre: Android non lo chiede più, restano le impostazioni.
        if (!si && !shouldShowRequestPermissionRationale(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        controlla()
    }
    private val notifiche = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private var controllato = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val scuro = when (m.tema) {
                Tema.SISTEMA -> isSystemInDarkTheme()
                Tema.CHIARO -> false
                Tema.SCURO -> true
            }
            LaunchedEffect(scuro) {
                val s = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { scuro }
                enableEdgeToEdge(s, s)
            }
            TemaExplorator(scuro) {
                if (permesso) Schermata(m, ::chiediNotifiche) else Benvenuto(::chiediFile)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        controlla()
    }

    private fun controlla() {
        val prima = permesso
        permesso = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        if (permesso) m.avvia(appenaConcesso = controllato && !prima)
        controllato = true
    }

    private fun chiediFile() {
        if (Build.VERSION.SDK_INT < 30) {
            chiedi.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }

    /** Alla prima operazione: serve solo per vedere l'avanzamento nella tendina. */
    private fun chiediNotifiche() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && m.primaVoltaNotifiche()
        ) notifiche.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
