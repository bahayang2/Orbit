package tw.local.orbitime;
import java.io.*;
import java.util.*;

final class English {
    static final String[] TOP=("YouTube Netflix Disney Spotify Chrome Google Android TV Twitch Prime Video Apple Music "+
        "HBO Max Plex VLC Kodi TikTok Kids Movies News Sports Media Player Weather Browser File Manager Firefox "+
        "Amazon Photos Home Store Search Bluetooth WiFi SmartTube Podcast Live Remote Games Maps Gmail "+
        "YouTube Music Disney+ YouTubeTV SmartTubeNext Chromecast PlayStation HDMI IPTV AirPlay").split(" ");
    static final String[] ENDINGS={".com",".tw",".com.tw",".net",".org",".edu.tw",".gov.tw",".io",".co",".tv",
            "@gmail.com","@outlook.com","@hotmail.com","@yahoo.com.tw","@icloud.com","@yahoo.com"};
    private final TreeMap<String,String> dictionary=new TreeMap<>();
    private void add(String word,int level){
        dictionary.putIfAbsent(word.toLowerCase(Locale.US),(char)(level+32)+word);
    }
    English(InputStream in)throws IOException{
        for(String w:ENDINGS)add(w,0);
        for(String w:TOP)add(w,1);
        BufferedReader r=new BufferedReader(new InputStreamReader(in,"UTF-8"));
        for(String line;(line=r.readLine())!=null;){
            int tab=line.indexOf('\t');
            if(tab>0)add(line.substring(0,tab),Integer.parseInt(line.substring(tab+1)));
        }
    }
    int size(){return dictionary.size();}
    String[] suggest(String typed){
        if(typed.isEmpty())return Words.NONE;
        String prefix=typed.toLowerCase(Locale.US);
        if(prefix.startsWith(".")||prefix.startsWith("@")){
            ArrayList<String> options=new ArrayList<>();
            for(String word:ENDINGS)if(word.startsWith(prefix)&&word.length()>prefix.length())options.add(word);
            return options.toArray(Words.NONE);
        }
        ArrayList<String> list=new ArrayList<>();
        for(Map.Entry<String,String> entry:dictionary.tailMap(prefix).entrySet()){
            if(!entry.getKey().startsWith(prefix))break;
            if(entry.getKey().length()>prefix.length())list.add(entry.getValue());
        }
        list.sort(Comparator.comparingInt((String s)->s.charAt(0)).thenComparingInt(String::length));
        String[] matches=new String[Math.min(48,list.size())];
        for(int i=0;i<matches.length;i++)matches[i]=list.get(i).substring(1);
        return matches;
    }
}
