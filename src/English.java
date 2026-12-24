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
    private static final int LIMIT=48;
    private final Map<String,List<String>> prefixes=new HashMap<>();
    private final int size;
    private static class Builder {
        final Set<String> seen=new HashSet<>();
        final Map<Integer,List<String>> groups=new TreeMap<>();
        void add(String word,int level){
            if(!seen.add(word.toLowerCase(Locale.US)))return;
            // Lower frequency tier comes first, then shorter words, then spelling.
            int rank=(level<<16)+word.length();
            groups.computeIfAbsent(rank,k->new ArrayList<>()).add(word);
        }
    }
    English(InputStream in)throws IOException{
        Builder dictionary=new Builder();
        for(String w:ENDINGS)dictionary.add(w,0);
        for(String w:TOP)dictionary.add(w,1);
        BufferedReader r=new BufferedReader(new InputStreamReader(in,"UTF-8"));
        for(String line;(line=r.readLine())!=null;){
            int tab=line.indexOf('\t');
            if(tab>0)try{
                int level=Integer.parseInt(line.substring(tab+1));
                if(level>=0&&level<=32767)dictionary.add(line.substring(0,tab),level);
            }catch(NumberFormatException malformed){
                // Ignore a damaged frequency field instead of failing the whole dictionary.
            }
        }
        size=dictionary.seen.size();
        for(List<String> group:dictionary.groups.values()){
            group.sort(String.CASE_INSENSITIVE_ORDER);
            index(group);
        }
    }
    private void index(List<String> group){
        for(String word:group){
            if(word.length()<2)continue;
            int depth=Math.min(3,word.length()-1);
            String key=word.substring(0,depth).toLowerCase(Locale.US);
            for(int i=1;i<=depth;i++){
                List<String> bucket=prefixes.computeIfAbsent(key.substring(0,i),k->new ArrayList<>());
                if(i==3||bucket.size()<LIMIT)bucket.add(word);
            }
        }
    }
    int size(){return size;}
    String[] suggest(String typed){return suggest(typed,"");}
    String[] suggest(String typed,String previous){
        if(typed.isEmpty())return Words.NONE;
        String prefix=typed.toLowerCase(Locale.US);
        if(prefix.startsWith(".")||prefix.startsWith("@")){
            ArrayList<String> options=new ArrayList<>();
            String continuation="";
            if(prefix.equals(".")&&previous.startsWith(".")){
                String domain=previous.toLowerCase(Locale.US)+".";
                for(String ending:ENDINGS)if(ending.startsWith(domain)){
                    continuation=ending.substring(previous.length());
                    break;
                }
            }
            for(String word:ENDINGS){
                if(!word.startsWith(prefix)||word.length()<=prefix.length())continue;
                if(word.equals(continuation))options.add(0,word);
                else options.add(word);
            }
            return options.toArray(Words.NONE);
        }
        String key=prefix.substring(0,Math.min(3,prefix.length()));
        List<String> bucket=prefixes.get(key);
        if(bucket==null)return Words.NONE;
        if(prefix.length()<=3){
            if(bucket.size()<=LIMIT)return bucket.toArray(Words.NONE);
            // Indexing already excluded exact words and sorted each three-letter bucket.
            String[] top=new String[LIMIT];
            for(int i=0;i<LIMIT;i++)top[i]=bucket.get(i);
            return top;
        }
        ArrayList<String> matches=new ArrayList<>();
        for(String word:bucket){
            if(word.length()>prefix.length()&&word.regionMatches(true,0,prefix,0,prefix.length())){
                matches.add(word);
                if(matches.size()==LIMIT)break;
            }
        }
        return matches.toArray(Words.NONE);
    }
}
