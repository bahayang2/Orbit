package tw.local.orbitphone;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.JsonReader;
import android.util.JsonToken;
import java.io.*;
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

public final class PhraseStore {
    private static final String ALIAS="orbit.phrases.v1", KEYSTORE="AndroidKeyStore";
    private static final String LOCAL="local1:", DEVICE="key1:";
    private static final String STORE="store", OUTBOX="outbox";

    public static final class Item {
        public final String id,text,name,category;
        public final boolean pinned,hidden;
        public final long recent,uses;
        public Item(String text,String name,boolean pinned,long recent){
            this(Wire.token(),text,name,pinned,"",false,recent,0);
        }
        public Item(String text,String name,boolean pinned,String category,boolean hidden){
            this(Wire.token(),text,name,pinned,category,hidden,0,0);
        }
        private Item(String id,String text,String name,boolean pinned,String category,boolean hidden,long recent,long uses){
            this.id=id;
            this.text=text;
            this.name=name==null?"":name;
            this.pinned=pinned;
            this.category=category==null?"":category;
            this.hidden=hidden;
            this.recent=recent;
            this.uses=uses;
        }
        public Item with(String text,String name,boolean pinned,String category,boolean hidden){
            return new Item(id,text,name,pinned,category,hidden,recent,uses);
        }
        public Item used(long time){
            return new Item(id,text,name,pinned,category,hidden,time,uses==Long.MAX_VALUE?uses:uses+1);
        }
        private boolean sameContent(Item other){
            return text.equals(other.text)&&name.equals(other.name)&&pinned==other.pinned
                    &&category.equals(other.category)&&hidden==other.hidden;
        }
    }

    // One editable snapshot per caller. The lock spans comparison and disk commit.
    public final ArrayList<Item> items=new ArrayList<>();
    public boolean masked;
    private final Context context;
    private final SharedPreferences prefs;
    private String revision;

    private PhraseStore(Context c){
        context=c;
        prefs=c.getSharedPreferences("phrases",Context.MODE_PRIVATE);
    }
    public static synchronized PhraseStore load(Context c)throws IOException{
        try{
            PhraseStore store=new PhraseStore(c);
            store.revision=store.prefs.getString("sealed",null);
            String legacy=store.prefs.getString("items",null);
            if(store.revision!=null){
                if(legacy!=null)throw new IOException("常用字串有兩份資料，已保留兩份原檔");
                store.masked=parse(decrypt(c,store.revision,STORE),store.items,false);
                // Assign IDs once, before the first export of an older encrypted library.
                boolean migrated=false;
                for(int i=0;i<store.items.size();i++){
                    Item item=store.items.get(i);
                    if(item.id!=null)continue;
                    store.items.set(i,new Item(Wire.token(),item.text,item.name,item.pinned,
                            item.category,item.hidden,item.recent,item.uses));
                    migrated=true;
                }
                if(migrated)store.persist(store.items,null);
                else validate(store.items);
            }else if(legacy!=null){
                parse(legacy,store.items,true);
                store.persist(store.items,legacy);
            }
            return store;
        }catch(RuntimeException e){
            throw new IOException("無法讀取常用字串，已保留原資料",e);
        }
    }
    private static void check(Item item)throws IOException{
        if(item==null||item.text==null||item.text.codePoints().allMatch(
                cp->Character.isWhitespace(cp)||Character.isSpaceChar(cp)))
            throw new IOException("請輸入文字，不能只有空白");
        if(!Wire.validText(item.text)||!Wire.validText(item.name)||!Wire.validText(item.category))
            throw new IOException("文字格式不正確");
    }
    private static Set<String> validate(List<Item> list)throws IOException{
        Set<String> seen=new HashSet<>(),ids=new HashSet<>();
        for(Item item:list){
            check(item);
            if(item.id==null||!ids.add(item.id))throw new IOException("常用字串識別碼不正確或重複");
            if(!seen.add(item.text))throw new IOException("已有相同的常用字串");
        }
        return seen;
    }
    public void save()throws IOException{
        synchronized(PhraseStore.class){persist(items,null);}
    }
    private void persist(List<Item> source,String legacy)throws IOException{
        validate(source);
        ArrayList<Item> next=new ArrayList<>(source);
        next.sort((a,b)->Boolean.compare(b.pinned,a.pinned));
        try{
            if(!Objects.equals(revision,prefs.getString("sealed",null))
                    ||!Objects.equals(legacy,prefs.getString("items",null)))
                throw new IOException("常用字串已變更，請重新載入後再試");
            String clear=encode(next,true);
            String sealed=encrypt(context,clear,STORE);
            // Do not retire the legacy copy until its replacement can be opened.
            if(legacy!=null&&!clear.equals(decrypt(context,sealed,STORE)))
                throw new IOException("無法驗證常用字串，已保留原資料");
            SharedPreferences.Editor edit=prefs.edit().putString("sealed",sealed).remove("items");
            try{
                if(!PairStore.commitOrRestore(prefs,edit,"sealed","items"))
                    throw new IOException("無法儲存常用字串，請稍後再試");
            }catch(RuntimeException failure){
                // A listener can throw after the editor has already published its changes.
                prefs.edit().putString("sealed",revision).putString("items",legacy).apply();
                throw failure;
            }
            revision=sealed;
            items.clear();
            items.addAll(next);
        }catch(RuntimeException e){
            throw new IOException("無法儲存常用字串，請稍後再試",e);
        }
    }

    public String exportJson()throws IOException{
        return exportJson(items);
    }
    public String exportJson(List<Item> selection)throws IOException{
        synchronized(PhraseStore.class){
            if(selection==null)throw new IOException("請選擇常用字串");
            validate(selection);
            return encode(selection,false);
        }
    }
    private String encode(List<Item> list,boolean local)throws IOException{
        try{
            JSONArray values=new JSONArray();
            for(Item item:list){
                JSONObject value=new JSONObject().put("id",item.id).put("text",item.text).put("name",item.name)
                        .put("pinned",item.pinned).put("category",item.category).put("hidden",item.hidden);
                if(local)value.put("recent",item.recent).put("uses",item.uses);
                values.put(value);
            }
            JSONObject data=new JSONObject().put("version",1).put("items",values);
            if(local)data.put("masked",masked);
            return data.toString();
        }catch(JSONException e){throw new IOException("無法整理常用字串",e);}
    }
    private static Collection<Item> incoming(String json)throws IOException{
        int limit=1024*1024;
        if(json==null||json.length()>limit||json.getBytes(UTF_8).length>limit)
            throw new IOException("請選擇不超過 1 MiB 的常用字串檔案");
        ArrayList<Item> parsed=new ArrayList<>();
        parse(json,parsed,false);
        Map<String,Item> byText=new LinkedHashMap<>();
        Set<String> ids=new HashSet<>();
        for(Item item:parsed){
            Item prior=byText.putIfAbsent(item.text,item);
            if(prior!=null){
                // Legacy v1 had no identity: its first exact-text match wins.
                if(prior.id==null&&item.id==null)continue;
                if(Objects.equals(prior.id,item.id)&&prior.sameContent(item))continue;
                throw new IOException("匯入的常用字串內容重複且資料不一致");
            }
            if(item.id!=null&&!ids.add(item.id))throw new IOException("匯入的常用字串識別碼重複");
        }
        return byText.values();
    }
    static void validateJson(String json)throws IOException{
        incoming(json);
    }
    public int mergeJson(String json)throws IOException{
        return mergeJson(json,false);
    }
    public int mergeJson(String json,boolean update)throws IOException{
        Collection<Item> incoming=incoming(json);
        synchronized(PhraseStore.class){
            Set<String> seen=validate(items);
            Map<String,Integer> positions=new HashMap<>();
            for(int i=0;i<items.size();i++)positions.put(items.get(i).id,i);
            ArrayList<Item> next=new ArrayList<>(items);
            int changed=0;
            for(Item item:incoming){
                Integer position=positions.get(item.id);
                if(position==null){
                    if(seen.contains(item.text))continue;
                    next.add(new Item(item.id==null?Wire.token():item.id,item.text,item.name,
                            item.pinned,item.category,item.hidden,0,0));
                }else{
                    if(!update)continue;
                    Item local=items.get(position);
                    // Only a local edit may reveal a hidden entry.
                    Item merged=local.with(item.text,item.name,item.pinned,item.category,local.hidden||item.hidden);
                    if(local.sameContent(merged))continue;
                    if(!local.text.equals(item.text)&&seen.contains(item.text))
                        throw new IOException("更新內容與另一筆常用字串重複");
                    next.set(position,merged);
                }
                changed++;
            }
            // Even an apparent duplicate must pass the snapshot revision check.
            persist(next,null);
            return changed;
        }
    }
    private static String string(JsonReader in)throws IOException{
        if(in.peek()!=JsonToken.STRING)throw new IOException();
        return in.nextString();
    }
    private static long number(JsonReader in)throws IOException{
        if(in.peek()!=JsonToken.NUMBER)throw new IOException();
        String value=in.nextString();
        long result=Long.parseLong(value);
        if(!Long.toString(result).equals(value))throw new IOException();
        return result;
    }
    private static Item readItem(JsonReader in)throws IOException{
        String id=null,text=null,name="",category="";
        boolean pinned=false,hidden=false;
        long recent=0,uses=0;
        Set<String> fields=new HashSet<>();
        in.beginObject();
        while(in.hasNext()){
            String field=in.nextName();
            if(!fields.add(field))throw new IOException();
            switch(field){
                case "id":
                    id=string(in);
                    if(!id.matches("[A-Za-z0-9_-]{1,128}"))throw new IOException();
                    break;
                case "text":text=string(in);break;
                case "name":name=string(in);break;
                case "pinned":pinned=in.nextBoolean();break;
                case "category":category=string(in);break;
                case "hidden":hidden=in.nextBoolean();break;
                case "recent":recent=number(in);break;
                case "uses":uses=number(in);if(uses<0)throw new IOException();break;
                default:throw new IOException();
            }
        }
        in.endObject();
        return new Item(id,text,name,pinned,category,hidden,recent,uses);
    }
    private static void readItems(JsonReader in,List<Item> list,boolean legacy)throws IOException{
        Set<String> seen=new HashSet<>();
        in.beginArray();
        while(in.hasNext()){
            Item item=legacy?new Item(string(in),"",false,0):readItem(in);
            check(item);
            if(!legacy||seen.add(item.text))list.add(item);
        }
        in.endArray();
    }
    // Android's JsonReader also accepts unknown escapes, raw controls and mixed-case booleans.
    private static void checkSyntax(String json)throws IOException{
        boolean quoted=false;
        for(int i=0;i<json.length();i++){
            char c=json.charAt(i);
            if(c=='"')quoted=!quoted;
            else if(quoted){
                if(c<32)throw new IOException();
                if(c=='\\'){
                    char escape=json.charAt(++i);
                    if("\"\\/bfnrtu".indexOf(escape)<0)throw new IOException();
                    if(escape=='u')for(int j=0;j<4;j++)
                        if("0123456789abcdefABCDEF".indexOf(json.charAt(++i))<0)throw new IOException();
                }
            }else if(c>='A'&&c<='Z'||c<32&&" \t\r\n".indexOf(c)<0)throw new IOException();
        }
    }
    private static boolean parse(String json,List<Item> list,boolean legacy)throws IOException{
        try(JsonReader in=new JsonReader(new StringReader(json))){
            checkSyntax(json);
            boolean masked=false;
            if(legacy)readItems(in,list,true);
            else{
                Set<String> fields=new HashSet<>();
                in.beginObject();
                while(in.hasNext()){
                    String field=in.nextName();
                    if(!fields.add(field))throw new IOException();
                    switch(field){
                        case "version":if(number(in)!=1)throw new IOException();break;
                        case "items":readItems(in,list,false);break;
                        case "masked":masked=in.nextBoolean();break;
                        default:throw new IOException();
                    }
                }
                in.endObject();
                if(!fields.contains("version")||!fields.contains("items"))throw new IOException();
            }
            if(in.peek()!=JsonToken.END_DOCUMENT)throw new IOException();
            return masked;
        }catch(IOException|RuntimeException bad){
            // Parser diagnostics can contain private text.
            throw new IOException("常用字串格式不正確，已保留原資料");
        }
    }
    public static String mask(String text){return text==null||text.isEmpty()?"":"••••••";}
    private static String preview(String text){
        int end=text.offsetByCodePoints(0,Math.min(40,text.codePointCount(0,text.length())));
        return text.substring(0,end).replace('\n',' ').replace('\r',' ')+(end<text.length()?"…":"");
    }
    public static String display(Item item,boolean masked){
        if(item.hidden)return mask(item.text);
        String content=masked?mask(item.text):preview(item.text);
        if(item.name.isEmpty()||masked&&item.name.contains(item.text))return content;
        return preview(item.name)+" · "+content;
    }
    public static String shortcut(Item item,boolean masked){
        if(masked||item.hidden)return "已隱藏";
        return preview(item.name.isEmpty()?item.text:item.name);
    }

    private static boolean max1(Context c){
        return "DBBOX5C".equals(android.os.Build.MODEL)&&"tw.local.orbitime".equals(c.getPackageName());
    }
    private static File localFile(Context c){
        return new File(c.getNoBackupFilesDir(),"orbit.phrases.local");
    }
    private static boolean localEnabled(Context c){
        if(!max1(c))return false;
        // The MAX1 provisioning marker opts in the device, never supplies key material.
        File marker=new File(c.getNoBackupFilesDir(),"orbit.voice.local");
        return localFile(c).exists()||(marker.isFile()&&marker.length()==32);
    }
    private static SecretKey key(Context c,boolean local,boolean create)throws GeneralSecurityException,IOException{
        if(local){
            if(!max1(c))throw new InvalidKeyException();
            File target=localFile(c);
            if(create&&!target.exists()){
                byte[] random=new byte[32];
                new SecureRandom().nextBytes(random);
                File temp=File.createTempFile(ALIAS,".tmp",target.getParentFile());
                try{
                    try(FileOutputStream out=new FileOutputStream(temp)){
                        out.write(random);
                        out.getFD().sync();
                    }
                    Files.move(temp.toPath(),target.toPath());
                }finally{Files.deleteIfExists(temp.toPath());}
            }
            if(target.length()!=32)throw new InvalidKeyException();
            return new SecretKeySpec(Files.readAllBytes(target.toPath()),"AES");
        }
        KeyStore store=KeyStore.getInstance(KEYSTORE);
        store.load(null);
        SecretKey key=(SecretKey)store.getKey(ALIAS,null);
        if(key!=null)return key;
        if(!create||store.containsAlias(ALIAS))throw new InvalidKeyException();
        KeyGenerator gen=KeyGenerator.getInstance("AES",KEYSTORE);
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }
    public static synchronized String seal(Context c,String clear)throws IOException{
        return encrypt(c,clear,OUTBOX);
    }
    public static synchronized String open(Context c,String sealed)throws IOException{
        return decrypt(c,sealed,OUTBOX);
    }
    private static String encrypt(Context c,String clear,String domain)throws IOException{
        if(clear==null||!Wire.validText(clear))throw new IOException("文字格式不正確");
        try{
            String current=c.getSharedPreferences("phrases",Context.MODE_PRIVATE).getString("sealed",null);
            boolean local=current==null?localEnabled(c):current.startsWith(LOCAL);
            String prefix=local?LOCAL:DEVICE;
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,key(c,local,current==null));
            cipher.updateAAD((ALIAS+prefix+domain).getBytes(UTF_8));
            byte[] body=cipher.doFinal(clear.getBytes(UTF_8)),iv=cipher.getIV();
            if(iv.length!=12)throw new InvalidAlgorithmParameterException();
            byte[] blob=Arrays.copyOf(iv,iv.length+body.length);
            System.arraycopy(body,0,blob,iv.length,body.length);
            return prefix+Base64.encodeToString(blob,Base64.NO_WRAP);
        }catch(GeneralSecurityException|IOException|RuntimeException e){
            throw new IOException("無法加密常用字串，請稍後再試",e);
        }
    }
    private static String decrypt(Context c,String sealed,String domain)throws IOException{
        try{
            boolean local=sealed.startsWith(LOCAL);
            String prefix=local?LOCAL:DEVICE;
            if(!sealed.startsWith(prefix))throw new InvalidKeyException();
            String encoded=sealed.substring(prefix.length());
            byte[] blob=Base64.decode(encoded,Base64.NO_WRAP);
            if(blob.length<28||!encoded.equals(Base64.encodeToString(blob,Base64.NO_WRAP)))
                throw new InvalidKeyException();
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,key(c,local,false),new GCMParameterSpec(128,blob,0,12));
            cipher.updateAAD((ALIAS+prefix+domain).getBytes(UTF_8));
            return new String(cipher.doFinal(blob,12,blob.length-12),UTF_8);
        }catch(GeneralSecurityException|IOException|RuntimeException e){
            throw new IOException("無法解密常用字串，已保留原資料",e);
        }
    }
}
