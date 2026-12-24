package tw.local.orbitphone;

import java.util.Locale;

public final class Invite {
    public final String address;
    final String ticket;
    public String name="";
    static final String SCHEME="ORBIT:";
    private static final String PREFIX=SCHEME+"1:";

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
        return exchange("");
    }
    public String exchange(String device)throws java.io.IOException,java.security.GeneralSecurityException{
        String model=cleanLabel(device==null?"":device,40);
        String reply=Wire.request(address,ticket,model.isEmpty()?"PAIR":"PAIR\n"+model);
        if("STORE_FAILED".equals(reply))return reply;
        int split=reply.indexOf('\n');
        String secret=split<0?reply:reply.substring(0,split);
        if(!secret.matches("PAIRED [0-9a-f]{32}"))throw new java.io.IOException("Pairing rejected");
        name=displayName(split<0?"":reply.substring(split+1));
        return secret.substring(7);
    }
    private static boolean space(char c){
        return c<=' '||Character.getType(c)==Character.SPACE_SEPARATOR;
    }
    static String trimName(String value){
        int start=0,end=value.length();
        while(start<end&&space(value.charAt(start)))start++;
        while(end>start&&space(value.charAt(end-1)))end--;
        return value.substring(start,end);
    }
    public static String cleanLabel(String value,int limit){
        String text=trimName(value.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]"," "));
        return text.codePointCount(0,text.length())>limit
            ?trimName(text.substring(0,text.offsetByCodePoints(0,limit))):text;
    }
    public static String displayName(String... names){
        for(String value:names){
            if(value==null)continue;
            String text=cleanLabel(value,40);
            if(!text.isEmpty())return text;
        }
        return "電視";
    }
}
