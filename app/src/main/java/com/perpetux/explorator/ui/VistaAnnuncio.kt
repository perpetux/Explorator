package com.perpetux.explorator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.perpetux.explorator.Modello
import com.perpetux.explorator.R
import com.perpetux.explorator.telegram.Annuncio
import java.io.File

/** Dopo i file di un canale pubblico. Vale come visto solo quando il testo si legge per intero, non coperto dalle barre in basso ([fondo]). */
@Composable
fun VistaAnnuncio(m: Modello, a: Annuncio, fondo: Dp) {
    val c = LocalColori.current
    val contesto = LocalContext.current
    val coperto = with(LocalDensity.current) { fondo.toPx() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp).clip(RoundedCornerShape(14.dp)).background(c.superficie)
            .clickable(a.indirizzo.isNotEmpty(), role = Role.Button) { m.apriAnnuncio(contesto, a) }.padding(14.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        a.immagine?.let { AsyncImage(File(it), null, Modifier.size(56.dp).clip(RoundedCornerShape(9.dp)), contentScale = ContentScale.Crop) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Column(
                Modifier.onGloballyPositioned {
                    val r = it.boundsInRoot()
                    if (r.height >= it.size.height - 1 && r.bottom <= it.findRootCoordinates().size.height - coperto) m.vistoAnnuncio(a)
                },
                Arrangement.spacedBy(3.dp),
            ) {
                Text(stringResource(if (a.consigliato) R.string.consigliato else R.string.sponsorizzato), color = c.secondario, fontSize = 12.sp)
                if (a.titolo.isNotEmpty()) Text(a.titolo, color = c.testo, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (a.testo.isNotEmpty()) Text(a.testo, color = c.testo, fontSize = 14.sp)
                if (a.info.isNotEmpty()) Text(a.info, color = c.secondario, fontSize = 12.sp)
            }
            if (a.tasto.isNotEmpty()) Text(a.tasto, Modifier.align(Alignment.End).padding(top = 4.dp), color = c.segno, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Una volta sola, al primo canale pubblico aperto. */
@Composable
fun AvvisoPubblicita(m: Modello) {
    if (m.avvisoPubblicita) AlertDialog(
        onDismissRequest = m::lettoAvvisoPubblicita,
        text = { Text(stringResource(R.string.avviso_pubblicita), fontSize = 16.sp) },
        confirmButton = { TextButton(m::lettoAvvisoPubblicita) { Text(stringResource(R.string.ho_capito)) } },
    )
}
