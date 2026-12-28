package com.perpetux.explorator.telegram

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Chiave casuale con cui TDLib cifra i suoi dati, sessione compresa. Nelle preferenze sta solo cifrata:
 * per aprirla serve la chiave custodita da Android, che non esce dal telefono.
 */
class Cassaforte(private val pref: SharedPreferences) {
    /** La chiave in Base64. Se quella di prima non si apre più chiama [persa], perché i vecchi dati non sono leggibili. */
    fun chiave(persa: () -> Unit): String {
        pref.getString(VOCE, null)?.let { salvata ->
            try { return apri(salvata) } catch (_: GeneralSecurityException) { persa() }
        }
        val nuova = Base64.encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) }, Base64.NO_WRAP)
        val c = Cipher.getInstance(CIFRA).apply { init(Cipher.ENCRYPT_MODE, custodita()) }
        val chiuso = c.iv + c.doFinal(nuova.toByteArray())
        pref.edit().putString(VOCE, Base64.encodeToString(chiuso, Base64.NO_WRAP)).commit()
        return nuova
    }

    private fun apri(salvata: String): String {
        val b = Base64.decode(salvata, Base64.NO_WRAP)
        val c = Cipher.getInstance(CIFRA).apply { init(Cipher.DECRYPT_MODE, custodita(), GCMParameterSpec(128, b, 0, IV)) }
        return String(c.doFinal(b, IV, b.size - IV))
    }

    private fun custodita(): SecretKey {
        val k = KeyStore.getInstance(ANDROID).apply { load(null) }
        (k.getKey(NOME, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID).apply {
            init(
                KeyGenParameterSpec.Builder(NOME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build(),
            )
        }.generateKey()
    }

    private companion object {
        const val ANDROID = "AndroidKeyStore"
        const val NOME = "telegram"
        const val VOCE = "dati"
        const val CIFRA = "AES/GCM/NoPadding"
        const val IV = 12
    }
}
