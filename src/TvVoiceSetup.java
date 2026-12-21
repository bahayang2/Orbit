package tw.local.orbitime;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import tw.local.orbitphone.SpeechInput;
import tw.local.orbitphone.VoiceSetup;

/** Enable the same remote keys and microphone routing as the keyboard only while testing. */
public final class TvVoiceSetup extends VoiceSetup {
    private RemoteSources sources;
    @Override protected void sourceControls(LinearLayout root){
        sources=new RemoteSources(this);
        Button source=new Button(this);
        source.setAllCaps(false);source.setText(sources.title());
        source.setOnClickListener(v->sources.choose(source));
        root.addView(source);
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
    @Override protected SpeechInput.RemoteInput remote(KeyEvent event){
        return new RemoteMicrophone(this,event,sources);
    }
    @Override protected void listen(boolean enable){
        if(enable)RemoteVoiceKey.register(this,receiver);
        else unregisterReceiver(receiver);
    }
}
