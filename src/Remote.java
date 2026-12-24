package tw.local.orbitime;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.security.GeneralSecurityException;
import java.util.concurrent.*;
import tw.local.orbitphone.Wire;
import tw.local.orbitphone.PairStore;
import tw.local.orbitphone.Discovery;

final class Remote {
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static final ScheduledExecutorService timers=Executors.newSingleThreadScheduledExecutor();
    private static final ExecutorService events=Executors.newSingleThreadExecutor();
    private static final ExecutorService opening=new ThreadPoolExecutor(2,2,0,TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(4));
    private static final ExecutorService reader=Executors.newSingleThreadExecutor();
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static String key;
    private static Remote active;

    // Renewal must confirm a saved grant even while its reply is still in flight.
    static String key(){return active!=null&&active.issued!=null?active.issued:key;}
    static boolean restore(android.content.Context c){
        if(key!=null||active!=null)return true;
        try{key=PairStore.load(c);return true;}
        catch(IllegalStateException e){
            android.util.Log.w("Orbit","Pairing storage unavailable");
            return false;
        }
    }
    static final long VALID_MS=120000;
    interface Pairing {
        default boolean persist(String value){return true;}
        default void storageFailed(){unavailable();}
        void paired();
        void unavailable();
    }
    static String invite(Pairing callback){return invite(callback,"電視");}
    static String invite(Pairing callback,String name){
        configure(null);
        String ticket=Wire.token();
        active=new Remote(ticket,null,callback,name);
        worker.execute(active::listen);
        return ticket;
    }
    static void endInvite(Pairing callback){
        if(active!=null&&active.pairing==callback)stop();
    }
    static boolean awaitingScan(Pairing callback){
        return active!=null&&active.pairing==callback&&active.issued==null&&!active.storageFailed;
    }
    static void configure(String value){
        stop("REVOKED");
        key=value;
    }
    static void stopInput(){
        if(active!=null&&active.ime!=null)stop();
    }
    private static void stop(){stop("OFF");}
    private static void stop(String reason){
        if(active!=null){
            Remote old=active;
            active=null;
            synchronized(old){
                old.closed=true;
                for(Socket pending:old.pending)close(pending);
            }
            old.discovery.close();
            if(old.listener!=null)close(old.listener);
            Wire channel=old.channel;
            if(channel!=null){
                timers.schedule(channel::close,150,TimeUnit.MILLISECONDS);
                events.execute(()->{
                    try{channel.send("STATE "+reason);}
                    catch(IOException|GeneralSecurityException disconnected){/* EOF also ends the session */}
                    finally{channel.close();}
                });
            }
            if(old.client!=null)close(old.client);
        }
    }
    private static void close(Closeable resource){
        try{resource.close();}
        catch(IOException e){android.util.Log.w("Orbit","Remote socket close failed",e);}
    }
    static void start(OrbitIME ime){
        stopInput();
        if(key==null)return;
        Remote session=new Remote(key,ime,null,null);
        active=session;
        worker.execute(session::listen);
    }

    private final OrbitIME ime;
    private final Discovery discovery=new Discovery();
    private final String secret;
    private final Pairing pairing;
    private final String name;
    private final long expires=SystemClock.elapsedRealtime()+VALID_MS;
    private volatile String issued;
    private volatile boolean storageFailed;
    private final String token=Wire.token();
    private volatile boolean closed;
    private volatile ServerSocket listener;
    private volatile Socket client;
    private final java.util.Set<Socket> pending=new java.util.HashSet<>();
    private long accepted,connected;
    private volatile Wire channel;
    private String lastState;

    private Remote(String secret,OrbitIME ime,Pairing pairing,String name){
        this.secret=secret;
        this.ime=ime;
        this.pairing=pairing;
        this.name=name;
    }
    private void finishPairing(boolean success){
        main.post(()->{
            if(active!=this)return;
            // A failed reply does not undo the authorization already saved on the TV.
            configure(issued);
            if(storageFailed)pairing.storageFailed();
            else if(success)pairing.paired();
            else pairing.unavailable();
        });
    }
    private void listen(){
        if(closed)return;
        try(ServerSocket server=new ServerSocket()){
            listener=server;
            if(closed)return;
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(Wire.PORT),4);
            if(ime!=null)discovery.start(secret);
            while(!closed){
                Socket socket=server.accept();
                if(ime!=null){
                    openInput(socket,++accepted);
                    continue;
                }
                try{
                    client=socket;
                    if(closed)return;
                    socket.setSoTimeout(2500);
                    ScheduledFuture<?> expire=timers.schedule(()->close(socket),5,TimeUnit.SECONDS);
                    try{
                        Wire.reply(socket,secret,message->dispatch(socket,message));
                        if(issued!=null||storageFailed){finishPairing(issued!=null);return;}
                    }
                    catch(IOException|GeneralSecurityException invalid){
                        if(issued!=null||storageFailed){finishPairing(false);return;}
                    }finally{expire.cancel(false);}
                }finally{close(socket);client=null;}
            }
        }catch(IOException|SecurityException e){
            if(pairing!=null){finishPairing(false);return;}
            main.post(()->{
                if(active==this){
                    ime.hint="手機連線失敗，請重新開啟鍵盤";
                    ime.refresh();
                }
            });
        }finally{discovery.close();}
    }
    private synchronized void openInput(Socket socket,long order){
        if(closed){close(socket);return;}
        pending.add(socket);
        ScheduledFuture<?> expire=timers.schedule(()->close(socket),5,TimeUnit.SECONDS);
        try{opening.execute(()->readFirst(socket,order,expire));}
        catch(RejectedExecutionException busy){
            expire.cancel(false);pending.remove(socket);close(socket);
        }
    }
    private void readFirst(Socket socket,long order,ScheduledFuture<?> expire){
        boolean transferred=false;
        try{
            socket.setSoTimeout(2500);
            Wire wire=new Wire(socket,secret,true);
            String first=wire.receive();
            if(!first.equals("CHECK")){wire.send(dispatch(socket,first));return;}
            socket.setSoTimeout(Wire.IDLE_TIMEOUT_MS);
            String initial=dispatch(socket,"CHECK");
            wire.send(initial);
            synchronized(this){
                if(closed||order<connected||initial.equals("OFF")||socket.isClosed())return;
                expire.cancel(false);
                pending.remove(socket);
                connected=order;
                Wire previous=channel;
                channel=wire;
                if(previous!=null)previous.close();
                transferred=true;
                reader.execute(()->serve(socket,wire,initial));
            }
        }catch(IOException|GeneralSecurityException disconnected){
            return;
        }finally{
            expire.cancel(false);
            synchronized(this){pending.remove(socket);}
            if(!transferred)close(socket);
        }
    }
    private void serve(Socket socket,Wire wire,String initial){
        main.post(()->{
            if(channel==wire){lastState=initial;changed();}
        });
        try{
            while(!closed&&channel==wire){
                String message=wire.receive();
                if(closed||channel!=wire)return;
                wire.send(message.equals("PING")?"PONG":dispatch(socket,message));
            }
        }catch(IOException|GeneralSecurityException disconnected){
            // A new authenticated connection can resume this editor's receipt history.
        }finally{
            if(!closed)wire.close();
            main.post(()->{synchronized(this){if(channel==wire)channel=null;}});
        }
    }
    static void changed(){
        Remote r=active;
        if(r==null)return;
        Wire wire=r.channel;
        if(wire==null)return;
        String state=r.ime.receivePhone(r.token,"CHECK");
        if(state.equals(r.lastState))return;
        r.lastState=state;
        events.execute(()->{
            if(r.closed||r.channel!=wire)return;
            try{wire.send("STATE "+state);}
            catch(IOException|GeneralSecurityException e){wire.close();}
        });
    }
    // Owned by the IME thread and discarded with this editor. Never cache user text.
    private final java.util.LinkedHashMap<String,String> receipts=new java.util.LinkedHashMap<>();
    private String execute(String request){
        if(request.equals("CHECK"))return ime.receivePhone(token,request);
        if(request.length()<34||request.charAt(32)!=' ')return "FAILED";
        String id=request.substring(0,32);
        if(!id.matches("[0-9a-f]{32}"))return "FAILED";
        String command=request.substring(33);
        if(!command.startsWith("TEXT "+token+"\n")&&!command.startsWith("EDIT "+token+"\n"))
            return id+" STALE";
        String result=receipts.get(id);
        if(result==null){
            receipts.put(id,"UNKNOWN");
            result=ime.receivePhone(token,command);
            receipts.put(id,result);
            if(receipts.size()>128)receipts.remove(receipts.keySet().iterator().next());
        }
        return id+" "+result;
    }
    private String dispatch(Socket source,String request){
        FutureTask<String> task=new FutureTask<>(()->{
            if(active!=this||source.isClosed())return "OFF";
            if(pairing!=null){
                if(!request.equals("PAIR")||SystemClock.elapsedRealtime()>=expires)return "OFF";
                String candidate=Wire.token();
                if(!pairing.persist(candidate)){storageFailed=true;return "STORE_FAILED";}
                issued=candidate;
                return "PAIRED "+issued+"\n"+(name==null||name.isEmpty()?"電視":name);
            }
            return execute(request);
        });
        main.post(task);
        try{return task.get(2,TimeUnit.SECONDS);}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(ExecutionException|TimeoutException e){
            android.util.Log.w("Orbit","Remote input not confirmed");
        }
        task.cancel(false);
        close(source);
        return "FAILED";
    }
}
