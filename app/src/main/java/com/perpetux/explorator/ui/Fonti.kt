package com.perpetux.explorator.ui

import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perpetux.explorator.Acqua
import com.perpetux.explorator.Fine
import com.perpetux.explorator.Luogo
import com.perpetux.explorator.Mano
import com.perpetux.explorator.Modello
import com.perpetux.explorator.Pannello
import com.perpetux.explorator.R
import com.perpetux.explorator.Trascinamento
import com.perpetux.explorator.Volo
import kotlin.math.ceil
import kotlin.math.round
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Tutte le fonti per gruppi: nel foglio e nella pagina di un pannello ancora vuoto. */
@Composable
fun ElencoFonti(m: Modello, p: Pannello, scelta: () -> Unit = {}) {
    val qui = p.cartella?.let { m.fonte(it)?.percorso }
    var preferito by remember { mutableStateOf<Luogo?>(null) }
    fun vai(l: Luogo) { m.vai(p, l.percorso, daFonti = true); scelta() }
    Column(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp)) {
        for (l in m.luoghi) if (l.volume) Volume(l, l.percorso == qui) { vai(l) }
        Tessere(m.luoghi.filter { !it.volume && !it.preferito }, qui, ::vai)
        val preferiti = m.luoghi.filter { it.preferito }
        if (preferiti.isNotEmpty()) {
            Titoletto(stringResource(R.string.preferiti))
            Tessere(preferiti, qui, ::vai) { preferito = it }
        }
        if (m.collegato) {
            Titoletto("Telegram")
            // Solo le ultime aperte: chi segue centinaia di canali li trova con la ricerca.
            Tessere(m.chatRecenti.take(6), qui, ::vai)
            RigaFonte(Icone.cerca, stringResource(R.string.tutte_chat), "${m.chat.size}") { scelta(); m.scegliChat = p }
        } else if (m.telegram.telegram.disponibile) RigaFonte(Icone.aereo, "Telegram", "") { scelta(); m.accesso = p }
        RigaFonte(Icone.cest, stringResource(R.string.cestino), if (m.cestinati.isEmpty()) "" else "${m.cestinati.size}") { scelta(); m.apriCestino() }
    }
    preferito?.let { FoglioPreferito(m, it) { preferito = null } }
}

@Composable
fun Volume(l: Luogo, qui: Boolean, vai: () -> Unit) {
    val c = LocalColori.current
    val contesto = LocalContext.current
    val tocco = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().cede(tocco, LARGA).clip(RoundedCornerShape(15.dp)).background(if (qui) c.barra else c.superficie)
            .clickable(tocco, LocalIndication.current, role = Role.Button, onClick = vai).semantics { selected = qui }.padding(16.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(l.icona, null, Modifier.size(26.dp), tint = c.segno)
        Column(Modifier.weight(1f)) {
            Text(l.nome, color = c.testo, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (l.totale > 0) {
                val usato = l.totale - l.libero
                Text(
                    stringResource(R.string.spazio, Formatter.formatShortFileSize(contesto, usato), Formatter.formatShortFileSize(contesto, l.totale)),
                    color = c.secondario, fontSize = 13.sp,
                )
                Progresso(usato.toFloat() / l.totale, Modifier.padding(top = 9.dp))
            }
        }
    }
}

@Composable
fun Tessere(luoghi: List<Luogo>, qui: String?, vai: (Luogo) -> Unit, tieni: ((Luogo) -> Unit)? = null) = BoxWithConstraints {
    val c = LocalColori.current
    val tocchi = remember { HashMap<String, MutableInteractionSource>() }
    val perRiga = (maxWidth / 104.dp).toInt().coerceIn(2, 6)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (riga in luoghi.chunked(perRiga)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (l in riga) Column(
                Modifier.weight(1f).height(74.dp).cede(tocchi.getOrPut(l.percorso) { MutableInteractionSource() }, MEDIA).clip(RoundedCornerShape(15.dp)).background(if (l.percorso == qui) c.barra else c.superficie)
                    .combinedClickable(tocchi.getValue(l.percorso), LocalIndication.current, role = Role.Button, onLongClick = tieni?.let { { it(l) } }) { vai(l) }.semantics { selected = l.percorso == qui }
                    .padding(horizontal = 8.dp),
                Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Icon(l.icona, null, Modifier.size(24.dp), tint = c.segno)
                Text(l.nome, color = c.testo, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
            repeat(perRiga - riga.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Titoletto(testo: String) = Text(testo, Modifier.padding(start = 4.dp, top = 8.dp), color = LocalColori.current.secondario, fontSize = 13.sp)

@Composable
private fun RigaFonte(icona: ImageVector, nome: String, valore: String, apri: () -> Unit) {
    val c = LocalColori.current
    val tocco = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().cede(tocco, LARGA).clip(RoundedCornerShape(15.dp)).background(c.superficie)
            .clickable(tocco, LocalIndication.current, role = Role.Button, onClick = apri).padding(horizontal = 16.dp, vertical = 14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(icona, null, Modifier.size(24.dp), tint = c.segno)
        Text(nome, Modifier.weight(1f), color = c.testo, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text(valore, color = c.secondario, fontSize = 15.sp)
    }
}

@Composable
fun FoglioFonti(m: Modello) {
    val p = m.scegliFonte ?: return
    Foglio({ m.scegliFonte = null }) {
        Column(Modifier.verticalScroll(rememberScrollState())) { ElencoFonti(m, p) { m.scegliFonte = null } }
    }
}

/** I due pannelli in basso. Toccare l'altro ci passa; toccare quello aperto ne cambia la fonte; trascinarci sopra porta lì i file. */
@Composable
fun BarraPannelli(m: Modello) {
    val c = LocalColori.current
    // Cambiando pannello la collina si abbassa dov'era mentre un'altra si alza sotto quello toccato.
    val cime = remember { m.pannelli.map { Animatable(if (m.attivo == it.numero) 1f else 0f) } }
    for ((i, cima) in cime.withIndex()) LaunchedEffect(m.attivo == i) {
        if (m.attivo != i) cima.animateTo(0f, spring(1f, 900f))
        else if (cima.value < 1f) { delay(70); cima.animateTo(1f, spring(.62f, 620f)) }
    }
    // Mentre si trascina la collina si abbassa: conta l'altro pannello.
    val alta = animateFloatAsState(if (m.inMano != null) .35f else 1f, tween(200))
    // Il posto in cui sale la collina; sotto la barra per incollare non deve vedersi l'elenco.
    Spacer(Modifier.fillMaxWidth().height(15.dp).then(if (m.appunti != null) Modifier.background(c.sfondo) else Modifier))
    Barra(
        // Il bordo della barra fa una collina sopra il pannello aperto.
        // La curva è un'immagine già pronta: disegnarla sfumata a ogni fotogramma blocca alcune schede grafiche.
        Modifier.drawWithCache {
            val largo = 75.dp.toPx()
            val y = 17.dp.toPx()
            val cima = y - 14.5.dp.toPx() * alta.value
            val bordo = Path().apply {
                moveTo(0f, y)
                cubicTo(largo * .52f, y, largo * .55f, cima, largo, cima)
                cubicTo(largo * 1.45f, cima, largo * 1.48f, y, largo * 2, y)
            }
            val collina = ImageBitmap(ceil(largo * 2).toInt(), ceil(19.dp.toPx()).toInt())
            Canvas(collina).apply {
                drawPath(Path().apply { addPath(bordo); lineTo(largo * 2, y + 1.5.dp.toPx()); lineTo(0f, y + 1.5.dp.toPx()); close() }, Paint().apply { color = c.sfondo })
                drawPath(bordo, Paint().apply {
                    style = PaintingStyle.Stroke
                    strokeWidth = 2.2.dp.toPx()
                    shader = LinearGradientShader(Offset.Zero, Offset(largo * 2, 0f), listOf(c.linea, c.accento, c.accento, c.linea), listOf(.12f, .38f, .62f, .88f))
                })
            }
            onDrawWithContent {
                drawContent()
                val passo = (size.width - 18.dp.toPx()) / 2
                for ((i, cima) in cime.withIndex()) if (cima.value > .01f) {
                    val x = 12.dp.toPx() + i * passo + (passo - 6.dp.toPx()) / 2
                    scale(1f, cima.value, Offset(0f, .5.dp.toPx())) { drawImage(collina, Offset(round(x - largo), round(.5.dp.toPx() - y))) }
                }
            }
        },
        velo(m),
    ) {
        Row(Modifier.weight(1f).padding(horizontal = 6.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(6.dp)) {
            for (p in m.pannelli) Linguetta(m, p, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** Il velo d'acqua sotto i nomi, mentre si trascina verso un pannello che può ricevere. Arriva fino al bordo dello schermo. */
@Composable
private fun velo(m: Modello): DrawScope.() -> Unit {
    val c = LocalColori.current
    val acqua = remember { Acqua() }
    val sagoma = remember { Path() }
    var giro by remember { mutableIntStateOf(0) }
    var larga by remember { mutableFloatStateOf(0f) }
    var spente by remember { mutableStateOf(false) }
    val densita = LocalDensity.current.density
    val sotto = WindowInsets.safeDrawing.getBottom(LocalDensity.current)
    fun riceve(t: Trascinamento) = m.pannelli[1 - t.da.numero].cartella?.let { !m.fonteDi(it).solaLettura } == true
    val inMano = m.inMano?.let(::riceve) == true
    // Un ciclo solo per tutto il gesto: l'acqua resta anche dopo che il mazzetto è sparito.
    LaunchedEffect(densita) {
        snapshotFlow { m.inMano?.let(::riceve) == true }.collect { prende ->
            spente = coroutineContext[MotionDurationScale]?.scaleFactor == 0f
            if (spente || !prende && acqua.ferma) return@collect
            var prima = 0L
            var caduti: Volo? = null
            var resta = 0f
            var posto = m.calamita
            do withFrameNanos { ora ->
                val dt = if (prima == 0L) 0f else (ora - prima) / 1e9f
                prima = ora
                posto = m.calamita ?: posto
                val t = m.trascinamento
                val volo = m.volo?.takeIf { it.fine != Fine.TORNA && it.dove?.chiave.toString().startsWith("linguetta") }
                if (volo != null && volo.fine == Fine.CADE && volo !== caduti) { caduti = volo; resta = TEMPO }
                val mano = if (t != null && riceve(t)) Mano.TRASCINA else if (volo != null || resta > 0) Mano.LASCIATI else Mano.VIA
                posto?.takeIf { larga > 0 }?.let {
                    val centro = it.center.x / densita
                    // Il mazzetto tocca l'acqua poco dopo che si è lasciato.
                    if (resta > TUFFO && resta - dt <= TUFFO) acqua.tuffo(centro, larga)
                    acqua.passo(dt, larga, mano, m.dito.x / densita, (it.top - m.dito.y) / densita, centro, m.tiro.forza, m.presa)
                }
                resta -= dt
                giro++
            } while (m.inMano?.let(::riceve) == true || resta > 0 || !acqua.ferma)
        }
    }
    return {
        giro
        larga = size.width / densita
        val posto = m.calamita
        if (spente && inMano) acqua.immobile(larga, (posto?.center?.x ?: 0f) / densita, m.presa)
        if (if (spente) inMano else !acqua.ferma) {
            // Con i tre tasti di Android l'acqua sta sopra di loro.
            val fondo = size.height + sotto
            val zero = size.height + minOf(sotto.toFloat(), 24.dp.toPx())
            val passo = size.width / (Acqua.PUNTI - 1)
            for (v in arrayOf(acqua.dietro, acqua.davanti)) {
                fun y(i: Int) = zero - acqua.altezza(v, i) * densita
                sagoma.rewind()
                sagoma.moveTo(0f, fondo)
                sagoma.lineTo(0f, y(0))
                for (i in 0 until Acqua.PUNTI - 1) sagoma.quadraticTo(i * passo, y(i), (i + .5f) * passo, (y(i) + y(i + 1)) / 2)
                sagoma.lineTo(size.width, y(Acqua.PUNTI - 1))
                sagoma.lineTo(size.width, fondo)
                sagoma.close()
                drawPath(sagoma, c.accento, if (v === acqua.dietro) .38f else 1f)
            }
            for (g in acqua.gocce) drawCircle(c.accento, g.raggio * densita, Offset(g.x * densita, zero - g.y * densita))
        }
    }
}

/** Quanto resta l'acqua dopo che i file sono caduti, e quando mancano [TUFFO] secondi alla fine si increspa. */
private const val TEMPO = 1.2f
private const val TUFFO = 1.02f

@Composable
private fun Linguetta(m: Modello, p: Pannello, mod: Modifier) {
    val c = LocalColori.current
    val cartella = p.cartella
    val aperta = m.attivo == p.numero
    val fonte = cartella?.let { m.fonte(it) }
    val inFonte = fonte != null && fonte.percorso == cartella
    // Mentre si trascina, l'altro pannello tira i file verso di sé.
    val chiama = cartella != null && m.inMano.let { it != null && it.da !== p } && !m.fonteDi(cartella).solaLettura
    val presa = chiama && m.presa
    val stretta by animateFloatAsState(if (presa) 1f else 0f, spring(.6f, Spring.StiffnessMedium))
    val colore by animateColorAsState(if (presa || aperta) c.testo else c.secondario, tween(200))
    // Nel pannello aperto il nome cresce e prende il posto dell'icona.
    val primo by animateFloatAsState(if (aperta) 1f else 0f, spring(.75f, Spring.StiffnessMediumLow))
    val colpo = remember { Animatable(0f) }
    val vita = rememberCoroutineScope()
    val cade = m.volo.let { it != null && it.fine == Fine.CADE && it.dove?.chiave == "linguetta${p.numero}" }
    LaunchedEffect(cade) {
        if (cade) vita.launch { delay(150); colpo.animateTo(1f, tween(80)); colpo.animateTo(0f, spring(.4f, Spring.StiffnessMedium)) }
    }
    val cambia = stringResource(R.string.cambia_fonte)
    val tocco = remember { MutableInteractionSource() }
    // Il nome si taglia una volta sola, nella misura del pannello aperto (la più stretta): tagliato
    // mentre cresce cambierebbe lettere a ogni fotogramma.
    var larga by remember { mutableIntStateOf(0) }
    val misura = rememberTextMeasurer()
    val stile = LocalTextStyle.current
    val densita = LocalDensity.current
    val nome = if (cartella == null) stringResource(R.string.sorgenti) else if (inFonte) fonte!!.nome else m.nome(cartella)
    val corto = remember(nome, larga, stile, densita) {
        val posto = larga - with(densita) { 49.dp.toPx() }
        val grande = stile.merge(TextStyle(fontSize = 17.5.sp, fontWeight = FontWeight.ExtraBold))
        if (larga == 0) nome else accorcia(nome) { misura.measure(it, grande, softWrap = false, maxLines = 1).size.width <= posto }
    }
    // La posizione si misura sul contenitore, che resta fermo.
    Box(mod.onSizeChanged { larga = it.width }.destinazione(m, "linguetta${p.numero}", cartella), propagateMinConstraints = true) {
        Row(
            Modifier.graphicsLayer {
                val tende = maxOf(if (chiama) m.tiro.forza else 0f, stretta)
                val verso = m.calamita?.let { m.dito - it.center } ?: Offset.Zero
                val massimo = 11.dp.toPx()
                translationX = (verso.x * .12f).coerceIn(-massimo, massimo) * tende
                translationY = -3.dp.toPx() * stretta + (verso.y * .12f).coerceIn(-massimo, massimo) * tende
                scaleX = 1 + .05f * stretta + .06f * colpo.value
                scaleY = scaleX
            }.cede(tocco, MEDIA).heightIn(min = 54.dp).clip(CircleShape)
                // Non Role.Tab: a una scheda già scelta il lettore di schermo toglie il tocco, che qui cambia la fonte.
                .selectable(aperta, tocco, null, role = Role.Button) { if (!aperta) m.attivo = p.numero else if (cartella != null) m.scegliFonte = p }
                .padding(horizontal = 12.dp),
            Arrangement.Center, Alignment.CenterVertically,
        ) {
            val icona = (1 - primo).coerceIn(0f, 1f)
            if (icona > .01f) AnimatedContent(
                if (cartella != null && m.arrivati == cartella) Icone.spunta else if (fonte == null) Icone.fonti else fonte.icona,
                transitionSpec = { (scaleIn(spring(.5f, Spring.StiffnessMedium), .4f) + fadeIn(tween(100))) togetherWith fadeOut(tween(90)) },
            ) { Icon(it, null, Modifier.padding(end = 10.dp * icona).size(23.dp * icona).graphicsLayer { alpha = icona }, tint = colore) }
            Column(Modifier.weight(1f, fill = false), horizontalAlignment = BiasAlignment.Horizontal(primo - 1)) {
                Text(
                    corto, if (corto == nome) Modifier else Modifier.semantics { contentDescription = nome },
                    color = colore, fontSize = (15 + 2.5f * primo).sp, lineHeight = 20.sp, fontWeight = if (aperta) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1, softWrap = false, overflow = if (larga == 0) TextOverflow.MiddleEllipsis else TextOverflow.Visible,
                )
                // Nella radice di una fonte basta il suo nome.
                if (fonte != null && !inFonte) Text(
                    fonte.nome, color = c.secondario, fontSize = 12.5.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            val freccia = primo.coerceIn(0f, 1f)
            if (freccia > .01f && cartella != null) Icon(
                Icone.giuPiccolo, null,
                Modifier.padding(start = 6.dp * freccia).size(18.dp * freccia).graphicsLayer { alpha = freccia }.then(if (aperta) Modifier.semantics { contentDescription = cambia } else Modifier),
                tint = colore,
            )
        }
    }
}

/** Toglie lettere dal mezzo finché il nome [entra]: l'inizio e la fine (versione, estensione) restano. */
internal fun accorcia(nome: String, entra: (String) -> Boolean): String {
    if (nome.length < 4 || entra(nome)) return nome
    fun taglio(quante: Int): String {
        var a = (quante + 1) / 2
        var b = nome.length - quante / 2
        // Mai a metà di un'emoji.
        if (a > 0 && nome[a - 1].isHighSurrogate()) a--
        if (b < nome.length && nome[b].isLowSurrogate()) b++
        return nome.substring(0, a).trimEnd() + "…" + nome.substring(b).trimStart()
    }
    var va = 2
    var no = nome.length
    while (no - va > 1) { val x = (va + no) / 2; if (entra(taglio(x))) va = x else no = x }
    return taglio(va)
}

/** Nei pannelli affiancati la fonte si cambia dalla testata di ciascuno. */
@Composable
fun TastoFonte(m: Modello, p: Pannello, cartella: String) {
    val c = LocalColori.current
    val cambia = stringResource(R.string.cambia_fonte)
    val fonte = m.fonte(cartella)
    Row(
        Modifier.padding(end = 10.dp).height(44.dp).clip(CircleShape).background(c.superficie)
            .clickable(role = Role.Button) { m.scegliFonte = p }.semantics { contentDescription = cambia }.padding(start = 10.dp, end = 6.dp),
        Arrangement.spacedBy(3.dp), Alignment.CenterVertically,
    ) {
        Icon(fonte?.icona ?: Icone.cart, null, Modifier.size(21.dp), tint = c.segno)
        Icon(Icone.giuPiccolo, null, Modifier.size(16.dp), tint = c.secondario)
    }
}
