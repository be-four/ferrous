package com.ferrous.control;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class Vault {
 private static final String ALIAS="ferrous_control_local_v1";
 private final SharedPreferences prefs;
 Vault(Context context) { prefs=context.getSharedPreferences("control_vault",Context.MODE_PRIVATE); }
 boolean exists(){return prefs.contains("encrypted");}
 private KeyStore store() throws Exception {KeyStore s=KeyStore.getInstance("AndroidKeyStore");s.load(null);return s;}
 private SecretKey key(boolean create) throws Exception {
 KeyStore s=store();
 if(s.containsAlias(ALIAS))return (SecretKey)s.getKey(ALIAS,null);
 if(!create)throw new IllegalStateException("No local key");
 KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
 g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).setRandomizedEncryptionRequired(true).build());
 return g.generateKey();
 }
 void save(String value) throws Exception {
 Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true));
 String data=Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)),Base64.NO_WRAP);
 if(!prefs.edit().putString("encrypted",data).commit())throw new IllegalStateException("Save failed");
 }
 String load() throws Exception {
 String[] data=prefs.getString("encrypted","").split(":",-1);if(data.length!=2)throw new IllegalStateException("Missing data");
 Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(data[0],Base64.NO_WRAP)));
 return new String(c.doFinal(Base64.decode(data[1],Base64.NO_WRAP)),java.nio.charset.StandardCharsets.UTF_8);
 }
 void clear() throws Exception {prefs.edit().clear().commit();store().deleteEntry(ALIAS);}
}