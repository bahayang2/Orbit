package tw.local.orbitphone;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.function.Function;
import javax.crypto.Cipher;
import javax.crypto.spec.*;

public final class Wire {
    public static final int PORT=42861;
    public enum Edit {
        LEFT, RIGHT, BACKSPACE;
        public String request(String target){return "EDIT "+target+"\n"+name();}
        public static Edit parse(String target,String message){
            for(Edit edit:values())if(edit.request(target).equals(message))return edit;
            return null;
        }
    }
    private static final SecureRandom random=new SecureRandom();
    private static byte[] randomBytes(int size){
        byte[] bytes=new byte[size];
        random.nextBytes(bytes);
        return bytes;
    }
    public static String token(){
        StringBuilder s=new StringBuilder();
        for(byte b:randomBytes(16))s.append(Integer.toHexString(256+(b&255)).substring(1));
        return s.toString();
    }
    private final SecretKeySpec key;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final byte[] challenge;
    private byte[] requestNonce;

    private Wire(Socket socket,String hex,boolean server)throws IOException{
        if(!hex.matches("[0-9a-fA-F]{32}"))throw new IOException("Invalid key");
        byte[] raw=new byte[16];
        for(int i=0;i<16;i++)raw[i]=(byte)Integer.parseInt(hex.substring(i*2,i*2+2),16);
        key=new SecretKeySpec(raw,"AES");
        in=new DataInputStream(socket.getInputStream());
        out=new DataOutputStream(socket.getOutputStream());
        if(server){
            challenge=randomBytes(16);
            out.write(challenge);
        }else{
            challenge=new byte[16];
            in.readFully(challenge);
        }
    }
    private Cipher cipher(int mode,byte[] nonce)throws GeneralSecurityException{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode,key,new GCMParameterSpec(128,nonce));
        cipher.updateAAD(challenge);
        cipher.updateAAD(new byte[]{(byte)(requestNonce==null?1:2)});
        if(requestNonce!=null)cipher.updateAAD(requestNonce);
        requestNonce=nonce;
        return cipher;
    }
    private void send(String message)throws IOException,GeneralSecurityException{
        byte[] nonce=randomBytes(12);
        byte[] data=cipher(Cipher.ENCRYPT_MODE,nonce).doFinal(message.getBytes(StandardCharsets.UTF_8));
        out.writeInt(data.length);
        out.write(nonce);
        out.write(data);
    }
    private String receive()throws IOException,GeneralSecurityException{
        int size=in.readInt();
        if(size<17||size>65616)throw new IOException("Invalid frame");
        byte[] nonce=new byte[12],data=new byte[size];
        in.readFully(nonce);
        in.readFully(data);
        byte[] clear=cipher(Cipher.DECRYPT_MODE,nonce).doFinal(data);
        return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(clear)).toString();
    }
    public static String request(String address,String key,String message)throws IOException,GeneralSecurityException{
        return request(address,key,message,3000);
    }
    static String request(String address,String key,String message,int timeout)throws IOException,GeneralSecurityException{
        try(Socket socket=new Socket()){
            socket.connect(new InetSocketAddress(address,PORT),timeout);
            socket.setSoTimeout(5000);
            Wire wire=new Wire(socket,key,false);
            wire.send(message);
            return wire.receive();
        }
    }
    public static void reply(Socket socket,String key,Function<String,String> handler)
            throws IOException,GeneralSecurityException{
        Wire wire=new Wire(socket,key,true);
        wire.send(handler.apply(wire.receive()));
    }
}
