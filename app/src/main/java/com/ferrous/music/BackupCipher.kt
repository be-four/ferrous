package com.ferrous.music

import javax.crypto.*
import javax.crypto.spec.*
import java.security.SecureRandom

internal object BackupCipher {
    private fun cipher(password:String,salt:ByteArray,iv:ByteArray,mode:Int):Cipher {
        val spec=PBEKeySpec(password.toCharArray(),salt,210000,256)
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
        return salt+iv+cipher(password,salt,iv,Cipher.ENCRYPT_MODE).doFinal(data)
    }
    fun unpack(password:String,data:ByteArray):String {
        require(data.size in 45..32000000)
        return cipher(password,data.copyOfRange(0,16),data.copyOfRange(16,28),Cipher.DECRYPT_MODE)
            .doFinal(data,28,data.size-28).toString(Charsets.UTF_8)
    }
}
