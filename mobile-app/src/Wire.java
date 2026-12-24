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
    public static final int IDLE_TIMEOUT_MS=16000;
    public static boolean splitsPair(CharSequence text,int at){
        return at>0&&at<text.length()&&Character.isHighSurrogate(text.charAt(at-1))
                &&Character.isLowSurrogate(text.charAt(at));
    }
    static boolean validText(CharSequence text){
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);
            if(Character.isHighSurrogate(c)){
                if(++i==text.length()||!Character.isLowSurrogate(text.charAt(i)))return false;
            }else if(Character.isLowSurrogate(c))return false;
        }
        return true;
    }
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
    private SecretKeySpec key;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final byte[] challenge;
    private final Socket socket;
    private final boolean server;
    private long sent,received;
    private byte[] firstNonce;

    public Wire(Socket socket,String hex,boolean server)throws IOException{
        this.socket=socket;
        this.server=server;
        socket.setTcpNoDelay(true);
        key=decodeKey(hex);
        in=new DataInputStream(socket.getInputStream());
        out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        if(server){
            challenge=randomBytes(16);
            out.write(challenge);
            out.flush();
        }else{
            challenge=new byte[16];
            in.readFully(challenge);
        }
    }
    private static SecretKeySpec decodeKey(String hex)throws IOException{
        if(!hex.matches("[0-9a-fA-F]{32}"))throw new IOException("Invalid key");
        byte[] raw=new byte[16];
        for(int i=0;i<16;i++)raw[i]=(byte)Integer.parseInt(hex.substring(i*2,i*2+2),16);
        return new SecretKeySpec(raw,"AES");
    }
    private Cipher cipher(int mode,byte[] nonce)throws GeneralSecurityException{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode,key,new GCMParameterSpec(128,nonce));
        cipher.updateAAD(challenge);
        boolean writing=mode==Cipher.ENCRYPT_MODE;
        boolean fromTV=server==writing;
        long seq=writing?sent++:received++;
        cipher.updateAAD(ByteBuffer.allocate(10).put((byte)2).put((byte)(fromTV?1:0)).putLong(seq).array());
        if(!fromTV&&seq==0)firstNonce=nonce;
        else cipher.updateAAD(firstNonce);
        return cipher;
    }
    public synchronized void send(String message)throws IOException,GeneralSecurityException{
        byte[] nonce=randomBytes(12);
        byte[] data=cipher(Cipher.ENCRYPT_MODE,nonce).doFinal(message.getBytes(StandardCharsets.UTF_8));
        out.writeInt(data.length);
        out.write(nonce);
        out.write(data);
        out.flush();
    }
    public String receive()throws IOException,GeneralSecurityException{
        return receive(null);
    }
    // Older phones send no identifier. Authenticate the same first frame against the grant snapshot.
    private int authenticatedIndex;
    public int authenticatedIndex(){return authenticatedIndex;}
    public String receiveFirst(java.util.List<String> grants)throws IOException,GeneralSecurityException{
        if(!server||received!=0||grants.isEmpty())throw new IOException("Invalid handshake");
        return receive(grants);
    }
    private String receive(java.util.List<String> grants)throws IOException,GeneralSecurityException{
        int size=in.readInt();
        if(size<17||size>65728)throw new IOException("Invalid frame");
        byte[] nonce=new byte[12],data=new byte[size];
        in.readFully(nonce);
        in.readFully(data);
        byte[] clear;
        if(grants==null)clear=cipher(Cipher.DECRYPT_MODE,nonce).doFinal(data);
        else{
            for(int i=0;;i++){
                key=decodeKey(grants.get(i));
                received=0;
                try{clear=cipher(Cipher.DECRYPT_MODE,nonce).doFinal(data);}
                catch(javax.crypto.BadPaddingException invalid){
                    if(i+1==grants.size())throw invalid;
                    continue;
                }
                authenticatedIndex=i;
                break;
            }
        }
        return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(clear)).toString();
    }
    public void close(){
        try{socket.close();}catch(IOException ignored){/* already disconnected */}
    }
    public static String request(String address,String key,String message)throws IOException,GeneralSecurityException{
        try(Socket socket=new Socket()){
            socket.connect(new InetSocketAddress(address,PORT),3000);
            socket.setSoTimeout(5000);
            Wire wire=new Wire(socket,key,false);
            boolean command=message.startsWith("TEXT ")||message.startsWith("EDIT ");
            String prefix=command?token()+" ":"";
            wire.send(prefix+message);
            String reply=wire.receive();
            return reply.startsWith(prefix)?reply.substring(prefix.length()):reply;
        }
    }
    public static void reply(Socket socket,String key,Function<String,String> handler)
            throws IOException,GeneralSecurityException{
        Wire wire=new Wire(socket,key,true);
        wire.send(handler.apply(wire.receive()));
    }
}
