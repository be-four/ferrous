package com.ferrous.music

import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupCipherTest {
    @Test fun roundTrip() {
        assertEquals("{\"a\":1}", BackupCipher.unpack("secret-pass", BackupCipher.pack("secret-pass", "{\"a\":1}")))
    }

    @Test fun readsLegacyBackup() {
        val salt = ByteArray(16) { 1 }
        val iv = ByteArray(12) { 2 }
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec("old-pass".toCharArray(), salt, 210000, 256)).encoded
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val legacy = salt + iv + cipher.doFinal("legacy".toByteArray())
        assertEquals("legacy", BackupCipher.unpack("old-pass", legacy))
    }
}
