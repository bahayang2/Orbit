package tw.local.orbitphone;

import java.io.IOException;
import java.net.*;
import java.security.*;
import java.util.Arrays;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import static java.nio.charset.StandardCharsets.US_ASCII;

public final class Discovery {
    private static byte[] tag(String key,String purpose,byte[] nonce)throws GeneralSecurityException{
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(US_ASCII),"HmacSHA256"));
        mac.update(purpose.getBytes(US_ASCII));
        return mac.doFinal(nonce);
    }
    private static byte[] query(String key,byte[] nonce)throws GeneralSecurityException{
        byte[] packet=Arrays.copyOf(nonce,64);
        System.arraycopy(tag(key,"OrbitFind1",nonce),0,packet,32,32);
        return packet;
    }
    private volatile boolean closed;
    private volatile DatagramSocket listener;
    public void start(String key){start(()->java.util.Collections.singleton(key));}
    public void start(java.util.function.Supplier<java.util.Set<String>> keys){
        new Thread(()->{
            try(DatagramSocket socket=new DatagramSocket(Wire.PORT)){
                listener=socket;
                while(!closed){
                    DatagramPacket p=new DatagramPacket(new byte[65],65);
                    socket.receive(p);
                    if(p.getLength()!=64||!p.getAddress().isSiteLocalAddress())continue;
                    byte[] nonce=Arrays.copyOf(p.getData(),32);
                    byte[] request=Arrays.copyOf(p.getData(),64);
                    for(String key:keys.get()){
                        if(!MessageDigest.isEqual(query(key,nonce),request))continue;
                        p.setData(tag(key,"OrbitHere1",nonce));
                        socket.send(p);
                        break;
                    }
                }
            }catch(IOException|GeneralSecurityException|SecurityException e){
                if(!closed)android.util.Log.w("Orbit","LAN discovery unavailable");
            }
        },"OrbitDiscovery").start();
    }
    public void close(){
        closed=true;
        if(listener!=null)listener.close();
    }
    public static String find(String key)throws IOException,GeneralSecurityException{
        return find(key,InetAddress.getByName("255.255.255.255"));
    }
    static String find(String key,InetAddress destination)throws IOException,GeneralSecurityException{
        try(DatagramSocket socket=new DatagramSocket()){
            socket.setBroadcast(true);
            return find(key,destination,socket);
        }
    }
    static String find(String key,InetAddress destination,DatagramSocket socket)throws IOException,GeneralSecurityException{
        byte[] nonce=Wire.token().getBytes(US_ASCII);
        byte[] packet=query(key,nonce);
        byte[] expected=tag(key,"OrbitHere1",nonce);
        DatagramPacket request=new DatagramPacket(packet,packet.length,destination,Wire.PORT);
        long start=System.nanoTime();
        for(int attempt=1;attempt<=2;attempt++){
            long end=start+attempt*400000000L;
            if(System.nanoTime()>=end)continue;
            socket.send(request);
            while(System.nanoTime()<end){
                DatagramPacket p=new DatagramPacket(new byte[33],33);
                socket.setSoTimeout((int)Math.max(1,(end-System.nanoTime()+999999)/1000000));
                try{socket.receive(p);}catch(SocketTimeoutException lost){break;}
                if(p.getLength()==32&&p.getAddress().isSiteLocalAddress()&&
                   MessageDigest.isEqual(expected,Arrays.copyOf(p.getData(),32)))
                    return p.getAddress().getHostAddress();
            }
        }
        throw new SocketTimeoutException();
    }
}
