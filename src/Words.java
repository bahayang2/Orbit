package tw.local.orbitime;

import java.io.*;
import java.util.*;

// A frequency-ordered bucket per initial. Tone marks may be omitted, never contradicted.
final class Words {
    static final String[] NONE={};
    static final String TONES="ˊˇˋ˙";
    static boolean phoneme(char c){return c>='ㄅ'&&c<='ㄩ';}
    static boolean tone(char c){return TONES.indexOf(c)>=0;}
    static final class Match {
        final String[] words;
        final BitSet allowed;
        final int exactCount;
        Match(String[] words,BitSet allowed,int exactCount){
            this.words=words;this.allowed=allowed;this.exactCount=exactCount;
        }
        // A learned prediction may precede an exact match; never auto-commit the prediction.
        String firstExact(String[] ranked){
            if(ranked==words)return words[0];
            for(String candidate:ranked)
                for(int i=0;i<exactCount;i++)if(words[i].equals(candidate))return candidate;
            throw new IllegalStateException("Missing exact candidate");
        }
    }
    final Map<Character,List<String>> buckets=new HashMap<>();
    private final Map<Integer,List<String>> pairs=new HashMap<>();
    // Only cache dictionary matches. Learning is applied afresh on every key.
    private final Map<String,Match> recent=new LinkedHashMap<String,Match>(32,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,Match> eldest){
            return size()>32;
        }
    };
    final Map<String,String[]> follow=new HashMap<>();
    private final Media media;
    Words(InputStream in)throws IOException{this(in,null);}
    Words(InputStream in,Media media)throws IOException{
        this.media=media;
        BufferedReader r=new BufferedReader(new InputStreamReader(in,"UTF-8"));
        for(String line;(line=r.readLine())!=null;){
            if(line.length()<2)continue;
            char c=line.charAt(0);
            if(phoneme(c)){
                int at=tone(line.charAt(1))?2:1;
                int space=line.indexOf(' ');
                if(space<at||space==line.length()-1)continue;
                buckets.computeIfAbsent(c,k->new ArrayList<>()).add(line);
                // The second typed sound can skip a tone on the first syllable.
                if(at==2)pairs.computeIfAbsent(pair(c,line.charAt(1)),k->new ArrayList<>()).add(line);
                char second=line.charAt(at);
                if(phoneme(second))pairs.computeIfAbsent(pair(c,second),k->new ArrayList<>()).add(line);
            }
            else if(line.length()>2&&line.charAt(1)==' ')follow.put(line.substring(0,1),line.substring(2).split(" "));
        }
    }
    private static int pair(char first,char second){return (first<<16)|second;}
    String[] find(String word){
        String[] context=media==null?null:media.follow(word);
        if(context!=null&&!media.isTopic(word))return context;
        String[] common=word.isEmpty()?NONE:follow.getOrDefault(word.substring(word.length()-1),NONE);
        if(context==null)return common;
        // Keep the original last-character suggestions after the topic page.
        Set<String> merged=new LinkedHashSet<>(Arrays.asList(context));
        Collections.addAll(merged,common);
        return merged.toArray(NONE);
    }
    // The source ranks characters across all readings. Correct known biases only
    // for these exact inputs, before applying the user's learned ranking.
    private static String preferred(String code){
        switch(code){
            case "ㄅㄚˋ":return "爸";
            case "ㄇㄚ":return "媽";
            default:return null;
        }
    }
    boolean startsNext(Match current,char c){
        return current.exactCount>0&&!current.allowed.get(c)&&buckets.containsKey(c);
    }
    static int match(String code,String line){
        int i=0;
        for(int j=0;j<code.length();j++){
            if(i>=line.length())return -1;
            char c=code.charAt(j);
            if(tone(line.charAt(i))&&!tone(c)){
                if(++i>=line.length())return -1;
            }
            if(line.charAt(i)!=c)return -1;
            i++;
        }
        return i;
    }
    Match lookup(String code){
        Match cached=recent.get(code);
        if(cached!=null)return cached;
        Match result=search(code);
        if(code.isEmpty()||result.words.length>0)recent.put(code,result);
        return result;
    }
    private Match search(String code){
        BitSet next=new BitSet();
        if(code.isEmpty()){
            for(char c:buckets.keySet())next.set(c);
            return new Match(NONE,next,0);
        }
        LinkedHashSet<String> exact=new LinkedHashSet<>(),more=new LinkedHashSet<>();
        char firstSound=code.charAt(0);
        List<String> lines=code.length()>1&&(phoneme(code.charAt(1))||tone(code.charAt(1)))
                ?pairs.getOrDefault(pair(firstSound,code.charAt(1)),Collections.emptyList())
                :buckets.getOrDefault(firstSound,Collections.emptyList());
        for(String line:lines){
            int i=match(code,line);
            if(i<0||i>=line.length())continue;
            if(tone(line.charAt(i)))next.set(line.charAt(i++));
            if(line.charAt(i)==' ')exact.add(line.substring(i+1));
            else{
                next.set(line.charAt(i));
                if(more.size()<48)more.add(line.substring(line.indexOf(' ')+1));
            }
        }
        Media.Results tv=media==null?null:media.search(code,next);
        if(tv!=null)exact.addAll(tv.exact);
        more.removeAll(exact);
        ArrayList<String> result=new ArrayList<>(exact);
        String first=preferred(code);
        if(first!=null&&result.remove(first))result.add(0,first);
        LinkedHashSet<String> ranked=new LinkedHashSet<>(result);
        if(tv!=null){
            ranked.addAll(tv.shortcuts);
            if(code.length()>=2){
                for(String word:tv.predictions){
                    ranked.add(word);
                    if(ranked.size()>=3)break;
                }
            }
        }
        ranked.addAll(more);
        if(tv!=null)ranked.addAll(tv.predictions);
        return new Match(ranked.toArray(NONE),next,exact.size());
    }
    String[] candidates(String s){return lookup(s).words;}
    static String[] rank(String[] base,java.util.function.ToIntFunction<String> count){
        // Stable sort preserves the dictionary ranking for ties.
        if(base.length<2)return base;
        Map<String,Integer> hits=new HashMap<>();
        for(String word:base){
            int n=count.applyAsInt(word);
            if(n!=0)hits.put(word,n);
        }
        if(hits.isEmpty())return base;
        String[] a=base.clone();
        Arrays.sort(a,(x,y)->Integer.compare(hits.getOrDefault(y,0),hits.getOrDefault(x,0)));
        return a;
    }
}
