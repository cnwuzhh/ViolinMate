package org.violinmate;

import android.app.AlertDialog;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.SharedPreferences;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34,qualifiers="en-w390dp-h844dp-port-mdpi")
public class CloudSyncTest {
    static final String DEVICE="123456789abcdef0123456789abcdef0";
    ActivityController<Main> controller;Main a;SharedPreferences state,library;
    JobScheduler scheduler;
    final List<String> names=new ArrayList<>(),deleted=new ArrayList<>();
    final CloudSync.Remote remote=new CloudSync.Remote(){
        @Override public void put(File f,String name)throws IOException{
            assertTrue(name.matches("vm-"+DEVICE+"-[0-9]{13}\\.zip"));
            assertEquals(3,LibraryArchive.inspect(a,f).songs);names.add(name);
        }
        @Override public void remove(String name){deleted.add(name);}
    };
    @Before public void create(){
        controller=Robolectric.buildActivity(Main.class).setup();a=controller.get();
        state=CloudSync.prefs(a);library=a.getSharedPreferences("library",0);
        scheduler=a.getSystemService(JobScheduler.class);scheduler.cancelAll();
    }
    @After public void destroy(){state.edit().clear().commit();controller.pause().stop().destroy();}
    void enable(){state.edit().putString("device",DEVICE).putBoolean("enabled",true).apply();}
    void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    @Test public void noAccountNeverSchedulesOrUploads()throws Exception{
        library.edit().putInt("tempo",113).apply();CloudSync.resume(a);CloudSync.flush(a);idle();
        CloudSync.backup(a,remote,true);assertTrue(names.isEmpty());assertTrue(scheduler.getAllPendingJobs().isEmpty());
    }
    @Test public void dirtyUsesSingleNetworkConstrainedJob()throws Exception{
        enable();library.edit().putString("last","scale").apply();idle();assertFalse(CloudSync.pending(a));
        library.edit().putInt("tempo",90).apply();idle();assertTrue(CloudSync.pending(a));
        a.getSharedPreferences("violin_score_drafts_v1",0).edit().putString("scratch","draft").apply();idle();
        assertEquals(1,scheduler.getAllPendingJobs().size());JobInfo job=scheduler.getAllPendingJobs().get(0);
        assertTrue(job.isPersisted());assertEquals(JobInfo.NETWORK_TYPE_ANY,job.getNetworkType());
        CloudSync.backup(a,remote,false);assertFalse(CloudSync.pending(a));CloudSync.backup(a,remote,false);assertEquals(1,names.size());
        CloudSync.disconnect(a);assertFalse(CloudSync.enabled(a));assertTrue(scheduler.getAllPendingJobs().isEmpty());assertTrue(deleted.isEmpty());
    }
    @Test public void editsDuringUploadRemainPendingAndOfflineFailureDoesNotPrune()throws Exception{
        enable();CloudSync.dirty(a);CloudSync.backup(a,new CloudSync.Remote(){
            public void put(File file,String name){library.edit().putInt("tempo",175).apply();}
            public void remove(String name){fail();}
        },false);idle();assertTrue(CloudSync.pending(a));String last=state.getString("lastRevision",null);
        try{CloudSync.backup(a,new CloudSync.Remote(){public void put(File f,String s)throws IOException{throw new IOException("offline");} public void remove(String s){fail();}},false);fail();}catch(IOException expected){}
        assertEquals(last,state.getString("lastRevision",null));assertTrue(CloudSync.pending(a));assertEquals(175,library.getInt("tempo",0));
        CloudSync.backup(a,remote,false);assertFalse(CloudSync.pending(a));assertEquals(1,names.size());
    }
    @Test public void manualSnapshotsAreNotPruned()throws Exception{
        enable();CloudSync.backup(a,remote,true);
        for(int i=0;i<7;i++){library.edit().putInt("tempo",130+i).apply();CloudSync.backup(a,remote,false);}
        assertEquals(8,names.size());assertEquals(8,new HashSet<>(names).size());assertEquals(names.subList(1,3),deleted);
    }
    static boolean contains(View root,String key){
        if(root instanceof TextView&&((TextView)root).getText().toString().contains(key))return true;
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++)if(contains(((ViewGroup)root).getChildAt(i),key))return true;
        return false;
    }
    @Test public void followSystemAndSwitchLanguage(){
        assertTrue(Lang.english());CloudDialog.show(a);AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertTrue(contains(d.getWindow().getDecorView(),"Local only"));d.dismiss();
        a.getSharedPreferences("display",0).edit().putString("language","zh").apply();Lang.init(a);assertFalse(Lang.english());
        CloudDialog.show(a);d=ShadowAlertDialog.getLatestAlertDialog();assertTrue(contains(d.getWindow().getDecorView(),"当前仅存本机"));d.dismiss();
    }
    @Test public void fullSnapshotThroughDavPreservesTheLocalVariant()throws Exception{
        enable();Map<String,byte[]> files=new HashMap<>();
        okhttp3.OkHttpClient transport=new okhttp3.OkHttpClient.Builder().addInterceptor(chain->{
            okhttp3.Request request=chain.request();String path=request.url().encodedPath();
            String folder="/remote.php/dav/files/student/ViolinMate/";
            assertTrue(path.startsWith(folder));
            byte[] body={};int status=201;
            switch(request.method()){
                case "PROPFIND":
                    StringBuilder xml=new StringBuilder("<d:multistatus xmlns:d=\"DAV:\">");
                    ArrayList<String> paths=new ArrayList<>(files.keySet());paths.add(folder);
                    for(String key:paths){
                        xml.append("<d:response><d:href>").append(key).append("</d:href><d:propstat><d:prop>");
                        if(key.equals(folder))xml.append("<d:resourcetype><d:collection/></d:resourcetype>");
                        else xml.append("<d:getcontentlength>").append(files.get(key).length).append("</d:getcontentlength>");
                        xml.append("</d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>");
                    }
                    body=xml.append("</d:multistatus>").toString().getBytes("UTF-8");status=207;break;
                case "PUT":okio.Buffer buf=new okio.Buffer();request.body().writeTo(buf);files.put(path,buf.readByteArray());break;
                case "MOVE":files.put(okhttp3.HttpUrl.get(request.header("Destination")).encodedPath(),files.remove(path));break;
                case "GET":body=files.get(path);status=200;break;
                default:fail(request.method());
            }
            return new okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1).code(status).message("mock").body(okhttp3.ResponseBody.create(null,body)).build();
        }).build();
        Nextcloud cloud=new Nextcloud(new CloudAccount("https://cloud.example.org","student","mock-only"),transport);
        CloudSync.backup(a,new CloudSync.Remote(){
            public void put(File file,String name)throws IOException{cloud.connect();cloud.upload(file,name);}
            public void remove(String name){fail();}
        },true);
        List<Nextcloud.Item> list=cloud.list();assertEquals(1,list.size());
        File incoming=File.createTempFile("test-restore-",".zip",a.getCacheDir());
        try{
            cloud.download(list.get(0).name,incoming);assertEquals(list.get(0).size,incoming.length());
            assertEquals(3,LibraryArchive.inspect(a,incoming).songs);
            library.edit().putString("name:scale","Edited locally").apply();
            assertEquals(1,LibraryArchive.restore(a,incoming));assertEquals(0,LibraryArchive.restore(a,incoming));
            assertEquals("Edited locally",library.getString("name:scale",null));
        }finally{incoming.delete();}
    }
}
