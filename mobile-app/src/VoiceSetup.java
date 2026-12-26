package tw.local.orbitphone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.InputStream;

/** Import through Android's document picker; credentials are encrypted by PairStore. */
public class VoiceSetup extends Activity {
    private static final int DOCUMENT=1, MIC_REQUEST=2;
    private TextView current,summary,message;
    private EditText sttKey,llmKey;
    private Button save,vocabulary;
    private static final String WORD_PRIVACY="自訂詞彙僅傳給 OpenAI：使用官方 gpt-transcribe 時傳給辨識服務，啟用官方潤稿時也傳給潤稿服務。其他端點不傳詞表。";
    private VoiceProfile.Service active;
    private String pending;
    private final SpeechInput test=new SpeechInput(this);
    private AlertDialog diagnostic,onlineConsent;
    private TextView meter;
    private String status,key,broadcast;
    private boolean network;
    private int held=-1,device,scan,holdKey;
    private boolean sawDown,sawUp;
    private boolean single;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView page=new ScrollView(this);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int inset=Math.round(24*getResources().getDisplayMetrics().density);
        root.setPadding(inset,inset,inset,inset);page.addView(root);setContentView(page);
        TextView title=new TextView(this);title.setTextSize(24);title.setText("OpenTypeless 語音輸入設定");root.addView(title);
        current=line(root,"");
        button(root,"切換模型服務",v->selectService());
        line(root,keyboardPrivacy());
        button(root,modeTitle(),v->selectMode((Button)v));
        line(root,"自動（預設）：搜尋欄只辨識，其他欄位加上潤稿。");
        vocabulary=button(root,"自訂詞彙",v->editVocabulary());
        line(root,WORD_PRIVACY);
        sourceControls(root);
        button(root,remoteKeys()?"麥克風診斷 · 遙控器相容性測試":"麥克風診斷 · 僅限本機",v->diagnose(false));
        button(root,"測試辨識…",v->confirmOnline());
        button(root,"選取匯出的 .orbit-voice.json",v->pick());
        summary=line(root,"");
        sttKey=secret(root,"語音辨識 API 金鑰");llmKey=secret(root,"潤稿 API 金鑰");
        save=button(root,"確認端點並儲存設定",v->save());save.setEnabled(false);
        button(root,"允許麥克風",v->{
            if(!SpeechInput.permitted(this))requestPermissions(new String[]{SpeechInput.MIC},MIC_REQUEST);
            else message.setText("這台裝置已允許麥克風。");
        });
        message=line(root,"");message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        refreshCurrent();
    }
    protected String keyboardPrivacy(){return SpeechInput.PRIVACY;}
    protected boolean remoteKeys(){return false;}
    protected void sourceControls(LinearLayout root){}
    protected boolean microphone(KeyEvent event){return false;}
    protected boolean bindable(KeyEvent event){return false;}
    protected SpeechInput.RemoteInput remote(KeyEvent event){return null;}
    protected SpeechInput.RemoteInput remote(int code,KeyEvent event){return remote(event);}
    protected String calibrated(KeyEvent event,long heldMillis){return "";}
    private String timing="";
    private long pressedAt,downTime;
    private static final int SEARCH=-2;
    protected final boolean searchTest(){
        if(diagnostic==null||!diagnostic.isShowing())return false;
        if(!test.active()){
            key="系統語音搜尋";broadcast="未收到";
            testKey(SEARCH,null,true,false);
        }
        return true;
    }
    protected void listen(boolean enable){}
    private void showReading(String text){
        if(diagnostic==null)return;
        status=text;
        String edges=single?"單次觸發 · 停頓結束":(sawDown?"已按下":"待按下")+" → "+(sawUp?"已放開":"待放開")+timing;
        meter.setText("麥克風權限："+(SpeechInput.permitted(this)?"已允許":"未允許")+" · 16 kHz · 單聲道\n"+
            (remoteKeys()?"實體鍵："+key+"　廣播："+broadcast+"\n"+edges+"\n":"")+text);
    }
    protected final void broadcastKey(boolean down){
        if(diagnostic==null||!diagnostic.isShowing())return;
        broadcast=down?"按下":"放開";
        showReading(status);
        testKey(KeyEvent.KEYCODE_F5,null,down,false);
    }
    private void testKey(int code,KeyEvent event,boolean down,boolean cancel){
        if(!down){
            if(held!=code||(device!=-1&&event!=null&&device!=event.getDeviceId()))return;
            if(event!=null&&event.getDownTime()<downTime)return;
            if(code==KeyEvent.KEYCODE_DPAD_CENTER&&holdKey!=(event==null?-1:event.getKeyCode()))return;
            if(code==KeyEvent.KEYCODE_UNKNOWN&&event!=null&&scan!=event.getScanCode())return;
            sawUp=!cancel;
            long duration=event==null?0:event.getEventTime()-pressedAt;
            if(single&&!cancel&&(network||duration<1000)){
                held=-1;
                showReading(status);
                return;
            }
            if(!cancel&&!network&&event!=null&&held!=KeyEvent.KEYCODE_DPAD_CENTER&&test.active())
                timing=calibrated(event,duration);
            single=false;
            held=-1;
            if(cancel){test.cancel();showReading("已取消。");}
            else{test.stop();showReading(status);}
            return;
        }
        if(test.active()||cancel)return;
        // A failed or timed-out capture may never receive its key-up.
        if(event!=null&&code!=KeyEvent.KEYCODE_DPAD_CENTER)key=keyLabel(event);
        sawDown=true;sawUp=false;
        timing="";pressedAt=event==null?android.os.SystemClock.uptimeMillis():event.getEventTime();
        downTime=event==null?0:event.getDownTime();
        scan=event==null?0:event.getScanCode();
        held=code;device=event==null?-1:event.getDeviceId();
        holdKey=event==null?-1:event.getKeyCode();
        SpeechInput.RemoteInput input=code==KeyEvent.KEYCODE_DPAD_CENTER?null:remote(code,event);
        single=input!=null&&input.singleTrigger();
        if(network)test.start(input,this::showReading,(text,note)->showReading(note+"辨識結果："+text));
        else test.monitor(input,this::showReading);
    }
    static boolean stayedInside(View button,MotionEvent event){
        // A single batched move can include both leaving and re-entering the button.
        int history=event.getHistorySize();
        for(int i=0;i<=history;i++){
            float x=i==history?event.getX():event.getHistoricalX(i);
            float y=i==history?event.getY():event.getHistoricalY(i);
            if(x<0||y<0||x>=button.getWidth()||y>=button.getHeight())return false;
        }
        return true;
    }
    private void confirmOnline(){
        if(onlineConsent!=null&&onlineConsent.isShowing())return;
        onlineConsent=new AlertDialog.Builder(this)
            .setTitle("連線測試辨識？")
            .setMessage(SpeechInput.PRIVACY+"\n"+WORD_PRIVACY+"\n測試結果只顯示在此，不會填入輸入框。")
            .setNegativeButton("取消",null).setPositiveButton("繼續",(d,i)->{
                if(d==onlineConsent&&onlineConsent.isShowing())diagnose(true);
            }).show();
    }
    private void diagnose(boolean online){
        closeTest();
        network=online;key=broadcast="未收到";sawDown=sawUp=single=false;timing="";
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int margin=Math.round(20*getResources().getDisplayMetrics().density);
        panel.setPadding(margin,margin,margin,0);
        meter=line(panel,"");
        Button hold=button(panel,"按住測試系統麥克風",v->{});
        ScrollView scroll=new ScrollView(this);
        scroll.addView(panel);
        AlertDialog owner=new AlertDialog.Builder(this).setTitle(online?"連線測試辨識":"本機麥克風診斷 · 不上傳")
            .setView(scroll).setNegativeButton("關閉",null).create();
        diagnostic=owner;
        hold.setOnTouchListener((v,e)->{
            if(owner!=diagnostic||!owner.isShowing())return true;
            int action=e.getActionMasked();
            boolean cancel=action==MotionEvent.ACTION_CANCEL||e.getPointerCount()!=1||
                !stayedInside(v,e);
            if(cancel||action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_UP){
                boolean down=!cancel&&action==MotionEvent.ACTION_DOWN;
                v.setPressed(down);
                testKey(KeyEvent.KEYCODE_DPAD_CENTER,null,down,cancel);
            }
            return true;
        });
        hold.setOnKeyListener((v,k,e)->{
            if(owner!=diagnostic||!owner.isShowing())return true;
            if(k!=KeyEvent.KEYCODE_DPAD_CENTER&&k!=KeyEvent.KEYCODE_ENTER)return false;
            if(e.getAction()!=KeyEvent.ACTION_DOWN&&e.getAction()!=KeyEvent.ACTION_UP)return true;
            if(e.getRepeatCount()==0)testKey(KeyEvent.KEYCODE_DPAD_CENTER,e,e.getAction()==KeyEvent.ACTION_DOWN,e.isCanceled());
            return true;
        });
        diagnostic.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        diagnostic.setOnKeyListener((d,k,e)->{
            if(d!=diagnostic||!owner.isShowing())return true;
            if(e.getAction()!=KeyEvent.ACTION_DOWN&&e.getAction()!=KeyEvent.ACTION_UP)return true;
            if(single&&test.active()&&(k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER)){
                if(e.getAction()==KeyEvent.ACTION_DOWN)test.stop();
                return true;
            }
            // Modifiers may change while held. testKey still checks the original device, time and scan code.
            boolean releasing=e.getAction()==KeyEvent.ACTION_UP&&k==held&&k==holdKey&&k!=KeyEvent.KEYCODE_DPAD_CENTER;
            if(!releasing&&!microphone(e)){
                if(!online&&remoteKeys()&&!test.active()&&e.getRepeatCount()==0&&bindable(e)){
                    single=false;held=-1;timing="";
                    String label=keyLabel(e)+"（未指定）";
                    boolean down=e.getAction()==KeyEvent.ACTION_DOWN;
                    sawDown=down||label.equals(key)&&sawDown;
                    sawUp=!down&&!e.isCanceled();
                    key=label;
                    broadcast="未收到";
                    showReading("已收到按鍵，未錄音。\n請到「鍵盤設定 → 指定麥克風鍵」綁定。");
                    return true;
                }
                return false;
            }
            if(e.getRepeatCount()==0)testKey(k,e,e.getAction()==KeyEvent.ACTION_DOWN,e.isCanceled());
            return true;
        });
        diagnostic.setOnDismissListener(d->{if(d==diagnostic)closeTest();});
        diagnostic.show();
        String finish=online?"送出辨識":"結束測音";
        String steps=remoteKeys()?"按住麥克風鍵說話 3 秒，放開"+finish+"。\n單次觸發或系統搜尋：按一下，停頓 1.2 秒"+finish+"。"
            :"按住下方按鈕說話，放開"+finish+"。";
        showReading(steps+(online?"":"\n最多測試 30 秒，不上傳。"));
        listen(true);
    }
    private static String keyLabel(KeyEvent event){
        int code=event.getKeyCode();
        if(code>=KeyEvent.KEYCODE_F1&&code<=KeyEvent.KEYCODE_F12)
            return "F"+(code-KeyEvent.KEYCODE_F1+1);
        return code==KeyEvent.KEYCODE_UNKNOWN?"掃描碼 "+event.getScanCode():
            KeyEvent.keyCodeToString(code).replace("KEYCODE_","");
    }
    private void closeTest(){
        if(onlineConsent!=null){onlineConsent.dismiss();onlineConsent=null;}
        if(diagnostic==null)return;
        listen(false);test.cancel();held=-1;
        AlertDialog old=diagnostic;diagnostic=null;
        old.setOnDismissListener(null);old.dismiss();
    }
    @Override protected void onPause(){
        if(!remoteKeys()||test.active())closeTest();
        super.onPause();
    }
    @Override protected void onStop(){
        closeTest();
        if(modeDialog!=null){modeDialog.dismiss();modeDialog=null;}
        super.onStop();
    }
    private AlertDialog modeDialog;
    private String modeTitle(){return "語音模式："+SpeechInput.Mode.read(this).label;}
    private void selectMode(Button button){
        if(modeDialog!=null&&modeDialog.isShowing())return;
        SpeechInput.Mode[] modes=SpeechInput.Mode.values();
        String[] options={"自動（預設）· 依輸入欄位決定","原文辨識 · 不潤稿","智慧潤稿 · 搜尋欄也傳送文字潤稿","搜尋辨識 · 本機去除句讀，不潤稿"};
        modeDialog=new AlertDialog.Builder(this).setTitle("語音模式")
            .setSingleChoiceItems(options,SpeechInput.Mode.read(this).ordinal(),(dialog,i)->{
                if(dialog!=modeDialog||!modeDialog.isShowing())return;
                modes[i].save(this);button.setText(modeTitle());dialog.dismiss();
            }).setNegativeButton("取消",null).show();
    }
    private void refreshVocabulary(){
        try{
            VoiceApi.Vocabulary words=VoiceApi.Vocabulary.load(this);
            vocabulary.setText("自訂詞彙："+(words.size()==0?"未設定":words.size()+" 個"));
        }catch(Exception unavailable){vocabulary.setText("自訂詞彙：無法讀取，暫不傳送");}
    }
    private void editVocabulary(){
        if(modeDialog!=null&&modeDialog.isShowing())return;
        EditText field=new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        field.setMaxLines(3);field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setHint("例如：星環注音、Orbit TV");
        try{field.setText(VoiceApi.Vocabulary.load(this).text());}
        catch(Exception unavailable){
            modeDialog=new AlertDialog.Builder(this).setTitle("無法讀取自訂詞彙")
                .setMessage("暫不傳送詞彙。請解鎖裝置後重試，或清除已儲存的詞彙。")
                .setNegativeButton("取消",null).setPositiveButton("清除詞彙",(d,i)->{
                    if(d==modeDialog&&modeDialog.isShowing())saveVocabulary("",null);
                }).show();
            return;
        }
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("自訂詞彙（選填）")
            .setMessage(WORD_PRIVACY+"\n本機加密儲存，各組設定共用。請勿輸入敏感資料。\n用逗號、頓號或換行分隔，最多 20 個，每個 32 字。留空儲存即可清除。")
            .setView(field).setNegativeButton("取消",null).setPositiveButton("儲存",null).create();
        modeDialog=dialog;
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(dialog==modeDialog&&dialog.isShowing()&&saveVocabulary(field.getText().toString(),field))dialog.dismiss();
        });
    }
    private boolean saveVocabulary(String text,EditText field){
        try{
            VoiceApi.Vocabulary.parse(text).save(this);
            refreshVocabulary();
            return true;
        }catch(IllegalArgumentException invalid){
            if(field!=null)field.setError("最多 20 個詞，每個 32 字。請移除控制字元及 < >。");
        }catch(Exception unavailable){
            if(field!=null)field.setError("無法安全儲存，請稍後再試。");
            else vocabulary.setText("自訂詞彙：清除失敗，請重試");
        }
        return false;
    }
    private void selectService(){
        if(modeDialog!=null&&modeDialog.isShowing())return;
        VoiceProfile.Service[] services=VoiceProfile.Service.values();
        String[] options=new String[services.length];
        for(int i=0;i<services.length;i++){
            VoiceProfile.Service service=services[i];
            options[i]=service.label+(service==active?" · 現用":VoiceProfile.saved(this,service)?"":" · 匯入…");
        }
        modeDialog=new AlertDialog.Builder(this).setTitle("模型服務")
            .setItems(options,(dialog,i)->{
                if(dialog!=modeDialog||!modeDialog.isShowing())return;
                VoiceProfile.Service service=services[i];
                if(service==active)return;
                if(!VoiceProfile.saved(this,service)){pick();return;}
                try{
                    VoiceProfile.select(this,service);
                    clearImport();
                    refreshCurrent();
                    message.setText("已切換模型服務，下次錄音生效。");
                }catch(Exception failure){current.setText("切換失敗，現用設定未變更。\n"+VoiceProfile.readError(failure));}
            }).setNegativeButton("取消",null).show();
    }
    private static String describe(VoiceProfile profile){
        return "辨識："+profile.sttModel+"（"+host(profile.stt)+"）\n潤稿："+profile.llmModel+"（"+host(profile.llm)+"）";
    }
    private void refreshCurrent(){
        active=null;
        refreshVocabulary();
        try{
            VoiceProfile.Access access=VoiceProfile.load(this);
            if(access==null){current.setText("尚未匯入語音設定。");return;}
            active=access.profile.service();
            current.setText("現用："+active.label+"\n"+describe(access.profile));
        }catch(Exception unreadable){current.setText(VoiceProfile.readError(unreadable));}
    }
    private TextView line(LinearLayout root,String text){
        TextView view=new TextView(this);view.setTextSize(16);view.setText(text);root.addView(view);return view;
    }
    private Button button(LinearLayout root,String text,View.OnClickListener click){
        Button view=new Button(this);view.setText(text);view.setAllCaps(false);view.setOnClickListener(click);root.addView(view);return view;
    }
    private EditText secret(LinearLayout root,String hint){
        EditText view=new EditText(this);
        view.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);view.setSingleLine();
        view.setHint(hint);view.setSaveEnabled(false);view.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        view.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);root.addView(view);return view;
    }
    private void pick(){
        for(String action:new String[]{Intent.ACTION_OPEN_DOCUMENT,Intent.ACTION_GET_CONTENT})try{
            startActivityForResult(new Intent(action).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),DOCUMENT);
            return;
        }catch(ActivityNotFoundException ignored){}
        message.setText("此裝置沒有可選取檔案的程式。請安裝支援開啟文件的檔案管理員，或使用手機代為輸入。");
    }
    private void clearImport(){
        pending=null;save.setEnabled(false);summary.setText("");sttKey.setText("");llmKey.setText("");
    }
    @Override protected void onActivityResult(int request,int code,Intent data){
        super.onActivityResult(request,code,data);
        if(request!=DOCUMENT||code!=RESULT_OK)return;
        clearImport();
        if(data==null||data.getData()==null){
            message.setText("未收到設定檔，請重新選取。原有設定未變更。");return;
        }
        String raw;
        VoiceProfile profile;
        try(InputStream in=getContentResolver().openInputStream(data.getData())){
            if(in==null)throw new IllegalArgumentException();
            raw=VoiceApi.readText(VoiceApi.bounded(in,VoiceProfile.MAX_BYTES));
            profile=new VoiceProfile(raw);
        }catch(Exception invalid){
            message.setText("無法匯入。請確認選到支援的 Orbit 設定檔，且端點為 HTTPS。");return;
        }
        VoiceProfile.Service service=profile.service();
        boolean replace=service==active||VoiceProfile.saved(this,service);
        summary.setText((replace?"將取代並啟用：":"將新增並啟用：")+service.label+"\n"+describe(profile));
        save.setText(replace?"確認端點並取代這組設定":"確認端點並儲存設定");
        pending=raw;save.setEnabled(true);message.setText("確認這兩個端點可信，再輸入各自的金鑰。");
    }
    private static String host(java.net.URI uri){return uri.getHost()+(uri.getPort()<0?"":":"+uri.getPort());}
    private void save(){
        if(pending==null)return;
        try{
            VoiceProfile.save(this,pending,sttKey.getText().toString().trim(),llmKey.getText().toString().trim());
            clearImport();
            refreshCurrent();message.setText("設定已儲存；允許麥克風後即可使用語音。");
        }catch(org.json.JSONException invalid){message.setText("請填寫兩個有效的 API 金鑰。舊設定未變更。");}
        catch(Exception unavailable){message.setText("裝置無法安全儲存語音憑證。舊設定未變更。");}
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==MIC_REQUEST)message.setText(SpeechInput.permitted(this)?"已允許麥克風。":
            "未允許麥克風。可在 Android App 權限設定開啟。");
    }
}
