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
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static String key;
    private static Remote active;

    static String key(){return key;}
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
    static String invite(Pairing callback){
        configure(null);
        String ticket=Wire.token();
        active=new Remote(ticket,null,callback);
        worker.execute(active::listen);
        return ticket;
    }
    static void endInvite(Pairing callback){
        if(active!=null&&active.pairing==callback)stop();
    }
    static void configure(String value){
        stop();
        key=value;
    }
    static void stopInput(){
        if(active!=null&&active.ime!=null)stop();
    }
    private static void stop(){
        if(active!=null){
            Remote old=active;
            active=null;
            old.closed=true;
            old.discovery.close();
            if(old.listener!=null)close(old.listener);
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
        Remote session=new Remote(key,ime,null);
        active=session;
        worker.execute(session::listen);
    }

    private final OrbitIME ime;
    private final Discovery discovery=new Discovery();
    private final String secret;
    private final Pairing pairing;
    private final long expires=SystemClock.elapsedRealtime()+VALID_MS;
    private volatile String issued;
    private volatile boolean storageFailed;
    private final String token=Wire.token();
    private volatile boolean closed;
    private volatile ServerSocket listener;
    private volatile Socket client;

    private Remote(String secret,OrbitIME ime,Pairing pairing){
        this.secret=secret;
        this.ime=ime;
        this.pairing=pairing;
    }
    private void finishPairing(boolean success){
        main.post(()->{
            if(active!=this)return;
            configure(success?issued:null);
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
                try(Socket socket=server.accept()){
                    client=socket;
                    if(closed)return;
                    socket.setSoTimeout(2500);
                    Runnable expire=()->close(socket);
                    main.postDelayed(expire,5000);
                    try{
                        Wire.reply(socket,secret,this::dispatch);
                        if(issued!=null||storageFailed){finishPairing(issued!=null);return;}
                    }
                    catch(IOException|GeneralSecurityException invalid){
                        if(issued!=null||storageFailed){finishPairing(false);return;}
                    }finally{main.removeCallbacks(expire);}
                }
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
    private String dispatch(String request){
        FutureTask<String> task=new FutureTask<>(()->{
            if(active!=this||client.isClosed())return "OFF";
            if(pairing!=null){
                if(!request.equals("PAIR")||SystemClock.elapsedRealtime()>=expires)return "OFF";
                String candidate=Wire.token();
                if(!pairing.persist(candidate)){storageFailed=true;return "STORE_FAILED";}
                issued=candidate;
                return "PAIRED "+issued;
            }
            return ime.receivePhone(token,request);
        });
        main.post(task);
        try{return task.get(2,TimeUnit.SECONDS);}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(ExecutionException|TimeoutException e){
            android.util.Log.w("Orbit","Remote input not confirmed");
        }
        task.cancel(false);
        close(client);
        return "FAILED";
    }
}
