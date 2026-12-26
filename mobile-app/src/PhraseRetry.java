package tw.local.orbitphone;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** One persisted wakeup for the entire encrypted outbox. No data or credentials in the job. */
public final class PhraseRetry extends JobService {
    private static final int ID=42861;
    private AtomicBoolean running;

    static boolean schedule(Context c,boolean needed){
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        if(scheduler==null)return false;
        try{
            boolean scheduled=scheduler.getPendingJob(ID)!=null;
            if(scheduled==needed)return true;
            if(!needed){scheduler.cancel(ID);return true;}
            JobInfo job=new JobInfo.Builder(ID,new ComponentName(c,PhraseRetry.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .setPeriodic(TimeUnit.MINUTES.toMillis(15))
                    .build();
            return scheduler.schedule(job)==JobScheduler.RESULT_SUCCESS;
        }catch(IllegalArgumentException|IllegalStateException|SecurityException unavailable){
            return false; // Foreground retries still work if the scheduler is unavailable.
        }
    }

    @Override public boolean onStartJob(JobParameters params){
        AtomicBoolean run=new AtomicBoolean(true);
        running=run;
        PhraseSync.background(getApplicationContext(),run,()->new Handler(Looper.getMainLooper()).post(()->{
            if(running!=run)return;
            running=null;
            jobFinished(params,false);
        }));
        return true;
    }

    @Override public boolean onStopJob(JobParameters params){
        if(running!=null){
            PhraseSync.stop(running);
            running=null;
        }
        return true;
    }
}
