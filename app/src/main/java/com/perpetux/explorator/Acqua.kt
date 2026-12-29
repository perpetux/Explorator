package com.perpetux.explorator

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Cosa succede ai file mentre l'acqua si muove. */
enum class Mano { TRASCINA, LASCIATI, VIA }

class Goccia(var x: Float, var y: Float, val vx: Float, var vy: Float, val raggio: Float)

/**
 * Il velo d'acqua nella barra in basso: segue i file trascinati, si raccoglie sotto la cartella che li riceve e si increspa quando cadono.
 * La superficie è una fila di molle legate alle vicine. Tutto in dp, con l'altezza dal fondo.
 */
class Acqua {
    class Velo {
        val h = FloatArray(PUNTI)
        val v = FloatArray(PUNTI)
    }

    val davanti = Velo()
    val dietro = Velo()
    val gocce = ArrayList<Goccia>()
    private var minimo = -2f
    private var xPrima = Float.NaN
    private var vicino = 0f
    private var preso = 0f

    /** Non c'è più niente da muovere. */
    var ferma = true
        private set

    /** Altezza da disegnare: non scende mai fino a scoprire il fondo. */
    fun altezza(velo: Velo, i: Int): Float {
        val d = velo.h[i] - minimo
        return minimo + (d + sqrt(d * d + 9)) / 2
    }

    /** [x] del dito, [sopra] quanto sta sopra la linguetta, [centro] della linguetta, [forza] della calamita. */
    fun passo(secondi: Float, larga: Float, mano: Mano, x: Float, sopra: Float, centro: Float, forza: Float, presa: Boolean) {
        val dt = secondi.coerceIn(0f, .05f)
        if (dt == 0f || ferma && mano == Mano.VIA) return
        val trascina = mano == Mano.TRASCINA
        val segue = 1 - exp(-dt * 13)
        vicino += ((if (trascina) forza else if (mano == Mano.LASCIATI) 1f else 0f) - vicino) * segue
        preso += ((if (trascina && presa || mano == Mano.LASCIATI) 1f else 0f) - preso) * segue
        val spinta = if (xPrima.isNaN() || !trascina) 0f else ((x - xPrima) / dt).coerceIn(-900f, 900f) * SPINTA
        xPrima = if (trascina) x else Float.NaN
        val livello = if (mano == Mano.VIA) 0f else if (trascina) ((183 - sopra) / 110).coerceIn(.75f, 1f) else 1f
        minimo += ((if (mano == Mano.VIA) -4f else 7f) - minimo) * (1 - exp(-dt * 8))
        // Il gonfiore sta sotto il dito finché la cartella non aggancia.
        val dito = x.coerceIn(20f, maxOf(20f, larga - 20))
        val fuoco = tra(tra(dito, centro, .25f + .4f * vicino), centro, preso)
        val largo = 150 - 20 * preso
        val passo = larga / (PUNTI - 1)
        fun meta(i: Int) = ((11 + vicino) + (6 + 14 * vicino + 3 * preso) * onda(i * passo - fuoco, largo)) * livello
        // Muovendosi la spinge davanti a sé.
        if (spinta != 0f) for (i in 0 until PUNTI) {
            val e = i * passo - x
            davanti.v[i] += spinta * sin((e / 70).coerceIn(-1f, 1f) * PI.toFloat()) * dt * livello
            dietro.v[i] += spinta * .7f * sin((e / 90).coerceIn(-1f, 1f) * PI.toFloat()) * dt * livello
        }
        molle(davanti, dt, 55f, 1700f, 3.6f) { meta(it) - if (livello > 0) 0 else 3 }
        molle(dietro, dt, 30f, 1360f, 2.9f) { meta(it) * 1.16f + if (livello > 0) 2 else -3 }
        val i = gocce.iterator()
        while (i.hasNext()) i.next().let { g ->
            g.vy += 720 * dt
            g.x += g.vx * dt
            g.y -= g.vy * dt
            if (g.y < 0) i.remove()
        }
        ferma = mano == Mano.VIA && gocce.isEmpty() && minimo < -3 && (0 until PUNTI).all { altezza(davanti, it) < .1f && altezza(dietro, it) < .1f }
        if (ferma) svuota()
    }

    /** I file sono caduti nell'acqua a [centro]. */
    fun tuffo(centro: Float, larga: Float) {
        for (i in 0 until PUNTI) {
            val e = onda(i * larga / (PUNTI - 1) - centro, 46f)
            davanti.v[i] -= 190 * e
            dietro.v[i] -= 114 * e
        }
        for (q in -1..1) gocce += Goccia(centro + q * 15, 24f, q * 42f, if (q == 0) -110f else -85f, if (q == 0) 2.1f else 2.6f)
    }

    /** Con le animazioni di Android spente: un velo immobile, più alto dove i file sono agganciati. */
    fun immobile(larga: Float, centro: Float, presa: Boolean) {
        minimo = -2f
        for (i in 0 until PUNTI) {
            davanti.h[i] = 11 + if (presa) 23 * onda(i * larga / (PUNTI - 1) - centro, 130f) else 0f
            dietro.h[i] = davanti.h[i] + 3
        }
    }

    fun svuota() {
        for (v in listOf(davanti, dietro)) { v.h.fill(-2f); v.v.fill(0f) }
        gocce.clear()
        minimo = -2f
        vicino = 0f
        preso = 0f
        xPrima = Float.NaN
        ferma = true
    }

    private inline fun molle(o: Velo, dt: Float, molla: Float, vicine: Float, attrito: Float, meta: (Int) -> Float) {
        // Passi brevi: con uno lungo le molle esploderebbero.
        val n = ceil(dt * 180).toInt()
        val t = dt / n
        repeat(n) {
            for (i in 0 until PUNTI) {
                val a = o.h[maxOf(0, i - 1)] + o.h[minOf(PUNTI - 1, i + 1)] - 2 * o.h[i]
                o.v[i] += (molla * (meta(i) - o.h[i]) + vicine * a - attrito * o.v[i]) * t
            }
            for (i in 0 until PUNTI) o.h[i] += o.v[i] * t
        }
    }

    private fun tra(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun onda(d: Float, largo: Float) = (1 + cos(PI.toFloat() * minOf(1f, abs(d) / largo))) / 2

    companion object {
        const val PUNTI = 61
        private const val SPINTA = 6f
    }
}
