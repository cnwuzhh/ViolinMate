package org.violinmate;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.concurrent.Future;

/** Deferred while offline; failures are retried by JobScheduler with exponential backoff. */
public final class BackupJob extends JobService {
    private Future<?> work;
    private int generation;
    @Override public boolean onStartJob(JobParameters params){
        Context c=getApplicationContext();
        if(!CloudSync.pending(c))return false;
        Lang.init(c);int token=++generation;
        work=CloudSync.io.submit(()->{
            try{if(CloudSync.pending(c))CloudSync.sync(c,false);}catch(IOException|RuntimeException ignored){/* state recorded by CloudSync */}
            new Handler(Looper.getMainLooper()).post(()->{
                if(token!=generation)return;
                work=null;jobFinished(params,CloudSync.pending(c));
            });
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        generation++;if(work!=null)work.cancel(true);work=null;return CloudSync.pending(this);
    }
}
