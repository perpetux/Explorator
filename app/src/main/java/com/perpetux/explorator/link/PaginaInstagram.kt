package com.perpetux.explorator.link

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger

private const val ALFABETO = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
private val POST = Regex("instagram\\.com/(?:[^/]+/)?(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)

/** Codice e numero di un post di Instagram; nullo se il link è altro. Da UniDown (MIT). */
fun postInstagram(link: String): Pair<String, String>? {
    val c = POST.find(link)?.groupValues?.get(1)?.let { if (it.length > 28) it.dropLast(28) else it } ?: return null
    return c to c.fold(BigInteger.ZERO) { n, x -> n * BigInteger.valueOf(64) + BigInteger.valueOf(ALFABETO.indexOf(x).toLong()) }.toString()
}

/** Apre il post in una pagina nascosta, come un visitatore senza account, e ne ricava il contenuto. Da UniDown (MIT). */
@SuppressLint("SetJavaScriptEnabled")
suspend fun leggiInstagram(contesto: Context, link: String, script: String): String? {
    val (codice, numero) = postInstagram(link) ?: return null
    return withContext(Dispatchers.Main) {
        val w = WebView(contesto)
        try {
            val aperta = CompletableDeferred<Unit>()
            w.settings.javaScriptEnabled = true
            w.settings.domStorageEnabled = true
            w.settings.blockNetworkImage = true
            w.settings.allowFileAccess = false
            w.settings.allowContentAccess = false
            w.webViewClient = object : WebViewClient() {
                override fun onPageFinished(v: WebView, u: String) { aperta.complete(Unit) }
            }
            w.loadUrl("https://www.instagram.com/p/$codice/")
            withTimeoutOrNull(20_000) {
                aperta.await()
                w.evaluateJavascript(script.replace("__CODICE__", JSONObject.quote(codice)).replace("__MEDIA__", JSONObject.quote(numero)), null)
                var r: String? = null
                while (r == null) {
                    delay(350)
                    val x = CompletableDeferred<String?>()
                    w.evaluateJavascript("window.__fatto") { x.complete(it) }
                    r = x.await()?.takeIf { it != "null" }?.let { JSONArray("[$it]").optString(0) }?.ifEmpty { null }
                }
                r
            }
        } finally {
            w.stopLoading()
            w.destroy()
        }
    }
}
