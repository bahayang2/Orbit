package tw.local.orbitime;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.speech.RecognizerIntent;
import android.app.AlertDialog;
import java.util.ArrayList;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import tw.local.orbitphone.SpeechInput;
import tw.local.orbitphone.VoiceSetup;

/** Enable the same remote keys and microphone routing as the keyboard only while testing. */
public final class TvVoiceSetup extends VoiceSetup {
    private RemoteSources sources;
    private AlertDialog option;
    private void closeOption(){
        if(option!=null)option.dismiss();
        option=null;
    }
    @Override protected void onStop(){
        closeOption();
        super.onStop();
    }
    @Override protected void sourceControls(LinearLayout root){
        sources=new RemoteSources(this);
        Button source=new Button(this);
        source.setAllCaps(false);source.setText(sources.title());
        source.setOnClickListener(v->{closeOption();option=sources.choose(source);});
        root.addView(source);
        Button search=new Button(this);
        ComponentName entry=new ComponentName(this,Sk1Voice.class);
        search.setText(searchTitle(entry));
        search.setOnClickListener(v->configureSearch(search,entry));
        root.addView(search);
    }
    boolean handleSearch(){return searchTest();}
    private String searchTitle(ComponentName entry){
        return "系統語音搜尋接手："+(getPackageManager().getComponentEnabledSetting(entry)==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED?"已開放選用":"關閉");
    }
    private void configureSearch(Button button,ComponentName entry){
        PackageManager pm=getPackageManager();
        ArrayList<ComponentName> targets=new ArrayList<>();
        ArrayList<String> labels=new ArrayList<>();
        for(ResolveInfo info:pm.queryIntentActivities(new Intent(RecognizerIntent.ACTION_WEB_SEARCH),
                PackageManager.MATCH_DEFAULT_ONLY)){
            if(!info.activityInfo.exported||getPackageName().equals(info.activityInfo.packageName))continue;
            if(info.activityInfo.permission!=null&&checkSelfPermission(info.activityInfo.permission)!=PackageManager.PERMISSION_GRANTED)continue;
            targets.add(new ComponentName(info.activityInfo.packageName,info.activityInfo.name));
            labels.add(info.loadLabel(pm)+" · "+info.activityInfo.packageName);
        }
        labels.add("關閉接手，恢復系統選擇");
        closeOption();
        option=new AlertDialog.Builder(this).setTitle("鍵盤關閉時，將語音搜尋交給")
            .setItems(labels.toArray(new String[0]),(d,i)->{
                if(d!=option||!option.isShowing())return;
                boolean enable=i<targets.size();
                if(enable)getSharedPreferences("remoteAudio",0).edit()
                    .putString(Sk1Voice.PREVIOUS,targets.get(i).flattenToString()).apply();
                pm.setComponentEnabledSetting(entry,enable?PackageManager.COMPONENT_ENABLED_STATE_ENABLED:
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,PackageManager.DONT_KILL_APP);
                button.setText(searchTitle(entry));
                if(enable)option=new AlertDialog.Builder(this).setTitle("下一步：選擇星環")
                    .setMessage("按實體麥克風，在系統選單選星環並一律採用，再開啟麥克風診斷。若沒有選單，韌體可能不支援。"+
                            (RemoteVoiceKey.isSk1()?"鍵盤中按麥克風鍵錄音，說完停頓 3 秒自動送出，OK 立即送出，返回取消。":"鍵盤中說完停頓 1.2 秒會自動送往已設定的辨識服務。"))
                    .setPositiveButton("知道了",null).show();
            }).setNegativeButton("取消",null).show();
    }
    private final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(isInitialStickyBroadcast())return;
            if(RemoteVoiceKey.DOWN.equals(intent.getAction()))broadcastKey(true);
            else if(RemoteVoiceKey.UP.equals(intent.getAction()))broadcastKey(false);
        }
    };
    @Override protected boolean remoteKeys(){return true;}
    @Override protected boolean bindable(KeyEvent event){
        return RemoteVoiceKey.binding(event)!=null;
    }
    @Override protected boolean microphone(KeyEvent event){
        return RemoteVoiceKey.matches(event,RemoteVoiceKey.bindings(getSharedPreferences("style",0)));
    }
    @Override protected SpeechInput.RemoteInput remote(KeyEvent event){return remote(0,event);}
    @Override protected String keyboardPrivacy(){
        return RemoteVoiceKey.isSk1()?"按麥克風鍵錄音，說完停頓 3 秒自動送往辨識服務。按 OK 或再按麥克風鍵（若系統支援）立即送出。前 5 秒沒說話或按返回則取消。啟用潤稿時另傳文字與提示詞。星環不保存錄音。":super.keyboardPrivacy();
    }
    @Override protected SpeechInput.RemoteInput remote(int code,KeyEvent event){
        return RemoteMicrophone.forKey(this,code,event,sources);
    }
    @Override protected String calibrated(KeyEvent event,long millis){
        if(RemoteVoiceKey.isSk1())return " · 停頓 3 秒送出，OK 立即送出，返回取消";
        String binding=RemoteVoiceKey.binding(event);
        if(binding==null)return "";
        closeOption();
        if(millis>=1000){
            sources.saveMode(binding,false);
            return " · 已記住放開送出";
        }
        if(millis>=0&&millis<80){
            option=new AlertDialog.Builder(this).setTitle("放開訊號只有 "+millis+" 毫秒")
                .setMessage("若剛才確實按住了 3 秒，這顆鍵只回報短脈衝。改為按一下啟動，說完停頓 1.2 秒自動送出辨識？")
                .setPositiveButton("記住單次觸發",(d,i)->{
                    if(d==option&&option.isShowing())sources.saveMode(binding,true);
                })
                .setNegativeButton("取消",null).show();
        }
        return " · "+millis+" ms，請按住 3 秒測試";
    }
    @Override protected void listen(boolean enable){
        if(enable){
            RemoteVoiceKey.register(this,receiver);
            Sk1Voice.diagnostic=new java.lang.ref.WeakReference<>(this);
        }else{
            closeOption();
            if(Sk1Voice.diagnostic.get()==this)Sk1Voice.diagnostic.clear();
            unregisterReceiver(receiver);
        }
    }
}
