package com.perpetux.explorator.link

import org.json.JSONObject
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Gli script che leggono le pagine: si possono correggere senza una versione nuova dell'app. */
data class Regole(val numero: Int, val file: Map<String, String>) {
    companion object {
        /** Numero delle regole dentro questa build: va alzato insieme a ogni modifica degli script. */
        const val INCLUSE = 1
        /** Cambia quando gli script vecchi e l'app non si capiscono più. */
        const val PROTOCOLLO = 1
        val NOMI = setOf("ponte.py", "android_extractor.py", "instagram.js")
        /** Parte pubblica della chiave con cui si firmano. */
        const val CHIAVE = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEv6HQrFr6AG9stDZzCsCt0195x0AJCo9u8ejvpmiZLAfxXwBm7W4fg1olHnMz67IOEuFp+YDLl80JSZnMIuQKzw=="
    }
}

/** Sono programmi che l'app eseguirà: senza la nostra firma non si guarda nemmeno che cosa c'è dentro. */
fun leggiRegole(contenuto: ByteArray, firma: String, chiave: String = Regole.CHIAVE): Regole {
    try {
        val b = Base64.getDecoder()
        val s = Signature.getInstance("SHA256withECDSA")
        s.initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(b.decode(chiave))))
        s.update(contenuto)
        if (!s.verify(b.decode(firma.trim()))) throw IOException("firma")
    } catch (e: GeneralSecurityException) { throw IOException("firma", e) } catch (e: IllegalArgumentException) { throw IOException("firma", e) }
    val o = JSONObject(String(contenuto))
    val f = o.getJSONObject("file")
    val file = f.keys().asSequence().associateWith { f.getString(it) }
    if (o.getInt("protocollo") != Regole.PROTOCOLLO || file.keys != Regole.NOMI) throw IOException("regole")
    return Regole(o.getInt("numero"), file)
}
