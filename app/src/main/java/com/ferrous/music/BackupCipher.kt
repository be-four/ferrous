package com.ferrous.music

import javax.crypto.*
import javax.crypto.spec.*
import java.security.SecureRandom

internal object BackupCipher {
    // Marks backups written with the stronger key derivation. Files without it are legacy.
    private val header="FBK2".toByteArray()
    private const val rounds=600000
    private const val legacyRounds=210000
    private fun cipher(password:String,salt:ByteArray,iv:ByteArray,mode:Int,iterations:Int):Cipher {
        val spec=PBEKeySpec(password.toCharArray(),salt,iterations,256)
        val key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
        spec.clearPassword()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode,SecretKeySpec(key.encoded,"AES"),GCMParameterSpec(128,iv))
        }
    }
    fun pack(password:String,json:String):ByteArray {
        val random=SecureRandom()
        val salt=ByteArray(16).also(random::nextBytes)
        val iv=ByteArray(12).also(random::nextBytes)
        val data=json.toByteArray()
        require(data.size < 31000000)
        return header+salt+iv+cipher(password,salt,iv,Cipher.ENCRYPT_MODE,rounds).doFinal(data)
    }
    fun unpack(password:String,data:ByteArray):String {
        require(data.size in 45..32000000)
        val current=data.size>=49 && data.copyOfRange(0,4).contentEquals(header)
        val start=if (current) 4 else 0
        return cipher(password,data.copyOfRange(start,start+16),data.copyOfRange(start+16,start+28),
            Cipher.DECRYPT_MODE,if (current) rounds else legacyRounds)
            .doFinal(data,start+28,data.size-start-28).toString(Charsets.UTF_8)
    }
}
