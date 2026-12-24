package tw.local.orbitime;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.ComponentName;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.util.Log;
import java.lang.ref.WeakReference;
import tw.local.orbitphone.SpeechInput;

/** Keep the 25.4 component name so the user's system search default survives upgrades. */
public final class Sk1Voice extends Activity {
    static final int SEARCH=-2;
    static final String PREVIOUS="previousSearch";
    private static WeakReference<OrbitIME> visible=new WeakReference<>(null);
    static WeakReference<TvVoiceSetup> diagnostic=new WeakReference<>(null);

    static void shown(OrbitIME ime){
        visible=new WeakReference<>(ime);
    }
    static void hidden(OrbitIME ime){
        if(visible.get()==ime)visible.clear();
    }

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        finish();
        if(saved!=null||!RecognizerIntent.ACTION_WEB_SEARCH.equals(getIntent().getAction()))return;
        TvVoiceSetup setup=diagnostic.get();
        if(setup!=null&&setup.handleSearch())return;
        OrbitIME ime=visible.get();
        if(ime!=null&&ime.isInputViewShown()){
            Log.i("Orbit","voice.search keyboard");
            ime.remoteVoiceDown(SEARCH,null);
            return;
        }
        Log.i("Orbit","voice.search external");
        // The only installations enabled before the in-app switch used USearch.
        Object previous=getSharedPreferences("remoteAudio",0).getAll().get(PREVIOUS);
        if(previous==null)previous="com.uapplication.search/.SpeechRecognizerActivity";
        ComponentName target=previous instanceof String?ComponentName.unflattenFromString((String)previous):null;
        if(target==null||target.getPackageName().equals(getPackageName())){
            unavailable();
            return;
        }
        try{
            startActivity(new Intent(RecognizerIntent.ACTION_WEB_SEARCH)
                .setComponent(target)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }catch(ActivityNotFoundException|SecurityException e){
            Log.w("Orbit","System search unavailable",e);
            unavailable();
        }
    }
    private void unavailable(){
        android.widget.Toast.makeText(this,"請在語音輸入設定重新選擇搜尋程式",android.widget.Toast.LENGTH_LONG).show();
    }

    static final SpeechInput.RemoteInput BRIDGE=new SpeechInput.RemoteInput(){
        @Override public android.media.AudioDeviceInfo select(){return null;}
        @Override public boolean voiceBridge(){return true;}
        @Override public String origin(){return "遙控器混音";}
    };
}
