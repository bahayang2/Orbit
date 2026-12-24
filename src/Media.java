package tw.local.orbitime;

import java.io.*;
import java.util.*;

// The explicit syllable boundaries are essential: ㄒㄧㄢ can be one or two sounds.
final class Media {
    interface Assets { InputStream open(String file) throws IOException; }
    private final Map<Character,List<Entry>> index=new HashMap<>();
    private final Set<String> topics=new HashSet<>();
    private final Map<String,String[]> contexts=new HashMap<>();

    Media(Assets assets)throws IOException{
        Map<String,String[]> sounds=new LinkedHashMap<>(),links=new HashMap<>();
        Map<String,String> tags=new LinkedHashMap<>();
        for(String file:new String[]{"music","anime","cinema","tv","endings","continuations"}){
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(assets.open(file+".txt"),"UTF-8"))){
                for(String line;(line=reader.readLine())!=null;){
                    line=line.trim();
                    if(line.isEmpty())continue;
                    String[] f=line.split("\\s+");
                    if(file.equals("continuations")){
                        if(f.length<2)throw new IOException("Invalid continuation: "+line);
                        links.put(f[0],Arrays.copyOfRange(f,1,f.length));
                        continue;
                    }
                    int col=file.equals("endings")?0:1;
                    if(f.length<=col)throw new IOException("Invalid media line: "+line);
                    String word=f[col];
                    if(f.length!=word.length()+col+1)throw new IOException("Invalid reading: "+word);
                    sounds.put(word,Arrays.copyOfRange(f,col+1,f.length));
                    if(col==1)tags.put(word,f[0]);
                }
            }
        }
        sounds.forEach((word,reading)->add(new Entry(word,reading)));
        for(Map.Entry<String,String> item:tags.entrySet()){
            String word=item.getKey();
            String[] endings=links.getOrDefault(word,links.get("@"+item.getValue()));
            if(endings==null)continue;
            if(item.getValue().equals("主題"))topics.add(word);
            contexts.put(word,endings);
            for(String suffix:endings){
                if(suffix.equals("MV")||sounds.containsKey(word+suffix))continue;
                String[] tail=sounds.get(suffix);
                if(tail==null)throw new IOException("Missing reading: "+suffix);
                String[] joined=Arrays.copyOf(sounds.get(word),word.length()+tail.length);
                System.arraycopy(tail,0,joined,word.length(),tail.length);
                add(new Entry(word+suffix,joined));
            }
        }
    }
    private void add(Entry entry){
        index.computeIfAbsent(entry.sounds[0].charAt(0),k->new ArrayList<>()).add(entry);
    }
    boolean isTopic(String word){return topics.contains(word);}
    String[] follow(String word){return contexts.get(word);}

    // Share continuations with the normal reading, but never promote a shortcut
    // to an exact match: only complete, tone-compatible readings may auto-split.
    static final class Results {
        final Set<String> exact=new LinkedHashSet<>(),shortcuts=new LinkedHashSet<>(),
                predictions=new LinkedHashSet<>();
        final Words.Sounds next;
        Results(Words.Sounds next){this.next=next;}
    }
    Results search(String code,Words.Sounds next){
        Results hits=new Results(next);
        if(code.isEmpty())return hits;
        for(Entry e:index.getOrDefault(code.charAt(0),Collections.emptyList()))
            e.visit(code,0,0,false,hits);
        return hits;
    }

    private static final class Entry {
        final String word;
        final String[] sounds;
        Entry(String word,String[] sounds){this.word=word;this.sounds=sounds;}
        void visit(String code,int pos,int syllable,boolean shortened,Results hits){
            if(pos==code.length()){
                if(syllable==sounds.length){
                    (shortened?hits.shortcuts:hits.exact).add(word);
                }else{
                    hits.next.set(sounds[syllable].charAt(0));
                    predict(hits);
                }
                return;
            }
            if(syllable==sounds.length)return;
            String sound=sounds[syllable];
            int end=sound.length();
            char last=sound.charAt(end-1);
            boolean toned=Words.tone(last);
            if(toned)end--;
            if(code.charAt(pos)!=sound.charAt(0))return;
            if(end>1&&(syllable+1<sounds.length||pos+1==code.length()))
                visit(code,pos+1,syllable+1,true,hits);
            for(int i=1;i<end;i++){
                if(pos+i==code.length()){
                    hits.next.set(sound.charAt(i));
                    predict(hits);
                    return;
                }
                if(code.charAt(pos+i)!=sound.charAt(i))return;
            }
            pos+=end;
            if(toned){
                if(pos==code.length())hits.next.set(last);
                else if(code.charAt(pos)==last)pos++;
            }
            visit(code,pos,syllable+1,shortened,hits);
        }
        private void predict(Results hits){
            if(hits.predictions.size()<48)hits.predictions.add(word);
        }
    }
}
