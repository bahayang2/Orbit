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

/** Import through Android's document picker; credentials stay in this app's Keystore. */
public class VoiceSetup extends Activity {
    private static final int DOCUMENT=1, MIC_REQUEST=2;
    private TextView current,summary,message;
    private EditText sttKey,llmKey;
    private Button save;
    private String pending;
    private final SpeechInput test=new SpeechInput(this);
    private AlertDialog diagnostic;
    private TextView meter;
    private String status,key,broadcast;
    private boolean network;
    private int held=-1,device,scan;
    private boolean sawDown,sawUp;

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
        line(root,SpeechInput.PRIVACY);
        button(root,modeTitle(),v->selectMode((Button)v));
        line(root,"自動：搜尋欄只辨識，其他欄位和手機草稿加上潤稿。");
        sourceControls(root);
        button(root,remoteKeys()?"麥克風診斷 · 遙控器相容性測試":"麥克風診斷 · 僅限本機",v->diagnose(false));
        button(root,"測試辨識…",v->new AlertDialog.Builder(this)
            .setTitle("連線測試辨識？")
            .setMessage(SpeechInput.PRIVACY+"\n測試結果只顯示在此，不會填入輸入框。")
            .setNegativeButton("取消",null).setPositiveButton("繼續",(d,i)->diagnose(true)).show());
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
    protected boolean remoteKeys(){return false;}
    protected void sourceControls(LinearLayout root){}
    protected boolean microphone(KeyEvent event){return false;}
    protected boolean bindable(KeyEvent event){return false;}
    protected SpeechInput.RemoteInput remote(KeyEvent event){return null;}
    protected void listen(boolean enable){}
    private void showReading(String text){
        if(diagnostic==null)return;
        status=text;
        String edges=(sawDown?"已按下":"待按下")+" → "+(sawUp?"已放開":"待放開");
        meter.setText("麥克風權限："+(SpeechInput.permitted(this)?"已允許":"未允許")+" · 16 kHz · 單聲道\n"+
            (remoteKeys()?"實體鍵："+key+"　廣播："+broadcast+"\n"+edges+"\n":"")+text);
    }
    protected final void broadcastKey(boolean down){
        if(diagnostic==null)return;
        broadcast=down?"按下":"放開";
        showReading(status);
        testKey(KeyEvent.KEYCODE_F5,null,down,false);
    }
    private void testKey(int code,KeyEvent event,boolean down,boolean cancel){
        if(!down){
            if(held!=code||(device!=-1&&event!=null&&device!=event.getDeviceId()))return;
            if(code==KeyEvent.KEYCODE_UNKNOWN&&event!=null&&scan!=event.getScanCode())return;
            sawUp=!cancel;
            held=-1;
            if(cancel){test.cancel();showReading("已取消。");}
            else{test.stop();showReading(status);}
            return;
        }
        if(test.active()||cancel)return;
        if(held!=-1&&held!=code)return;
        sawDown=true;sawUp=false;
        scan=event==null?0:event.getScanCode();
        held=code;device=event==null?-1:event.getDeviceId();
        SpeechInput.RemoteInput input=code==KeyEvent.KEYCODE_DPAD_CENTER?null:remote(event);
        if(network)test.start(input,this::showReading,(text,note)->showReading(note+"辨識結果："+text));
        else test.monitor(input,this::showReading);
    }
    private void diagnose(boolean online){
        network=online;key=broadcast="未收到";sawDown=sawUp=false;
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int margin=Math.round(20*getResources().getDisplayMetrics().density);
        panel.setPadding(margin,margin,margin,0);
        meter=line(panel,"");
        Button hold=button(panel,"按住測試系統麥克風",v->{});
        hold.setOnTouchListener((v,e)->{
            int action=e.getActionMasked();
            boolean cancel=action==MotionEvent.ACTION_CANCEL||e.getPointerCount()!=1||
                e.getX()<0||e.getX()>=v.getWidth()||e.getY()<0||e.getY()>=v.getHeight();
            if(cancel||action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_UP){
                boolean down=!cancel&&action==MotionEvent.ACTION_DOWN;
                v.setPressed(down);
                testKey(KeyEvent.KEYCODE_DPAD_CENTER,null,down,cancel);
            }
            return true;
        });
        hold.setOnKeyListener((v,k,e)->{
            if(k!=KeyEvent.KEYCODE_DPAD_CENTER&&k!=KeyEvent.KEYCODE_ENTER)return false;
            if(e.getRepeatCount()==0)testKey(KeyEvent.KEYCODE_DPAD_CENTER,e,e.getAction()==KeyEvent.ACTION_DOWN,e.isCanceled());
            return true;
        });
        ScrollView scroll=new ScrollView(this);
        scroll.addView(panel);
        diagnostic=new AlertDialog.Builder(this).setTitle(online?"連線測試辨識":"本機麥克風診斷 · 不上傳")
            .setView(scroll).setNegativeButton("關閉",null).create();
        diagnostic.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        diagnostic.setOnKeyListener((d,k,e)->{
            if(!microphone(e)){
                if(!online&&remoteKeys()&&held==-1&&!test.active()&&e.getRepeatCount()==0&&bindable(e)){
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
            if(e.getRepeatCount()==0){
                key=keyLabel(e);
                showReading(status);
                testKey(k,e,e.getAction()==KeyEvent.ACTION_DOWN,e.isCanceled());
            }
            return true;
        });
        diagnostic.setOnDismissListener(d->closeTest());
        diagnostic.show();
        String steps=remoteKeys()?"1. 按住遙控器麥克風鍵，說話 3 秒。\n2. 放開後確認音源與音量。":"按住下方按鈕說話。";
        if(remoteKeys()&&!online)steps+="\n若只開啟助手，請改指定其他按鍵。";
        showReading(steps+(online?"\n放開後送出辨識。":"\n最多測試 30 秒，放開結束。"));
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
        if(diagnostic==null)return;
        listen(false);test.cancel();held=-1;
        AlertDialog old=diagnostic;diagnostic=null;
        old.setOnDismissListener(null);old.dismiss();
    }
    @Override protected void onPause(){closeTest();super.onPause();}
    private String modeTitle(){return "語音模式："+SpeechInput.Mode.read(this).label;}
    private void selectMode(Button button){
        SpeechInput.Mode[] modes=SpeechInput.Mode.values();
        String[] options={"自動 · 依輸入欄位決定","快速辨識 · 直接使用原文","智慧潤稿 · 一律加上 AI 潤稿"};
        new AlertDialog.Builder(this).setTitle("語音模式")
            .setSingleChoiceItems(options,SpeechInput.Mode.read(this).ordinal(),(dialog,i)->{
                modes[i].save(this);button.setText(modeTitle());dialog.dismiss();
            }).setNegativeButton("取消",null).show();
    }
    private void refreshCurrent(){
        try{
            VoiceProfile.Access access=VoiceProfile.load(this);
            current.setText(access==null?"尚未匯入語音設定。":"現用："+access.profile.sttModel+" → "+access.profile.llmModel);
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
    @Override protected void onActivityResult(int request,int code,Intent data){
        super.onActivityResult(request,code,data);
        if(request!=DOCUMENT||code!=RESULT_OK||data==null||data.getData()==null)return;
        pending=null;save.setEnabled(false);summary.setText("");sttKey.setText("");llmKey.setText("");
        try(InputStream in=getContentResolver().openInputStream(data.getData())){
            if(in==null)throw new IllegalArgumentException();
            String raw=VoiceApi.readText(VoiceApi.bounded(in,VoiceProfile.MAX_BYTES));
            VoiceProfile profile=new VoiceProfile(raw);
            summary.setText("辨識："+profile.sttModel+"（"+host(profile.stt)+"）\n潤稿："+profile.llmModel+"（"+host(profile.llm)+"）");
            pending=raw;save.setEnabled(true);message.setText("確認這兩個端點可信，再輸入各自的金鑰。");
        }catch(Exception invalid){message.setText("無法匯入。請確認選到支援的 Orbit 設定檔，且端點為 HTTPS。");}
    }
    private static String host(java.net.URI uri){return uri.getHost()+(uri.getPort()<0?"":":"+uri.getPort());}
    private void save(){
        if(pending==null)return;
        try{
            VoiceProfile.save(this,pending,sttKey.getText().toString().trim(),llmKey.getText().toString().trim());
            pending=null;save.setEnabled(false);summary.setText("");sttKey.setText("");llmKey.setText("");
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
