package org.violinmate;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import static org.violinmate.Lang.tr;

/** Single-writer, local-first snapshots. No credentials, jobs or network calls in local mode. */
final class CloudSync {
    private static final int JOB=0x564d05;
    // Whitelist only backed-up stores. catalog_device (recent, cursor, bar and
    // catalog navigation) must not schedule a full upload on every visit.
    private static final String[] LOCAL={"library","violin_score_v1","violin_score_drafts_v1"};
    private static final Handler main=new Handler(Looper.getMainLooper());
    static final ExecutorService io=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"ViolinMate-cloud");t.setDaemon(true);return t;});
    private static final AtomicLong changes=new AtomicLong();
    private static Context app;
    private static final Set<Main> watched=Collections.newSetFromMap(new WeakHashMap<>());
    private static final SharedPreferences.OnSharedPreferenceChangeListener listener=(prefs,key)->{
        if(app==null||!enabled(app))return;
        if(("last".equals(key)||"archive:committed".equals(key))&&prefs==app.getSharedPreferences("library",0))return;
        dirty(app);
    };
    private static final Runnable enqueue=()->{if(app!=null&&pending(app))schedule(app,0);};
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("vm_backup_state_v1",0);}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false);}
    static boolean pending(Context c){return enabled(c)&&prefs(c).getBoolean("dirty",false);}
    static void watch(Main a){
        if(app!=a.getApplicationContext()||watched.isEmpty()){
            if(app!=null)for(String file:LOCAL)app.getSharedPreferences(file,0).unregisterOnSharedPreferenceChangeListener(listener);
            watched.clear();app=a.getApplicationContext();
            for(String file:LOCAL)app.getSharedPreferences(file,0).registerOnSharedPreferenceChangeListener(listener);
        }
        watched.add(a);
    }
    static void unwatch(Main a){
        watched.remove(a);
        if(watched.isEmpty()&&app!=null){
            main.removeCallbacks(enqueue);
            for(String file:LOCAL)app.getSharedPreferences(file,0).unregisterOnSharedPreferenceChangeListener(listener);
            app=null;
        }
    }
    static void resume(Main a){
        if(!enabled(a))return;
        Context c=a.getApplicationContext();
        io.execute(()->{
            try{
                boolean changed=!LibraryArchive.revision(c).equals(prefs(c).getString("lastRevision",""));
                main.post(()->{if(enabled(c)&&(changed||pending(c)))dirty(c);});
            }catch(IOException e){main.post(()->{if(enabled(c))dirty(c);});}
        });
    }
    static void flush(Main a){
        if(!pending(a))return;
        main.removeCallbacks(enqueue);schedule(a,0);
    }
    static void dirty(Context c){
        if(!enabled(c))return;
        changes.incrementAndGet();
        // Register the persistent network job on the first edit, even if Android kills the UI.
        if(!pending(c)){prefs(c).edit().putBoolean("dirty",true).apply();schedule(c,20000);}
        main.removeCallbacks(enqueue);main.postDelayed(enqueue,12000);
    }
    static void schedule(Context ctx,long delay){
        if(!pending(ctx))return;
        JobScheduler scheduler=ctx.getSystemService(JobScheduler.class);
        if(scheduler==null||scheduler.getPendingJob(JOB)!=null)return;
        JobInfo job=new JobInfo.Builder(JOB,new ComponentName(ctx,BackupJob.class))
                .setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(delay).setBackoffCriteria(60000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build();
        try{scheduler.schedule(job);}catch(IllegalStateException|SecurityException ignored){/* Try on next resume. */}
    }
    static void setup(Context c,CloudAccount account)throws IOException{
        // Validate before saving. Never silently switch an existing account.
        if(enabled(c))throw new IOException(tr("先断开当前账号","Disconnect the current account first"));
        new Nextcloud(account).connect();
        account.save(c);
        String id=UUID.randomUUID().toString().replace("-","");
        if(!prefs(c).edit().clear().putBoolean("enabled",true).putBoolean("dirty",true).putString("device",id).commit()){
            disconnect(c);throw new IOException(tr("无法保存同步设置","Could not save sync settings"));
        }
        schedule(c,20000);
    }
    static void disconnect(Context c){
        main.removeCallbacks(enqueue);changes.incrementAndGet();
        prefs(c).edit().clear().commit();
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);if(scheduler!=null)scheduler.cancel(JOB);
        CloudAccount.clear(c);
    }
    static CloudAccount account(Context c)throws IOException{
        CloudAccount account=enabled(c)?CloudAccount.load(c):null;
        if(account==null)throw new IOException(tr("请重新连接 Nextcloud","Please reconnect Nextcloud"));
        return account;
    }
    interface Remote {
        void put(File file,String name)throws IOException;
        void remove(String name)throws IOException;
    }
    static void sync(Context c,boolean force)throws IOException{
        if(!enabled(c))return;
        try{
            Nextcloud remote=new Nextcloud(account(c));
            backup(c,new Remote(){
                @Override public void put(File file,String name)throws IOException{remote.connect();remote.upload(file,name);}
                @Override public void remove(String name)throws IOException{remote.delete(name);}
            },force);
        }catch(IOException|RuntimeException e){
            // Do not persist server responses, URLs, passwords or exceptions in diagnostics.
            prefs(c).edit().putBoolean("failed",true).putBoolean("dirty",true).apply();throw e;
        }
    }
    /** Only the serial executor calls this. Automatic snapshots keep five confirmed versions
     * from this installation; manually created backups and other devices are never pruned. */
    static void backup(Context c,Remote remote,boolean manual)throws IOException{
        if(!enabled(c))return;
        SharedPreferences p=prefs(c);
        String id=p.getString("device","");
        if(!id.matches("[a-f0-9]{32}"))throw new IOException(tr("同步标识无效，请重新连接","Invalid device identifier. Please reconnect."));
        long generation=changes.get();String rev=LibraryArchive.revision(c);
        if(!manual&&rev.equals(p.getString("lastRevision",""))){
            markClean(p,generation);return;
        }
        long now=Math.max(System.currentTimeMillis(),p.getLong("timestamp",0)+1);
        String name="vm-"+id+"-"+now+".zip";
        File file=File.createTempFile("vm-out-",".zip",c.getCacheDir());
        try{
            LibraryArchive.write(c,file);
            if(!rev.equals(LibraryArchive.revision(c))||!enabled(c))throw new IOException(tr("资料正在变更，将稍后重试","Library changed during backup. Will retry."));
            remote.put(file,name);
        }finally{file.delete();}
        SharedPreferences.Editor editor=p.edit().putString("lastRevision",rev).putLong("timestamp",now).putBoolean("failed",false);
        ArrayList<String> history=new ArrayList<>();
        if(!manual){
            history.add(name);for(String entry:p.getString("recent","").split(",")){
                if(entry.matches("vm-"+id+"-[0-9]{13}\\.zip"))history.add(entry);
            }
            editor.putString("recent",String.join(",",history));
        }
        editor.commit();markClean(p,generation);
        // Never infer deletion candidates from a server listing.
        if(history.size()>5){
            for(int i=history.size()-1;i>=5;i--){
                try{remote.remove(history.get(i));history.remove(i);}catch(IOException ignored){break;}
            }
            p.edit().putString("recent",String.join(",",history)).apply();
        }
    }
    private static void markClean(SharedPreferences p,long generation){
        p.edit().putBoolean("failed",false).putBoolean("dirty",false).apply();
        if(generation!=changes.get())p.edit().putBoolean("dirty",true).apply();
    }
}
