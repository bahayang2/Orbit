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
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class PairStore {
    private static final String ALIAS="orbit.pair.v1";
    private static final String LOCAL="local1:";
    private static final String LIST="pairs",ACTIVE="active";
    public static final class Pair {
        public final String id,name,host;
        Pair(JSONObject entry)throws JSONException{
            id=entry.getString("id");name=entry.optString("alias",entry.getString("name"));host=entry.getString("host");
        }
    }
    private static File localFile(Context c){return new File(c.getNoBackupFilesDir(),ALIAS);}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(ALIAS,0);}
    private static SecretKey key(boolean create)throws GeneralSecurityException,IOException{return key(ALIAS,create);}
    private static synchronized SecretKey key(String alias,boolean create)throws GeneralSecurityException,IOException{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key=(SecretKey)store.getKey(alias,null);
        if(key!=null||!create)return key;
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }
    public static boolean clear(Context c){
        if(!prefs(c).edit().clear().commit())return false;
        File file=localFile(c);
        return !file.exists()||file.delete();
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
        File target=localFile(c);
        File temp=File.createTempFile(ALIAS+".",".tmp",target.getParentFile());
        try{
            try(FileOutputStream out=new FileOutputStream(temp)){
                out.write(raw);
                out.getFD().sync();
            }
            if(!temp.renameTo(target))throw new IOException("Unable to replace pairing key");
        }finally{
            if(temp.exists())temp.delete();
        }
        return sealed;
    }
    private static String unseal(Context c,String value)throws GeneralSecurityException,IOException{
        boolean local=value.startsWith(LOCAL);
        SecretKey wrapping=local
            ?new SecretKeySpec(Files.readAllBytes(localFile(c).toPath()),"AES")
            :key(false);
        return decrypt(local?value.substring(LOCAL.length()):value,wrapping);
    }
    private static String decrypt(String value,SecretKey wrapping)throws GeneralSecurityException{
        byte[] blob=Base64.decode(value,Base64.NO_WRAP);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,wrapping,new GCMParameterSpec(128,blob,0,12));
        return new String(cipher.doFinal(blob,12,blob.length-12),UTF_8);
    }
    static String sealVoice(String value)throws GeneralSecurityException,IOException{
        return encrypt(value,key("orbit.voice.v1",true));
    }
    static String openVoice(String value)throws GeneralSecurityException,IOException{
        SecretKey wrapping=key("orbit.voice.v1",false);
        if(wrapping==null)throw new UnrecoverableKeyException("Missing voice key");
        return decrypt(value,wrapping);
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
            return unseal(c,value);
        }catch(GeneralSecurityException|IOException|RuntimeException e){
            throw new IllegalStateException("無法讀取配對，請重新開啟或重新配對。",e);
        }
    }
    private static JSONArray entries(Context c){
        try{
            String raw=prefs(c).getString(LIST,null);
            if(raw==null){
                raw=migrate(c);
                if(raw==null)return prefs(c).contains("sealed")?null:new JSONArray();
            }
            JSONArray saved=new JSONArray(raw);
            for(int i=0;i<saved.length();i++){
                JSONObject entry=saved.getJSONObject(i);
                if(!(entry.opt("id") instanceof String)||entry.getString("id").isEmpty()||
                        !(entry.opt("name") instanceof String)||!(entry.opt("host") instanceof String))return null;
            }
            return saved;
        }catch(JSONException|ClassCastException corrupt){return null;}
    }
    static boolean readable(Context c){
        return entries(c)!=null;
    }
    private static String migrate(Context c){
        String sealed=prefs(c).getString("sealed",null),host=prefs(c).getString("host",null);
        if(sealed==null||host==null||host.isEmpty())return null;
        try{
            JSONObject entry=new JSONObject().put("id",Wire.token()).put("name",host)
                .put("host",host).put("sealed",sealed);
            String raw=new JSONArray().put(entry).toString();
            if(!prefs(c).edit().putString(LIST,raw).putString(ACTIVE,entry.getString("id"))
                    .remove("sealed").remove("host").commit())return null;
            return raw;
        }catch(JSONException e){return null;}
    }
    public static List<Pair> list(Context c){
        JSONArray entries=entries(c);
        List<Pair> result=new ArrayList<>();
        if(entries==null)return result;
        for(int i=0;i<entries.length();i++){
            try{result.add(new Pair(entries.getJSONObject(i)));}
            catch(JSONException skipped){}
        }
        return result;
    }
    public static String active(Context c){
        List<Pair> pairs=list(c);
        if(pairs.isEmpty())return null;
        String id=prefs(c).getString(ACTIVE,null);
        for(Pair pair:pairs)if(pair.id.equals(id))return id;
        return pairs.get(0).id;
    }
    public static boolean select(Context c,String id){
        for(Pair pair:list(c))if(pair.id.equals(id))
            return prefs(c).edit().putString(ACTIVE,id).commit();
        return false;
    }
    public static String add(Context c,String name,String host,String secret){
        return add(c,name,host,secret,null);
    }
    static String add(Context c,String name,String host,String secret,String replaceId){
        JSONArray entries=entries(c);
        if(entries==null)return null;
        String sealed;
        try{sealed=seal(c,secret,false);}
        catch(GeneralSecurityException|IOException|RuntimeException e){return null;}
        try{
            String id=replaceId==null?Wire.token():replaceId;
            JSONObject saved=new JSONObject().put("id",id).put("name",name)
                .put("host",host).put("sealed",sealed);
            if(!place(entries,saved,replaceId))return null;
            if(!prefs(c).edit().putString(LIST,entries.toString()).putString(ACTIVE,id).commit())
                return null;
            return id;
        }catch(JSONException e){return null;}
    }
    static boolean place(JSONArray entries,JSONObject saved,String replaceId)throws JSONException{
        if(replaceId==null){entries.put(saved);return true;}
        for(int i=0;i<entries.length();i++){
            if(replaceId.equals(entries.getJSONObject(i).getString("id"))){
                JSONObject old=entries.getJSONObject(i);
                if(!old.isNull("alias"))saved.put("alias",old.getString("alias"));
                entries.put(i,saved);return true;
            }
        }
        return false;
    }
    public static String secret(Context c,String id){
        String sealed=entry(c,id,"sealed");
        if(sealed==null)throw new IllegalStateException("找不到配對，請重新配對。");
        try{return unseal(c,sealed);}
        catch(GeneralSecurityException|IOException|RuntimeException e){
            throw new IllegalStateException("無法讀取配對，請重新開啟或重新配對。",e);
        }
    }
    private static String entry(Context c,String id,String field){
        JSONArray entries=entries(c);
        if(entries==null)return null;
        for(int i=0;i<entries.length();i++){
            JSONObject entry=entries.optJSONObject(i);
            if(entry!=null&&id.equals(entry.optString("id")))
                return entry.optString(field,null);
        }
        return null;
    }
    static boolean rename(Context c,String id,String alias){
        String label=alias.trim();
        if(label.codePointCount(0,label.length())>40||label.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}].*"))return false;
        return update(c,id,"alias",label.isEmpty()?null:label);
    }
    public static boolean updateHost(Context c,String id,String host){
        return update(c,id,"host",host);
    }
    private static boolean update(Context c,String id,String field,String value){
        JSONArray entries=entries(c);
        if(entries==null)return false;
        for(int i=0;i<entries.length();i++){
            JSONObject entry=entries.optJSONObject(i);
            if(entry!=null&&id.equals(entry.optString("id"))){
                try{entry.put(field,value);}
                catch(JSONException e){return false;}
                return prefs(c).edit().putString(LIST,entries.toString()).commit();
            }
        }
        return false;
    }
    public static boolean remove(Context c,String id){
        JSONArray entries=entries(c),kept=new JSONArray();
        if(entries==null)return false;
        String first=null;
        for(int i=0;i<entries.length();i++){
            JSONObject entry=entries.optJSONObject(i);
            if(entry==null||id.equals(entry.optString("id")))continue;
            kept.put(entry);
            if(first==null)first=entry.optString("id",null);
        }
        if(kept.length()==entries.length())return true;
        SharedPreferences.Editor edit=prefs(c).edit().putString(LIST,kept.toString());
        if(id.equals(prefs(c).getString(ACTIVE,null)))
            edit=first==null?edit.remove(ACTIVE):edit.putString(ACTIVE,first);
        return edit.commit();
    }
}
