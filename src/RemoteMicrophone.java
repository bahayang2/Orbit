package tw.local.orbitime;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.view.InputDevice;
import android.view.KeyEvent;
import tw.local.orbitphone.SpeechInput;

/** Select only an identifiable remote, never an arbitrary connected headset. */
final class RemoteMicrophone implements SpeechInput.RemoteInput {
    private final AudioManager audio;
    private final String name;

    RemoteMicrophone(Context context,KeyEvent key){
        audio=context.getSystemService(AudioManager.class);
        InputDevice device=key==null?null:key.getDevice();
        name=device==null?"":device.getName();
    }

    @Override public AudioDeviceInfo select()throws SpeechInput.RemoteMicError{
        AudioDeviceInfo[] inputs=audio.getDevices(AudioManager.GET_DEVICES_INPUTS);
        AudioDeviceInfo named=null,ble=null,wired=null;
        int matching=0,bleCount=0,wiredCount=0;
        for(AudioDeviceInfo input:inputs){
            String product=input.getProductName().toString();
            if(input.getType()==AudioDeviceInfo.TYPE_WIRED_HEADSET){
                wired=input;wiredCount++;
            }
            if("ble_audio".equalsIgnoreCase(product)){ble=input;bleCount++;}
            if(!name.isEmpty()&&name.equalsIgnoreCase(product)
                    &&input.getType()!=AudioDeviceInfo.TYPE_BUILTIN_MIC){
                named=input;matching++;
            }
        }
        if(RemoteVoiceKey.isMax1()){
            // DBBOX5C advertises its BLE remote as a wired headset.
            if(bleCount==1)return ble;
            if(wiredCount==1)return wired;
            throw new SpeechInput.RemoteMicError("無法選用遙控器麥克風，請確認藍牙連線。");
        }
        if(matching==1)return named;
        if(bleCount==1)return ble;
        return null; // Let Android route MIC, and disclose that in the recording hint.
    }
}
