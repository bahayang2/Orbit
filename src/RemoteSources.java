package tw.local.orbitime;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.widget.Button;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import static android.media.AudioDeviceInfo.*;

/** Remote key policy only. The explicit system-mic button is independent. */
final class RemoteSources {
    static final String AUTO="auto", FALLBACK="fallback", SYSTEM="system";
    private static final int BLE_HEADSET=26; // API 31, compiled against API 30
    private final SharedPreferences prefs;
    private final Map<String,String> recent=new LinkedHashMap<>();

    RemoteSources(Context context){prefs=context.getSharedPreferences("remoteAudio",0);}
    String choice(){return prefs.getString("source",AUTO);}
    static boolean manual(String key){return !AUTO.equals(key)&&!FALLBACK.equals(key)&&!SYSTEM.equals(key);}
    static boolean external(int type){
        return type==TYPE_WIRED_HEADSET||type==TYPE_BLUETOOTH_SCO||type==BLE_HEADSET||
            type==TYPE_USB_HEADSET||type==TYPE_USB_DEVICE||type==TYPE_USB_ACCESSORY;
    }
    // Android port numbers change after a reconnect. Refuse indistinguishable
    // duplicates rather than remembering a transient number or guessing.
    static String id(AudioDeviceInfo input){
        String name=input.getProductName().toString();
        String address=Build.VERSION.SDK_INT>=28?input.getAddress():"";
        return input.getType()+":"+name.length()+":"+name+":"+(address==null?"":address);
    }
    static String label(AudioDeviceInfo input){
        String type;
        switch(input.getType()){
            case TYPE_BUILTIN_MIC:type="內建";break;
            case TYPE_BLUETOOTH_SCO:type="藍牙";break;
            case BLE_HEADSET:type="BLE";break;
            case TYPE_WIRED_HEADSET:type="耳麥";break;
            case TYPE_USB_DEVICE:case TYPE_USB_HEADSET:case TYPE_USB_ACCESSORY:type="USB";break;
            default:type="其他";
        }
        String name=input.getProductName().toString().replaceAll("\\p{Cntrl}"," ").trim();
        if(name.length()>24)name=name.substring(0,24)+"…";
        return type+" · "+name;
    }
    synchronized void observe(AudioDeviceInfo[] inputs,Set<Integer> initial){
        for(AudioDeviceInfo input:inputs){
            if(external(input.getType())&&!initial.contains(input.getId()))
                recent.put(id(input),label(input));
        }
    }
    String title(){
        String selected=choice();
        String text=AUTO.equals(selected)?"自動，找不到就停止":
            FALLBACK.equals(selected)?"自動，找不到時使用系統":
            SYSTEM.equals(selected)?"系統預設":prefs.getString("label","指定音源");
        return "遙控器音源："+text;
    }
    synchronized void choose(Button button){
        Context context=button.getContext();
        Map<String,String> choices=new LinkedHashMap<>();
        choices.put(AUTO,"自動，找不到就停止（建議）");
        choices.put(FALLBACK,"自動，找不到時使用系統麥克風");
        choices.put(SYSTEM,"一律使用系統預設麥克風");
        for(AudioDeviceInfo input:context.getSystemService(AudioManager.class).getDevices(AudioManager.GET_DEVICES_INPUTS)){
            if(input.getType()!=TYPE_BUILTIN_MIC&&!external(input.getType()))continue;
            String label=label(input);
            if(RemoteMicrophone.voiceFormat(input))label+=" · 16 kHz 單聲道";
            choices.put(id(input),label);
        }
        // A push-to-talk input may disappear as soon as the user releases the key.
        for(Map.Entry<String,String> e:recent.entrySet())
            choices.putIfAbsent(e.getKey(),e.getValue()+"（按鍵期間出現）");
        ArrayList<String> keys=new ArrayList<>(choices.keySet());
        String[] labels=choices.values().toArray(new String[0]);
        new AlertDialog.Builder(context).setTitle("選擇遙控器按鍵使用的音源")
            .setSingleChoiceItems(labels,keys.indexOf(choice()),(d,i)->{
                prefs.edit().putString("source",keys.get(i)).putString("label",labels[i]).apply();
                button.setText(title());d.dismiss();
            }).setNegativeButton("取消",null).show();
    }
}
