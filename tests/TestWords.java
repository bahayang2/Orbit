package tw.local.orbitime;
import java.io.*;
import java.util.*;
public final class TestWords {
    public static void main(String[] args) throws Exception {
        Words words;
        try(InputStream in=new FileInputStream("asset/words.txt")) {words=new Words(in);}
        int total=0;
        for(String test:new String[]{"ㄓㄨㄥㄨㄣ 中文","ㄊㄞㄨㄢ 台灣","ㄉㄧㄢㄧㄥ 電影","ㄋㄧˇㄏㄠˇ 你好","ㄉㄧㄢˋㄕˋ 電視","ㄓㄨㄥ 中","ㄋㄧˇ 你","ㄅㄚˋ 爸","ㄅㄚˇ 把","ㄉㄨㄥˋㄏㄨㄚˋ 動畫"}){
            String[] pair=test.split(" ");
            for(int i=1;i<=pair[0].length();i++){
                String prefix=pair[0].substring(0,i);
                if(words.candidates(prefix).length==0)throw new AssertionError("missing "+prefix);
            }
            String[] results=words.candidates(pair[0]);
            if(!Arrays.asList(results).contains(pair[1]))throw new AssertionError(test);
            total++;
        }
        System.out.println(total+" candidate tests passed");
        if(words.lookup("ㄅ").allowed.get('ㄉ')||!words.lookup("ㄅ").allowed.get('ㄚ'))throw new AssertionError("next letter");
        if(Arrays.asList(words.candidates("ㄊㄞˊㄨㄢ")).contains("太晚"))throw new AssertionError("tone conflict");
        if(!Arrays.asList(words.candidates("ㄊㄞˊㄨㄢ")).contains("台灣"))throw new AssertionError("tone missing");
        String[] a=words.candidates("ㄧ");
        if(!Words.rank(a,w->w.equals("以")?2:0)[0].equals("以"))throw new AssertionError("ranking");
        int count=0;
        for(List<String> bucket:words.buckets.values())for(String line:bucket){
            String code=line.substring(0,line.indexOf(' '));
            if(Words.match(code,line)!=code.length())throw new AssertionError(code);
            if(Words.match(code.replaceAll("[ˊˇˋ˙]",""),line)<0)throw new AssertionError(code);
            count++;
        }
        System.out.println("tone and no-tone matches: "+count+", continuations: "+words.follow.size());
        System.out.println("yi choices: "+a.length+" pages: "+((a.length+23)/24));
        System.out.println("b choices for next char: "+words.lookup("ㄅ").allowed.cardinality());
        English en;
        try(InputStream in=new FileInputStream("asset/scowl-words.txt")){en=new English(in);}
        System.out.println("English unique entries including shortcuts: "+en.size());
        for(String pair:new String[]{"@ @gmail.com",". .com",". .tw","netf Netflix","you YouTube","televis television","andro Android","blu Bluetooth","keyb keyboard","astro astronomy"}){
            String[] q=pair.split(" ");
            if(!Arrays.asList(en.suggest(q[0])).contains(q[1]))throw new AssertionError(pair+" "+Arrays.toString(en.suggest(q[0])));
        }
        System.out.println("10 English checks passed");
    }
}
