package tw.local.orbitphone;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.IOException;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class PairStore {
    private static final String ALIAS="orbit.pair.v1";
    private static final String LOCAL="local1:";
    private static File localFile(Context c){return new File(c.getNoBackupFilesDir(),ALIAS);}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(ALIAS,0);}
    private static SecretKey key(boolean create)throws GeneralSecurityException,IOException{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key=(SecretKey)store.getKey(ALIAS,null);
        if(key!=null||!create)return key;
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }
    public static boolean clear(Context c){
        File file=localFile(c);
        boolean removed=!file.exists()||file.delete();
        return prefs(c).edit().clear().commit()&&removed;
    }
    private static String encrypt(String secret,SecretKey wrapping)throws GeneralSecurityException{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,wrapping);
        byte[] body=cipher.doFinal(secret.getBytes(UTF_8));
        byte[] iv=cipher.getIV();
        byte[] blob=Arrays.copyOf(iv,iv.length+body.length);
        System.arraycopy(body,0,blob,iv.length,body.length);
        return Base64.encodeToString(blob,Base64.NO_WRAP);
    }
    private static String seal(Context c,String secret,boolean tv)throws GeneralSecurityException,IOException{
        try{
            return encrypt(secret,key(true));
        }catch(GeneralSecurityException|IOException|RuntimeException unavailable){
            if(!tv)throw unavailable;
            android.util.Log.w("Orbit","TV Keystore unavailable; using private storage");
        }
        byte[] raw=new byte[32];
        new SecureRandom().nextBytes(raw);
        String sealed=LOCAL+encrypt(secret,new SecretKeySpec(raw,"AES"));
        try(FileOutputStream out=new FileOutputStream(localFile(c))){
            out.write(raw);
            out.getFD().sync();
        }
        return sealed;
    }
    public static boolean save(Context c,String secret,String host){
        try{
            String sealed=seal(c,secret,host==null);
            if(!prefs(c).edit().putString("sealed",sealed).putString("host",host).commit())return false;
            return secret.equals(load(c));
        }catch(GeneralSecurityException|IOException|RuntimeException e){return false;}
    }
    public static String load(Context c){
        String value=prefs(c).getString("sealed",null);
        if(value==null)return null;
        try{
            boolean local=value.startsWith(LOCAL);
            SecretKey wrapping=local
                ?new SecretKeySpec(Files.readAllBytes(localFile(c).toPath()),"AES")
                :key(false);
            byte[] blob=Base64.decode(local?value.substring(LOCAL.length()):value,Base64.NO_WRAP);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,wrapping,new GCMParameterSpec(128,blob,0,12));
            return new String(cipher.doFinal(blob,12,blob.length-12),UTF_8);
        }catch(GeneralSecurityException|IOException|RuntimeException e){
            throw new IllegalStateException("無法讀取配對，請重新開啟或重新配對。",e);
        }
    }
    static String host(Context c){return prefs(c).getString("host","");}
    static void rememberHost(Context c,String host){prefs(c).edit().putString("host",host).apply();}
}
