package tw.local.orbitphone;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.InputStream;

/** Import through Android's document picker; credentials stay in this app's Keystore. */
public final class VoiceSetup extends Activity {
    private static final int DOCUMENT=1, MIC_REQUEST=2;
    private TextView current,summary,message;
    private EditText sttKey,llmKey;
    private Button save;
    private String pending;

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
        line(root,SpeechInput.PRIVACY+"\n由使用者按住語音鍵啟動，放開後轉寫與潤稿。");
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
    private void refreshCurrent(){
        try{
            VoiceProfile.Access access=VoiceProfile.load(this);
            current.setText(access==null?"尚未匯入語音設定。":"現用："+access.profile.sttModel+" → "+access.profile.llmModel);
        }catch(Exception unreadable){current.setText("無法讀取現有設定，請重新匯入。");}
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
