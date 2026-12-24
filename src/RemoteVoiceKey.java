package tw.local.orbitime;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.InputDevice;
import android.view.KeyEvent;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** A remote may deliver both a physical key and a protected system broadcast. */
final class RemoteVoiceKey extends BroadcastReceiver {
    private static final int DICTATE=319; // KeyEvent.KEYCODE_DICTATE, newer than compile SDK 30.
    static final String DOWN="com.dangbei.voicekey.down", UP="com.dangbei.voicekey.up";
    private static final String SYSTEM_KEY_PERMISSION="android.permission.INJECT_EVENTS";
    private static final String CUSTOM="remoteVoiceKeys";
    private final OrbitIME ime;
    private final Set<String> custom;

    private RemoteVoiceKey(OrbitIME ime){
        this.ime=ime;
        custom=bindings(ime.getSharedPreferences("style",0));
    }

    static boolean isMax1(){return "DBBOX5C".equals(Build.MODEL);}
    static boolean isSk1(){return "SK1".equalsIgnoreCase(Build.MODEL);}

    static Set<String> bindings(SharedPreferences prefs){
        try{return prefs.getStringSet(CUSTOM,Collections.emptySet());}
        catch(ClassCastException damaged){return Collections.emptySet();}
    }

    static void save(SharedPreferences prefs,String binding){
        Set<String> keys=new HashSet<>(bindings(prefs));
        if(binding==null)keys.clear();else keys.add(binding);
        prefs.edit().putStringSet(CUSTOM,keys).apply();
    }

    static String binding(KeyEvent event){
        int k=event.getKeyCode();
        if(!event.hasNoModifiers()||KeyEvent.isModifierKey(k)||OrbitIME.confirm(k)
                ||k==KeyEvent.KEYCODE_BACK||k==KeyEvent.KEYCODE_HOME||k==KeyEvent.KEYCODE_POWER
                ||k==KeyEvent.KEYCODE_VOLUME_DOWN||k==KeyEvent.KEYCODE_VOLUME_UP
                ||k==KeyEvent.KEYCODE_MUTE||k==KeyEvent.KEYCODE_VOLUME_MUTE
                ||(k>=KeyEvent.KEYCODE_DPAD_UP&&k<=KeyEvent.KEYCODE_DPAD_RIGHT))return null;
        InputDevice device=event.getDevice();
        if(device==null||device.isVirtual()||device.getDescriptor()==null||device.getDescriptor().isEmpty())return null;
        // Never persist typed characters from an alphabetic keyboard.
        if(device.getKeyboardType()==InputDevice.KEYBOARD_TYPE_ALPHABETIC&&event.isPrintingKey())return null;
        if(k==KeyEvent.KEYCODE_UNKNOWN&&event.getScanCode()<=0)return null;
        return device.getDescriptor()+":"+(k==KeyEvent.KEYCODE_UNKNOWN?"scan"+event.getScanCode():"key"+k);
    }

    boolean matches(KeyEvent event){
        return matches(event,custom);
    }
    static boolean matches(KeyEvent event,Set<String> custom){
        int key=event.getKeyCode();
        if(key==KeyEvent.KEYCODE_VOICE_ASSIST||key==KeyEvent.KEYCODE_ASSIST||key==DICTATE)return true;
        if(!custom.isEmpty()){
            String id=binding(event);
            if(id!=null&&custom.contains(id))return true;
        }
        if(key!=KeyEvent.KEYCODE_F5||!event.hasNoModifiers())return false;
        InputDevice device=event.getDevice();
        // F5 is also a normal computer keyboard shortcut.
        if(device!=null&&device.getKeyboardType()==InputDevice.KEYBOARD_TYPE_ALPHABETIC)return false;
        return isMax1()||event.isFromSource(InputDevice.SOURCE_DPAD)
                ||(device!=null&&!device.isVirtual()&&device.supportsSource(InputDevice.SOURCE_DPAD));
    }

    static RemoteVoiceKey listen(OrbitIME ime){
        if(!ime.voiceField())return null;
        RemoteVoiceKey key=new RemoteVoiceKey(ime);
        register(ime,key);
        return key;
    }
    static void register(Context context,BroadcastReceiver key){
        IntentFilter filter=new IntentFilter(DOWN);
        filter.addAction(UP);
        // The sender is system UID 1000. Require a platform signature permission on Android 11.
        // 4 = Context.RECEIVER_NOT_EXPORTED (API 33+, compiled against SDK 30).
        if(Build.VERSION.SDK_INT>=33)context.registerReceiver(key,filter,SYSTEM_KEY_PERMISSION,null,4);
        else context.registerReceiver(key,filter,SYSTEM_KEY_PERMISSION,null);
    }

    @Override public void onReceive(Context context,Intent intent){
        if(isInitialStickyBroadcast()||ime.remoteMic!=this)return;
        if(DOWN.equals(intent.getAction()))ime.remoteVoiceDown(KeyEvent.KEYCODE_F5,null);
        else if(UP.equals(intent.getAction()))ime.releaseVoiceKey(KeyEvent.KEYCODE_F5,null);
    }
}
