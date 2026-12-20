package com.the151universe.art

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Dove vive la consegna della Box (chiave dell'apparecchio, impronta della Box) sul telefono.
 * Ogni valore è cifrato AES-GCM con una chiave che sta nella
 * cassaforte di Android (Keystore) e non esce mai dal telefono; il file è privato dell'app (allowBackup=false).
 * Un valore che non si apre più vale «assente»: l'Editor chiede di nuovo la consegna, non si blocca.
 */
class Cassaforte(ctx: Context, private val alias: String = "editor-box", file: String = "box-cassaforte") {
    private val prefs: SharedPreferences = ctx.getSharedPreferences(file, Context.MODE_PRIVATE)

    @Synchronized fun leggi(chiave: String): String? {
        val v = prefs.getString(chiave, null) ?: return null
        return try {
            val p = v.indexOf(':')
            val iv = Base64.decode(v.substring(0, p), Base64.NO_WRAP)
            val ct = Base64.decode(v.substring(p + 1), Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, chiave(), GCMParameterSpec(128, iv))
            c.updateAAD(chiave.toByteArray())   // un valore non si sposta sotto un altro nome
            String(c.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            prefs.edit().remove(chiave).commit(); null
        }
    }

    @Synchronized fun scrivi(chiave: String, valore: String) {
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, chiave())
            c.updateAAD(chiave.toByteArray())
            val ct = c.doFinal(valore.toByteArray())
            val v = Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
            if (!prefs.edit().putString(chiave, v).commit()) throw IllegalStateException("write failed")
        } catch (e: RuntimeException) { throw e } catch (e: Exception) { throw IllegalStateException("keystore not available", e) }
    }

    @Synchronized fun togli(chiave: String) { prefs.edit().remove(chiave).commit() }

    private fun chiave(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return g.generateKey()
    }
}
