package tw.local.orbitime;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.security.GeneralSecurityException;
import java.util.*;
import java.util.concurrent.*;
import tw.local.orbitphone.Discovery;
import tw.local.orbitphone.Invite;
import tw.local.orbitphone.PairStore;
import tw.local.orbitphone.Wire;

final class Remote {
    static final long VALID_MS=120000;
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static final ScheduledExecutorService timers=Executors.newSingleThreadScheduledExecutor();
    private static final ExecutorService opening=new ThreadPoolExecutor(3,3,0,TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(8));
    private static final ExecutorService readers=Executors.newCachedThreadPool();
    private static final ExecutorService events=Executors.newSingleThreadExecutor();
    private static Remote active;
    private static volatile Map<String,String> grants=Collections.emptyMap();
    private static OrbitIME ime;
    private static String token;
    static Runnable observer;
    private static void notifyList(){if(observer!=null)observer.run();}
    static Map<String,String> phones(){return grants;}
    static boolean online(String key){return active!=null&&active.channels.containsKey(key);}
    static String key(){
        if(active!=null&&active.issued!=null)return active.issued;
        return grants.isEmpty()?null:grants.keySet().iterator().next();
    }
    static boolean restore(Context c){
        if(grants.isEmpty()){
            try{grants=Collections.unmodifiableMap(PairStore.phones(c));}
            catch(IllegalStateException e){return false;}
        }
        if(!grants.isEmpty())ensure();
        return true;
    }
    static boolean save(Context c,Map<String,String> next){
        if(!PairStore.savePhones(c,next))return false;
        grants=Collections.unmodifiableMap(new LinkedHashMap<>(next));
        if(active!=null){
            for(String id:new ArrayList<>(active.channels.keySet()))
                if(!grants.containsKey(id))active.disconnect(id,"REVOKED");
            active.receipts.keySet().retainAll(grants.keySet());
            active.latest.keySet().retainAll(grants.keySet());
            stopIfUnused();
        }
        notifyList();
        return true;
    }
    static void configure(String value){
        if(active!=null)active.shutdown();
        grants=value==null?Collections.emptyMap():Collections.singletonMap(value,"手機 1");
        ime=null;token=null;
    }
    private static Remote ensure(){
        if(active==null){
            active=new Remote();
            worker.execute(active::listen);
        }
        return active;
    }
    private static void stopIfUnused(){
        if(active!=null&&grants.isEmpty()&&active.pairing==null)active.shutdown();
    }
    static void stopInput(){
        ime=null;token=null;
        if(active!=null)active.receipts.clear();
        changed();
    }
    static void start(OrbitIME keyboard){
        ime=keyboard;token=Wire.token();
        if(!grants.isEmpty())ensure();
        if(active!=null)active.receipts.clear();
        changed();
    }
    interface Pairing {
        default boolean persist(String value){return true;}
        default boolean persist(String value,String label){return persist(value);}
        default void storageFailed(){unavailable();}
        void paired();
        void unavailable();
    }
    static String invite(Pairing callback){return invite(callback,"電視");}
    static String invite(Pairing callback,String name){
        Remote r=ensure();
        r.pairing=callback;r.name=name;r.issued=null;r.storageFailed=false;
        r.expires=SystemClock.elapsedRealtime()+VALID_MS;
        r.ticket=Wire.token();
        return r.ticket;
    }
    static void endInvite(Pairing callback){
        if(active==null||active.pairing!=callback)return;
        active.ticket=null;active.pairing=null;active.issued=null;
        stopIfUnused();
    }
    static boolean awaitingScan(Pairing callback){
        return active!=null&&active.pairing==callback&&active.issued==null&&!active.storageFailed;
    }
    private volatile String ticket;
    private String issued,name;
    private Pairing pairing;
    private long expires;
    private boolean storageFailed;
    private volatile boolean closed;
    private volatile ServerSocket listener;
    private final Discovery discovery=new Discovery();
    private final Set<Socket> pending=ConcurrentHashMap.newKeySet();
    // These maps and all editor operations belong to the main thread.
    private final Map<String,Wire> channels=new HashMap<>();
    private final Map<String,Long> latest=new HashMap<>();
    private final Map<String,String> states=new HashMap<>();
    private final Map<String,LinkedHashMap<String,String>> receipts=new HashMap<>();
    private static void close(Closeable c){
        try{c.close();}catch(IOException e){android.util.Log.w("Orbit","Socket close failed",e);}
    }
    private void disconnect(String id,String reason){
        Wire wire=channels.remove(id);
        states.remove(id);
        if(wire==null)return;
        timers.schedule(wire::close,150,TimeUnit.MILLISECONDS);
        events.execute(()->{
            try{wire.send("STATE "+reason);}
            catch(IOException|GeneralSecurityException ignored){/* peer already gone */}
            finally{wire.close();}
        });
    }
    private void shutdown(){
        active=null;closed=true;
        if(listener!=null)close(listener);
        discovery.close();
        for(Socket s:pending)close(s);
        for(String id:new ArrayList<>(channels.keySet()))disconnect(id,"REVOKED");
    }
    private void listen(){
        try(ServerSocket server=new ServerSocket()){
            listener=server;
            if(closed)return;
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(Wire.PORT),12);
            discovery.start(()->grants.keySet());
            long order=0;
            while(!closed){
                Socket s=server.accept();
                long seq=++order;
                pending.add(s);
                if(closed){close(s);return;}
                ScheduledFuture<?> expire=timers.schedule(()->close(s),5,TimeUnit.SECONDS);
                try{opening.execute(()->open(s,seq,expire));}
                catch(RejectedExecutionException busy){expire.cancel(false);pending.remove(s);close(s);}
            }
        }catch(IOException|SecurityException e){
            main.post(()->{
                if(active!=this)return;
                Pairing callback=pairing;
                shutdown();
                if(callback!=null)callback.unavailable();
                if(ime!=null){ime.hint="手機連線失敗，請重新開啟鍵盤";ime.refresh();}
                notifyList();
            });
        }finally{discovery.close();}
    }
    private void finishPairing(boolean success){finishPairing(ticket,success);}
    private void finishPairing(String current,boolean success){
        main.post(()->{
            if(active!=this||pairing==null||!Objects.equals(ticket,current))return;
            Pairing callback=pairing;
            if(issued!=null&&!grants.containsKey(issued)){
                Map<String,String> next=new LinkedHashMap<>(grants);
                next.put(issued,"手機 "+(next.size()+1));
                grants=Collections.unmodifiableMap(next);
            }
            endInvite(callback);
            if(storageFailed)callback.storageFailed();
            else if(success)callback.paired();
            else callback.unavailable();
        });
    }
    private String pair(String id,String request){
        if(!id.equals(ticket)||pairing==null||issued!=null||storageFailed||
                SystemClock.elapsedRealtime()>=expires||
                !(request.equals("PAIR")||request.startsWith("PAIR\n")))return "OFF";
        String label=request.length()>5?Invite.cleanLabel(request.substring(5),40):"";
        String candidate=Wire.token();
        if(!pairing.persist(candidate,label)){storageFailed=true;return "STORE_FAILED";}
        issued=candidate;
        return "PAIRED "+candidate+"\n"+(name==null||name.isEmpty()?"電視":name);
    }
    private void open(Socket s,long order,ScheduledFuture<?> expire){
        boolean transferred=false;
        try{
            s.setSoTimeout(2500);
            List<String> keys=new ArrayList<>(grants.keySet());
            String invite=ticket;
            if(invite!=null)keys.add(invite);
            if(keys.isEmpty()||closed)return;
            Wire wire=new Wire(s,keys.get(0),true);
            String first=wire.receiveFirst(keys);
            String id=keys.get(wire.authenticatedIndex());
            if(id.equals(invite)){
                String result=dispatch(s,()->pair(id,first));
                boolean success=false;
                try{wire.send(result);success=true;}
                finally{
                    if(id.equals(ticket)&&(result.startsWith("PAIRED ")||result.equals("STORE_FAILED")))
                        finishPairing(id,success);
                }
                return;
            }
            if(!first.equals("CHECK")){
                wire.send(dispatch(s,()->execute(id,first)));
                return;
            }
            s.setSoTimeout(Wire.IDLE_TIMEOUT_MS);
            String accepted=dispatch(s,()->{
                if(!grants.containsKey(id))return "REVOKED";
                if(order<latest.getOrDefault(id,0L))return status();
                latest.put(id,order);
                Wire previous=channels.put(id,wire);
                if(previous!=null)previous.close();
                String state=status();
                states.put(id,state);
                pending.remove(s);
                // Publish the channel before acknowledging it, in the same order as later pushes.
                events.execute(()->{
                    try{wire.send(state);}
                    catch(IOException|GeneralSecurityException e){wire.close();}
                });
                notifyList();
                return "OK";
            });
            if(!accepted.equals("OK")){wire.send(accepted);return;}
            transferred=true;
            readers.execute(()->serve(s,id,wire));
        }catch(IOException|GeneralSecurityException ignored){/* incomplete or unauthorized handshake */}
        finally{expire.cancel(false);pending.remove(s);if(!transferred)close(s);}
    }
    private void serve(Socket socket,String id,Wire wire){
        try{
            while(!closed){
                String message=wire.receive();
                String result=dispatch(socket,()->channels.get(id)!=wire?"REVOKED":
                    message.equals("PING")?"PONG":execute(id,message));
                if(result.equals("REVOKED"))return;
                wire.send(result);
            }
        }catch(IOException|GeneralSecurityException ignored){/* reconnect keeps this editor's receipts */}
        finally{
            if(!closed)wire.close();
            main.post(()->{
                if(channels.remove(id,wire)){states.remove(id);notifyList();}
            });
        }
    }
    private static String status(){return ime==null?"OFF":ime.receivePhone(token,"CHECK");}
    static void changed(){
        Remote r=active;
        if(r==null||r.channels.isEmpty())return;
        String state=status();
        r.channels.forEach((id,wire)->{
            if(state.equals(r.states.put(id,state)))return;
            events.execute(()->{
                if(r.closed)return;
                try{wire.send("STATE "+state);}
                catch(IOException|GeneralSecurityException e){wire.close();}
            });
        });
    }
    private String execute(String key,String request){
        if(!grants.containsKey(key))return "REVOKED";
        if(request.equals("CHECK"))return status();
        if(request.length()<34||request.charAt(32)!=' ')return "FAILED";
        String id=request.substring(0,32);
        if(!id.matches("[0-9a-f]{32}"))return "FAILED";
        if(ime==null)return id+" OFF";
        String command=request.substring(33);
        if(!command.startsWith("TEXT "+token+"\n")&&!command.startsWith("EDIT "+token+"\n"))
            return id+" STALE";
        LinkedHashMap<String,String> history=receipts.computeIfAbsent(key,k->new LinkedHashMap<>());
        String result=history.get(id);
        if(result==null){
            history.put(id,"UNKNOWN");
            result=ime.receivePhone(token,command);
            history.put(id,result);
            if(history.size()>128)history.remove(history.keySet().iterator().next());
        }
        return id+" "+result;
    }
    private String dispatch(Socket source,Callable<String> action){
        FutureTask<String> task=new FutureTask<>(()->active==this&&!source.isClosed()?action.call():"OFF");
        main.post(task);
        try{return task.get(2,TimeUnit.SECONDS);}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(ExecutionException|TimeoutException e){android.util.Log.w("Orbit","Remote input not confirmed");}
        task.cancel(false);close(source);return "FAILED";
    }
}
