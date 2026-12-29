package com.perpetux.explorator.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perpetux.explorator.Modello
import com.perpetux.explorator.R
import com.perpetux.explorator.telegram.Accesso
import com.perpetux.explorator.telegram.ErroreTelegram
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.IOException

/** Accesso con il proprio account: numero, codice e, se c'è, la password. Numero e password non vengono conservati. */
@Composable
fun FoglioAccesso(m: Modello) {
    val p = m.accesso ?: return
    val t = m.telegram.telegram
    val stato by t.accesso.collectAsState()
    var errore by remember { mutableStateOf<String?>(null) }
    val contesto = LocalContext.current
    val ambito = rememberCoroutineScope()
    var occupato by remember { mutableStateOf(false) }
    LaunchedEffect(stato) {
        errore = null
        when (stato) {
            Accesso.SPENTO -> runInterruptible(Dispatchers.IO) { t.avvia() }
            Accesso.PRONTO -> { m.accesso = null; m.scegliChat = p }
            else -> Unit
        }
    }
    fun manda(testo: String) {
        if (occupato) return
        occupato = true
        errore = null
        ambito.launch {
            try {
                runInterruptible(Dispatchers.IO) {
                    when (stato) { Accesso.NUMERO -> t.numero(testo); Accesso.CODICE -> t.codice(testo); else -> t.password(testo) }
                }
            } catch (e: IOException) {
                val x = e as? ErroreTelegram
                val dice = e.message.orEmpty()
                errore = when {
                    x?.attesa != null -> contesto.getString(R.string.riprova_tra, DateUtils.formatElapsedTime(x.attesa!!.toLong()))
                    "PHONE_NUMBER" in dice -> contesto.getString(R.string.numero_errato)
                    "PHONE_CODE" in dice -> contesto.getString(R.string.codice_errato)
                    "PASSWORD_HASH" in dice -> contesto.getString(R.string.password_errata)
                    x == null || x.codice == 0 -> contesto.getString(R.string.senza_rete)
                    else -> dice
                }
            } finally { occupato = false }
        }
    }
    Foglio({ m.accesso = null; t.lasciaAccesso() }, segreto = true) {
        TitoloFoglio("Telegram")
        when (stato) {
            Accesso.NUMERO -> key(stato) { Campo(R.string.numero, "+", KeyboardType.Phone, errore, occupato, ::manda) }
            Accesso.CODICE -> key(stato) { Campo(R.string.codice_accesso, "", KeyboardType.NumberPassword, errore, occupato, ::manda, visibile = true) }
            Accesso.PASSWORD -> key(stato) { Campo(R.string.password, "", KeyboardType.Password, errore, occupato, ::manda) }
            Accesso.ALTRO -> Text(stringResource(R.string.accesso_no), Modifier.padding(20.dp), color = LocalColori.current.testo)
            else -> Box(Modifier.fillMaxWidth().height(140.dp), Alignment.Center) { CircularProgressIndicator(color = LocalColori.current.segno) }
        }
    }
}

@Composable
private fun Campo(
    nome: Int, iniziale: String, tasti: KeyboardType, errore: String?, occupato: Boolean, manda: (String) -> Unit, visibile: Boolean = false,
) {
    val c = LocalColori.current
    var testo by remember { mutableStateOf(TextFieldValue(iniziale, TextRange(iniziale.length))) }
    val valido = testo.text.length > iniziale.length && !occupato
    var volte by remember { mutableIntStateOf(0) }
    LaunchedEffect(errore) { if (errore != null) volte++ }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            testo, { testo = it }, Modifier.fillMaxWidth().trema(volte), singleLine = true, label = { Text(stringResource(nome)) },
            isError = errore != null, supportingText = errore?.let { { Text(it) } },
            visualTransformation = if (tasti == KeyboardType.Password && !visibile) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = tasti, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions { if (valido) manda(testo.text.trim()) },
        )
        Button({ manda(testo.text.trim()) }, Modifier.align(Alignment.End), enabled = valido, colors = ButtonDefaults.buttonColors(c.accento, c.suAccento)) {
            Text(stringResource(R.string.continua))
        }
    }
}

/** Tutte le chat, con la ricerca. */
@Composable
fun FoglioChat(m: Modello) {
    val p = m.scegliChat ?: return
    val c = LocalColori.current
    var cerca by remember { mutableStateOf("") }
    var carica by remember { mutableStateOf(true) }
    var errore by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { errore = !m.aggiornaChat(); carica = false }
    val chat = m.chat.filter { it.nome.contains(cerca.trim(), ignoreCase = true) }
    Foglio({ m.scegliChat = null }) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(RoundedCornerShape(14.dp)).background(c.superficie).height(52.dp).padding(horizontal = 14.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Icon(Icone.cerca, null, Modifier.size(20.dp), tint = c.secondario)
            BasicTextField(
                cerca, { cerca = it }, Modifier.weight(1f), textStyle = TextStyle(c.testo, 17.sp), singleLine = true, cursorBrush = SolidColor(c.segno),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                decorationBox = { campo -> if (cerca.isEmpty()) Text(stringResource(R.string.cerca), color = c.secondario, fontSize = 17.sp); campo() },
            )
            if (carica) CircularProgressIndicator(Modifier.size(18.dp), color = c.segno, strokeWidth = 2.dp)
        }
        if (errore) Text(stringResource(R.string.senza_rete), Modifier.padding(horizontal = 20.dp, vertical = 10.dp), color = c.segno, fontSize = 14.sp)
        // Altezza fissa: mentre si scrive il foglio non deve saltare.
        LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(.8f).padding(top = 6.dp)) {
            items(chat, key = { it.percorso }) { l ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { m.scegliChat = null; m.vai(p, l.percorso, daFonti = true) }
                        .heightIn(min = 54.dp).padding(horizontal = 20.dp, vertical = 6.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                ) {
                    Icon(l.icona, null, Modifier.size(23.dp), tint = c.segno)
                    Text(l.nome, color = c.testo, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
