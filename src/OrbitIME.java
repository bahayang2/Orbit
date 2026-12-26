package tw.local.orbitime;

import android.inputmethodservice.InputMethodService;
import android.hardware.input.InputManager;
import android.text.InputType;
import android.util.SparseArray;
import android.view.*;
import android.view.inputmethod.*;
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.function.BooleanSupplier;
import tw.local.orbitphone.Wire;
import tw.local.orbitphone.SpeechInput;

public class OrbitIME extends InputMethodService {
    private Words words;
    private final HardwareKeys hardware=new HardwareKeys();
    boolean compactKeyboard;
    private boolean openingKeyboard;
    private English dictionary;
    private final SpeechInput speech=new SpeechInput(this);
    RemoteVoiceKey remoteMic;
    private KeyEvent voiceDown;
    private boolean singleVoice;
    // Only the active result callback should retain the original editor and selected text.
    private WeakReference<BooleanSupplier> voiceTarget=new WeakReference<>(null);
    private android.content.SharedPreferences style,history;
    boolean dynamic,personal,compactDigits,contrast;
    long pressStart;
    String contextWord="";
    int focusColor, textScale, heightScale, gapScale;
    private Words.Match reading;
    private String lastWord="",lastCode="",pendingCode="",correctionTail="";
    private int lastEnd=-1;
    private boolean learnedLast;
    private String evictedKey;
    private int evictedCount;
    boolean canReselect(){return !lastWord.isEmpty();}
    private void forgetSelection(){
        lastWord=lastCode=pendingCode="";
        lastEnd=-1;learnedLast=false;
        evictedKey=null;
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
        if(text.startOffset<0||text.startOffset>Integer.MAX_VALUE-text.selectionEnd)return -1;
        return text.startOffset+text.selectionEnd;
    }
    private boolean commitChoice(String word,boolean learn,String next){
        if(!emit(word)){if(!play)hint="未能輸入，請重試";return false;}
        if(!secure&&!code.isEmpty()){
            boolean learned=learn&&remember(word);
            int end=endOfWord(word);
            if(end>=0){
                lastEnd=end;lastWord=word;lastCode=code;pendingCode=next;
                learnedLast=learned;
            }
        }
        return true;
    }
    private void reselect(){
        if(!canReselect())return;
        String word=lastWord,original=lastCode,tail=pendingCode;
        boolean learned=learnedLast;
        InputConnection ic=play?null:getCurrentInputConnection();
        if(secure||endOfWord(word)!=lastEnd||(!play&&!matchesCommittedWord(ic,word))){
            forgetSelection();hint="游標已移動，無法重選";return;
        }
        if(play){
            draft=draft.substring(0,cursor-word.length())+draft.substring(cursor);
            cursor-=word.length();
        }else{
            if(!ic.deleteSurroundingText(word.length(),0)){
                hint="無法重選，請重試";return;
            }
        }
        code=original;
        if(learned){
            String key=Words.learningKey(code,word);
            int count=learnedCount(key);
            if(count==1){
                android.content.SharedPreferences.Editor edit=history.edit().remove(key);
                if(evictedKey!=null&&!history.contains(evictedKey))edit.putInt(evictedKey,evictedCount);
                edit.apply();
            }
            else if(count>1)history.edit().putInt(key,count-1).apply();
        }
        forgetSelection();
        correctionTail=tail;
        readCode(original);
        board.openGrid();
    }
    private boolean matchesCommittedWord(InputConnection ic,String word){
        if(ic==null||selectionReported)return false;
        if(sessionPrivate)return true;
        CharSequence selected=ic.getSelectedText(0);
        if(selected!=null&&selected.length()>0)return false;
        // A live cursor read can contradict the editor's cached extracted text.
        CharSequence before=ic.getTextBeforeCursor(word.length(),0);
        if(before!=null&&(before.length()==0||!word.endsWith(before.toString())))return false;
        return (before!=null&&before.length()==word.length()&&selected!=null)||!completionMoved(ic,word);
    }
    void readStyle(){
        compactDigits=Customize.flag(style,"compact",false);
        contrast=Customize.flag(style,"contrast",false);
        dark=Customize.flag(style,"dark",false);
        dynamic=Customize.flag(style,"dynamic",true);
        focusColor=Customize.COLORS[Customize.scale(style,"focus")];
        heightScale=Customize.scale(style,"height");
        textScale=Customize.scale(style,"font");
        gapScale=Customize.scale(style,"gap");
    }
    private int learnedCount(String id){
        try{return history.getInt(id,0);}
        catch(ClassCastException damaged){return -1;}
    }
    private boolean remember(String word){
        if(!personal||code.isEmpty())return false;
        String id=Words.learningKey(code,word);
        int count=learnedCount(id);
        if(count<0||count>=9999)return false;
        android.content.SharedPreferences.Editor edit=history.edit();
        if(count==0){
            Map<String,?> all=history.getAll();
            if(all.size()>=512){
                String rare=null;
                int minimum=Integer.MAX_VALUE;
                for(Map.Entry<String,?> entry:all.entrySet()){
                    if(!(entry.getValue() instanceof Integer))continue;
                    int n=(Integer)entry.getValue();
                    if(n>=0&&n<minimum){minimum=n;rare=entry.getKey();}
                }
                if(rare==null)return false;
                edit.remove(rare);
                evictedKey=rare;
                evictedCount=minimum;
            }
        }
        edit.putInt(id,count+1).apply();
        return true;
    }
    private void readCode(String value){
        code=value;page=0;
        reading=words.lookup(value);
        choices=personal?Words.rank(reading.words,w->Math.max(0,learnedCount(Words.learningKey(code,w)))):reading.words;
    }
    boolean blocked(String s){
        if(!dynamic||!zh||symbols||s.length()!=1)return false;
        char c=s.charAt(0);
        return (Words.phoneme(c)||Words.tone(c))&&reading!=null
                &&!reading.allowed.get(c)&&!words.startsNext(reading,c);
    }
    Board board;
    PhraseMenu phrases;
    boolean shortcutsEnabled(){
        EditorInfo info=getCurrentInputEditorInfo();
        return !sessionPrivate&&sameField(info)&&!privateEditor(info)
                &&(info.inputType&InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_TEXT
                &&phoneTarget!=null&&phoneTarget==getCurrentInputConnection()
                &&Customize.flag(style,"shortcuts",true);
    }
    void externalPhrasesChanged(){
        if(board==null||!sessionActive)return;
        board.reloadShortcuts();
        refresh();
    }
    boolean editingPhrase(){return phrases!=null&&phrases.editing();}
    boolean phrasePanel(){return phrases!=null&&!phrases.editing();}
    void resetPhraseInput(){
        clearCandidates();forgetSelection();hint="";
    }
    void closePhrases(){
        if(phrases==null)return;
        if(phrases.hasDraft())phrases.restore();
        phrases=null;
        board.reloadShortcuts();
        board.cancelTouch();board.clearAccessibilityTargets();refresh();
    }
    void openPhrases(boolean manage){
        if(phrases!=null||speech.active())return;
        if(sessionPrivate){hint="私人欄位無法使用常用字串";return;}
        if(!code.isEmpty()){hint="請先選字或取消注音";return;}
        try{
            phrases=new PhraseMenu(this,manage);
            resetPhraseInput();
            board.clearAccessibilityTargets();
        }catch(IOException|ClassCastException damaged){
            hint="無法讀取常用字串，已保留原資料";
        }
    }
    void insertPhrase(String text){
        EditorInfo info=getCurrentInputEditorInfo();
        if(!sameField(info)||privateEditor(info)||!isInputViewShown()||
                phoneTarget==null||phoneTarget!=getCurrentInputConnection()){
            closePhrases();hint="輸入欄位已變更，未插入";refresh();return;
        }
        if(!emit(text)){
            phrases.notice=play?hint:"未能輸入，請重試";refresh();return;
        }
        phrases.used(text);
        closePhrases();
    }
    boolean sessionActive;
    private int sessionFieldId,sessionLayout;
    private String sessionPackage;
    private int sessionActionFlags,sessionActionId;
    private String sessionActionLabel;
    private boolean sessionPrivate;
    private boolean selectionReported;
    private void trackSelection(int start,int end){
        selectionReported=start>=0&&end>=0&&start!=end;
    }
    boolean zh, shift, caps, symbols, secure, play, dark;
    String code="", draft="", english="", hint="";
    private String beforeDot="";
    String[] choices=Words.NONE;
    int page=0, cursor=0;
    static final int COUNT=6;
    private final SparseArray<KeyEvent> held=new SparseArray<>();
    private void hold(int key,KeyEvent event){
        if(event.getRepeatCount()==0)held.put(key,new KeyEvent(event));
    }
    private boolean differentPress(int key,KeyEvent event){
        KeyEvent down=held.get(key);
        return down!=null&&(down.getDeviceId()!=event.getDeviceId()||event.getDownTime()<down.getDownTime());
    }
    private boolean longAction, confirming,backConsumed;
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
            if(confirming&&longAction&&isInputViewShown()&&board.functionKey().equals("⌫")){
                erase();
                board.postDelayed(this,++deleted<5?140:70);
            }
        }
    };
    private final Runnable longPress=()->{
        if(!confirming||longAction||!isInputViewShown())return;
        if(phrasePanel()){
            longAction=true;
            if(phrases.canManage(phrases.index))phrases.manage(phrases.index);
            return;
        }
        if(board.functionKey().equals("語音"))return;
        if(speech.active()){speech.cancel();hint="";}
        longAction=true;
        if(board.expanded){board.closeGrid();return;}
        if(board.manageShortcut())return;
        if(board.functionKey().equals("設定")){openPhrases(true);refresh();return;}
        if(board.functionKey().equals("⌫")){deleted=0;eraseLoop.run();}
        else if(board.functionKey().equals("空白")||board.functionKey().equals("語言"))switchLanguage();
        else if(choices.length>0)board.openGrid();
        else switchLanguage();
    };
    private void cancelPress(){
        if(board!=null){board.removeCallbacks(longPress);board.removeCallbacks(eraseLoop);}
        confirming=false;longAction=false;
        Remote.changed();
    }
    private final Runnable backDelete=()->{
        if(held.indexOfKey(KeyEvent.KEYCODE_BACK)<0||backConsumed||!isInputViewShown())return;
        backConsumed=true;
        if(phrasePanel())phrases.back();else erase();
    };
    private void consumePendingBack(){
        if(held.indexOfKey(KeyEvent.KEYCODE_BACK)<0)return;
        board.removeCallbacks(backDelete);
        backConsumed=true;
    }
    private void releaseBack(){
        if(board!=null)board.removeCallbacks(backDelete);
        held.delete(KeyEvent.KEYCODE_BACK);
    }
    private void shortBack(){
        if(phrasePanel())phrases.back();
        else if(board.expanded)board.closeGrid();
        else if(!code.isEmpty()){clearCandidates();board.leaveCandidates();refresh();}
        else if(board.row==0){board.leaveCandidates();refresh();}
        else if(symbols){symbols=false;board.reset();refresh();}
        else if(editingPhrase())phrases.back();
        else requestHideSelf(0);
    }
    @Override public void onCreate(){
        super.onCreate();
        Remote.restore(this);
        style=getSharedPreferences("style",0);history=getSharedPreferences("counts",0);
        readStyle();zh=Customize.flag(style,"zh",true);
        try(InputStream in=getAssets().open("words.txt");InputStream en=getAssets().open("scowl-words.txt")){
            words=new Words(in,new Media(getAssets()::open));reading=words.lookup("");
            dictionary=new English(en);
        }catch(IOException ex){android.util.Log.e("Orbit","Dictionary unavailable",ex);}
    }
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public boolean onEvaluateInputViewShown(){return true;}
    @Override public View onCreateInputView(){
        closePhrases();
        if(board!=null)cancelRemotePresses();
        return board=new Board(this);
    }
    private void clearCandidates(){choices=Words.NONE;contextWord=english=beforeDot=code=correctionTail="";page=0;if(words!=null)reading=words.lookup("");}
    void beginDirectInput(){
        // Keep held keys until release, but don't activate the new touch target on key-up.
        if(direction!=0)stopMove();
        consumePendingBack();
        if(confirming)cancelPress();
    }
    private void cancelRemotePresses(){
        stopMove();cancelPress();releaseBack();held.clear();
    }
    private void clearSession(){
        hardware.reset();
        openingKeyboard=false;
        undo=null;
        closePhrases();
        if(board!=null){
            board.resetVoiceInteraction();
            board.clearAccessibilityTargets();
        }
        speech.cancel();voiceKey=-1;voiceDown=null;cancelRemotePresses();clearCandidates();draft=hint="";cursor=0;
        forgetSelection();shift=caps=symbols=selectionReported=false;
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
    private boolean sameField(EditorInfo info){
        return sessionActive&&info!=null&&sessionFieldId==info.fieldId&&Objects.equals(sessionPackage,info.packageName);
    }
    boolean voiceField(){
        EditorInfo info=getCurrentInputEditorInfo();
        return phrases==null&&sameField(info)&&(info.inputType&InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_TEXT
            &&!privateEditor(info);
    }
    String voiceLabel(){return speech.polishing()?"用原文":speech.finishing()?"處理中":speech.active()?"錄音中":"語音";}
    boolean voiceActive(){return speech.active();}
    boolean polishing(){return speech.polishing();}
    private void voiceStatus(String message){
        hint=speech.polishing()?message+(board!=null&&board.phoneLayout()?" 點「用原文」跳過":" 按 OK 使用原文"):message;
        if(speech.active()&&board!=null)board.voiceChanged();else refresh();
    }
    private void detachMic(){
        if(remoteMic!=null){unregisterReceiver(remoteMic);remoteMic=null;}
        voiceKey=-1;voiceDown=null;
    }
    void remoteVoiceDown(int key,KeyEvent event){
        if(board==null||!isInputViewShown()||!voiceField()||confirming)return;
        // On SK1 a single mic press can deliver both search and hardware events.
        if(speech.active())return;
        stopMove();
        beginVoice(key,event,true);
    }
    boolean releaseVoiceKey(int key,KeyEvent event){
        if(voiceKey!=key)return false;
        if(voiceDown!=null&&event!=null&&(event.getDeviceId()!=voiceDown.getDeviceId()
                ||event.getDownTime()<voiceDown.getDownTime()
                ||(key==KeyEvent.KEYCODE_UNKNOWN&&event.getScanCode()!=voiceDown.getScanCode())))return false;
        if(RemoteVoiceKey.isSk1()&&speech.active()&&(event==null||!event.isCanceled()))return true;
        voiceKey=-1;voiceDown=null;
        if(event!=null&&event.isCanceled())cancelVoice();else if(!singleVoice)finishVoice();
        return true;
    }
    void finishVoice(){
        if(!speech.active()||speech.finishing()||speech.polishing())return;
        BooleanSupplier valid=voiceTarget.get();
        if(valid==null||!valid.getAsBoolean()){
            speech.cancel();voiceStatus("輸入位置已變更，已取消語音輸入。");return;
        }
        speech.stop();
    }
    void cancelVoice(){if(speech.active()){speech.cancel();voiceStatus("已取消語音輸入");}}
    void beginVoice(){beginVoice(-1,null,false);}
    private String voiceSelection(InputConnection target){
        if(play)return "";
        CharSequence selected=target.getSelectedText(0);
        if(selectionReported&&(selected==null||selected.length()==0))return null;
        if(!safeSelection(target,selected))return null;
        return selected==null?"":selected.toString();
    }
    private static final long INCONSISTENT_SELECTION=-2;
    private long voicePosition(InputConnection target,String selected){
        if(play)return cursor;
        ExtractedTextRequest request=new ExtractedTextRequest();
        request.hintMaxChars=1;
        ExtractedText window=target.getExtractedText(request,0);
        if(window==null||window.startOffset<0||window.selectionStart<0||window.selectionEnd<0)return -1;
        if(Math.abs(window.selectionEnd-window.selectionStart)!=selected.length())return INCONSISTENT_SELECTION;
        return (long)window.startOffset+Math.min(window.selectionStart,window.selectionEnd);
    }
    private static int voiceNeighbor(InputConnection target,boolean left){
        CharSequence text=left?target.getTextBeforeCursor(2,0):target.getTextAfterCursor(2,0);
        if(text==null)return -2;
        if(text.length()==0)return -1;
        return left?Character.codePointBefore(text,text.length()):Character.codePointAt(text,0);
    }
    private boolean sameVoicePosition(InputConnection target,String selected,long position){
        if(!selected.equals(voiceSelection(target)))return false;
        long current=voicePosition(target,selected);
        return current!=INCONSISTENT_SELECTION&&(position<0||position==current);
    }
    private void beginVoice(int key,KeyEvent event,boolean physical){
        if(RemoteVoiceKey.isSk1()&&!physical)return;
        if(!isInputViewShown()||!voiceField()||speech.active())return;
        board.resetVoiceInteraction();
        if(!code.isEmpty()){voiceStatus("請先選字或取消注音，再使用語音。");return;}
        EditorInfo editor=getCurrentInputEditorInfo();
        InputConnection target=getCurrentInputConnection();
        if(target==null)return;
        String selected=voiceSelection(target);
        long position=selected==null?INCONSISTENT_SELECTION:voicePosition(target,selected);
        if(position==INCONSISTENT_SELECTION){voiceStatus("請重新選取完整文字後再錄音。");return;}
        int left=play?-2:voiceNeighbor(target,true),right=play?-2:voiceNeighbor(target,false);
        consumePendingBack();
        if(choices.length>0){board.leaveCandidates();clearCandidates();refresh();}
        voiceKey=key;voiceDown=event==null?null:new KeyEvent(event);
        speech.setSearchField(editor!=null&&(editor.imeOptions&EditorInfo.IME_MASK_ACTION)==EditorInfo.IME_ACTION_SEARCH);
        SpeechInput.RemoteInput mic=physical?RemoteMicrophone.forKey(this,key,event,new RemoteSources(this)):null;
        singleVoice=mic!=null&&mic.singleTrigger();
        speech.setMicToggle(RemoteVoiceKey.isSk1());
        BooleanSupplier valid=()->isInputViewShown()&&voiceField()&&editor==getCurrentInputEditorInfo()
                &&target==getCurrentInputConnection()&&code.isEmpty()&&sameVoicePosition(target,selected,position)
                &&(left==-2||left==voiceNeighbor(target,true))&&(right==-2||right==voiceNeighbor(target,false));
        voiceTarget=new WeakReference<>(valid);
        speech.start(mic,valid,this::voiceStatus,(text,notice)->{
            if(!valid.getAsBoolean()){
                if(!isInputViewShown()||!voiceField())return;
                voiceStatus("輸入位置已變更，未插入語音文字。");return;
            }
            Undo previous=beforeEdit(text);
            boolean inserted=emit(text);
            if(inserted)undo=previous;
            if(!inserted&&play){refresh();return;}
            if(inserted){board.leaveCandidates();clearCandidates();}
            if(inserted&&notice.isEmpty()&&RemoteVoiceKey.isMax1())board.showVoiceComplete();
            voiceStatus(inserted?(notice.isEmpty()&&!RemoteVoiceKey.isMax1()?"已完成語音輸入":notice):"無法插入語音文字，請重試。");
        });
        if(speech.active())Remote.changed();
    }
    private String describeEditor(EditorInfo info){
        String pkg=info.packageName;
        if(pkg==null||pkg.isEmpty())return "unknown\n未知 App\n一般文字";
        String name=pkg;
        android.content.pm.PackageManager pm=getPackageManager();
        try{
            String label=tw.local.orbitphone.Invite.cleanLabel(
                pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString(),64);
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
        openingKeyboard=false;
        hardware.reset();
        detachMic();speech.cancel();
        boolean replaced=sessionActive&&phoneTarget!=getCurrentInputConnection();
        stopPhone();
        if(replaced){
            closePhrases();
            // The same field may keep its composition, but not gestures targeting the old connection.
            if(!play)forgetSelection();
            cancelRemotePresses();
            if(board!=null){
                board.cancelTouch();
                board.clearAccessibilityTargets();
            }
        }
        super.onStartInput(info,restarting);
    }
    @Override public void onDestroy(){
        if(compactKeyboard)watchKeyboard(false);
        Sk1Voice.hidden(this);detachMic();speech.cancel();stopPhone();super.onDestroy();
    }
    @Override public void onStartInputView(EditorInfo info,boolean restarting){
        super.onStartInputView(info,restarting);
        boolean resume=openingKeyboard&&sameField(info)&&phoneTarget==getCurrentInputConnection()
                &&phoneEditor==info;
        openingKeyboard=false;
        if(resume){refresh();return;}
        startKeyboard(info,restarting);
    }
    private void startKeyboard(EditorInfo info,boolean restarting){
        closePhrases();
        readStyle();if(board!=null)board.requestLayout();
        boolean password=passwordEditor(info);
        boolean restricted=privateEditor(info);
        boolean learning=!restricted&&Customize.flag(style,"learn",true);
        int cls=info.inputType&InputType.TYPE_MASK_CLASS;
        int variation=info.inputType&InputType.TYPE_MASK_VARIATION;
        boolean latin=cls==InputType.TYPE_CLASS_TEXT&&(variation==InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            ||variation==InputType.TYPE_TEXT_VARIATION_URI||variation==InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS);
        int layout=latin?InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS:cls;
        boolean searchAction=(info.imeOptions&EditorInfo.IME_MASK_ACTION)==EditorInfo.IME_ACTION_SEARCH;
        boolean search=!password&&"com.android.vending".equals(info.packageName)&&searchAction;
        // A restart can reuse the same mutable EditorInfo while changing the field policy.
        if(!restarting||!isInputViewShown()||!sameField(info)||secure!=password||play!=search
                ||sessionPrivate!=restricted||sessionLayout!=layout){
            sessionActive=true;
            sessionPrivate=restricted;sessionFieldId=info.fieldId;sessionPackage=info.packageName;sessionLayout=layout;
            clearSession();
            secure=password;personal=learning;play=search;
            symbols=cls==InputType.TYPE_CLASS_NUMBER||cls==InputType.TYPE_CLASS_PHONE||cls==InputType.TYPE_CLASS_DATETIME;
            zh=!symbols&&!secure&&!latin&&Customize.flag(style,"zh",true);
            if(board!=null)board.reset();
        }else if(personal!=learning){
            personal=learning;
            forgetSelection();
            if(!code.isEmpty()){
                cancelRemotePresses();
                readCode(code);
                if(board!=null)board.reset();
            }
        }
        int flags=info.imeOptions&(EditorInfo.IME_MASK_ACTION|EditorInfo.IME_FLAG_NO_ENTER_ACTION);
        int id=customAction(info)?info.actionId:0;
        String label=action();
        // A restart can change the submit action without changing the field or its draft.
        if(board!=null&&(flags!=sessionActionFlags||id!=sessionActionId||!label.equals(sessionActionLabel))){
            if(confirming&&board.functionKey().equals("送出"))cancelPress();
            board.cancelSubmitTouch();
            board.clearAccessibilityTargets();
        }
        sessionActionFlags=flags;sessionActionId=id;sessionActionLabel=label;
        if(speech.setSearchField(searchAction))cancelVoice();
        trackSelection(info.initialSelStart,info.initialSelEnd);
        if(remoteMic==null)remoteMic=RemoteVoiceKey.listen(this);
        stopPhone();
        if(info.inputType!=InputType.TYPE_NULL&&getCurrentInputConnection()!=null){
            phoneTarget=getCurrentInputConnection();
            phoneEditor=info;
            if(!privateEditor(info))phoneDescription=describeEditor(info);
            Remote.restore(this);
            Remote.start(this);
        }
        if(board!=null)board.reloadShortcuts();
        refresh();
    }
    String receivePhone(String token,String request){
        if(!sameField(phoneEditor)||board==null||!isInputViewShown()||phoneTarget==null||
                phoneTarget!=getCurrentInputConnection()||phoneEditor!=getCurrentInputEditorInfo())
            return "OFF";
        if(phoneDescription==null||privateEditor(phoneEditor))return "BLOCKED";
        if(phrases!=null||confirming||board.expanded||board.touchEditing()||speech.active()||held.indexOfKey(KeyEvent.KEYCODE_DEL)>=0||
                (!backConsumed&&held.indexOfKey(KeyEvent.KEYCODE_BACK)>=0))return "BUSY";
        for(int i=0;i<held.size();i++){
            int key=held.keyAt(i);
            if(key>=KeyEvent.KEYCODE_0&&key<=KeyEvent.KEYCODE_9)return "BUSY";
        }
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
        if(text.isEmpty()||text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>65536)return "FAILED";
        if(!emit(text)){if(play)refresh();return "FAILED";}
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
        compact(false);
        sessionActive=false;clearSession();if(board!=null)board.reset();super.onFinishInputView(finishing);
    }
    @Override public void onFinishInput(){detachMic();stopPhone();compact(false);sessionActive=false;clearSession();super.onFinishInput();}
    void refresh(){if(board!=null)board.update();Remote.changed();}
    @Override public void onWindowShown(){
        super.onWindowShown();
        Sk1Voice.shown(this);
        if(remoteMic==null)remoteMic=RemoteVoiceKey.listen(this);
        Remote.changed();
    }
    @Override public void onWindowHidden(){
        Sk1Voice.hidden(this);
        closePhrases();
        detachMic();
        cancelRemotePresses();
        if(board!=null){board.cancelTouch();board.invalidate();}
        if(speech.active()){speech.cancel();hint="";refresh();}
        super.onWindowHidden();
    }
    @Override public void onUpdateSelection(int oldStart,int oldEnd,int start,int end,int candidateStart,int candidateEnd){
        super.onUpdateSelection(oldStart,oldEnd,start,end,candidateStart,candidateEnd);
        trackSelection(start,end);
        if(!play&&(oldStart!=start||oldEnd!=end)&&!backConsumed&&held.indexOfKey(KeyEvent.KEYCODE_BACK)>=0){
            consumePendingBack();
            Remote.changed();
        }
        if(!play&&canReselect()&&(start!=lastEnd||end!=lastEnd)){
            forgetSelection();
            refresh();
        }
        if(speech.active()&&(oldStart!=start||oldEnd!=end)){
            speech.cancel();voiceStatus("游標已移動，已取消語音輸入。");
        }
    }
    private boolean newlineOnly(EditorInfo info){
        return !play&&info!=null&&(info.inputType&InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_TEXT
                &&(info.inputType&InputType.TYPE_TEXT_FLAG_MULTI_LINE)!=0
                &&(info.imeOptions&EditorInfo.IME_FLAG_NO_ENTER_ACTION)!=0;
    }
    private static boolean customAction(EditorInfo info){
        return info!=null&&info.actionLabel!=null&&info.actionId!=0;
    }
    String action(){
        if(editingPhrase())return "儲存";
        EditorInfo e=getCurrentInputEditorInfo();if(e==null)return "完成";
        if(newlineOnly(e))return "換行";
        if(customAction(e)){
            if(e.actionLabel.length()>32)return "確定";
            return tw.local.orbitphone.Invite.displayName(e.actionLabel.toString(),"確定");
        }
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
        String key=board.functionKey();
        if(board.expanded)return "收合";
        if(key.equals("設定"))return "管理字串";
        if(key.equals("語音"))return voiceLabel();
        if(key.equals("⌫"))return "連刪";
        if(key.equals("空白")||key.equals("語言")||choices.length==0)return "切換語言";
        return "展開選字";
    }
    void flip(int delta){
        if(pages()<2)return;
        page=(page+delta+pages())%pages();board.toCandidates();
    }
    private boolean replaceDraft(int start,String text){
        undo=null;
        int retained=draft.length()-(cursor-start);
        if(text.length()>65536-retained){
            hint="草稿已達上限，請先刪除文字";
            return false;
        }
        forgetSelection();
        draft=draft.substring(0,start)+text+draft.substring(cursor);
        cursor=start+text.length();
        hint="";
        return true;
    }
    private boolean commitAtCursor(InputConnection ic,String text){
        undo=null;
        if(!sessionPrivate&&!safeSelection(ic,ic.getSelectedText(0)))return false;
        if(!ic.commitText(text,1))return false;
        selectionReported=false;
        return true;
    }
    private boolean emit(String s){
        if(play)return !s.isEmpty()&&replaceDraft(cursor,s);
        if(s.isEmpty())return false;
        InputConnection ic=getCurrentInputConnection();
        if(ic==null||!commitAtCursor(ic,s))return false;
        forgetSelection();
        return true;
    }
    private boolean completionMoved(InputConnection ic,String prefix){
        if(ic==null||sessionPrivate)return false;
        ExtractedTextRequest request=new ExtractedTextRequest();
        request.hintMaxChars=prefix.length()+1;
        ExtractedText window=ic.getExtractedText(request,0);
        if(window==null||window.text==null)return false;
        int end=window.selectionEnd;
        if(end!=window.selectionStart||end<0||end>window.text.length()||window.startOffset<0)return true;
        int start=end-prefix.length();
        if(start<0)return window.startOffset< -start||
                !prefix.substring(-start).contentEquals(window.text.subSequence(0,end));
        return !prefix.contentEquals(window.text.subSequence(start,end));
    }
    boolean select(int i){
        if(i<0||i>=choices.length)return false;
        if(code.isEmpty()&&english.isEmpty()&&!contextWord.isEmpty()&&!play&&
                !matchesCommittedWord(getCurrentInputConnection(),contextWord)){
            forgetSelection();clearCandidates();board.leaveCandidates();
            hint="輸入位置已變更，已取消聯想詞";refresh();return false;
        }
        String word=choices[i];
        String tail=correctionTail;
        String domain="";
        if(!english.isEmpty()){
            String out=caps?word.toUpperCase(Locale.US):word;
            if(!caps&&Character.isUpperCase(english.charAt(0)))out=Character.toUpperCase(out.charAt(0))+out.substring(1);
            InputConnection ic=getCurrentInputConnection();
            CharSequence before=play||ic==null?null:ic.getTextBeforeCursor(english.length(),0);
            CharSequence selected=play||ic==null?null:ic.getSelectedText(0);
            boolean changed=play?!draft.startsWith(english,cursor-english.length()):
                    selectionReported||(selected!=null&&selected.length()>0)||
                    (before!=null&&!prefixMatches(english,before))||
                    ((before==null||selected==null)&&completionMoved(ic,english));
            if(changed){
                clearCandidates();board.leaveCandidates();hint="輸入位置已變更，請重新輸入字首";
                refresh();return false;
            }
            int end=!play&&!sessionPrivate&&before!=null&&!out.startsWith(english)?endOfWord(english):-1;
            if(play){
                if(!replaceDraft(cursor-english.length(),out)){refresh();return false;}
            }else if(end>=0){
                ic.beginBatchEdit();
                try{
                    // Respect editors that reject deletion without removing the prefix before commit.
                    if(!ic.deleteSurroundingText(0,0)||!ic.setSelection(end-english.length(),end)){
                        hint="無法替換，請重試";refresh();return false;
                    }
                    CharSequence prefix=ic.getSelectedText(0);
                    if(prefix==null||!english.contentEquals(prefix)||!emit(out)){
                        if(ic.setSelection(end,end))hint="替換失敗，請重試";
                        else{clearCandidates();board.leaveCandidates();hint="請確認游標位置";}
                        refresh();return false;
                    }
                }finally{ic.endBatchEdit();}
            }else if(out.length()>english.length()&&!emit(out.substring(english.length()))){
                hint="未能補字，請重試";refresh();return false;
            }
            int dot=out.lastIndexOf('.');
            if(dot>=0)domain=out.substring(dot);
        }else if(!commitChoice(word,board.expanded||board.row==0,tail)){refresh();return false;}
        clearCandidates();
        beforeDot=domain;
        if(!tail.isEmpty())readCode(tail);
        else if(zh&&!symbols&&!secure&&words!=null&&!word.isEmpty()){
            contextWord=word;choices=words.find(word);
        }
        board.leaveCandidates();refresh();return true;
    }
    private boolean settle(){return settle(null);}
    private boolean settle(String suffix){
        // Selecting a corrected word can restore the next syllable from the split.
        while(!code.isEmpty()&&choices.length>0){
            if(!select(page*pageSize))return false;
        }
        if(suffix==null)forgetSelection();
        else if(!emit(suffix)){
            if(!play)hint="未能輸入，請重試";
            return false;
        }
        clearCandidates();return true;
    }
    private void switchLanguage(){
        board.rememberFocus();if(!settle())return;zh=!zh;symbols=shift=caps=false;
        if(!secure&&!editingPhrase())getSharedPreferences("style",0).edit().putBoolean("zh",zh).apply();
        board.restoreFocus();refresh();
    }
    private void phonetic(String s){
        if(words==null){hint="詞庫無法載入";return;}
        char c=s.charAt(0);
        if(reading.allowed.get(c)){forgetSelection();readCode(code+s);}
        else if(words.startsNext(reading,c)){
            String next=correctionTail+s;
            if(!correctionTail.isEmpty()&&!words.lookup(correctionTail).allowed.get(c)){
                hint="請先選字或刪除";return;
            }
            if(commitChoice(reading.firstExact(choices),false,next)){
                correctionTail="";
                readCode(next);
            }
        }else hint=Words.tone(c)?"聲調不符":"請先選字或刪除";
    }
    private boolean prefixMatches(String prefix,CharSequence before){
        if(before.length()==prefix.length())return prefix.contentEquals(before);
        // Some editors cap the cursor read. A matching suffix alone is not enough.
        return !sessionPrivate&&before.length()>0&&before.length()<prefix.length()
                &&prefix.endsWith(before.toString())&&endOfWord(prefix)>=0;
    }
    private boolean matchesTypedPrefix(String prefix){
        if(sessionPrivate)return true;
        if(play)return draft.startsWith(prefix,cursor-prefix.length());
        InputConnection ic=getCurrentInputConnection();
        CharSequence before=ic==null?null:ic.getTextBeforeCursor(prefix.length(),0);
        return before==null?!completionMoved(ic,prefix):prefixMatches(prefix,before);
    }
    private void latin(String s){
        if(!emit(s)){if(!play)hint="未能輸入，請重試";return;}
        shift=false;
        if(secure||dictionary==null||s.length()!=1){clearCandidates();return;}
        if(s.equals(".")||s.equals("@")){
            if(!s.equals("."))beforeDot="";
            else if(!english.isEmpty())beforeDot=english.startsWith(".")?english:"";
            english=s;
        }
        else if(Character.isLetter(s.charAt(0))){
            english+=s;
            if(english.length()>1&&!matchesTypedPrefix(english))english=s;
        }
        else{clearCandidates();return;}
        if(english.length()>40){clearCandidates();return;}
        suggestEnglish();
    }
    private void suggestEnglish(){
        if(english.equals(".")&&!beforeDot.isEmpty()&&!matchesTypedPrefix(beforeDot+"."))beforeDot="";
        choices=dictionary.suggest(english,beforeDot);page=0;
    }
    private static boolean safeCursor(InputConnection ic,CharSequence before){
        if(before!=null&&before.length()>0)
            return !Character.isHighSurrogate(before.charAt(before.length()-1));
        CharSequence after=ic.getTextAfterCursor(1,0);
        return after==null||after.length()==0||!Character.isLowSurrogate(after.charAt(0));
    }
    private boolean safeSelection(InputConnection ic,CharSequence selected){
        if(selected==null||selected.length()==0){
            if(secure)return true;
            if(!selectionReported)return safeCursor(ic,ic.getTextBeforeCursor(1,0));
            if(sessionPrivate)return false;
            ExtractedText window=ic.getExtractedText(new ExtractedTextRequest(),0);
            if(window==null||window.text==null||window.startOffset<0)return false;
            int from=Math.min(window.selectionStart,window.selectionEnd);
            int to=Math.max(window.selectionStart,window.selectionEnd);
            if(from<0||from==to||to>window.text.length())return false;
            selected=window.text.subSequence(from,to);
        }
        return !Character.isLowSurrogate(selected.charAt(0))
                &&!Character.isHighSurrogate(selected.charAt(selected.length()-1));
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
            if(selectionReported||(sel!=null&&sel.length()>0)){
                if(!safeSelection(ic,sel)||!ic.commitText("",1))return "FAILED";
                selectionReported=false;
                shorten=false;
            }else{
                // A missing selection callback must not turn a range into a backspace before it.
                if(sel==null&&!sessionPrivate){
                    ExtractedTextRequest request=new ExtractedTextRequest();
                    request.hintMaxChars=1;
                    ExtractedText window=ic.getExtractedText(request,0);
                    if(window!=null&&window.selectionStart!=window.selectionEnd)return "FAILED";
                }
                int count=shorten?english.length():1;
                CharSequence before=secure?null:ic.getTextBeforeCursor(count,0);
                shorten=shorten&&before!=null&&prefixMatches(english,before);
                if(before==null&&count>1)before=ic.getTextBeforeCursor(1,0);
                if(before!=null&&before.length()==0){clearCandidates();return "BOUNDARY";}
                if(!secure&&!safeCursor(ic,before))return "FAILED";
                if(!ic.deleteSurroundingTextInCodePoints(1,0)){
                    sendDownUpKeyEvents(67);
                    result="UNKNOWN";
                    shorten=false;
                }
            }
        }else return "FAILED";
        if(shorten&&english.length()>1){
            english=english.substring(0,english.length()-1);
            suggestEnglish();
        }else clearCandidates();
        return result;
    }
    private static final class Undo {
        final String removed,inserted,expected;
        final int start;
        Undo(String original,int start,int end,String inserted){
            this.start=start;
            this.removed=original.substring(start,end);
            this.inserted=inserted;
            expected=original.substring(0,start)+inserted+original.substring(end);
        }
    }
    private Undo undo;
    boolean canUndo(){
        return undo!=null&&phrases==null&&!sessionPrivate&&!speech.active()&&code.isEmpty();
    }
    // Only keep one bounded, session-local edit in a normal text field.
    private Undo beforeEdit(String inserted){
        if(sessionPrivate||!voiceField()||phoneTarget==null||phoneTarget!=getCurrentInputConnection()
                ||(inserted!=null&&inserted.length()>4096))return null;
        String original=draft;
        int start=cursor,end=cursor;
        if(!play){
            ExtractedTextRequest request=new ExtractedTextRequest();
            request.hintMaxChars=4097;
            ExtractedText t=phoneTarget.getExtractedText(request,0);
            if(t==null||t.text==null||t.startOffset!=0||t.text.length()>4096)return null;
            original=t.text.toString();
            start=Math.min(t.selectionStart,t.selectionEnd);
            end=Math.max(t.selectionStart,t.selectionEnd);
        }
        if(start<0||end>original.length()||original.length()>4096)return null;
        if(inserted==null&&start==end){
            if(start==0)return null;
            start=original.offsetByCodePoints(start,-1);
        }
        return new Undo(original,start,end,inserted==null?"":inserted);
    }
    private void undoEdit(){
        if(!canUndo())return;
        Undo edit=undo;
        undo=null;
        Undo current=beforeEdit("");
        int end=edit.start+edit.inserted.length();
        if(current==null||!current.removed.isEmpty()||current.start!=end
                ||!current.expected.equals(edit.expected)){
            hint="輸入內容或游標已變更，無法復原";return;
        }
        boolean ok;
        if(play)ok=replaceDraft(edit.start,edit.removed);
        else{
            InputConnection ic=phoneTarget;
            ic.beginBatchEdit();
            try{
                ok=edit.inserted.isEmpty()||ic.setSelection(edit.start,end);
                if(ok&&!edit.inserted.isEmpty()){
                    CharSequence selected=ic.getSelectedText(0);
                    ok=selected!=null&&edit.inserted.contentEquals(selected);
                }
                if(ok)ok=ic.commitText(edit.removed,1);
                if(!ok&&!edit.inserted.isEmpty())ic.setSelection(end,end);
            }finally{ic.endBatchEdit();}
        }
        clearCandidates();forgetSelection();
        hint=ok?"已復原":"此欄位無法復原";
    }
    String erase(){
        hint="";forgetSelection();
        String result="EDITED";
        if(!code.isEmpty()){
            if(code.length()==1)clearCandidates();
            else readCode(code.substring(0,code.length()-1));
        }else{
            Undo previous=beforeEdit(null);
            result=eraseText();
            if(result.equals("EDITED"))undo=previous;
        }
        if(board.expanded||board.row==0)board.leaveCandidates();refresh();
        return result;
    }
    private int cursorDelta(InputConnection ic,ExtractedText window,int at,int step){
        if(!sessionPrivate){
            CharSequence selected=ic.getSelectedText(0);
            if(selected!=null&&selected.length()>0)return Integer.MIN_VALUE;
        }
        boolean left=step<0;
        CharSequence text=window.text;
        int available=left?at:text.length()-at;
        if(left&&at==0&&window.startOffset==0)return 0;
        if(available==0||available==1&&Character.isSurrogate(text.charAt(left?at-1:at))){
            text=left?ic.getTextBeforeCursor(2,0):ic.getTextAfterCursor(2,0);
            if(text==null)return Integer.MIN_VALUE;
            // Never combine a stale window's position with another cursor's character.
            if(available==1&&(text.length()==0||text.charAt(left?text.length()-1:0)
                    !=window.text.charAt(left?at-1:at)))return Integer.MIN_VALUE;
            if(text.length()==0)return 0;
            at=left?text.length():0;
        }else if(!sessionPrivate){
            // A complete but stale window can still give the wrong UTF-16 width.
            CharSequence live=left?ic.getTextBeforeCursor(1,0):ic.getTextAfterCursor(1,0);
            if(live!=null&&(live.length()==0||live.charAt(left?live.length()-1:0)
                    !=text.charAt(left?at-1:at)))return Integer.MIN_VALUE;
        }
        int cp=left?Character.codePointBefore(text,at):Character.codePointAt(text,at);
        if(cp>=Character.MIN_SURROGATE&&cp<=Character.MAX_SURROGATE)return Integer.MIN_VALUE;
        return step*Character.charCount(cp);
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
                    long position=(long)text.startOffset+at;
                    if(text.startOffset<0||position>Integer.MAX_VALUE)result="FAILED";
                    else if(text.selectionStart==text.selectionEnd){
                        int delta=cursorDelta(ic,text,at,step);
                        if(delta==Integer.MIN_VALUE)result="FAILED";
                        else if(delta==0)result="BOUNDARY";
                        else position+=delta;
                    }else{
                        // The editor may clip the other half of a pair outside its window.
                        if(step<0?Character.isLowSurrogate(text.text.charAt(at)):
                                Character.isHighSurrogate(text.text.charAt(at-1)))result="FAILED";
                        else if(!sessionPrivate){
                            CharSequence live=ic.getSelectedText(0);
                            int from=Math.min(text.selectionStart,text.selectionEnd);
                            int to=Math.max(text.selectionStart,text.selectionEnd);
                            if(live!=null&&(live.length()!=to-from||
                                    !live.toString().contentEquals(text.text.subSequence(from,to))))result="FAILED";
                        }
                    }
                    if(result.equals("EDITED")){
                        if(position<0||position>Integer.MAX_VALUE||
                                !ic.setSelection((int)position,(int)position))result="FAILED";
                        else if(selectionReported&&!sessionPrivate){
                            // A successful request can precede the selection callback or be ignored.
                            if(endOfWord("")==position)selectionReported=false;
                            else result="FAILED";
                        }
                    }
                }
            }
        }
        refresh();
        return result;
    }
    private void submit(){
        if(editingPhrase()){
            if(settle())phrases.save();
            return;
        }
        InputConnection ic=getCurrentInputConnection();
        if(!play&&ic==null)return;
        if(!settle())return;
        if(play){
            if(ic==null||(!draft.isEmpty()&&!commitAtCursor(ic,draft))){
                hint="送出失敗，請重試";
                return;
            }
            draft="";cursor=0;
        }
        EditorInfo info=getCurrentInputEditorInfo();
        if(newlineOnly(info)){
            if(!commitAtCursor(ic,"\n"))hint="未能換行，請重試";
        }else{
            int action=info==null?EditorInfo.IME_ACTION_NONE:info.imeOptions&EditorInfo.IME_MASK_ACTION;
            if(customAction(info))action=info.actionId;
            else if(action==EditorInfo.IME_ACTION_NONE||action==EditorInfo.IME_ACTION_UNSPECIFIED||
                    (info.imeOptions&EditorInfo.IME_FLAG_NO_ENTER_ACTION)!=0){
                if(!sendDefaultEditorAction(true))sendDownUpKeyEvents(66);
                return;
            }
            if(!ic.performEditorAction(action))hint="未能執行動作，請重試";
        }
    }
    void tap(String k){
        if(k.isEmpty())return;
        // Accessibility click has no key-up event; allow tap again to stop.
        if(board.row!=0&&k.equals("語音")){
            if(speech.polishing())speech.useOriginal();
            else if(speech.active()){if(!RemoteVoiceKey.isSk1())finishVoice();}
            else beginVoice();
            return;
        }
        speech.cancel();hint="";
        if(board.row==0){
            if(board.col==0)flip(-1);else if(board.col==board.rows.get(0).size()-1)flip(1);
            else select(page*pageSize+board.col-1);
            return;
        }
        if(k.length()==1&&Character.isDigit(k.charAt(0))){
            settle(k);refresh();return;
        }
        switch(k){
            case "設定":openPhrases(false);break;
            case "復原":undoEdit();break;
            case "取消":if(editingPhrase())phrases.back();break;
            case "語言":switchLanguage();return;
            case "符號":case "返回":if(!settle())return;symbols=!symbols;board.reset();break;
            case "⇧":if(caps){caps=shift=false;}else if(shift){caps=true;shift=false;}else shift=true;break;
            case "⌫":erase();return;
            case "空白":if(!code.isEmpty()&&choices.length>0)select(page*pageSize);else settle(" ");break;
            case "選字":if(choices.length>0)board.openGrid();else hint="先輸入注音，再選字";break;
            case "重選":reselect();break;
            case "送出":submit();break;
            case "←":moveCursor(-1);return;
            case "→":moveCursor(1);return;
            default:
                if(zh&&!symbols&&"ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙㄧㄨㄩㄚㄛㄜㄝㄞㄟㄠㄡㄢㄣㄤㄥㄦˊˇˋ˙".contains(k))phonetic(k);
                else if(!zh&&!symbols)latin(k);
                else settle(k);
        }
        refresh();
    }
    static boolean confirm(int k){return k==23||k==66||k==160||k==96||k==188;}
    boolean alphabetic(KeyEvent e){
        if(e.getDeviceId()<0||!e.isFromSource(InputDevice.SOURCE_KEYBOARD))return false;
        InputDevice device=e.getDevice();
        return device!=null&&!device.isVirtual()&&device.getKeyboardType()==InputDevice.KEYBOARD_TYPE_ALPHABETIC;
    }
    void watchKeyboard(boolean enable){
        InputManager manager=getSystemService(InputManager.class);
        if(enable)manager.registerInputDeviceListener(hardware,null);
        else manager.unregisterInputDeviceListener(hardware);
    }
    private void compact(boolean enable){
        if(compactKeyboard==enable)return;
        watchKeyboard(enable);
        compactKeyboard=enable;
        if(board!=null){
            cancelRemotePresses();
            board.cancelTouch();
            board.clearAccessibilityTargets();
            board.leaveCandidates();
            board.update();
        }
    }
    private final class HardwareKeys implements InputManager.InputDeviceListener {
        final SparseArray<KeyEvent> down=new SparseArray<>();
        int selectionKey=-1;
        int device=-1,shiftKey=-1;
        void reset(){down.clear();shiftKey=selectionKey=-1;}
        @Override public void onInputDeviceAdded(int id){}
        @Override public void onInputDeviceChanged(int id){
            InputDevice input=InputDevice.getDevice(id);
            if(input==null||input.getKeyboardType()!=InputDevice.KEYBOARD_TYPE_ALPHABETIC)
                onInputDeviceRemoved(id);
        }
        @Override public void onInputDeviceRemoved(int id){
            if(device==id){reset();device=-1;compact(false);}
        }
        boolean release(int k,KeyEvent e){
            KeyEvent first=down.get(k);
            if(first==null||first.getDeviceId()!=e.getDeviceId()||first.getDownTime()!=e.getDownTime())return false;
            down.remove(k);
            if(selectionKey==k)selectionKey=-1;
            if(shiftKey==k){
                shiftKey=-1;
                if(!e.isCanceled()&&sessionActive&&compactKeyboard&&!secure&&!symbols
                        &&phoneTarget==getCurrentInputConnection())switchLanguage();
            }
            return true;
        }
        boolean press(int k,KeyEvent e){
            boolean shiftButton=k==KeyEvent.KEYCODE_SHIFT_LEFT||k==KeyEvent.KEYCODE_SHIFT_RIGHT;
            if(!shiftButton)shiftKey=-1;
            if(e.isAltPressed()||e.isCtrlPressed()||e.isMetaPressed()||e.isFunctionPressed())return false;
            boolean arrow=k>=19&&k<=22;
            boolean pageKey=k==KeyEvent.KEYCODE_PAGE_UP||k==KeyEvent.KEYCODE_PAGE_DOWN;
            boolean enter=k==KeyEvent.KEYCODE_ENTER||k==KeyEvent.KEYCODE_NUMPAD_ENTER;
            boolean del=k==KeyEvent.KEYCODE_DEL,escape=k==KeyEvent.KEYCODE_ESCAPE;
            int unicode=e.getUnicodeChar();
            // Some TV keyboard maps omit punctuation and keypad digits.
            if(unicode==0){
                if(k>=KeyEvent.KEYCODE_NUMPAD_0&&k<=KeyEvent.KEYCODE_NUMPAD_9)
                    unicode='0'+k-KeyEvent.KEYCODE_NUMPAD_0;
                else if(k==KeyEvent.KEYCODE_SEMICOLON)unicode=e.isShiftPressed()?':':';';
                else if(k==KeyEvent.KEYCODE_COMMA)unicode=e.isShiftPressed()?'<':',';
                else if(k==KeyEvent.KEYCODE_PERIOD)unicode=e.isShiftPressed()?'>':'.';
                else if(k==KeyEvent.KEYCODE_SLASH)unicode=e.isShiftPressed()?'?':'/';
                else if(k==KeyEvent.KEYCODE_MINUS)unicode=e.isShiftPressed()?'_':'-';
            }
            boolean printable=unicode>=32&&unicode<127;
            if(!shiftButton&&!printable&&!arrow&&!pageKey&&!enter&&!del&&!escape)return false;
            EditorInfo info=getCurrentInputEditorInfo();
            if(info==null||getCurrentInputConnection()==null||info.inputType==InputType.TYPE_NULL)return false;
            if(!sessionActive||!isInputViewShown()&&!openingKeyboard){
                if(!printable&&!shiftButton)return false;
                if(board==null)board=new Board(OrbitIME.this);
                if(board.phoneLayout())return false;
                startKeyboard(info,false);
                openingKeyboard=true;
                showHardwareStrip();
            }
            if(!sameField(info)||phoneTarget!=getCurrentInputConnection()||board==null||board.phoneLayout())return false;
            if(device!=e.getDeviceId()){reset();device=e.getDeviceId();}
            if(e.getRepeatCount()>0&&selectionKey==k)return true;
            if(selectionKey==k)selectionKey=-1;
            compact(true);
            if(shiftButton){
                if(e.getRepeatCount()==0)shiftKey=down.size()==0?k:-1;
            }else{
                boolean choosing=choices.length>0&&board.row==0;
                if(arrow&&choices.length==0&&!play||pageKey&&choices.length==0
                        ||escape&&choices.length==0&&code.isEmpty()
                        ||enter&&!choosing&&code.isEmpty()&&!play)return false;
                if(e.getRepeatCount()==0||del||arrow||pageKey||printable&&!choosing){
                    beginDirectInput();hint="";
                    if(enter||unicode==' '&&(choosing||!code.isEmpty())||
                            choosing&&k>=KeyEvent.KEYCODE_1&&k<=KeyEvent.KEYCODE_9)selectionKey=k;
                    if(del)erase();
                    else if(escape){clearCandidates();board.leaveCandidates();}
                    else if(pageKey)flip(k==KeyEvent.KEYCODE_PAGE_UP?-1:1);
                    else if(arrow){
                        if(choices.length==0){
                            if(k==21||k==22)moveCursor(k==21?-1:1);
                        }else if(!choosing)board.toCandidates();
                        else if(k==19||k==20)flip(k==19?-1:1);
                        else board.move(k);
                    }else if(enter){
                        if(choosing||!code.isEmpty())select(pageSize*page+(choosing?board.col-1:0));
                        else submit();
                    }else type((char)unicode,k,e.isShiftPressed(),choosing);
                    refresh();
                }
            }
            if(e.getRepeatCount()==0)down.put(k,new KeyEvent(e));
            return true;
        }
        private void type(char c,int k,boolean shifted,boolean choosing){
            if(choosing&&c>='1'&&c<='9'&&k>=KeyEvent.KEYCODE_1&&k<=KeyEvent.KEYCODE_9){
                int index=c-'1';
                if(index<pageSize&&page*pageSize+index<choices.length)select(page*pageSize+index);
                else hint="此頁沒有這個選項";
                return;
            }
            if(c==' '&&choices.length>0&&(choosing||!code.isEmpty())){
                if(choosing)select(page*pageSize+board.col-1);
                else board.toCandidates();
                return;
            }
            board.leaveCandidates();
            if(!zh&&!symbols){latin(String.valueOf(c));return;}
            String sound=shifted||symbols||k>=KeyEvent.KEYCODE_NUMPAD_0&&k<=KeyEvent.KEYCODE_NUMPAD_EQUALS
                    ?null:Board.daqian(Character.toLowerCase(c));
            if(sound!=null)phonetic(sound);
            else settle(String.valueOf(c));
        }
    }
    void showHardwareStrip(){
        if(android.os.Build.VERSION.SDK_INT>=28)requestShowSelf(0);
        else showWindow(true);
    }
    @Override public boolean onKeyDown(int k,KeyEvent event){
        boolean mic=remoteMic!=null&&remoteMic.matches(event);
        if(!mic&&k!=voiceKey&&phrases==null&&!speech.active()&&alphabetic(event)){
            if(hardware.press(k,event))return true;
            if(k!=KeyEvent.KEYCODE_BACK&&k!=KeyEvent.KEYCODE_LANGUAGE_SWITCH&&k!=KeyEvent.KEYCODE_MENU
                    &&k!=KeyEvent.KEYCODE_DPAD_CENTER)return super.onKeyDown(k,event);
        }
        if(compactKeyboard){hardware.shiftKey=-1;compact(false);}
        if(!sessionActive||board==null||!isInputViewShown())return super.onKeyDown(k,event);
        int n=event.getRepeatCount();
        if(mic){
            if(n==0&&!event.isCanceled())remoteVoiceDown(k,event);
            return true;
        }
        if(k==voiceKey)return true;
        if(k==KeyEvent.KEYCODE_VOLUME_UP||k==KeyEvent.KEYCODE_VOLUME_DOWN||k==KeyEvent.KEYCODE_VOLUME_MUTE)
            return super.onKeyDown(k,event);
        boolean pageKey=(k==92||k==93||k==166||k==167)&&choices.length>0;
        boolean language=k==204||k==82;
        if(phrasePanel()&&!confirm(k)&&k!=KeyEvent.KEYCODE_BACK&&(k<19||k>22)){
            if(n==0&&(k==92||k==93||k==166||k==167))
                phrases.move((k==92||k==166?-1:1)*PhraseMenu.VISIBLE);
            hold(k,event);return true;
        }
        boolean editing=k==67||language||pageKey||(k>=7&&k<=16);
        if(n>0&&held.indexOfKey(k)<0&&(editing||confirm(k)||k==KeyEvent.KEYCODE_BACK||(k>=19&&k<=22)))
            return true;
        if((n>0||k==KeyEvent.KEYCODE_BACK||k==KeyEvent.KEYCODE_DEL||k==direction||confirming&&k==confirmKey)
                &&differentPress(k,event))return true;
        if(pageKey&&!board.canPage()){hold(k,event);return true;}
        if(n==0&&(editing||confirm(k)))consumePendingBack();
        if(k==KeyEvent.KEYCODE_BACK&&backConsumed&&held.indexOfKey(k)>=0)return true;
        if(n==0&&board.touchEditing()&&(editing||confirm(k)||k==KeyEvent.KEYCODE_BACK))board.cancelTouch();
        if(confirm(k)&&speech.active()&&(singleVoice||voiceKey!=-1)&&!speech.polishing()){
            hold(k,event);
            if(n==0&&!event.isCanceled())finishVoice();
            return true;
        }
        if(confirm(k)&&speech.polishing()&&n==0){
            hold(k,event);speech.useOriginal();return true;
        }
        if(confirm(k)&&!confirming&&!board.expanded&&board.functionKey().equals("語音")){
            if(n==0&&!speech.active()){stopMove();beginVoice(k,event,false);}
            return true;
        }
        if(k==KeyEvent.KEYCODE_BACK&&speech.active()){
            speech.cancel();releaseBack();hold(k,event);backConsumed=true;
            voiceStatus("已取消語音輸入");return true;
        }
        if(!confirm(k)&&(k<19||k>22)&&k!=KeyEvent.KEYCODE_BACK&&speech.active()){
            speech.cancel();
            Remote.changed();
        }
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
                hold(k,event);backConsumed=false;
                board.postDelayed(backDelete,480);
                Remote.changed();
            }else if(event.isLongPress()||event.getEventTime()-event.getDownTime()>=480)backDelete.run();
            return true;
        }
        else{
            if(!editing)return super.onKeyDown(k,event);
            stopMove();
            if(k==KeyEvent.KEYCODE_DEL)hold(k,event);
            if(confirming)cancelPress();
            if(k==KeyEvent.KEYCODE_DEL){erase();return true;}
            else if(language){if(n==0)switchLanguage();}
            else if(pageKey){
                int d=k==92||k==166?-1:1;
                if(board.expanded)board.turnGrid(d);else flip(d);
            }else{
                hold(k,event);
                board.leaveCandidates();
                settle(Integer.toString(k-7));
                refresh();return true;
            }
        }
        hold(k,event);return true;
    }
    @Override public boolean onKeyLongPress(int k,KeyEvent event){
        if(differentPress(k,event))return true;
        if(k==KeyEvent.KEYCODE_BACK&&held.indexOfKey(k)>=0){backDelete.run();return true;}
        if(confirming&&k==confirmKey){longPress.run();return true;}
        return super.onKeyLongPress(k,event);
    }
    @Override public boolean onKeyUp(int k,KeyEvent e){
        if(hardware.release(k,e))return true;
        if(releaseVoiceKey(k,e)||(remoteMic!=null&&remoteMic.matches(e)))return true;
        if(held.indexOfKey(k)<0)return super.onKeyUp(k,e);
        if(differentPress(k,e))return true;
        if(k==KeyEvent.KEYCODE_BACK){
            releaseBack();
            if(!e.isCanceled()&&!backConsumed&&isInputViewShown())shortBack();
            Remote.changed();
            return true;
        }
        held.delete(k);if(k==direction)stopMove();
        if(k==KeyEvent.KEYCODE_DEL||(k>=KeyEvent.KEYCODE_0&&k<=KeyEvent.KEYCODE_9))Remote.changed();
        if(confirm(k)&&confirming&&confirmKey==k){
            boolean act=!longAction&&!e.isCanceled()&&isInputViewShown();cancelPress();
            if(act)board.activate();board.invalidate();
        }
        return true;
    }
    boolean pressed(){return confirming&&!longAction;}
}
