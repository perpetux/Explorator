package com.perpetux.explorator.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlinx.coroutines.suspendCancellableCoroutine

/** Il tema nuovo si allarga in un cerchio dal punto toccato, sopra una foto della schermata di prima. */
@Composable
fun GiornoNotte(scuro: Boolean, tocco: () -> Offset, contenuto: @Composable (Boolean) -> Unit) {
    val finestra = LocalActivity.current?.window
    var mostrato by remember { mutableStateOf(scuro) }
    var prima by remember { mutableStateOf<ImageBitmap?>(null) }
    val quanto = remember { Animatable(0f) }
    LaunchedEffect(scuro) {
        if (scuro == mostrato) return@LaunchedEffect
        val ferme = coroutineContext[MotionDurationScale]?.scaleFactor == 0f
        val foto = if (ferme || finestra == null) null else fotografa(finestra)
        quanto.snapTo(0f)
        prima = foto
        mostrato = scuro
        try { if (foto != null) quanto.animateTo(1f, tween(340, easing = FastOutSlowInEasing)) } finally { prima = null }
    }
    Box(propagateMinConstraints = true) {
        contenuto(mostrato)
        prima?.let { foto ->
            Canvas(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                val da = tocco()
                val lontano = hypot(maxOf(da.x, size.width - da.x), maxOf(da.y, size.height - da.y))
                drawImage(foto)
                drawCircle(Color.Black, lontano * quanto.value, da, blendMode = BlendMode.Clear)
            }
        }
    }
}

private suspend fun fotografa(f: Window): ImageBitmap? = suspendCancellableCoroutine { k ->
    val v = f.decorView
    try {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(f, b, { k.resume(if (it == PixelCopy.SUCCESS) b.asImageBitmap() else null) }, Handler(Looper.getMainLooper()))
    } catch (_: IllegalArgumentException) {
        // Finestra non ancora disegnata: il tema cambia e basta.
        k.resume(null)
    }
}
