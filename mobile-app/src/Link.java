package tw.local.orbitphone;

import java.io.*;
import java.net.*;
import java.security.GeneralSecurityException;
import java.util.concurrent.*;

/** Session work runs on the control thread. A rejected send reports STALE on its caller. */
final class Link {
    interface Listener {
        void state(String host,String status);
        void result(String reply);
        void interrupted();
    }
    private final ScheduledExecutorService control=Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService io=Executors.newFixedThreadPool(4);
    private final Listener listener;
    private final String secret;
    private String host,ready,request,target,id;
    private Wire wire;
    private int attempt,failures;
    private boolean retried,resuming;
    private volatile boolean stopped;
    private ScheduledFuture<?> retry,deadline,heartbeat,pongTimeout;
    private long lastActivity;

    Link(String host,String secret,Listener listener){
        this.host=host;
        this.secret=secret;
        this.listener=listener;
    }
    void start(){post(this::connect);}
    void networkChanged(){
        post(()->{
            failures=0;
            disconnect("CONNECTING");
            if(retry!=null)retry.cancel(false);
            connect();
        });
    }
    synchronized void stop(){
        if(stopped)return;
        stopped=true;
        control.execute(()->{
            if(wire!=null)wire.close();
            io.shutdownNow();
            control.shutdownNow();
        });
    }
    // Accepted work must be queued before stop's executor cleanup.
    private synchronized boolean post(Runnable task){
        if(stopped)return false;
        try{control.execute(task);return true;}
        catch(RejectedExecutionException closed){return false;}
    }
    private void connect(){
        if(stopped)return;
        int n=++attempt;
        String cached=host;
        if(!cached.isEmpty())io.execute(()->dial(n,cached));
        control.schedule(()->{
            if(n!=attempt||wire!=null||stopped)return;
            io.execute(()->{
                try{
                    String found=Discovery.find(secret);
                    if(!found.equals(cached))post(()->{
                        if(n==attempt&&wire==null&&!stopped)io.execute(()->dial(n,found));
                    });
                }catch(IOException|GeneralSecurityException|SecurityException unavailable){
                    // The cached address can still work on networks without broadcasts.
                }
            });
        },cached.isEmpty()?0:100,TimeUnit.MILLISECONDS);
        retry=control.schedule(()->disconnect("WAITING"),1400,TimeUnit.MILLISECONDS);
    }
    private void dial(int n,String address){
        try(Socket socket=new Socket()){
            socket.connect(new InetSocketAddress(address,Wire.PORT),600);
            socket.setSoTimeout(850);
            Wire candidate=new Wire(socket,secret,false);
            candidate.send("CHECK");
            String initial=candidate.receive();
            if(!validState(initial))return;
            socket.setSoTimeout(Wire.IDLE_TIMEOUT_MS);
            if(!post(()->{
                if(stopped||n!=attempt||wire!=null){candidate.close();return;}
                if(retry!=null)retry.cancel(false);
                wire=candidate;
                host=address;
                if(initial.equals("OFF")){disconnect(initial);return;}
                failures=0;
                activity();
                state(initial);
                if(resuming){
                    resuming=false;
                    if(!target.equals(ready))finish("UNKNOWN");
                    else write(request);
                }
            }))return;
            while(!stopped){
                String event=candidate.receive();
                if(!post(()->{if(wire==candidate)receive(event);}))return;
            }
        }catch(IOException|GeneralSecurityException|SecurityException lost){
            post(()->{if(n==attempt&&wire!=null&&host.equals(address))disconnect("DISCONNECTED");});
        }
    }
    static int interval(long idleMs){
        return idleMs>=60000?10000:idleMs>=10000?3000:1000;
    }
    private void activity(){
        lastActivity=System.nanoTime();
        schedulePing();
    }
    private void schedulePing(){
        if(heartbeat!=null)heartbeat.cancel(false);
        long idle=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-lastActivity);
        heartbeat=control.schedule(()->{
            if(wire==null||stopped||request!=null)return;
            write("PING");
            pongTimeout=control.schedule(()->disconnect("DISCONNECTED"),2200,TimeUnit.MILLISECONDS);
        },interval(idle),TimeUnit.MILLISECONDS);
    }
    private void write(String message){
        Wire current=wire;
        if(current==null||stopped)return;
        io.execute(()->{
            try{current.send(message);}
            catch(IOException|GeneralSecurityException lost){
                post(()->{if(wire==current)disconnect("DISCONNECTED");});
            }
        });
    }
    private void disconnect(String reason){
        if(stopped)return;
        ++attempt;
        ready=null;
        if(retry!=null)retry.cancel(false);
        if(heartbeat!=null)heartbeat.cancel(false);
        if(pongTimeout!=null)pongTimeout.cancel(false);
        if(wire!=null){wire.close();wire=null;}
        listener.state(host,reason);
        if(request!=null){
            listener.interrupted();
            if(retried||reason.equals("OFF")||reason.equals("REVOKED"))finish("UNKNOWN");
            else{
                retried=resuming=true;
                if(deadline!=null)deadline.cancel(false);
                deadline=control.schedule(()->finish("UNKNOWN"),2900,TimeUnit.MILLISECONDS);
            }
        }
        if(reason.equals("REVOKED")){stop();return;}
        int delay=Math.min(1000,100<<Math.min(4,failures++));
        retry=control.schedule(this::connect,delay,TimeUnit.MILLISECONDS);
    }
    private static boolean validState(String status){return status.matches("READY [0-9a-f]{32}\\n[^\\n]+\\n[^\\n]+\\n[^\\n]+|BUSY|OFF|BLOCKED");}
    private void state(String status){
        if(status.equals("OFF")||status.equals("REVOKED")){disconnect(status);return;}
        if(!validState(status)){disconnect("DISCONNECTED");return;}
        ready=status.startsWith("READY ")?status.substring(6,38):null;
        listener.state(host,status);
    }
    private void receive(String event){
        if(event.equals("PONG")){
            if(pongTimeout!=null)pongTimeout.cancel(false);
            schedulePing();
            return;
        }
        if(event.startsWith("STATE ")){state(event.substring(6));return;}
        if(request!=null&&id!=null&&event.startsWith(id+" "))finish(event.substring(33));
        else disconnect("DISCONNECTED");
    }
    void send(String editor,String command){
        if(!post(()->{
            if(stopped||!editor.equals(ready)||wire==null){listener.result("STALE");return;}
            target=editor;
            if(heartbeat!=null)heartbeat.cancel(false);
            if(pongTimeout!=null)pongTimeout.cancel(false);
            id=Wire.token();
            request=id+" "+command;
            retried=false;
            write(request);
            deadline=control.schedule(()->{
                if(wire==null)finish("UNKNOWN");
                else disconnect("DISCONNECTED");
            },2300,TimeUnit.MILLISECONDS);
        }))listener.result("STALE");
    }
    private void finish(String result){
        resuming=false;
        if(deadline!=null)deadline.cancel(false);
        boolean current=ready==null||ready.equals(target);
        request=target=id=null;
        if(current&&("BLOCKED".equals(result)||"OFF".equals(result)))state(result);
        if(wire!=null)activity();
        listener.result(result);
    }
}
