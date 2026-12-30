package com.perpetux.explorator

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Una build su GitHub più nuova di quella installata. */
data class Nuova(val versione: String, val build: Int, val indirizzo: String, val dimensione: Long)

/** L'APK lo verifica Android: con una firma diversa non si installa. */
object Aggiornamento {
    private const val REPO = "perpetux/Explorator"

    private fun apri(u: String) = (URL(u).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "Explorator")
        if (responseCode != 200) throw IOException("$responseCode")
    }

    /**
     * Le build di main stanno in "ultima", quelle dei rami di prova in "prova". Chi ha installato una build di prova
     * continua a riceverle anche dopo essere passato a una di main: vince la più nuova delle due.
     */
    suspend fun cerca(c: Context): Nuova? {
        val memoria = c.getSharedPreferences("aggiornamento", Context.MODE_PRIVATE)
        if (BuildConfig.DI_PROVA) memoria.edit().putBoolean("prova", true).apply()
        val ultima = runCatching { leggi("ultima") }
        currentCoroutineContext().ensureActive()
        if (!memoria.getBoolean("prova", false)) return ultima.getOrThrow()
        val prova = runCatching { leggi("prova") }
        currentCoroutineContext().ensureActive()
        if (ultima.isFailure && prova.isFailure) ultima.getOrThrow()
        return piuNuova(ultima.getOrNull(), prova.getOrNull())
    }

    internal fun piuNuova(a: Nuova?, b: Nuova?) = listOfNotNull(a, b).maxByOrNull { it.build }

    private suspend fun leggi(quale: String): Nuova? = withContext(Dispatchers.IO) {
        val r = JSONObject(apri("https://api.github.com/repos/$REPO/releases/tags/$quale").inputStream.bufferedReader().use { it.readText() })
        val file = r.getJSONArray("assets")
        for (i in 0 until file.length()) {
            val f = file.getJSONObject(i)
            val (versione, build) = Regex("explorator-([0-9.]+)-(\\d+)\\.apk").matchEntire(f.getString("name"))?.destructured ?: continue
            val indirizzo = f.getString("browser_download_url")
            if (build.toInt() > BuildConfig.VERSION_CODE && indirizzo.startsWith("https://github.com/$REPO/")) {
                return@withContext Nuova(versione, build.toInt(), indirizzo, f.getLong("size"))
            }
        }
        null
    }

    suspend fun scarica(c: Context, n: Nuova, avanza: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val f = File(File(c.cacheDir, "aggiornamento").apply { deleteRecursively(); mkdirs() }, "explorator.apk")
        var fatti = 0L
        apri(n.indirizzo).inputStream.use { da ->
            f.outputStream().use { a ->
                val pezzo = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val l = da.read(pezzo)
                    if (l < 0) break
                    a.write(pezzo, 0, l)
                    fatti += l
                    avanza(fatti.toFloat() / n.dimensione)
                }
            }
        }
        if (fatti != n.dimensione) throw IOException()
        // Solo Explorator, e proprio quella build: con lo stesso pacchetto Android controlla poi la firma.
        val i = c.packageManager.getPackageArchiveInfo(f.path, 0)
        if (i?.packageName != c.packageName || PackageInfoCompat.getLongVersionCode(i) != n.build.toLong()) {
            f.delete()
            throw IOException()
        }
        f
    }

    fun installa(c: Context, f: File) = c.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(FileProvider.getUriForFile(c, "${BuildConfig.APPLICATION_ID}.file", f), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
