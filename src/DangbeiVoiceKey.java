package tw.local.orbitime;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.view.KeyEvent;
import java.util.function.Supplier;

/** MAX1 delivers the same physical hold as F5 and as system-server broadcasts. */
final class DangbeiVoiceKey extends BroadcastReceiver implements Supplier<AudioDeviceInfo> {
    private static final String DOWN="com.dangbei.voicekey.down", UP="com.dangbei.voicekey.up";
    private static final String SYSTEM_KEY_PERMISSION="android.permission.INJECT_EVENTS";
    private final OrbitIME ime;

    private DangbeiVoiceKey(OrbitIME ime){this.ime=ime;}

    static boolean isMax1(){return "DBBOX5C".equals(Build.MODEL);}

    static DangbeiVoiceKey listen(OrbitIME ime){
        if(!isMax1()||!ime.voiceField())return null;
        DangbeiVoiceKey key=new DangbeiVoiceKey(ime);
        IntentFilter filter=new IntentFilter(DOWN);
        filter.addAction(UP);
        // The sender is system UID 1000. Require a platform signature permission on Android 11.
        // 4 = Context.RECEIVER_NOT_EXPORTED (API 33+, compiled against SDK 30).
        if(Build.VERSION.SDK_INT>=33)ime.registerReceiver(key,filter,SYSTEM_KEY_PERMISSION,null,4);
        else ime.registerReceiver(key,filter,SYSTEM_KEY_PERMISSION,null);
        return key;
    }

    @Override public AudioDeviceInfo get(){
        // DBBOX5C's audio policy publishes ble_audio as a wired headset, not SCO.
        AudioManager audio=ime.getSystemService(AudioManager.class);
        AudioDeviceInfo headset=null;
        int count=0;
        for(AudioDeviceInfo input:audio.getDevices(AudioManager.GET_DEVICES_INPUTS)){
            if(input.getType()!=AudioDeviceInfo.TYPE_WIRED_HEADSET)continue;
            if("ble_audio".contentEquals(input.getProductName()))return input;
            headset=input;
            count++;
        }
        return count==1?headset:null;
    }

    @Override public void onReceive(Context context,Intent intent){
        if(isInitialStickyBroadcast()||ime.remoteMic!=this)return;
        if(DOWN.equals(intent.getAction()))ime.remoteVoiceDown();
        else if(UP.equals(intent.getAction()))ime.releaseVoiceKey(KeyEvent.KEYCODE_F5,false);
    }
}
