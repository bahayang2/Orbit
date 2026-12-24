package tw.local.orbitime;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.os.Build;
import android.view.InputDevice;
import android.view.KeyEvent;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import tw.local.orbitphone.SpeechInput;

/** Select only an identifiable remote, never an arbitrary connected headset. */
final class RemoteMicrophone implements SpeechInput.RemoteInput {
    private final AudioManager audio;
    private final String name;
    private final Set<Integer> atPress=new HashSet<>();
    private final RemoteSources sources;
    private final String choice;
    private String origin;
    private final boolean single;

    static SpeechInput.RemoteInput forKey(Context context,int code,KeyEvent key,RemoteSources sources){
        return code==Sk1Voice.SEARCH?Sk1Voice.BRIDGE:new RemoteMicrophone(context,key,sources);
    }
    @Override public boolean singleTrigger(){return single;}

    RemoteMicrophone(Context context,KeyEvent key){
        this(context,key,new RemoteSources(context));
    }
    RemoteMicrophone(Context context,KeyEvent key,RemoteSources sources){
        audio=context.getSystemService(AudioManager.class);
        this.sources=sources;
        single=sources.single(key);
        choice=sources.choice();
        InputDevice device=key==null?null:key.getDevice();
        name=device==null?"":device.getName().trim();
        AudioDeviceInfo[] initial=audio.getDevices(AudioManager.GET_DEVICES_INPUTS);
        if(initial!=null)for(AudioDeviceInfo port:initial)atPress.add(port.getId());
    }

    static boolean voiceFormat(AudioDeviceInfo input){
        return Arrays.equals(input.getSampleRates(),new int[]{16000})
            &&Arrays.equals(input.getChannelCounts(),new int[]{1})
            &&Arrays.equals(input.getEncodings(),new int[]{AudioFormat.ENCODING_PCM_16BIT});
    }

    // A format alone cannot distinguish a remote from an unrelated headset.
    private int rank(AudioDeviceInfo input){
        String product=input.getProductName().toString().trim();
        int type=input.getType();
        if(!RemoteSources.external(type))return 0;
        boolean ble="ble_audio".equalsIgnoreCase(product);
        if(RemoteVoiceKey.isMax1()){
            // MAX1 reports DBBOX5C for every port instead of its policy tag.
            return ble||(Build.MODEL.equals(product)&&type==AudioDeviceInfo.TYPE_WIRED_HEADSET
                &&voiceFormat(input))?3:0;
        }
        if(!name.isEmpty()&&!Build.MODEL.equalsIgnoreCase(product)&&name.equalsIgnoreCase(product))return 3;
        if(ble)return 2;
        if(atPress.contains(input.getId())||!voiceFormat(input))return 0;
        // Only a newly appearing voice transport with a remote-specific name
        // may be auto-selected. Unknown devices remain available for manual testing.
        String lower=product.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("remote")||lower.contains("遙控")||lower.contains("遥控")?1:0;
    }

    @Override public AudioDeviceInfo select()throws SpeechInput.RemoteMicError{
        if(RemoteSources.SYSTEM.equals(choice)){origin="系統";return null;}
        AudioDeviceInfo[] inputs=audio.getDevices(AudioManager.GET_DEVICES_INPUTS);
        sources.observe(inputs,atPress);
        boolean manual=RemoteSources.manual(choice);
        AudioDeviceInfo best=null;
        int highest=0;
        boolean duplicate=false;
        for(AudioDeviceInfo input:inputs){
            int score=manual?(choice.equals(RemoteSources.id(input))?1:0):rank(input);
            if(score==0||score<highest)continue;
            if(score==highest){duplicate=true;continue;}
            best=input;highest=score;duplicate=false;
        }
        if(duplicate)throw new SpeechInput.RemoteMicError("有多個相同的音源，請拔除其他裝置後再試。");
        if(best!=null){
            origin=manual?"指定":highest==1?"新增":"自動";
            return best;
        }
        if(manual)throw new SpeechInput.RemoteMicError("指定音源未連接，請檢查「遙控器音源」。");
        if(RemoteVoiceKey.isMax1()&&!RemoteSources.FALLBACK.equals(choice))
            throw new SpeechInput.RemoteMicError("無法確認 MAX1 的 ble_audio 音源，請檢查遙控器。");
        return null;
    }

    @Override public AudioDeviceInfo resolve(boolean last)throws SpeechInput.RemoteMicError{
        AudioDeviceInfo selected=select();
        if(selected!=null||RemoteSources.SYSTEM.equals(choice))return selected;
        if(last&&RemoteSources.FALLBACK.equals(choice)){origin="系統備援";return null;}
        throw new SpeechInput.RemoteMicError("找不到遙控器音源，請到語音設定指定或測試音源。");
    }

    @Override public String origin(){return origin;}
}
