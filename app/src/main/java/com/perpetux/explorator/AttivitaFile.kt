package com.perpetux.explorator

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.perpetux.explorator.ui.GiornoNotte
import com.perpetux.explorator.ui.TemaExplorator

/** Schermata che ha bisogno dell'accesso ai file: lo controlla ogni volta che torna in primo piano. */
abstract class AttivitaFile : ComponentActivity() {
    protected var permesso by mutableStateOf(false)
        private set
    private var controllato = false
    private var tocco = Offset.Zero
    private val chiedi = registerForActivityResult(ActivityResultContracts.RequestPermission()) { si ->
        // Rifiutato per sempre: Android non lo chiede più, restano le impostazioni.
        if (!si && !shouldShowRequestPermissionRationale(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        controlla()
    }

    /** L'accesso ai file c'è; [appenaConcesso] se è arrivato con questa schermata aperta. */
    abstract fun pronta(appenaConcesso: Boolean)

    override fun onResume() {
        super.onResume()
        controlla()
    }

    private fun controlla() {
        val prima = permesso
        permesso = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        if (permesso) pronta(controllato && !prima)
        controllato = true
    }

    protected fun chiediFile() {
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

    /** Il cambio di tema parte da qui. */
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        tocco = Offset(e.x, e.y)
        return super.dispatchTouchEvent(e)
    }

    protected fun mostra(tema: () -> Tema, contenuto: @Composable () -> Unit) = setContent {
        val scuro = when (tema()) {
            Tema.SISTEMA -> isSystemInDarkTheme()
            Tema.CHIARO -> false
            Tema.SCURO -> true
        }
        GiornoNotte(scuro, { tocco }) { ora ->
            LaunchedEffect(ora) {
                val s = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { ora }
                enableEdgeToEdge(s, s)
            }
            TemaExplorator(ora, contenuto)
        }
    }
}
