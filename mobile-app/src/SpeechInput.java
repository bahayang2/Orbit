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
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.json.JSONException;

/** Capture locally, then run the imported OpenTypeless recognition and polish stages. */
public class SpeechInput {
    public static final String MIC=Manifest.permission.RECORD_AUDIO;
    public static final String REMOTE_RECORDING="錄音中，放開後辨識";
    public static final String PRIVACY="放開後送往辨識服務；啟用潤稿時另傳文字與提示詞。星環不保存錄音。";
    enum Mode {
        AUTO("自動"), QUICK("快速辨識"), POLISH("智慧潤稿");
        final String label;
        Mode(String label){this.label=label;}
        boolean polish(boolean search){return this==POLISH||(this==AUTO&&!search);}
        static Mode read(Context context){
            String value=context.getSharedPreferences("voiceMode",0).getString("mode","");
            for(Mode mode:values())if(mode.name().equals(value))return mode;
            return AUTO;
        }
        void save(Context context){
            context.getSharedPreferences("voiceMode",0).edit().putString("mode",name()).apply();
        }
    }
    private static final Executor WORKER=Executors.newSingleThreadExecutor();
    private static final Executor NETWORK=new ThreadPoolExecutor(2,2,0,TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(2));
    private final Executor worker,network;
    private final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private Session current;
    private boolean searchField;

    public SpeechInput(Context context){this(context,WORKER,NETWORK);}
    SpeechInput(Context context,Executor worker){this(context,worker,worker);}
    SpeechInput(Context context,Executor worker,Executor network){
        this.context=context;this.worker=worker;this.network=network;
    }
    public void setSearchField(boolean search){searchField=search;}
    public boolean active(){return current!=null;}
    public boolean finishing(){return current!=null&&current.stopped;}
    public static boolean permitted(Context context){
        return context.checkSelfPermission(MIC)==PackageManager.PERMISSION_GRANTED;
    }

    public void start(Consumer<String> status,BiConsumer<String,String> result){
        start(null,status,result);
    }
    public interface RemoteInput {
        /** One discovery snapshot. Only resolve() may authorize system routing. */
        AudioDeviceInfo select()throws RemoteMicError;
        default AudioDeviceInfo resolve(boolean last)throws RemoteMicError{return select();}
        default String origin(){return "遙控器";}
    }
    public void start(RemoteInput remote,Consumer<String> status,BiConsumer<String,String> result){
        begin(remote,status,result,false);
    }
    void monitor(RemoteInput remote,Consumer<String> status){
        begin(remote,status,null,true);
    }
    private void begin(RemoteInput remote,Consumer<String> status,BiConsumer<String,String> result,boolean local){
        if(active())return;
        if(!permitted(context)){status.accept("請到星環首頁「語音輸入設定」授權麥克風。");return;}
        Session s=new Session(remote,status,result,local);
        current=s;status.accept("正在準備錄音…");
        s.arm(10000,"無法啟動錄音，請重試。");
        worker.execute(s::run);
    }
    public void stop(){
        Session s=current;
        if(s==null||s.stopped)return;
        s.releasedAt=SystemClock.elapsedRealtime();
        s.stopped=true;s.status.accept("正在結束錄音…");
    }
    public void cancel(){
        Session s=current;
        current=null;
        if(s==null)return;
        s.cancelled=true;main.removeCallbacks(s.timeout);s.api.cancel();
    }
    public boolean polishing(){return current!=null&&current.original!=null;}
    public void useOriginal(){
        if(polishing())current.finishOriginal("已使用原始轉寫。");
    }

    /** Retain only the recording, not a second contiguous WAV or multipart payload. */
    static final class Pcm {
        private static final int CHUNK=32768;
        private final ArrayList<byte[]> blocks=new ArrayList<>();
        private int bytes;
        int size(){return bytes;}
        void append(byte[] buffer,int length){
            for(int offset=0;offset<length;){
                int pos=bytes%CHUNK;
                if(pos==0)blocks.add(new byte[CHUNK]);
                int count=Math.min(length-offset,CHUNK-pos);
                System.arraycopy(buffer,offset,blocks.get(blocks.size()-1),pos,count);
                offset+=count;bytes+=count;
            }
        }
        void writeTo(OutputStream out)throws IOException{
            int remaining=bytes;
            for(byte[] block:blocks){
                int n=Math.min(CHUNK,remaining);
                out.write(block,0,n);remaining-=n;
            }
        }
    }
    /** 20 ms frames, independent of how the audio driver splits reads. */
    static final class Level {
        private static final int FRAME=VoiceApi.RATE/50;
        private int count,sum;
        private long squares;
        private double floor=Double.NaN;
        private int voiced,gap;
        private boolean detected;
        int peak,db=-96,loudest=-96;
        boolean audible(){return detected;}
        private void observe(){
            loudest=Math.max(loudest,db);
            if(Double.isNaN(floor))floor=db;
            // Track quieter frames quickly, louder ones slowly. Allow speech
            // starting at key-down even if there was no quiet lead-in.
            floor+=(db-floor)*(db<floor?0.4:0.01);
            if(db>=-54&&(db>=-36||db>=floor+7)){
                gap=0;
                if(++voiced>=6)detected=true;
            }else if(++gap>3)voiced=0;
        }
        void add(byte[] buffer,int n){
            for(int i=0;i<n;i+=2){
                int sample=(buffer[i]&255)|(buffer[i+1]<<8);
                peak=Math.max(peak,Math.abs(sample));
                sum+=sample;squares+=(long)sample*sample;
                if(++count==FRAME){
                    double mean=(double)sum/FRAME;
                    double ac=(double)squares/FRAME-mean*mean;
                    db=(int)Math.round(10*Math.log10(Math.max(0.25,ac)/(32768d*32768)));
                    observe();
                    count=sum=0;squares=0;
                }
            }
        }
        String label(long millis,String source){
            int seconds=(int)(millis/1000);
            String bars="▂▃▄▅▆▇█".substring(0,Math.max(0,Math.min(7,(db+65)/8)));
            return String.format(java.util.Locale.ROOT,"%s %02d:%02d  %s %d dBFS",source,
                seconds/60,seconds%60,bars,db);
        }
    }
    final class Session {
        final RemoteInput remote;
        final Consumer<String> status;
        final BiConsumer<String,String> result;
        final VoiceApi api=new VoiceApi();
        final boolean local;
        final boolean polish=Mode.read(context).polish(searchField);
        volatile boolean stopped,cancelled;
        volatile long releasedAt=Long.MAX_VALUE;
        Runnable timeout;
        String original;
        void finishOriginal(String notice){
            cancel();
            result.accept(original,notice);
        }
        void arm(long millis,String failure){
            if(timeout!=null)main.removeCallbacks(timeout);
            timeout=()->{
                if(current!=this)return;
                if(original!=null)finishOriginal(failure+"已保留原始轉寫。");
                else{cancel();status.accept(failure);}
            };
            main.postDelayed(timeout,millis);
        }
        Session(RemoteInput remote,Consumer<String> status,BiConsumer<String,String> result,boolean local){
            this.remote=remote;this.status=status;this.result=result;this.local=local;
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
            try{access=local?null:VoiceProfile.load(context);}
            catch(Exception e){done(null,VoiceProfile.readError(e));return;}
            if(cancelled)return;
            if(!local&&access==null){done(null,"請先到「語音輸入設定」匯入 OpenTypeless 設定。");return;}
            int seconds=local?30:access.profile.seconds;
            Pcm pcm;
            try{pcm=record(seconds);}
            catch(RemoteMicError e){done(null,e.getMessage());return;}
            catch(IOException|RuntimeException e){done(null,"無法錄音，請檢查麥克風或改用手機。");return;}
            if(cancelled)return;
            if(local){done(null,report);return;}
            if(pcm==null){done(null,"沒有收到語音，請按住語音鍵再說話。");return;}
            main.post(()->{
                if(current!=this)return;
                arm(50000,"語音辨識逾時，請重試。");
                status.accept("正在辨識語音…");
                dispatch(()->recognize(access,pcm));
            });
        }
        void dispatch(Runnable task){
            try{network.execute(task);}
            catch(RejectedExecutionException busy){
                if(original!=null)done(original,"潤稿服務忙碌，已保留原始轉寫。");
                else done(null,"辨識服務忙碌，請稍後再試。");
            }
        }
        void recognize(VoiceProfile.Access access,Pcm pcm){
            if(cancelled)return;
            String raw;
            try{raw=api.recognize(access,pcm);}
            catch(IOException|JSONException|RuntimeException e){done(null,error("轉寫",e));return;}
            if(cancelled)return;
            if(raw.isEmpty()){done(null,"辨識服務沒有回傳文字。");return;}
            if(!polish){done(raw,"");return;}
            main.post(()->beginPolish(access,raw));
        }
        void beginPolish(VoiceProfile.Access access,String raw){
            if(current!=this)return;
            original=raw;
            arm(30000,"潤稿逾時，");
            status.accept("正在 AI 潤稿…");
            dispatch(()->{
                if(cancelled)return;
                try{done(api.polish(access,raw),"");}
                catch(IOException|JSONException|RuntimeException e){done(raw,error("潤稿",e)+"已保留原始轉寫。");}
            });
        }
        AudioDeviceInfo selectInput()throws RemoteMicError{
            if(remote==null)return null;
            message("正在連接遙控器麥克風…",true);
            // Some BLE remotes expose the input only after the key-down event.
            for(int attempt=0;!cancelled&&!stopped;attempt++){
                try{return remote.resolve(attempt==8);}
                catch(RemoteMicError e){
                    if(cancelled||stopped)return null;
                    if(attempt>=8)throw e;
                    SystemClock.sleep(75);
                }
            }
            return null;
        }
        String report="沒有收到音訊，請按住按鍵再說話。";
        String source(AudioDeviceInfo actual){
            String device=actual==null?"音源待確認":actual.getProductName().toString();
            if(device.length()>16)device=device.substring(0,16);
            return (remote==null?"系統":remote.origin())+" · "+device;
        }
        String reading(AudioRecord recorder,Level level,long elapsed,boolean finished){
            AudioDeviceInfo actual=recorder.getRoutedDevice();
            AudioRecordingConfiguration config=Build.VERSION.SDK_INT>=29?recorder.getActiveRecordingConfiguration():null;
            String muted=Build.VERSION.SDK_INT<29||config==null?"未知":config.isClientSilenced()?"是":"否";
            String route=actual==null?"路由未知":"路由 #"+actual.getId();
            String summary=level.label(elapsed,source(actual))+"\n"+route+" · 系統靜音："+muted;
            if(!finished)return summary+" · "+(level.audible()?"有有效聲音":"請說話");
            summary+=" · 最高 "+level.loudest+" dBFS\n";
            if(!stopped)return summary+"已達上限，未收到放開。請再按住並放開。";
            if("是".equals(muted))return summary+"系統已靜音，請關閉其他語音服務再試。";
            if(actual==null)return summary+"無法確認音源，請檢查連線後再試。";
            if(!level.audible())return summary+"未偵測到有效聲音，請靠近麥克風重試。";
            if(remote==null)return summary+"系統麥克風已收到有效聲音。";
            if(remote.origin().startsWith("系統"))
                return summary+"系統音源有聲，未確認是遙控器。";
            if(!"否".equals(muted))return summary+"有有效聲音，系統靜音狀態未知。";
            return summary+("指定".equals(remote.origin())?"按鍵與指定音源測試通過。":"遙控器按鍵與收音測試通過。");
        }
        Pcm record(int seconds)throws IOException {
            AudioDeviceInfo input=selectInput();
            if(stopped||cancelled){
                if(remote!=null&&!cancelled)throw new RemoteMicError("音源就緒前已放開，未錄音。請按住再試。");
                return null;
            }
            int rate=VoiceApi.RATE,maxBytes=rate*2*seconds;
            int min=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IOException("Audio format unavailable");
            AudioRecord recorder=new AudioRecord(MediaRecorder.AudioSource.MIC,rate,
                AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min,4096));
            Pcm out=new Pcm();
            try{
                if(recorder.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("AudioRecord not initialized");
                if(input!=null&&!recorder.setPreferredDevice(input))
                    throw new RemoteMicError("無法選用遙控器麥克風，請確認藍牙連線。");
                if(stopped||cancelled)return null;
                recorder.startRecording();
                if(recorder.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Mic not recording");
                main.post(()->{if(current==this)arm((seconds+3)*1000L,"錄音逾時，已取消。");});
                boolean waitingForRoute=input!=null;
                String recording=local?"本機測音中，放開結束":remote==null?"正在錄音… 放開後轉寫":
                        input==null?"系統麥克風錄音中，放開後辨識":REMOTE_RECORDING;
                if(!waitingForRoute)message(recording,true);
                long start=SystemClock.elapsedRealtime(),deadline=start+seconds*1000L,next=start+150;
                byte[] buffer=new byte[2048];
                Level level=new Level();
                int received=0;
                while(!stopped&&!cancelled&&received<maxBytes&&SystemClock.elapsedRealtime()<deadline){
                    int n=recorder.read(buffer,0,Math.min(buffer.length,maxBytes-received),
                        AudioRecord.READ_NON_BLOCKING);
                    if(n<0||(n&1)!=0)throw new IOException("Mic read failed");
                    AudioDeviceInfo actual=recorder.getRoutedDevice();
                    long now=SystemClock.elapsedRealtime();
                    if(waitingForRoute){
                        if(now-start>=600)throw new RemoteMicError("遙控器音訊路由逾時，請重新按住再試。");
                        if(actual==null){
                            received+=n;
                            if(n==0)SystemClock.sleep(10);
                            continue;
                        }
                    }
                    if(input!=null&&(n>0||waitingForRoute)){
                        if(actual==null||actual.getId()!=input.getId())
                            throw new RemoteMicError("錄音未連到遙控器，已取消。");
                        if(waitingForRoute){waitingForRoute=false;message(recording,true);}
                    }
                    level.add(buffer,n);
                    if(now>=next&&local){
                        report=reading(recorder,level,now-start,false);
                        message(report,true);next=now+200;
                    }else if(now>=next){
                        String tip=now-start>1000&&!level.audible()?"靠近麥克風說話":"放開辨識";
                        message(level.label(now-start,source(actual))+" · "+tip,true);
                        next=now+200;
                    }
                    if(n==0){SystemClock.sleep(10);continue;}
                    received+=n;
                    if(!local)out.append(buffer,n);
                }
                if(cancelled)return null;
                if(waitingForRoute)throw new RemoteMicError("未確認遙控器音訊路由，未送出錄音。");
                if(local){
                    report=reading(recorder,level,SystemClock.elapsedRealtime()-start,true)+"\n本機測試結束，未上傳。";
                    return null;
                }
                if(!releasedBeforeLimit(deadline,received,maxBytes))
                    throw new RemoteMicError("已達錄音上限，已取消，未送出錄音。");
                if(remote!=null){
                    AudioDeviceInfo routed=recorder.getRoutedDevice();
                    AudioRecordingConfiguration config=Build.VERSION.SDK_INT>=29?recorder.getActiveRecordingConfiguration():null;
                    boolean muted=Build.VERSION.SDK_INT>=29&&config!=null&&config.isClientSilenced();
                    android.util.Log.i("Orbit","remote.capture device="+(routed==null?"unknown":routed.getId())+" samples="+out.size()/2+
                        " peak="+level.peak+" silenced="+(config==null?"unknown":Boolean.toString(muted)));
                    if(muted)throw new RemoteMicError("系統已將遙控器錄音靜音，請關閉其他語音服務。");
                }
                return level.audible()?out:null;
            }finally{
                try{if(recorder.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING)recorder.stop();}
                finally{recorder.release();}
            }
        }
        boolean releasedBeforeLimit(long deadline,int bytes,int cap){
            return stopped&&releasedAt<deadline&&bytes<cap&&!cancelled;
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
