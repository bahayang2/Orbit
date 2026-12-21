package tw.local.orbitime;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.os.Build;
import android.view.InputDevice;
import android.view.KeyEvent;
import java.util.Arrays;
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

    // On MAX1 the policy tag is ble_audio, but getProductName() returns the
    // box model for every input. Only its BLE port has this fixed profile.
    private static boolean max1Port(AudioDeviceInfo input,String product){
        return RemoteVoiceKey.isMax1()&&Build.MODEL.equals(product)
            &&input.getType()==AudioDeviceInfo.TYPE_WIRED_HEADSET
            &&Arrays.equals(input.getSampleRates(),new int[]{16000})
            &&Arrays.equals(input.getChannelCounts(),new int[]{1})
            &&Arrays.equals(input.getEncodings(),new int[]{AudioFormat.ENCODING_PCM_16BIT});
    }

    @Override public AudioDeviceInfo select()throws SpeechInput.RemoteMicError{
        AudioDeviceInfo[] inputs=audio.getDevices(AudioManager.GET_DEVICES_INPUTS);
        AudioDeviceInfo named=null,ble=null;
        int matching=0,bleCount=0;
        for(AudioDeviceInfo input:inputs){
            String product=input.getProductName().toString();
            if("ble_audio".equalsIgnoreCase(product)||max1Port(input,product)){ble=input;bleCount++;}
            if(!name.isEmpty()&&name.equalsIgnoreCase(product)
                    &&input.getType()!=AudioDeviceInfo.TYPE_BUILTIN_MIC){
                named=input;matching++;
            }
        }
        if(RemoteVoiceKey.isMax1()){
            if(bleCount==1)return ble;
            throw new SpeechInput.RemoteMicError("無法確認唯一的 ble_audio，已取消。請檢查遙控器連線。");
        }
        if(matching==1)return named;
        if(bleCount==1)return ble;
        return null; // Let Android route MIC, and disclose that in the recording hint.
    }
}
