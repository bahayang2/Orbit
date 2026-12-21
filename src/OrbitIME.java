package tw.local.orbitime;

import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.util.SparseBooleanArray;
import android.view.*;
import android.view.inputmethod.*;
import java.io.*;
import java.util.*;
import tw.local.orbitphone.Wire;
import tw.local.orbitphone.SpeechInput;

public class OrbitIME extends InputMethodService {
    private Words words;
    private English dictionary;
    private final SpeechInput speech=new SpeechInput(this);
    RemoteVoiceKey remoteMic;
    private KeyEvent voiceDown;
    private android.content.SharedPreferences style,history;
    boolean dynamic,personal,compactDigits,contrast;
    long pressStart;
    String contextWord="";
    int focusColor, textScale, heightScale, gapScale;
    private Words.Match reading;
    private String lastWord="",lastCode="",pendingCode="",correctionTail="";
    private int lastEnd=-1;
    private boolean learnedLast;
    boolean canReselect(){return !lastWord.isEmpty();}
    private void forgetSelection(){
        lastWord=lastCode=pendingCode="";
        lastEnd=-1;learnedLast=false;
    }
    private int endOfWord(String word){
        if(play)return cursor>=word.length()&&draft.startsWith(word,cursor-word.length())?cursor:-1;
        InputConnection ic=getCurrentInputConnection();
        if(ic==null)return -1;
        ExtractedTextRequest request=new ExtractedTextRequest();
        request.hintMaxChars=word.length()+1;
        ExtractedText text=ic.getExtractedText(request,0);
        if(text==null||text.text==null||text.selectionStart!=text.selectionEnd||
                text.selectionEnd<word.length()||text.selectionEnd>text.text.length())return -1;
        if(!word.contentEquals(text.text.subSequence(text.selectionEnd-word.length(),text.selectionEnd)))return -1;
        return text.startOffset+text.selectionEnd;
    }
    private boolean commitChoice(String word,boolean learn,String next){
        if(!emit(word)){hint="未能輸入，請重試";return false;}
        if(!secure&&!code.isEmpty()){
            if(learn)remember(word);
            int end=endOfWord(word);
            if(end>=0){
                lastEnd=end;lastWord=word;lastCode=code;pendingCode=next;
                learnedLast=learn&&personal;
            }
        }
        return true;
    }
    private void reselect(){
        if(!canReselect())return;
        String word=lastWord,original=lastCode,tail=pendingCode;
        boolean learned=learnedLast;
        int end=lastEnd;
        forgetSelection();
        if(secure||endOfWord(word)!=end){hint="游標已移動，無法重選";return;}
        if(play){
            draft=draft.substring(0,cursor-word.length())+draft.substring(cursor);
            cursor-=word.length();
        }else{
            InputConnection ic=getCurrentInputConnection();
            if(ic==null||!ic.deleteSurroundingText(word.length(),0)){
                hint="無法重選";return;
            }
        }
        code=original;
        if(learned){
            String key=countKey(word);
            int count=history.getInt(key,0);
            if(count<=1)history.edit().remove(key).apply();
            else history.edit().putInt(key,count-1).apply();
        }
        correctionTail=tail;
        readCode(original);
        board.openGrid();
    }
    void readStyle(){
        compactDigits=style.getBoolean("compact",false);
        contrast=style.getBoolean("contrast",false);
        dark=style.getBoolean("dark",false);
        dynamic=style.getBoolean("dynamic",true);
        focusColor=Customize.COLORS[Math.max(0,Math.min(3,style.getInt("focus",0)))];
        heightScale=Math.max(0,Math.min(3,style.getInt("height",1)));
        textScale=Math.max(0,Math.min(3,style.getInt("font",1)));
        gapScale=Math.max(0,Math.min(3,style.getInt("gap",1)));
    }
    private String countKey(String word){
        return Integer.toHexString((code+"|"+word).hashCode());
    }
    private void remember(String word){
        if(!personal||code.isEmpty())return;
        String id=countKey(word);
        int count=history.getInt(id,0);
        if(count>=9999)return;
        android.content.SharedPreferences.Editor edit=history.edit();
        if(count==0){
            Map<String,?> all=history.getAll();
            if(all.size()>=512){
                String rare=Collections.min(all.keySet(),Comparator.comparingInt(k->(Integer)all.get(k)));
                edit.remove(rare);
            }
        }
        edit.putInt(id,count+1).apply();
    }
    private void readCode(String value){
        code=value;page=0;
        reading=words.lookup(value);
        choices=personal?Words.rank(reading.words,w->history.getInt(countKey(w),0)):reading.words;
    }
    boolean blocked(String s){
        if(!dynamic||!zh||symbols||s.length()!=1)return false;
        char c=s.charAt(0);
        return (Words.phoneme(c)||Words.tone(c))&&reading!=null
                &&!reading.allowed.get(c)&&!words.startsNext(reading,c);
    }
    Board board;
    boolean sessionActive;
    boolean zh, shift, caps, symbols, secure, play, dark;
    String code="", draft="", english="", hint="";
    String[] choices=Words.NONE;
    int page=0, cursor=0;
    static final int COUNT=6;
    private final SparseBooleanArray held=new SparseBooleanArray();
    private boolean longAction, confirming,backDeleted;
    private int confirmKey,voiceKey=-1;
    private int direction, ticks, deleted;
    private final Runnable autoMove=new Runnable(){
        public void run(){
            if(direction==0||!isInputViewShown()||confirming)return;
            board.move(direction);
            board.postDelayed(this,++ticks<5?145:85);
        }
    };
    private void stopMove(){
        direction=0;
        if(board!=null)board.removeCallbacks(autoMove);
    }
    private final Runnable eraseLoop=new Runnable(){
        public void run(){
            if(confirming&&longAction&&isInputViewShown()&&board.key().equals("⌫")){
                erase();
                board.postDelayed(this,++deleted<5?140:70);
            }
        }
    };
    private final Runnable longPress=()->{
        if(!confirming||longAction||!isInputViewShown()||board.key().equals("語音"))return;
        if(speech.active()){speech.cancel();hint="";}
        longAction=true;
        if(board.expanded){board.closeGrid();return;}
        if(board.key().equals("⌫")){deleted=0;eraseLoop.run();}
        else if(board.key().equals("空白")||board.key().equals("語言"))switchLanguage();
        else if(choices.length>0)board.openGrid();
        else switchLanguage();
    };
    private void cancelPress(){
        if(board!=null){board.removeCallbacks(longPress);board.removeCallbacks(eraseLoop);}
        confirming=false;longAction=false;
        Remote.changed();
    }
    private final Runnable backDelete=()->{
        if(!held.get(KeyEvent.KEYCODE_BACK)||backDeleted||!isInputViewShown())return;
        backDeleted=true;
        erase();
    };
    private void releaseBack(){
        if(board!=null)board.removeCallbacks(backDelete);
        held.delete(KeyEvent.KEYCODE_BACK);
    }
    private void shortBack(){
        if(board.expanded)board.closeGrid();
        else if(!code.isEmpty()){clearCandidates();board.leaveCandidates();refresh();}
        else if(board.row==0){board.leaveCandidates();refresh();}
        else if(symbols){symbols=false;board.reset();refresh();}
        else requestHideSelf(0);
    }
    @Override public void onCreate(){
        super.onCreate();
        style=getSharedPreferences("style",0);history=getSharedPreferences("counts",0);
        readStyle();zh=style.getBoolean("zh",true);
        try(InputStream in=getAssets().open("words.txt");InputStream en=getAssets().open("scowl-words.txt")){
            words=new Words(in,new Media(getAssets()::open));reading=words.lookup("");
            dictionary=new English(en);
        }catch(IOException ex){android.util.Log.e("Orbit","Dictionary unavailable",ex);}
    }
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public boolean onEvaluateInputViewShown(){return true;}
    @Override public View onCreateInputView(){return board=new Board(this);}
    private void clearCandidates(){choices=Words.NONE;contextWord=english=code=correctionTail="";page=0;if(words!=null)reading=words.lookup("");}
    private void clearSession(){
        speech.cancel();voiceKey=-1;voiceDown=null;stopMove();cancelPress();releaseBack();held.clear();clearCandidates();draft=hint="";cursor=0;
        forgetSelection();shift=caps=symbols=false;
    }
    private InputConnection phoneTarget;
    private EditorInfo phoneEditor;
    private String phoneDescription;
    private static boolean privateEditor(EditorInfo info){
        return passwordEditor(info)||(info.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0;
    }
    private static boolean passwordEditor(EditorInfo info){
        int cls=info.inputType&InputType.TYPE_MASK_CLASS;
        int variation=info.inputType&InputType.TYPE_MASK_VARIATION;
        return (cls==InputType.TYPE_CLASS_NUMBER&&variation==InputType.TYPE_NUMBER_VARIATION_PASSWORD)||
            (cls==InputType.TYPE_CLASS_TEXT&&(variation==InputType.TYPE_TEXT_VARIATION_PASSWORD||
                variation==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD||
                variation==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
    }
    boolean voiceField(){
        EditorInfo info=getCurrentInputEditorInfo();
        return sessionActive&&info!=null&&(info.inputType&InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_TEXT
            &&!privateEditor(info);
    }
    String voiceLabel(){return speech.polishing()?"用原文":speech.finishing()?"處理中":speech.active()?"錄音中":"語音";}
    boolean voiceActive(){return speech.active();}
    boolean polishing(){return speech.polishing();}
    private void voiceStatus(String message){
        hint=speech.polishing()?message+(board!=null&&board.phoneLayout()?" 點「用原文」跳過":" 按 OK 使用原文"):message;
        if(speech.active()&&board!=null)board.invalidate();else refresh();
    }
    private void detachMic(){
        if(remoteMic!=null){unregisterReceiver(remoteMic);remoteMic=null;}
        voiceKey=-1;voiceDown=null;
    }
    void remoteVoiceDown(int key,KeyEvent event){
        if(board==null||!isInputViewShown()||!voiceField()||confirming||speech.active())return;
        stopMove();
        beginVoice(key,event,true);
    }
    boolean releaseVoiceKey(int key,KeyEvent event){
        if(voiceKey!=key)return false;
        if(voiceDown!=null&&event!=null&&(event.getDeviceId()!=voiceDown.getDeviceId()
                ||(key==KeyEvent.KEYCODE_UNKNOWN&&event.getScanCode()!=voiceDown.getScanCode())))return false;
        voiceKey=-1;voiceDown=null;
        if(event!=null&&event.isCanceled())cancelVoice();else finishVoice();
        return true;
    }
    void finishVoice(){if(speech.polishing())speech.useOriginal();else speech.stop();}
    void cancelVoice(){if(speech.active()){speech.cancel();voiceStatus("已取消語音輸入");}}
    void beginVoice(){beginVoice(-1,null,false);}
    private void beginVoice(int key,KeyEvent event,boolean physical){
        if(!isInputViewShown()||!voiceField()||speech.active())return;
        if(!code.isEmpty()){voiceStatus("請先選字或取消注音，再使用語音。");return;}
        EditorInfo editor=getCurrentInputEditorInfo();
        InputConnection target=getCurrentInputConnection();
        if(target==null)return;
        if(choices.length>0){board.leaveCandidates();clearCandidates();refresh();}
        voiceKey=key;voiceDown=event==null?null:new KeyEvent(event);
        speech.setSearchField(editor!=null&&(editor.imeOptions&EditorInfo.IME_MASK_ACTION)==EditorInfo.IME_ACTION_SEARCH);
        speech.start(physical?new RemoteMicrophone(this,event):null,this::voiceStatus,(text,notice)->{
            if(!isInputViewShown()||!voiceField())return;
            if(editor!=getCurrentInputEditorInfo()||target!=getCurrentInputConnection()||!code.isEmpty()){
                voiceStatus("輸入位置已變更，未插入語音文字。");return;
            }
            boolean inserted=(!play||draft.length()+text.length()<=65536)&&emit(text);
            if(inserted){board.leaveCandidates();clearCandidates();}
            if(inserted&&notice.isEmpty()&&RemoteVoiceKey.isMax1())board.showVoiceComplete();
            voiceStatus(inserted?(notice.isEmpty()&&!RemoteVoiceKey.isMax1()?"已完成語音輸入":notice):"無法插入語音文字，請重試。");
        });
    }
    private String describeEditor(EditorInfo info){
        String pkg=info.packageName;
        if(pkg==null||pkg.isEmpty())return "unknown\n未知 App\n一般文字";
        String name=pkg;
        android.content.pm.PackageManager pm=getPackageManager();
        try{
            String label=pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString()
                .replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]"," ").trim();
            if(label.codePointCount(0,label.length())>64)
                label=label.substring(0,label.offsetByCodePoints(0,64));
            if(!label.isEmpty())name=label;
        }catch(android.content.pm.PackageManager.NameNotFoundException|SecurityException unavailable){
            // A package hidden by Android's visibility rules still has a stable package name.
        }
        int cls=info.inputType&InputType.TYPE_MASK_CLASS;
        String type;
        if((info.imeOptions&EditorInfo.IME_MASK_ACTION)==EditorInfo.IME_ACTION_SEARCH)type="搜尋";
        else if(cls==InputType.TYPE_CLASS_NUMBER)type="數字";
        else if(cls==InputType.TYPE_CLASS_PHONE)type="電話";
        else if(cls==InputType.TYPE_CLASS_DATETIME)type="日期時間";
        else if((info.inputType&InputType.TYPE_TEXT_FLAG_MULTI_LINE)!=0)type="多行文字";
        else type="一般文字";
        return pkg+"\n"+name+"\n"+type;
    }
    private void stopPhone(){
        Remote.stopInput();
        phoneTarget=null;
        phoneEditor=null;
        phoneDescription=null;
    }
    @Override public void onStartInput(EditorInfo info,boolean restarting){
        detachMic();speech.cancel();
        stopPhone();
        super.onStartInput(info,restarting);
    }
    @Override public void onDestroy(){detachMic();speech.cancel();stopPhone();super.onDestroy();}
    @Override public void onStartInputView(EditorInfo info,boolean restarting){
        super.onStartInputView(info,restarting);
        readStyle();if(board!=null)board.requestLayout();
        boolean password=passwordEditor(info);
        boolean learning=!privateEditor(info)&&style.getBoolean("learn",true);
        boolean search=!password&&"com.android.vending".equals(info.packageName)
                &&(info.imeOptions&EditorInfo.IME_MASK_ACTION)==EditorInfo.IME_ACTION_SEARCH;
        // A restart can reuse the same mutable EditorInfo while changing the field policy.
        if(!restarting||!isInputViewShown()||!sessionActive||secure!=password||personal!=learning||play!=search){
            sessionActive=true;
            clearSession();
            int type=info.inputType,cls=type&15, variation=type&InputType.TYPE_MASK_VARIATION;
            secure=password;personal=learning;play=search;
            symbols=cls==2||cls==3||cls==4;
            zh=!symbols&&!secure&&variation!=32&&variation!=16&&getSharedPreferences("style",0).getBoolean("zh",true);
            if(board!=null)board.reset();
        }
        if(remoteMic==null)remoteMic=RemoteVoiceKey.listen(this);
        stopPhone();
        if(info.inputType!=InputType.TYPE_NULL&&getCurrentInputConnection()!=null){
            phoneTarget=getCurrentInputConnection();
            phoneEditor=info;
            if(!privateEditor(info))phoneDescription=describeEditor(info);
            Remote.restore(this);
            Remote.start(this);
        }
        refresh();
    }
    String receivePhone(String token,String request){
        if(!sessionActive||board==null||!isInputViewShown()||phoneTarget==null||
                phoneTarget!=getCurrentInputConnection()||phoneEditor!=getCurrentInputEditorInfo())
            return "OFF";
        if(phoneDescription==null||privateEditor(phoneEditor))return "BLOCKED";
        if(confirming||board.expanded||speech.active())return "BUSY";
        if(request.equals("CHECK"))return "READY "+token+"\n"+phoneDescription;
        if(request.startsWith("EDIT ")){
            Wire.Edit edit=Wire.Edit.parse(token,request);
            if(edit==null)return "STALE";
            hint="";
            switch(edit){
                case BACKSPACE:return erase();
                case LEFT:case RIGHT:
                    board.leaveCandidates();
                    return moveCursor(edit==Wire.Edit.LEFT?-1:1);
            }
            return "FAILED";
        }
        String prefix="TEXT "+token+"\n";
        if(!request.startsWith(prefix))return "STALE";
        String text=request.substring(prefix.length());
        if(text.isEmpty()||text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>65536||
                (play&&draft.length()+text.length()>65536)||!emit(text))return "FAILED";
        if(code.isEmpty()){
            board.leaveCandidates();
            clearCandidates();
        }
        hint="";
        refresh();
        return play?"DRAFT":"OK";
    }
    @Override public void onFinishInputView(boolean finishing){
        detachMic();stopPhone();
        sessionActive=false;clearSession();if(board!=null)board.reset();super.onFinishInputView(finishing);
    }
    @Override public void onFinishInput(){detachMic();stopPhone();sessionActive=false;clearSession();super.onFinishInput();}
    void refresh(){if(board!=null)board.update();Remote.changed();}
    @Override public void onWindowShown(){
        super.onWindowShown();
        if(remoteMic==null)remoteMic=RemoteVoiceKey.listen(this);
        Remote.changed();
    }
    @Override public void onWindowHidden(){
        detachMic();
        if(speech.active()){speech.cancel();hint="";refresh();}
        super.onWindowHidden();
    }
    @Override public void onUpdateSelection(int oldStart,int oldEnd,int start,int end,int candidateStart,int candidateEnd){
        super.onUpdateSelection(oldStart,oldEnd,start,end,candidateStart,candidateEnd);
        if(speech.active()&&(oldStart!=start||oldEnd!=end)){
            speech.cancel();voiceStatus("游標已移動，已取消語音輸入。");
        }
    }
    String action(){
        EditorInfo e=getCurrentInputEditorInfo();if(e==null)return "完成";
        switch(e.imeOptions&255){
            case 2:return "前往";case 3:return "搜尋";case 4:return "傳送";
            case 5:return "下一欄";case 6:return "完成";case 7:return "上一欄";
            default:return (e.inputType&InputType.TYPE_TEXT_FLAG_MULTI_LINE)!=0?"換行":"確定";
        }
    }
    String mode(){return symbols?"符號":zh?"注音":caps?"ABC":"abc";}
    int pageSize=COUNT;
    int pages(){return (choices.length+pageSize-1)/pageSize;}
    String readingLabel(){
        if(!hint.isEmpty())return hint;
        if(!english.isEmpty())return english;
        if(code.isEmpty())return contextWord.isEmpty()?"聯想詞":"聯想 · "+contextWord;
        StringBuilder label=new StringBuilder();
        for(int i=0;i<code.length();i++){
            char c=code.charAt(i);
            if(i>0){
                char prev=code.charAt(i-1);
                if(Words.tone(prev)||(!Words.tone(c)&&(c<='ㄙ'||(prev>='ㄚ'&&prev<='ㄦ'))))label.append(" · ");
            }
            label.append(c);
        }
        return label.toString();
    }
    String holdLabel(){
        String key=board.key();
        if(board.expanded)return "收合";
        if(key.equals("語音"))return voiceLabel();
        if(key.equals("⌫"))return "連刪";
        if(key.equals("空白")||key.equals("語言")||choices.length==0)return "切換語言";
        return "展開選字";
    }
    void flip(int delta){
        if(pages()<2)return;
        page=(page+delta+pages())%pages();board.toCandidates();
    }
    private boolean emit(String s){
        forgetSelection();
        if(s.isEmpty())return false;
        if(play){
            draft=draft.substring(0,cursor)+s+draft.substring(cursor);cursor+=s.length();
            return true;
        }
        InputConnection ic=getCurrentInputConnection();
        return ic!=null&&ic.commitText(s,1);
    }
    boolean select(int i){
        if(i<0||i>=choices.length)return false;
        String word=choices[i];
        String tail=correctionTail;
        if(!english.isEmpty()){
            String out=caps?word.toUpperCase(Locale.US):word;
            if(!caps&&Character.isUpperCase(english.charAt(0)))out=Character.toUpperCase(out.charAt(0))+out.substring(1);
            InputConnection ic=getCurrentInputConnection();
            CharSequence before=play||ic==null?null:ic.getTextBeforeCursor(english.length(),0);
            CharSequence selected=play||ic==null?null:ic.getSelectedText(0);
            boolean changed=play?!draft.startsWith(english,cursor-english.length()):
                    (selected!=null&&selected.length()>0)||(before!=null&&!english.contentEquals(before));
            if(changed){
                clearCandidates();board.leaveCandidates();hint="輸入位置已變更，請重新輸入字首";
                refresh();return false;
            }
            if(play){
                draft=draft.substring(0,cursor-english.length())+draft.substring(cursor);
                cursor-=english.length();emit(out);
            }else if(before!=null){
                ic.beginBatchEdit();
                try{
                    if(!ic.deleteSurroundingText(english.length(),0)){hint="無法替換，請重試";refresh();return false;}
                    if(!emit(out)){
                        if(!emit(english))clearCandidates();
                        hint="替換失敗，請確認輸入內容";refresh();return false;
                    }
                }finally{ic.endBatchEdit();}
            }else if(!emit(out.substring(english.length()))){hint="未能補字，請重試";refresh();return false;}
        }else if(!commitChoice(word,board.expanded||board.row==0,tail)){refresh();return false;}
        clearCandidates();
        if(!tail.isEmpty())readCode(tail);
        else if(zh&&!symbols&&!secure&&words!=null&&!word.isEmpty()){
            contextWord=word;choices=words.find(word);
        }
        board.leaveCandidates();refresh();return true;
    }
    private boolean settle(){
        if(!code.isEmpty()&&choices.length>0&&!select(page*pageSize))return false;
        forgetSelection();clearCandidates();return true;
    }
    private void switchLanguage(){
        board.rememberFocus();if(!settle())return;zh=!zh;symbols=shift=caps=false;
        if(!secure)getSharedPreferences("style",0).edit().putBoolean("zh",zh).apply();
        board.restoreFocus();refresh();
    }
    private void phonetic(String s){
        if(words==null){hint="詞庫無法載入";return;}
        char c=s.charAt(0);
        if(reading.allowed.get(c)){forgetSelection();readCode(code+s);}
        else if(words.startsNext(reading,c)){
            if(commitChoice(reading.firstExact(choices),false,s))readCode(s);
        }else hint=Words.tone(c)?"聲調不符":"請先選字或刪除";
    }
    private void latin(String s){
        if(!emit(s)){hint="未能輸入，請重試";return;}
        shift=false;
        if(secure||dictionary==null||s.length()!=1){clearCandidates();return;}
        if(s.equals(".")||s.equals("@"))english=s;
        else if(Character.isLetter(s.charAt(0)))english+=s;
        else{clearCandidates();return;}
        if(english.length()>40){clearCandidates();return;}
        choices=dictionary.suggest(english);page=0;
    }
    private String eraseText(){
        InputConnection ic=getCurrentInputConnection();
        String result="EDITED";
        boolean shorten=!secure&&!english.isEmpty();
        if(play){
            if(cursor==0){clearCandidates();return "BOUNDARY";}
            shorten=shorten&&draft.startsWith(english,cursor-english.length());
            int i=draft.offsetByCodePoints(cursor,-1);
            draft=draft.substring(0,i)+draft.substring(cursor);cursor=i;
        }else if(ic!=null){
            CharSequence sel=secure?null:ic.getSelectedText(0);
            if(sel!=null&&sel.length()>0){
                if(!ic.commitText("",1))return "FAILED";
                shorten=false;
            }else{
                shorten=shorten&&english.equals(String.valueOf(ic.getTextBeforeCursor(english.length(),0)));
                CharSequence before=secure?null:ic.getTextBeforeCursor(1,0);
                if(before!=null&&before.length()==0){clearCandidates();return "BOUNDARY";}
                if(!ic.deleteSurroundingTextInCodePoints(1,0)){
                    sendDownUpKeyEvents(67);
                    result="UNKNOWN";
                    shorten=false;
                }
            }
        }else return "FAILED";
        if(shorten&&english.length()>1){
            english=english.substring(0,english.length()-1);
            choices=dictionary.suggest(english);page=0;
        }else clearCandidates();
        return result;
    }
    String erase(){
        hint="";forgetSelection();
        String result="EDITED";
        if(!code.isEmpty()){
            if(code.length()==1)clearCandidates();
            else readCode(code.substring(0,code.length()-1));
        }else result=eraseText();
        if(board.expanded||board.row==0)board.leaveCandidates();refresh();
        return result;
    }
    String moveCursor(int step){
        if(!settle())return "FAILED";
        String result="EDITED";
        if(play){
            if((step<0&&cursor>0)||(step>0&&cursor<draft.length()))cursor=draft.offsetByCodePoints(cursor,step);
            else result="BOUNDARY";
        }else{
            InputConnection ic=getCurrentInputConnection();
            if(ic==null)result="FAILED";
            else{
                ExtractedText text=secure?null:ic.getExtractedText(new ExtractedTextRequest(),0);
                if(text==null||text.text==null||text.selectionStart<0||text.selectionEnd<0||
                        Math.max(text.selectionStart,text.selectionEnd)>text.text.length()){
                    sendDownUpKeyEvents(step<0?21:22);
                    result="UNKNOWN";
                }else{
                    int at=step<0?Math.min(text.selectionStart,text.selectionEnd)
                            :Math.max(text.selectionStart,text.selectionEnd);
                    if(text.selectionStart==text.selectionEnd){
                        if((step<0&&at>0)||(step>0&&at<text.text.length()))
                            at=Character.offsetByCodePoints(text.text,at,step);
                        else result="BOUNDARY";
                    }
                    int position=text.startOffset+at;
                    if(result.equals("EDITED")&&!ic.setSelection(position,position))result="FAILED";
                }
            }
        }
        refresh();
        return result;
    }
    private void submit(){
        InputConnection ic=getCurrentInputConnection();
        if(!play&&ic==null)return;
        if(!settle())return;
        if(play){
            if(ic==null||(!draft.isEmpty()&&!ic.commitText(draft,1))){
                hint="送出失敗，請重試";
                return;
            }
            draft="";cursor=0;
        }
        EditorInfo info=getCurrentInputEditorInfo();
        if(info!=null&&info.actionLabel!=null&&info.actionId!=0)ic.performEditorAction(info.actionId);
        else if(!sendDefaultEditorAction(true))sendDownUpKeyEvents(66);
    }
    void tap(String k){
        if(k.isEmpty())return;
        // Accessibility click has no key-up event; allow tap again to stop.
        if(board.row!=0&&k.equals("語音")){if(speech.active())finishVoice();else beginVoice();return;}
        speech.cancel();hint="";
        if(board.row==0){
            if(k.equals("‹"))flip(-1);else if(k.equals("›"))flip(1);
            else select(page*pageSize+board.col-1);
            return;
        }
        if(k.length()==1&&Character.isDigit(k.charAt(0))){
            if(settle())emit(k);refresh();return;
        }
        switch(k){
            case "語言":switchLanguage();return;
            case "符號":case "返回":if(!settle())return;symbols=!symbols;board.reset();break;
            case "⇧":if(caps){caps=shift=false;}else if(shift){caps=true;shift=false;}else shift=true;break;
            case "⌫":erase();return;
            case "空白":if(!code.isEmpty()&&choices.length>0)select(page*pageSize);else{clearCandidates();emit(" ");}break;
            case "選字":if(choices.length>0)board.openGrid();else hint="先輸入注音，再選字";break;
            case "重選":reselect();break;
            case "送出":submit();break;
            case "←":moveCursor(-1);return;
            case "→":moveCursor(1);return;
            default:
                if(zh&&!symbols&&"ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙㄧㄨㄩㄚㄛㄜㄝㄞㄟㄠㄡㄢㄣㄤㄥㄦˊˇˋ˙".contains(k))phonetic(k);
                else if(!zh&&!symbols)latin(k);
                else if(settle())emit(k);
        }
        refresh();
    }
    static boolean confirm(int k){return k==23||k==66||k==160||k==96||k==188;}
    @Override public boolean onKeyDown(int k,KeyEvent event){
        if(board==null||!isInputViewShown())return super.onKeyDown(k,event);
        int n=event.getRepeatCount();
        if(remoteMic!=null&&remoteMic.matches(event)){
            if(n==0&&!event.isCanceled())remoteVoiceDown(k,event);
            return true;
        }
        if(k==voiceKey)return true;
        if(confirm(k)&&speech.polishing()&&n==0){
            held.put(k,true);speech.useOriginal();return true;
        }
        if(confirm(k)&&!confirming&&!board.expanded&&board.key().equals("語音")){
            if(n==0&&!speech.active()){stopMove();beginVoice(k,event,false);}
            return true;
        }
        if(k==KeyEvent.KEYCODE_BACK&&speech.active()){
            speech.cancel();releaseBack();held.put(k,true);backDeleted=true;
            voiceStatus("已取消語音輸入");return true;
        }
        if(k==KeyEvent.KEYCODE_BACK&&backDeleted&&held.get(k))return true;
        if(!confirm(k)&&(k<19||k>22)&&k!=KeyEvent.KEYCODE_BACK)speech.cancel();
        if(!speech.active())hint="";
        if(confirm(k)){
            if(!confirming&&n==0){
                stopMove();
                pressStart=android.os.SystemClock.uptimeMillis();confirming=true;confirmKey=k;longAction=false;
                Remote.changed();
                board.postDelayed(longPress,430);board.invalidate();
            }else if(confirming&&confirmKey==k&&n>0&&!longAction&&
                    (event.isLongPress()||event.getEventTime()-event.getDownTime()>=420)){
                longPress.run();
            }
        }else if(k>=19&&k<=22){
            if(!confirming&&n==0){
                stopMove();board.move(k);
                if(k==21||k==22){direction=k;ticks=0;board.postDelayed(autoMove,360);}
            }else if(!confirming&&(k==19||k==20))board.move(k);
        }else if(k==KeyEvent.KEYCODE_BACK){
            if(n==0){
                stopMove();cancelPress();releaseBack();
                held.put(k,true);backDeleted=false;
                board.postDelayed(backDelete,480);
            }else if(event.isLongPress()||event.getEventTime()-event.getDownTime()>=480)backDelete.run();
            return true;
        }
        else if(k==67)erase();
        else if(k==204||k==82){if(n==0)switchLanguage();}
        else if((k==92||k==93||k==166||k==167)&&choices.length>0){int d=k==92||k==166?-1:1;if(board.expanded)board.turnGrid(d);else flip(d);}
        else if(k>=7&&k<=16){board.leaveCandidates();if(settle())emit(Integer.toString(k-7));refresh();}
        else return super.onKeyDown(k,event);
        held.put(k,true);return true;
    }
    @Override public boolean onKeyLongPress(int k,KeyEvent event){
        if(k==KeyEvent.KEYCODE_BACK&&held.get(k)){backDelete.run();return true;}
        if(confirming&&k==confirmKey){longPress.run();return true;}
        return super.onKeyLongPress(k,event);
    }
    @Override public boolean onKeyUp(int k,KeyEvent e){
        if(releaseVoiceKey(k,e)||(remoteMic!=null&&remoteMic.matches(e)))return true;
        if(!held.get(k))return super.onKeyUp(k,e);
        if(k==KeyEvent.KEYCODE_BACK){
            releaseBack();
            if(!e.isCanceled()&&!backDeleted&&isInputViewShown())shortBack();
            return true;
        }
        held.delete(k);if(k==direction)stopMove();
        if(confirm(k)&&confirming&&confirmKey==k){
            boolean act=!longAction&&!e.isCanceled()&&isInputViewShown();cancelPress();
            if(act)board.activate();board.invalidate();
        }
        return true;
    }
    boolean pressed(){return confirming&&!longAction;}
}
