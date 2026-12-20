package tw.local.orbitphone;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.json.JSONException;

/** Capture locally, then run the imported OpenTypeless recognition and polish stages. */
public class SpeechInput {
    public static final String MIC=Manifest.permission.RECORD_AUDIO;
    public static final String REMOTE_RECORDING="錄音中，放開後辨識";
    public static final String PRIVACY="錄音會送往匯入的辨識服務；原始轉寫與提示詞會送往潤稿服務。星環不保存錄音。";
    private static final Executor WORKER=Executors.newSingleThreadExecutor();
    private final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private Session current;

    public SpeechInput(Context context){this.context=context;}
    public boolean active(){return current!=null;}
    public boolean finishing(){return current!=null&&current.stopped;}
    public static boolean permitted(Context context){
        return context.checkSelfPermission(MIC)==PackageManager.PERMISSION_GRANTED;
    }

    public void start(Consumer<String> status,BiConsumer<String,String> result){
        start(null,status,result);
    }
    public interface RemoteInput {
        /** Null selects the system microphone. Throw if a specific route is mandatory but unavailable. */
        AudioDeviceInfo select()throws RemoteMicError;
    }
    public void start(RemoteInput remote,Consumer<String> status,BiConsumer<String,String> result){
        if(active())return;
        if(!permitted(context)){status.accept("請到星環首頁「語音輸入設定」授權麥克風。");return;}
        Session s=new Session(remote,status,result);
        current=s;status.accept("正在準備錄音…");
        // Beyond recording duration, bound both network calls even if a server sends endless keepalives.
        s.timeout=()->{if(current==s){cancel();status.accept("語音處理逾時，請重試。");}};
        WORKER.execute(s::run);
    }
    public void stop(){
        Session s=current;
        if(s==null||s.stopped)return;
        s.stopped=true;s.status.accept("正在轉寫…");
    }
    public void cancel(){
        Session s=current;
        current=null;
        if(s==null)return;
        s.cancelled=true;main.removeCallbacks(s.timeout);s.api.cancel();
    }

    private final class Session {
        final RemoteInput remote;
        final Consumer<String> status;
        final BiConsumer<String,String> result;
        final VoiceApi api=new VoiceApi();
        volatile boolean stopped,cancelled;
        Runnable timeout;
        Session(RemoteInput remote,Consumer<String> status,BiConsumer<String,String> result){
            this.remote=remote;this.status=status;this.result=result;
        }
        void message(String text,boolean whileRecording){main.post(()->{
            if(current==this&&(!whileRecording||!stopped))status.accept(text);
        });}
        void done(String text,String notice){main.post(()->{
            if(current!=this)return;
            current=null;main.removeCallbacks(timeout);
            if(text==null)status.accept(notice);else result.accept(text,notice);
        });}
        void run(){
            VoiceProfile.Access access;
            try{access=VoiceProfile.load(context);}
            catch(Exception e){done(null,"無法讀取語音設定，請重新匯入。");return;}
            if(cancelled)return;
            if(access==null){done(null,"請先到「語音輸入設定」匯入 OpenTypeless 設定。");return;}
            main.post(()->{if(current==this)main.postDelayed(timeout,(access.profile.seconds+80)*1000L);});
            byte[] pcm;
            try{pcm=record(access.profile.seconds);}
            catch(RemoteMicError e){done(null,e.getMessage());return;}
            catch(IOException|RuntimeException e){done(null,"無法錄音，請檢查麥克風或改用手機。");return;}
            if(cancelled)return;
            if(pcm.length==0){done(null,"沒有收到語音，請按住語音鍵再說話。");return;}
            stopped=true;message("正在轉寫…",false);
            String raw;
            try{raw=api.recognize(access,pcm);}
            catch(IOException|JSONException e){done(null,error("轉寫",e));return;}
            if(cancelled)return;
            if(raw.isEmpty()){done(null,"辨識服務沒有回傳文字。");return;}
            message("正在潤稿…",false);
            try{done(api.polish(access,raw),"");}
            catch(IOException|JSONException e){done(raw,error("潤稿",e)+"已保留原始轉寫。");}
        }
        byte[] record(int seconds)throws IOException {
            if(stopped||cancelled)return new byte[0];
            int rate=VoiceApi.RATE,maxBytes=rate*2*seconds;
            int min=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IOException("Audio format unavailable");
            AudioRecord recorder=new AudioRecord(MediaRecorder.AudioSource.MIC,rate,
                AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,4096));
            ByteArrayOutputStream out=new ByteArrayOutputStream(Math.min(maxBytes,rate*4));
            try{
                if(recorder.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("AudioRecord not initialized");
                AudioDeviceInfo input=remote==null?null:remote.select();
                if(input!=null&&!recorder.setPreferredDevice(input))
                    throw new RemoteMicError("無法選用遙控器麥克風，請確認藍牙連線。");
                if(stopped||cancelled)return new byte[0];
                recorder.startRecording();
                if(recorder.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Mic not recording");
                message(remote==null?"正在錄音… 放開後轉寫":
                        input==null?"系統麥克風錄音中，放開後辨識":REMOTE_RECORDING,true);
                long deadline=SystemClock.elapsedRealtime()+seconds*1000L;
                byte[] buffer=new byte[2048];
                int peak=0;
                while(!stopped&&!cancelled&&out.size()<maxBytes&&SystemClock.elapsedRealtime()<deadline){
                    int n=recorder.read(buffer,0,Math.min(buffer.length,maxBytes-out.size()),
                        remote==null?AudioRecord.READ_BLOCKING:AudioRecord.READ_NON_BLOCKING);
                    if(n<0||(n&1)!=0)throw new IOException("Mic read failed");
                    if(n==0){SystemClock.sleep(10);continue;}
                    if(input!=null){
                        AudioDeviceInfo actual=recorder.getRoutedDevice();
                        if(actual==null||actual.getId()!=input.getId())
                            throw new RemoteMicError("錄音未連到遙控器，已取消。");
                    }
                    for(int i=0;i<n;i+=2){
                        int sample=(buffer[i]&255)|(buffer[i+1]<<8);
                        peak=Math.max(peak,Math.abs(sample));
                    }
                    out.write(buffer,0,n);
                }
                if(cancelled)return new byte[0];
                if(remote!=null){
                    AudioDeviceInfo routed=recorder.getRoutedDevice();
                    AudioRecordingConfiguration config=Build.VERSION.SDK_INT>=29?recorder.getActiveRecordingConfiguration():null;
                    boolean muted=Build.VERSION.SDK_INT>=29&&config!=null&&config.isClientSilenced();
                    android.util.Log.i("Orbit","remote.capture device="+(routed==null?"unknown":routed.getId())+" samples="+out.size()/2+
                        " peak="+peak+" silenced="+(config==null?"unknown":Boolean.toString(muted)));
                    if(peak==0&&muted)throw new RemoteMicError("系統已將遙控器錄音靜音，請關閉其他語音服務。");
                    if(!stopped)throw new RemoteMicError("已達錄音上限，未收到放開訊號，已取消。");
                }
                return peak>0&&out.size()>=rate/5?out.toByteArray():new byte[0];
            }finally{
                try{if(recorder.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING)recorder.stop();}
                finally{recorder.release();}
            }
        }
    }
    public static final class RemoteMicError extends IOException {
        public RemoteMicError(String message){super(message);}
    }
    private static String error(String stage,Exception failure){
        if(failure instanceof VoiceApi.HttpError){
            int code=((VoiceApi.HttpError)failure).code;
            if(code==401||code==403)return stage+"服務拒絕存取（HTTP "+code+"），請檢查憑證。";
            if(code>=300&&code<400)return stage+"服務要求轉址，請核對端點。";
            return stage+"失敗（HTTP "+code+"）。";
        }
        return stage+"失敗，請檢查網路或模型服務。";
    }
}
