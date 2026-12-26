package tw.local.orbitphone;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Only explicit pushes enter the encrypted outbox. Fetch is never queued or retried. */
public final class PhraseSync {
    private PhraseSync(){}
    private static final String PREFIX="PHRASES ";
    // Wire.receive limits ciphertext (including the GCM tag), not Java characters.
    private static final int MAX_JSON=65728-16-PREFIX.length()-32-1;
    private static final int LIMIT=1024*1024;
    // 21,000 UTF-16 units fit a Wire frame even at 3 bytes/unit. At most 50 frames per MiB.
    private static final int CHUNK=21000;
    private static final ScheduledExecutorService deadlines=Executors.newSingleThreadScheduledExecutor();
    private static final String PENDING="待傳送，連線後自動重試";
    private static final String REVOKED="配對已變更或撤銷，已停止傳送";
    private static final String STORAGE="無法讀寫傳送佇列，請稍後再試";
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static final AtomicBoolean scheduled=new AtomicBoolean();
    private static final Map<String,String> results=new LinkedHashMap<>();
    private static Socket sending;
    private static String sendingTv;
    private static AtomicBoolean backgroundRun;
    private static boolean foregroundOnly;
    private static volatile String summary;

    private static SharedPreferences prefs(Context c){
        return c.getSharedPreferences("orbit.phrase.sync.v1",0);
    }
    private static final class Push {
        final String id,tv,name,grant,json;
        final boolean update;
        final long order;
        Push(String id,JSONObject entry)throws JSONException{
            this.id=id;
            tv=entry.getString("tv");
            name=entry.getString("name");
            grant=entry.getString("grant");
            json=entry.getString("json");
            update=entry.optBoolean("update",false);
            order=entry.optLong("order",0);
            if(!id.matches("[0-9a-f]{32}")||!id.equals(entry.getString("id")))
                throw new JSONException("Invalid delivery");
        }
        // A 48.1 TV rejects unknown fields. Never drop a privacy flag or downgrade an update.
        String exchange(Context c,String host,String key)throws IOException,GeneralSecurityException{
            if(update||json.getBytes(UTF_8).length>MAX_JSON)return transfer(c,host,key,null);
            try{
                JSONObject data=new JSONObject(json);
                JSONArray items=data.getJSONArray("items");
                boolean extended=false,hidden=data.optBoolean("masked",false);
                for(int i=0;i<items.length();i++){
                    JSONObject item=items.getJSONObject(i);
                    hidden|=item.optBoolean("hidden",false);
                    extended|=item.has("id")||item.has("category")||item.has("hidden")||item.has("uses");
                }
                if(!extended&&!hidden)return transfer(c,host,key,json);
                String reply=transfer(c,host,key,null);
                if(hidden||!"FAILED".equals(reply))return reply;
                for(int i=0;i<items.length();i++){
                    JSONObject item=items.getJSONObject(i);
                    item.remove("id");item.remove("category");item.remove("hidden");item.remove("uses");
                }
                String legacy=data.toString();
                if(legacy.getBytes(UTF_8).length>MAX_JSON)return "FAILED";
                String result=transfer(c,host,key,legacy);
                return result.matches(id+" MERGED [0-9]{1,9}")?"LEGACY "+result:result;
            }catch(JSONException e){return id+" FAILED";}
        }
        private String transfer(Context c,String host,String key,String single)throws IOException,GeneralSecurityException{
            try(Socket socket=new Socket()){
                synchronized(PhraseSync.class){
                    if(!active()||!prefs(c).contains(id))throw new IOException("已取消");
                    sendingTv=tv;
                    sending=socket;
                }
                socket.connect(new InetSocketAddress(host,Wire.PORT),800);
                socket.setSoTimeout(4000);
                Wire wire=new Wire(socket,key,false);
                ScheduledFuture<?> timeout=deadlines.schedule(wire::close,20,TimeUnit.SECONDS);
                try{
                    if(current(c,tv)==null||!key.equals(secret(c,tv)))return "REVOKED";
                    if(single!=null){
                        wire.send(PREFIX+id+"\n"+single);
                    }else{
                        wire.send(PREFIX+(update?"UPDATE ":"ADD ")+id+" "+json.length());
                        String ready=wire.receive();
                        if("FAILED".equals(ready)||"REVOKED".equals(ready)||ready.equals(id+" FAILED"))return ready;
                        if(!ready.equals(id+" READY"))throw new IOException("電視未確認接收");
                        for(int start=0;start<json.length();){
                            int end=Math.min(start+CHUNK,json.length());
                            if(Wire.splitsPair(json,end))end--;
                            if(!prefs(c).contains(id))throw new IOException("已取消");
                            wire.send(json.substring(start,end));
                            start=end;
                        }
                    }
                    return wire.receive();
                }finally{timeout.cancel(false);}
            }finally{
                synchronized(PhraseSync.class){sending=null;sendingTv=null;}
            }
        }
    }
    private static List<Push> pending(Context c)throws IOException{
        List<Push> list=new ArrayList<>();
        try{
            for(Map.Entry<String,?> e:prefs(c).getAll().entrySet()){
                String clear=PhraseStore.open(c,(String)e.getValue());
                list.add(new Push(e.getKey(),new JSONObject(clear)));
            }
        }catch(JSONException|ClassCastException e){throw new IOException(STORAGE);}
        list.sort(Comparator.comparingLong(push->push.order));
        return list;
    }
    private static PairStore.Pair current(Context c,String id)throws IOException{
        List<PairStore.Pair> pairs=PairStore.listOrNull(c);
        if(pairs==null)throw new IOException("無法讀取配對清單，請稍後再試");
        for(PairStore.Pair pair:pairs)if(pair.id.equals(id))return pair;
        return null;
    }
    private static String secret(Context c,String id)throws IOException{
        try{return PairStore.secret(c,id);}
        catch(IllegalStateException e){throw new IOException("無法讀取電視授權，請確認配對");}
    }
    // Re-pairing can reuse the TV id. Do not keep a usable credential in the outbox.
    private static String fingerprint(String key)throws IOException{
        try{
            byte[] hash=MessageDigest.getInstance("SHA-256").digest(key.getBytes(UTF_8));
            return Base64.encodeToString(hash,Base64.NO_WRAP);
        }catch(GeneralSecurityException e){throw new IOException("無法驗證電視授權");}
    }
    public static String fetch(Context c,PairStore.Pair pair)throws IOException{
        if(pair==null||!pair.sameAuthorization(current(c,pair.id)))throw new IOException(REVOKED);
        String key=secret(c,pair.id);
        try{
            String json=null;
            if(!pair.host.isEmpty()){
                try{json=readFrom(c,pair,key,pair.host);}
                catch(ReadRejected e){throw e;}
                catch(IOException stale){/* No request sent. Try authenticated discovery below. */}
            }
            if(json==null){
                if(!pair.sameAuthorization(current(c,pair.id)))throw new ReadRejected(REVOKED);
                String host=Discovery.find(key);
                if(host.equals(pair.host))throw new IOException();
                json=readFrom(c,pair,key,host);
            }
            PhraseStore.validateJson(json);
            if(!pair.sameAuthorization(current(c,pair.id))||!key.equals(secret(c,pair.id)))
                throw new ReadRejected(REVOKED);
            return json;
        }catch(ReadRejected e){throw e;}
        catch(IOException|GeneralSecurityException|SecurityException e){
            throw new IOException("未取得有效的常用字串，請確認連線並在電視重新授權");
        }
    }
    private static final class ReadRejected extends IOException{
        ReadRejected(String reason){super(reason);}
    }
    private static String readFrom(Context c,PairStore.Pair pair,String key,String host)
            throws IOException,GeneralSecurityException{
        try(Socket socket=new Socket()){
            socket.connect(new InetSocketAddress(host,Wire.PORT),800);
            socket.setSoTimeout(4000);
            Wire wire=new Wire(socket,key,false);
            ScheduledFuture<?> timeout=deadlines.schedule(wire::close,20,TimeUnit.SECONDS);
            try{
                if(!pair.sameAuthorization(current(c,pair.id))||!key.equals(secret(c,pair.id)))
                    throw new ReadRejected(REVOKED);
                wire.send(PREFIX+"FETCH");
                String header=wire.receive();
                switch(header){
                    case "REVOKED":throw new ReadRejected(REVOKED);
                    case "DENIED":throw new ReadRejected("請在電視「手機輸入」選擇這支手機，允許讀取常用字串後於 60 秒內重試");
                    case "FAILED":throw new ReadRejected("請先更新電視版再讀取常用字串");
                    case "FAILED_READ":throw new ReadRejected("電視無法讀取常用字串");
                    case "TOO_LARGE":throw new ReadRejected("電視常用字串超過 1 MiB 上限");
                }
                if(!header.matches("PHRASES DATA [1-9][0-9]{0,6}"))throw new IOException();
                int length=Integer.parseInt(header.substring("PHRASES DATA ".length()));
                if(length>LIMIT)throw new IOException();
                StringBuilder json=new StringBuilder();
                int bytes=0;
                while(json.length()<length){
                    String chunk=wire.receive();
                    bytes+=chunk.getBytes(UTF_8).length;
                    int expected=Math.min(CHUNK,length-json.length());
                    if(bytes>LIMIT||chunk.length()>expected||
                            (chunk.length()!=expected&&chunk.length()!=CHUNK-1))throw new IOException();
                    json.append(chunk);
                }
                return json.toString();
            }catch(ReadRejected e){throw e;}
            catch(IOException|GeneralSecurityException e){
                throw new ReadRejected("讀取中斷或資料不完整，請在電視重新授權");
            }finally{timeout.cancel(false);}
        }
    }
    // Preserve the original single-frame API and its documented size error.
    public static void send(Context c,List<PairStore.Pair> selected,String json)throws IOException{
        if(json!=null&&json.getBytes(UTF_8).length>MAX_JSON)
            throw new IOException("常用字串超過單次傳送上限 "+MAX_JSON+" 位元組，請減少內容");
        send(c,selected,json,false);
    }
    public static synchronized void send(Context c,List<PairStore.Pair> selected,String json,boolean update)throws IOException{
        if(selected==null||selected.isEmpty())throw new IOException("請先選擇電視");
        if(json==null||json.isEmpty()||!Wire.validText(json))throw new IOException("常用字串格式不正確");
        if(json.getBytes(UTF_8).length>LIMIT)throw new IOException("常用字串超過傳送上限 1 MiB");
        PhraseStore.validateJson(json);
        List<Push> list=pending(c);
        long order=list.isEmpty()?1:list.get(list.size()-1).order+1;
        SharedPreferences store=prefs(c);
        SharedPreferences.Editor edit=store.edit();
        List<String> added=new ArrayList<>();
        List<PairStore.Pair> saved=PairStore.listOrNull(c);
        if(saved==null)throw new IOException("無法讀取配對清單，請稍後再試");
        for(PairStore.Pair pair:selected){
            if(pair==null)throw new IOException(REVOKED);
            String grant;
            int index=0;
            while(index<saved.size()&&!saved.get(index).sameAuthorization(pair))index++;
            if(index==saved.size())throw new IOException(REVOKED);
            synchronized(PairStore.class){
                if(!pair.sameAuthorization(current(c,pair.id)))throw new IOException(REVOKED);
                grant=fingerprint(secret(c,pair.id));
            }
            Push last=null;
            for(Push push:list)if(push.tv.equals(pair.id)&&push.grant.equals(grant))last=push;
            // A → B → A are three distinct edits; only collapse consecutive duplicates.
            if(last!=null&&last.update==update&&last.json.equals(json))continue;
            String id=Wire.token();
            try{
                String label=(index+1)+" · "+saved.get(index).name;
                JSONObject entry=new JSONObject().put("id",id).put("tv",pair.id).put("name",label)
                        .put("grant",grant).put("json",json).put("order",order).put("update",update);
                list.add(new Push(id,entry));
                edit.putString(id,PhraseStore.seal(c,entry.toString()));
                added.add(id);
            }catch(JSONException e){throw new IOException(STORAGE);}
        }
        if(!added.isEmpty()&&!PairStore.commitOrRestore(store,edit,added.toArray(new String[0])))
            throw new IOException(STORAGE);
        for(PairStore.Pair pair:selected)results.remove(pair.id);
        schedule(c,true);
        summarize(list);
        retry(c);
    }

    private static void schedule(Context c,boolean needed){
        foregroundOnly=!PhraseRetry.schedule(c,needed)&&needed;
    }
    private static void summarize(List<Push> pending){
        Map<String,String> lines=new LinkedHashMap<>(results);
        Map<String,Integer> count=new HashMap<>();
        for(Push push:pending){
            int n=count.merge(push.tv,1,Integer::sum);
            String previous=results.get(push.tv);
            lines.put(push.tv,(previous==null?push.name+"：":previous+"；")+n+" 份"+PENDING);
        }
        summary=lines.isEmpty()?"目前沒有待傳送的常用字串":String.join("\n",lines.values());
        if(foregroundOnly&&!pending.isEmpty())summary+="\n背景排程無法啟用，請保持星環開啟以重試";
    }
    public static String status(Context c){
        if(summary==null)synchronized(PhraseSync.class){
            if(summary==null)try{summarize(pending(c));}
            catch(IOException e){return STORAGE;}
        }
        return summary;
    }
    public static synchronized void cancel(Context c)throws IOException{
        SharedPreferences store=prefs(c);
        String[] ids=store.getAll().keySet().toArray(new String[0]);
        if(!PairStore.commitOrRestore(store,store.edit().clear(),ids))throw new IOException(STORAGE);
        schedule(c,false);
        results.clear();
        summarize(Collections.emptyList());
        if(sending!=null)sending.close();
    }
    public static synchronized void cancel(Context c,String tvId)throws IOException{
        if(tvId==null||tvId.isEmpty())throw new IOException("請先選擇電視");
        List<Push> list=pending(c);
        SharedPreferences store=prefs(c);
        SharedPreferences.Editor edit=store.edit();
        List<String> ids=new ArrayList<>();
        String name=null;
        for(Push push:list)if(tvId.equals(push.tv)){
            ids.add(push.id);
            edit.remove(push.id);
            name=push.name;
        }
        if(ids.isEmpty())return;
        if(!PairStore.commitOrRestore(store,edit,ids.toArray(new String[0])))throw new IOException(STORAGE);
        results.put(tvId,name+"：已取消 "+ids.size()+" 份待傳送項目，不會撤回已送出的內容");
        list.removeIf(push->tvId.equals(push.tv));
        schedule(c,!list.isEmpty());
        summarize(list);
        if(tvId.equals(sendingTv)&&sending!=null)sending.close();
    }
    public static void retry(Context c){
        if(!scheduled.compareAndSet(false,true))return;
        Context app=c.getApplicationContext();
        worker.execute(()->{
            scheduled.set(false);
            drain(app);
        });
    }
    static void background(Context app,AtomicBoolean run,Runnable finished){
        worker.execute(()->{
            synchronized(PhraseSync.class){backgroundRun=run;}
            try{if(run.get())drain(app);}
            finally{
                synchronized(PhraseSync.class){backgroundRun=null;}
                finished.run();
            }
        });
    }
    static synchronized void stop(AtomicBoolean run){
        run.set(false);
        if(backgroundRun==run&&sending!=null){
            try{sending.close();}
            catch(IOException e){android.util.Log.w("Orbit","Phrase transfer socket close failed");}
        }
    }
    private static boolean active(){return backgroundRun==null||backgroundRun.get();}
    private static void drain(Context app){
        try{
            List<Push> list;
            synchronized(PhraseSync.class){
                schedule(app,!prefs(app).getAll().isEmpty());
                list=pending(app);
                summarize(list);
            }
            Set<String> blocked=new HashSet<>();
            for(Push push:list)if(active()&&!blocked.contains(push.tv)){
                deliver(app,push);
                if(prefs(app).contains(push.id))blocked.add(push.tv);
            }
        }catch(IOException e){summary=STORAGE;}
    }
    private static void deliver(Context c,Push push)throws IOException{
        String result;
        try{
            if(!prefs(c).contains(push.id))return;
            PairStore.Pair pair=current(c,push.tv);
            String key=pair==null?null:secret(c,push.tv);
            if(key==null||!push.grant.equals(fingerprint(key)))result=REVOKED;
            else{
                String reply=null;
                if(!pair.host.isEmpty()){
                    try{reply=push.exchange(c,pair.host,key);}
                    catch(IOException|GeneralSecurityException stale){/* try authenticated discovery below */}
                }
                if(reply==null){
                    if(!active()||!prefs(c).contains(push.id)||!pair.sameAuthorization(current(c,push.tv)))return;
                    String found=Discovery.find(key);
                    if(found.equals(pair.host))return;
                    reply=push.exchange(c,found,key);
                }
                if("REVOKED".equals(reply)||!pair.sameAuthorization(current(c,push.tv)))result=REVOKED;
                else if(reply.matches("(LEGACY )?"+push.id+" MERGED [0-9]{1,9}"))
                    result=(push.update?"已同步，新增或更新 ":"已同步，新增 ")+reply.substring(reply.lastIndexOf(' ')+1)+" 筆"+
                            (reply.startsWith("LEGACY ")?"（舊版電視不保留分類與識別碼）":"");
                else if(reply.equals(push.id+" FAILED"))result="合併失敗，請確認電視資料後重新傳送";
                else if("FAILED".equals(reply))result="電視不支援同步，請更新電視版";
                else return;
            }
        }catch(IOException|GeneralSecurityException|SecurityException unavailable){return;}
        synchronized(PhraseSync.class){
            SharedPreferences store=prefs(c);
            // Cancellation or a later explicit push must never be undone by a delayed reply.
            if(!store.contains(push.id))return;
            if(!PairStore.commitOrRestore(store,store.edit().remove(push.id),push.id))throw new IOException(STORAGE);
            if(store.getAll().isEmpty())schedule(c,false);
            results.put(push.tv,push.name+"："+result);
            summarize(pending(c));
        }
    }
}
