package com.perpetux.explorator.chiamante

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log

/** Chiede dei file (extra: tipo, piu, pacchetto), li legge davvero e scrive nel registro numero, nome, tipo e byte. */
class Chiama : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        @Suppress("DEPRECATION")
        startActivityForResult(
            Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(intent.getStringExtra("tipo"))
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, intent.getBooleanExtra("piu", false)).setPackage(intent.getStringExtra("pacchetto")),
            1,
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val clip = data?.clipData
        val uri = if (clip != null) (0 until clip.itemCount).map { clip.getItemAt(it).uri } else listOfNotNull(data?.data)
        if (resultCode != RESULT_OK || uri.isEmpty()) Log.i("Chiamante", "niente")
        uri.forEachIndexed { i, u ->
            val riga = try {
                val nome = contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)!!.use { it.moveToFirst(); it.getString(0) }
                val byte = contentResolver.openInputStream(u)!!.use { it.readBytes().size }
                "$nome ${contentResolver.getType(u)} $byte"
            } catch (e: Exception) { "errore $e" }
            Log.i("Chiamante", "${i + 1} $riga")
        }
    }
}
