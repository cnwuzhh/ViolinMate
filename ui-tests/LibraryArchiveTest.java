package org.violinmate;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=34)
public class LibraryArchiveTest {
    private static final String SCORE="violin_score_v1", DRAFT="violin_score_drafts_v1", LIB="library";
    private static final byte[] ONE={1,2,3},TWO={4,5,6};
    /** Isolated preference namespaces simulate several devices without resetting the application. */
    private static class Device extends ContextWrapper {
        final File dir;final String name=UUID.randomUUID().toString();
        String failCommit;
        Device()throws IOException{super(RuntimeEnvironment.getApplication());dir=Files.createTempDirectory(getCacheDir().toPath(),"device").toFile();}
        @Override public File getFilesDir(){return dir;}
        @Override public SharedPreferences getSharedPreferences(String k,int flags){
            SharedPreferences prefs=super.getSharedPreferences(name+k,flags);
            if(!k.equals(failCommit))return prefs;
            return (SharedPreferences)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{SharedPreferences.class},(p,m,args)->{
                Object result=m.invoke(prefs,args);
                if(!m.getName().equals("edit"))return result;
                return Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{SharedPreferences.Editor.class},(proxy,method,values)->{
                    Object actual=method.invoke(result,values);
                    if(method.getName().equals("commit")&&k.equals(failCommit)){failCommit=null;return false;}
                    return actual==result?proxy:actual;
                });
            });
        }
        SharedPreferences prefs(String k){return getSharedPreferences(k,0);}
        File image(String id,int page){return new File(dir,id+(page==0?"":"-"+page)+".jpg");}
        void song(String id,int pitch)throws Exception{
            ScoreData d=new ScoreData();ScoreData.Note n=new ScoreData.Note(new int[]{pitch,12,-1,2,0,2,1});n.photo=1;n.source=0;
            d.notes.add(n);d.prepare();ScoreData.Stroke line=new ScoreData.Stroke(0);line.add(1,2);line.add(3,4);d.ink.add(line);
            String data=d.encode();prefs(SCORE).edit().putString(id,data).commit();
            n.pitch++;JSONObject base=change(data),current=change(d.encode());
            String draft=new JSONObject().put("base",base).put("current",current).put("undo",new JSONArray().put(base)).put("redo",new JSONArray()).toString();
            prefs(DRAFT).edit().putString(id,draft).commit();
            prefs(LIB).edit().putString("name:"+id,"里丁 · 试奏").putInt("grade:"+id,6).putInt("photos:"+id,2)
                    .putInt("pageStart:"+id+":0",-1).putInt("pageSize:"+id+":0",0).putInt("pageStart:"+id+":1",0).putInt("pageSize:"+id+":1",1)
                    .putString("last",id).putInt("tempo",88).putInt("serial",8).putBoolean("violin",false).putBoolean("click",true).commit();
            Files.write(image(id,0).toPath(),ONE);Files.write(image(id,1).toPath(),TWO);
        }
        private JSONObject change(String data)throws Exception{return new JSONObject().put("index",0).put("a",-1).put("b",-1).put("score",data);}
    }
    private Device source,target;private File zip;
    @Before public void setup()throws Exception{
        source=new Device();target=new Device();source.song("m",69);zip=File.createTempFile("backup-",".zip",source.getCacheDir());
        source.prefs(LIB).edit().putString("password","secret-token").commit();source.prefs("cloud").edit().putString("account","secret-token").commit();
        Files.write(new File(source.dir,"untitled.jpg").toPath(),"secret-token".getBytes(StandardCharsets.UTF_8));
        LibraryArchive.write(source,zip);
    }
    @Test public void fullRoundTripAndNoSecrets()throws Exception{
        try(ZipFile archive=new ZipFile(zip)){
            assertEquals(3,archive.size());Enumeration<? extends ZipEntry> entries=archive.entries();
            while(entries.hasMoreElements())try(InputStream in=archive.getInputStream(entries.nextElement())){
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();int c;while((c=in.read())!=-1)bytes.write(c);
                assertFalse(bytes.toString("UTF-8").contains("secret-token"));
            }
        }
        LibraryArchive.Info info=LibraryArchive.inspect(target,zip);assertEquals(1,info.songs);assertEquals(2,info.photos);assertTrue(info.created>0);
        assertEquals(0,target.dir.list().length);
        assertEquals(1,LibraryArchive.restore(target,zip));assertEquals(0,LibraryArchive.restore(target,zip));
        for(String k:new String[]{SCORE,DRAFT})assertEquals(source.prefs(k).getAll(),target.prefs(k).getAll());
        for(Map.Entry<String,?> e:source.prefs(LIB).getAll().entrySet())if(!e.getKey().equals("password"))assertEquals(e.getValue(),target.prefs(LIB).getAll().get(e.getKey()));
        assertFalse(target.prefs(LIB).contains("password"));assertArrayEquals(ONE,Files.readAllBytes(target.image("m",0).toPath()));
        assertArrayEquals(TWO,Files.readAllBytes(target.image("m",1).toPath()));assertEquals(2,target.dir.list().length);
    }
    @Test public void conflictAndRoundTripAcrossDevices()throws Exception{
        target.song("m",65);target.prefs(LIB).edit().putInt("tempo",120).putInt("serial",10).commit();
        String old=target.prefs(SCORE).getString("m","");assertEquals(1,LibraryArchive.restore(target,zip));
        assertEquals(old,target.prefs(SCORE).getString("m",null));assertEquals(2,target.prefs(SCORE).getAll().size());
        assertEquals(120,target.prefs(LIB).getInt("tempo",0));assertEquals(10,target.prefs(LIB).getInt("serial",0));
        for(String k:target.prefs(SCORE).getAll().keySet())if(!k.equals("m")){
            assertEquals(6,target.prefs(LIB).getInt("grade:"+k,0));assertEquals(1,target.prefs(LIB).getInt("pageSize:"+k+":1",-1));
            assertArrayEquals(TWO,Files.readAllBytes(target.image(k,1).toPath()));
            assertEquals(source.prefs(DRAFT).getString("m",null),target.prefs(DRAFT).getString(k,null));
        }
        assertEquals(0,LibraryArchive.restore(target,zip));LibraryArchive.write(target,zip);assertEquals(1,LibraryArchive.restore(source,zip));
        LibraryArchive.write(source,zip);assertEquals(0,LibraryArchive.restore(target,zip));
    }
    @Test public void onlyDraftOrPhotoChangedIsStillDifferent()throws Exception{
        target.song("m",69);assertEquals(0,LibraryArchive.restore(target,zip));target.prefs(DRAFT).edit().clear().commit();
        assertEquals(1,LibraryArchive.restore(target,zip));Files.write(source.image("m",1).toPath(),ONE);LibraryArchive.write(source,zip);
        assertEquals(1,LibraryArchive.restore(target,zip));assertEquals(0,LibraryArchive.restore(target,zip));
    }
    @Test public void incompleteWriteDoesNotReplaceGoodBackup()throws Exception{
        byte[] ok=Files.readAllBytes(zip.toPath());assertTrue(source.image("m",0).delete());
        assertThrows(IOException.class,()->LibraryArchive.write(source,zip));assertArrayEquals(ok,Files.readAllBytes(zip.toPath()));
    }
    @Test public void commitFailuresRollBackAllStoresAndImages()throws Exception{
        target.song("m",62);Map<String,?> lib=target.prefs(LIB).getAll(),score=target.prefs(SCORE).getAll(),draft=target.prefs(DRAFT).getAll();
        for(String store:new String[]{SCORE,DRAFT,LIB}){
            target.failCommit=store;assertThrows(IOException.class,()->LibraryArchive.restore(target,zip));
            assertEquals(lib,target.prefs(LIB).getAll());assertEquals(score,target.prefs(SCORE).getAll());assertEquals(draft,target.prefs(DRAFT).getAll());
            assertEquals(2,target.dir.list().length);assertArrayEquals(TWO,Files.readAllBytes(target.image("m",1).toPath()));
        }
        assertEquals(1,LibraryArchive.restore(target,zip));
    }
    @Test public void zipTraversalTruncationAndOversizedData()throws Exception{
        byte[] encoded=Files.readAllBytes(zip.toPath());Files.write(zip.toPath(),Arrays.copyOf(encoded,encoded.length-12));reject();
        for(String entry:new String[]{"../escape","/absolute","photos/../0.jpg","library.v1"}){
            try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(zip))){
                out.putNextEntry(new ZipEntry(entry));out.write(1);
                if(entry.equals("library.v1"))for(int j=0;j<13;j++)out.write(new byte[1024*1024]);
            }reject();
        }
    }
    @Test public void validZipButImageReplacedIsRejected()throws Exception{
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        try(ZipInputStream in=new ZipInputStream(new FileInputStream(zip));ZipOutputStream out=new ZipOutputStream(data)){
            ZipEntry entry;while((entry=in.getNextEntry())!=null){
                out.putNextEntry(new ZipEntry(entry.getName()));int b;while((b=in.read())!=-1)out.write(entry.getName().endsWith(".jpg")?9:b);
            }
        }
        Files.write(zip.toPath(),data.toByteArray());reject();
    }
    private void reject(){
        assertThrows(IOException.class,()->LibraryArchive.inspect(target,zip));assertThrows(IOException.class,()->LibraryArchive.restore(target,zip));
        assertEquals(0,target.dir.list().length);assertTrue(target.prefs(LIB).getAll().isEmpty());assertTrue(target.prefs(SCORE).getAll().isEmpty());
    }
    @Test public void revisionExcludesLastAndUnrelatedData()throws Exception{
        String before=LibraryArchive.revision(source);source.prefs(LIB).edit().remove("last").putString("syncToken","ignore").commit();
        assertEquals(before,LibraryArchive.revision(source));source.prefs(LIB).edit().putInt("tempo",70).commit();
        assertNotEquals(before,LibraryArchive.revision(source));
    }
    @Test public void interruptionRecoveryKeepsPublishedSongs()throws Exception{
        target.song("live",64);target.song("pending",65);
        target.prefs(LIB).edit().remove("name:pending").commit();
        File journal=new File(target.dir,".violin-import.pending");
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(journal))){
            out.writeInt(0x564d4101);out.writeInt(4);out.writeBytes("test");out.writeInt(2);
            for(String id:new String[]{"live","pending"}){out.writeInt(id.length());out.writeBytes(id);out.writeInt(2);}
        }
        LibraryArchive.recover(target);LibraryArchive.recover(target);assertFalse(journal.exists());
        assertTrue(target.prefs(SCORE).contains("live"));assertTrue(target.image("live",0).isFile());
        assertFalse(target.prefs(SCORE).contains("pending"));assertFalse(target.prefs(DRAFT).contains("pending"));
        assertFalse(target.image("pending",0).exists());assertFalse(target.image("pending",1).exists());
    }
    @Test public void migratedLegacyScoreIsNotImportedTwice()throws Exception{
        String legacy="[[62,1,1,0,true],[69,3,0,4,false]]";
        target.prefs(LIB).edit().putString("name:old","旧谱").commit();
        target.prefs(SCORE).edit().putString("old",legacy).commit();LibraryArchive.write(target,zip);
        ScoreData old=ScoreData.decode(legacy);old.prepare();target.prefs(SCORE).edit().putString("old",old.encode()).commit();
        assertEquals(0,LibraryArchive.restore(target,zip));assertEquals(1,target.prefs(SCORE).getAll().size());
    }
    @Test public void emptyBookStillSeedsMissingPreferences()throws Exception{
        Device empty=new Device();empty.prefs(LIB).edit().putInt("hz",442).putInt("division",3).commit();
        LibraryArchive.write(empty,zip);assertEquals(0,LibraryArchive.inspect(target,zip).songs);
        assertEquals(0,LibraryArchive.restore(target,zip));assertEquals(442,target.prefs(LIB).getInt("hz",0));
        assertEquals(3,target.prefs(LIB).getInt("division",0));
    }
    @Test public void untrackedPhotoNeverOverwritten()throws Exception{
        Files.write(target.image("m",1).toPath(),ONE);assertEquals(1,LibraryArchive.restore(target,zip));
        assertArrayEquals(ONE,Files.readAllBytes(target.image("m",1).toPath()));assertFalse(target.prefs(SCORE).contains("m"));
    }
}
