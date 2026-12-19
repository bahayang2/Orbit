package tw.local.orbitphone;

import java.util.Locale;

public final class Invite {
    public final String address;
    final String ticket;
    public String name="";
    private static final String PREFIX="ORBIT:1:";

    public Invite(String address,String ticket){
        this.address=address;
        this.ticket=ticket;
    }
    public String encode(){
        return PREFIX+address+":"+Wire.PORT+":"+ticket.toUpperCase(Locale.ROOT);
    }
    public static Invite parse(String text){
        if(text==null||text.length()>80||!text.startsWith(PREFIX))return null;
        String[] parts=text.substring(PREFIX.length()).split(":",-1);
        if(parts.length!=3||!parts[1].equals(String.valueOf(Wire.PORT))||
                !parts[2].matches("[0-9A-F]{32}"))return null;
        String[] ip=parts[0].split("\\.",-1);
        if(ip.length!=4)return null;
        for(String part:ip)
            if(!part.matches("0|[1-9][0-9]{0,2}")||Integer.parseInt(part)>255)return null;
        int first=Integer.parseInt(ip[0]),second=Integer.parseInt(ip[1]);
        if(first!=10&&!(first==172&&second>=16&&second<=31)&&!(first==192&&second==168))return null;
        return new Invite(parts[0],parts[2]);
    }
    public String exchange()throws java.io.IOException,java.security.GeneralSecurityException{
        String reply=Wire.request(address,ticket,"PAIR");
        if("STORE_FAILED".equals(reply))return reply;
        int split=reply.indexOf('\n');
        String secret=split<0?reply:reply.substring(0,split);
        if(!secret.matches("PAIRED [0-9a-f]{32}"))throw new java.io.IOException("Pairing rejected");
        name=clean(split<0?"":reply.substring(split+1));
        return secret.substring(7);
    }
    private static String clean(String value){
        String text=value.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]"," ").trim();
        if(text.isEmpty())return "電視";
        return text.codePointCount(0,text.length())>40
            ?text.substring(0,text.offsetByCodePoints(0,40)):text;
    }
}
