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
        Match(String[] words,BitSet allowed){this.words=words;this.allowed=allowed;}
    }
    final Map<Character,List<String>> buckets=new HashMap<>();
    final Map<String,String[]> follow=new HashMap<>();
    Words(InputStream in)throws IOException{
        BufferedReader r=new BufferedReader(new InputStreamReader(in,"UTF-8"));
        for(String line;(line=r.readLine())!=null;){
            char c=line.charAt(0);
            if(phoneme(c))buckets.computeIfAbsent(c,k->new ArrayList<>()).add(line);
            else follow.put(line.substring(0,1),line.substring(2).split(" "));
        }
    }
    String[] find(String key){return follow.getOrDefault(key,NONE);}
    static int match(String code,String line){
        int i=0;
        for(int j=0;j<code.length();j++){
            char c=code.charAt(j);
            if(tone(line.charAt(i))&&!tone(c))i++;
            if(line.charAt(i)!=c)return -1;
            i++;
        }
        return i;
    }
    Match lookup(String code){
        BitSet next=new BitSet();
        if(code.isEmpty()){
            for(char c:buckets.keySet())next.set(c);
            return new Match(NONE,next);
        }
        LinkedHashSet<String> exact=new LinkedHashSet<>(),more=new LinkedHashSet<>();
        for(String line:buckets.getOrDefault(code.charAt(0),Collections.emptyList())){
            int i=match(code,line);
            if(i<0)continue;
            if(tone(line.charAt(i)))next.set(line.charAt(i++));
            if(line.charAt(i)==' ')exact.add(line.substring(i+1));
            else{
                next.set(line.charAt(i));
                if(more.size()<48)more.add(line.substring(line.indexOf(' ')+1));
            }
        }
        more.removeAll(exact);
        ArrayList<String> result=new ArrayList<>(exact);
        result.addAll(more);
        return new Match(result.toArray(NONE),next);
    }
    String[] candidates(String s){return lookup(s).words;}
    static String[] rank(String[] base,java.util.function.ToIntFunction<String> count){
        // Stable sort preserves the dictionary ranking for ties.
        String[] a=base.clone();
        Map<String,Integer> hits=new HashMap<>();
        for(String word:a)hits.put(word,count.applyAsInt(word));
        Arrays.sort(a,(x,y)->Integer.compare(hits.get(y),hits.get(x)));
        return a;
    }
}
