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
        File original(String id){return new File(dir,id+".original");}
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
    @Test public void duplicateNamesAndIdenticalScoresRemainSeparateById()throws Exception{
        Device a=new Device(),b=new Device();String first=UUID.randomUUID().toString(),second=UUID.randomUUID().toString();
        a.song(first,69);a.song(second,69);
        a.prefs(LIB).edit().putString("catalog:"+first,"{\"fav\":true}").putString("catalog:"+second,"{\"trash\":true}").commit();
        b.song(UUID.randomUUID().toString(),69);LibraryArchive.write(a,zip);
        assertEquals(2,LibraryArchive.restore(b,zip));assertEquals(0,LibraryArchive.restore(b,zip));
        assertEquals(3,b.prefs(SCORE).getAll().size());
        assertEquals("{\"fav\":true}",b.prefs(LIB).getString("catalog:"+first,null));
        assertEquals("{\"trash\":true}",b.prefs(LIB).getString("catalog:"+second,null));
        LibraryArchive.write(b,zip);assertEquals(1,LibraryArchive.restore(a,zip));assertEquals(0,LibraryArchive.restore(a,zip));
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

    private static final String CAT="catalog:m",BOOKS="catalogBooks",LISTS="catalogLists";
    private static Set<String> names(String... values){return new HashSet<>(Arrays.asList(values));}
    private static String repeat(int n){char[] chars=new char[n];Arrays.fill(chars,'x');return new String(chars);}
    private static String catalog(boolean trash)throws Exception{
        return new JSONObject().put("book","沃尔法特").put("lists",new JSONArray().put("@default").put("星期二"))
                .put("fav",true).put("trash",trash).put("state",4).put("src",3).put("number",999999).put("page",1)
                .put("composer","Franz Wohlfahrt").put("tags","快弓、跳弓").put("kind","练习曲").put("op","Op. 45")
                .put("tempo",400).toString();
    }
    private void populate(boolean trash)throws Exception{
        source.prefs(LIB).edit().putStringSet(BOOKS,names("未录入","沃尔法特")).putStringSet(LISTS,names("空单","星期二"))
                .putString(CAT,catalog(trash)).putString("catalogRecent","device-only").putLong("recent:m",123L).commit();
        LibraryArchive.write(source,zip);
    }
    @Test public void catalogRoundTripMergesNamesKeepsTrashAndExcludesRecent()throws Exception{
        populate(true);target.prefs(LIB).edit().putStringSet(BOOKS,names("自己的书")).putStringSet(LISTS,names("空单","星期六")).commit();
        try(ZipFile z=new ZipFile(zip)){
            assertNull(z.getEntry("library.v1"));ZipEntry e=z.getEntry("library.v2");assertNotNull(e);
            byte[] data=new byte[(int)e.getSize()];try(DataInputStream in=new DataInputStream(z.getInputStream(e))){in.readFully(data);}
            String index=new String(data,StandardCharsets.UTF_8);assertFalse(index.contains("device-only"));assertFalse(index.contains("recent:m"));assertFalse(index.contains("last"));
        }
        assertEquals(1,LibraryArchive.inspect(target,zip).songs);assertEquals(1,LibraryArchive.restore(target,zip));
        SharedPreferences db=target.prefs(LIB);
        assertEquals(catalog(true),db.getString(CAT,null));assertFalse(db.contains("last"));assertFalse(db.contains("catalogRecent"));
        assertEquals(names("自己的书","沃尔法特","未录入"),db.getStringSet(BOOKS,null));
        assertEquals(names("空单","星期二","星期六"),db.getStringSet(LISTS,null));
        Map<String,?> before=db.getAll();assertEquals(0,LibraryArchive.restore(target,zip));assertEquals(before,db.getAll());
    }
    @Test public void matchingScoreAcrossIdsFillsOnlyMissingCatalogAndNeverHidesIt()throws Exception{
        populate(true);target.song("original",69);assertEquals(0,LibraryArchive.restore(target,zip));
        SharedPreferences db=target.prefs(LIB);assertEquals(catalog(false),db.getString("catalog:original",null));
        assertFalse(db.contains(CAT));assertFalse(db.contains("name:m"));assertEquals(2,target.dir.list().length);
        for(String local:new String[]{"{}","{\"fav\":false}",catalog(true)}){
            db.edit().putString("catalog:original",local).commit();assertEquals(0,LibraryArchive.restore(target,zip));
            assertEquals(local,db.getString("catalog:original",null));
        }
    }
    @Test public void conflictRemapsCatalogAndReservesOrphanMetadata()throws Exception{
        populate(true);target.song("m",65);target.prefs(LIB).edit().putString(CAT,"{}").commit();
        for(Device d:new Device[]{target,new Device()}){
            d.prefs(LIB).edit().putString(CAT,"{}").commit();assertEquals(1,LibraryArchive.restore(d,zip));
            assertEquals("{}",d.prefs(LIB).getString(CAT,null));
            Set<String> copies=new HashSet<>(d.prefs(SCORE).getAll().keySet());copies.remove("m");assertEquals(1,copies.size());
            assertEquals(catalog(true),d.prefs(LIB).getString("catalog:"+copies.iterator().next(),null));
            assertEquals(0,LibraryArchive.restore(d,zip));
        }
    }
    @Test public void legacyFormatRemainsReadableAndMetadataOnlyRestoreIsAdditive()throws Exception{
        try(ZipFile z=new ZipFile(zip);DataInputStream in=new DataInputStream(z.getInputStream(z.getEntry("library.v1")))){
            assertEquals(0x564d4101,in.readInt());assertNull(z.getEntry("library.v2"));
        }
        assertEquals(1,LibraryArchive.restore(target,zip));assertFalse(target.prefs(LIB).contains(CAT));
        Device empty=new Device();empty.prefs(LIB).edit().putStringSet(BOOKS,names("第一册")).putStringSet(LISTS,names("下周")).commit();
        LibraryArchive.write(empty,zip);assertEquals(0,LibraryArchive.inspect(target,zip).songs);assertEquals(0,LibraryArchive.restore(target,zip));
        assertEquals(names("第一册"),target.prefs(LIB).getStringSet(BOOKS,null));assertEquals(names("下周"),target.prefs(LIB).getStringSet(LISTS,null));
        source.prefs(LIB).edit().putString(CAT,"{}").commit();LibraryArchive.write(source,zip);
        assertEquals(0,LibraryArchive.restore(target,zip));assertEquals("{}",target.prefs(LIB).getString(CAT,null));
    }
    @Test public void revisionTracksMetadataAndNamesButNotSetOrderOrDeviceRecency()throws Exception{
        SharedPreferences db=source.prefs(LIB);String rev=LibraryArchive.revision(source);
        db.edit().putStringSet(BOOKS,names("b","a")).commit();String next=LibraryArchive.revision(source);assertNotEquals(rev,next);rev=next;
        db.edit().putStringSet(LISTS,names("a")).commit();next=LibraryArchive.revision(source);assertNotEquals(rev,next);rev=next;
        db.edit().putString(CAT,catalog(false)).commit();next=LibraryArchive.revision(source);assertNotEquals(rev,next);rev=next;
        db.edit().putString(CAT,catalog(true)).commit();next=LibraryArchive.revision(source);assertNotEquals(rev,next);
        db.edit().putStringSet(BOOKS,new LinkedHashSet<>(Arrays.asList("a","b"))).putString("catalogRecent","recent")
                .putLong("recent:m",999).remove("last").commit();assertEquals(next,LibraryArchive.revision(source));
    }
    @Test public void rollbackRestoresOriginalSetsAndMissingCatalogEvenAfterPublishFailure()throws Exception{
        populate(true);target.song("original",69);target.prefs(LIB).edit().putStringSet(BOOKS,names("local")).commit();
        Map<String,?> before=target.prefs(LIB).getAll();target.failCommit=LIB;
        assertThrows(IOException.class,()->LibraryArchive.restore(target,zip));assertEquals(before,target.prefs(LIB).getAll());
        assertEquals(2,target.dir.list().length);assertEquals(0,LibraryArchive.restore(target,zip));
        assertEquals(catalog(false),target.prefs(LIB).getString("catalog:original",null));
    }
    private static void utf(DataOutputStream out,String value)throws IOException{
        byte[] bytes=value.getBytes(StandardCharsets.UTF_8);out.writeInt(bytes.length);out.write(bytes);
    }
    // Construct foreign indexes independently of the production encoder. CRC is valid.
    private void foreign(String entry,int magic,String meta,String... lists)throws IOException{
        try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(zip))){
            z.putNextEntry(new ZipEntry(entry));DataOutputStream out=new DataOutputStream(z);
            out.writeInt(magic);out.writeLong(12345);out.writeInt(0);
            if(magic==0x564d4102){out.writeInt(0);out.writeInt(lists.length);for(String name:lists)utf(out,name);}
            out.writeInt(1);utf(out,"remote");utf(out,"etude");out.writeInt(3);utf(out,"[[62,1,1,0,true]]");utf(out,"");out.writeInt(0);
            if(meta!=null)utf(out,meta);z.closeEntry();
        }
    }
    @Test public void malformedAndUntrustedCatalogPayloadsCannotPublish()throws Exception{
        for(String meta:new String[]{"[]","null","{}{}","{\"state\":5}","{\"state\":1.0}","{\"src\":4}","{\"src\":-1}",
                "{\"number\":1000000}","{\"page\":-1}","{\"tempo\":401}","{\"tempo\":\"90\"}","{\"fav\":1}",
                "{\"trash\":\"false\"}","{\"fav\":true,\"fav\":false}","{\"catalogRecent\":\"leak\"}","{\"lists\":[1]}",
                "{\"lists\":[\"b\",\"b\"]}","{\"lists\":[\"\"]}","{\"lists\":{}}","{\"book\":null}","{\"book\":\"ab\\u0000\"}",
                "{\"book\":\""+repeat(65)+"\"}","{\"tags\":\""+repeat(257)+"\"}",repeat(256*1024+1)}){
            foreign("library.v2",0x564d4102,meta);reject();
        }
        for(String name:new String[]{"@default"," ",repeat(65),"A\nB"}){foreign("library.v2",0x564d4102,"{}",name);reject();}
        foreign("library.v2",0x564d4102,"{}","L","L");reject();
        foreign("library.v2",0x564d4101,null);reject();foreign("library.v1",0x564d4102,"{}");reject();
        foreign("library.v1",0x564d4101,"{}");reject();foreign("library.v1",0x564d4101,null);
        assertEquals(1,LibraryArchive.restore(target,zip));
    }
    @Test public void missingDirectoryEntriesAreRecoveredButNotDefaultOrOrphans()throws Exception{
        source.prefs(LIB).edit().putString(CAT,catalog(false)).putString("catalog:orphan","{\"book\":\"missing\"}").commit();
        LibraryArchive.write(source,zip);assertEquals(1,LibraryArchive.restore(target,zip));
        assertEquals(names("沃尔法特"),target.prefs(LIB).getStringSet(BOOKS,null));
        assertEquals(names("星期二"),target.prefs(LIB).getStringSet(LISTS,null));
        assertFalse(target.prefs(LIB).contains("catalog:orphan"));
    }
    @Test public void catalogBoundariesAndMergeOverflowAreAtomic()throws Exception{
        Set<String> all=new HashSet<>();for(int i=0;i<512;i++)all.add("list"+i);
        JSONArray array=new JSONArray(all).put("@default");String meta=new JSONObject().put("lists",array).put("book",repeat(64))
                .put("tags",repeat(256)).put("tempo",0).put("page",999999).toString();
        source.prefs(LIB).edit().putStringSet(LISTS,all).putString(CAT,meta).commit();LibraryArchive.write(source,zip);
        assertEquals(1,LibraryArchive.inspect(target,zip).songs);byte[] valid=Files.readAllBytes(zip.toPath());
        target.prefs(LIB).edit().putStringSet(LISTS,names("new")).commit();
        assertThrows(IOException.class,()->LibraryArchive.restore(target,zip));assertEquals(names("new"),target.prefs(LIB).getStringSet(LISTS,null));
        assertTrue(target.prefs(SCORE).getAll().isEmpty());assertEquals(0,target.dir.list().length);
        source.prefs(LIB).edit().putString(CAT,new JSONObject().put("lists",array.put("extra")).toString()).commit();
        assertThrows(IOException.class,()->LibraryArchive.write(source,zip));assertArrayEquals(valid,Files.readAllBytes(zip.toPath()));
    }

    private static final int ORIGINAL_LIMIT=8*1024*1024;
    private static final byte[] XML="<score-partwise><!-- unmodeled --></score-partwise>\r\n".getBytes(StandardCharsets.UTF_8);
    // Not a parseable archive. Restoration must treat even ZIP-looking bytes as inert data.
    private static final byte[] BINARY={'P','K',3,4,0,-1,-3,0,12};
    private static byte[] originalBytes(Device d,String id)throws IOException{return Files.readAllBytes(d.original(id).toPath());}
    @Test public void mixedOriginalsKeepExactBytesAndExistingMetadata()throws Exception{
        source.song("a",66);source.song("z",67);
        source.prefs(LIB).edit().putInt("photos:a",0).commit();
        Files.write(source.original("a").toPath(),BINARY);Files.write(source.original("z").toPath(),XML);
        Files.write(source.original("orphan").toPath(),ONE);populate(true);
        try(ZipFile z=new ZipFile(zip);DataInputStream in=new DataInputStream(z.getInputStream(z.getEntry("library.v3")))){
            assertEquals(0x564d4103,in.readInt());assertNull(z.getEntry("library.v1"));assertNull(z.getEntry("library.v2"));
            assertEquals(7,z.size());assertEquals(BINARY.length,z.getEntry("originals/0.bin").getSize());
            assertEquals(XML.length,z.getEntry("originals/1.bin").getSize());
        }
        LibraryArchive.Info info=LibraryArchive.inspect(target,zip);assertEquals(3,info.songs);assertEquals(4,info.photos);
        assertEquals(0,target.dir.list().length);assertEquals(3,LibraryArchive.restore(target,zip));
        assertArrayEquals(BINARY,originalBytes(target,"a"));assertArrayEquals(XML,originalBytes(target,"z"));
        assertFalse(target.original("orphan").exists());assertFalse(target.original("m").exists());
        assertEquals(catalog(true),target.prefs(LIB).getString(CAT,null));assertFalse(target.prefs(LIB).contains("last"));
        assertEquals(source.prefs(DRAFT).getAll(),target.prefs(DRAFT).getAll());assertEquals(0,LibraryArchive.restore(target,zip));
    }
    @Test public void originalsUpdateRevisionWithoutCatalogAndIgnoreOrphans()throws Exception{
        String prior=LibraryArchive.revision(source);Files.write(source.original("unregistered").toPath(),ONE);
        assertEquals(prior,LibraryArchive.revision(source));File file=source.original("m");Files.write(file.toPath(),XML);
        String current=LibraryArchive.revision(source);assertNotEquals(prior,current);assertEquals(current,LibraryArchive.revision(source));
        assertTrue(file.setLastModified(file.lastModified()-60000));assertNotEquals(current,LibraryArchive.revision(source));
        LibraryArchive.write(source,zip);assertEquals(1,LibraryArchive.restore(target,zip));assertArrayEquals(XML,originalBytes(target,"m"));
        assertFalse(target.prefs(LIB).contains(CAT));assertFalse(target.prefs(LIB).contains("last"));
        assertTrue(file.delete());assertEquals(prior,LibraryArchive.revision(source));
    }
    @Test public void originalBytesDistinguishConflictsAndKeepSameNameUuidCopiesIndependent()throws Exception{
        Device a=new Device();String first=UUID.randomUUID().toString(),second=UUID.randomUUID().toString();
        a.song(first,62);a.song(second,62);target.song(first,62);
        Files.write(a.original(first).toPath(),ONE);Files.write(a.original(second).toPath(),ONE);Files.write(target.original(first).toPath(),TWO);
        LibraryArchive.write(a,zip);assertEquals(2,LibraryArchive.restore(target,zip));assertEquals(0,LibraryArchive.restore(target,zip));
        Set<String> ids=new HashSet<>(target.prefs(SCORE).getAll().keySet());assertEquals(3,ids.size());
        assertTrue(ids.remove(first));assertTrue(ids.contains(second));assertArrayEquals(TWO,originalBytes(target,first));
        for(String key:ids)assertArrayEquals(ONE,originalBytes(target,key));
        LibraryArchive.write(target,zip);assertEquals(1,LibraryArchive.restore(a,zip));assertEquals(0,LibraryArchive.restore(a,zip));
    }
    @Test public void untrackedOriginalIsReservedEvenWhenLegacyBackupHasNone()throws Exception{
        for(boolean withOriginal:new boolean[]{false,true}){
            Device d=new Device();Files.write(d.original("m").toPath(),ONE);
            if(withOriginal){Files.write(source.original("m").toPath(),XML);LibraryArchive.write(source,zip);}
            assertEquals(1,LibraryArchive.restore(d,zip));assertFalse(d.prefs(SCORE).contains("m"));
            String copy=d.prefs(SCORE).getAll().keySet().iterator().next();assertArrayEquals(ONE,originalBytes(d,"m"));
            if(withOriginal)assertArrayEquals(XML,originalBytes(d,copy));else assertFalse(d.original(copy).exists());
            assertEquals(0,LibraryArchive.restore(d,zip));
        }
    }
    @Test public void originalStreamLimitIncludesExactlyEightMiBAndRejectsNonRegularFiles()throws Exception{
        File original=source.original("m");Files.write(original.toPath(),new byte[0]);
        assertThrows(IOException.class,()->LibraryArchive.write(source,zip));
        try(RandomAccessFile f=new RandomAccessFile(original,"rw")){f.setLength(ORIGINAL_LIMIT);}
        LibraryArchive.write(source,zip);assertEquals(1,LibraryArchive.restore(target,zip));assertEquals(ORIGINAL_LIMIT,target.original("m").length());
        assertThrows(IOException.class,()->LibraryArchive.write(source,original));assertEquals(ORIGINAL_LIMIT,original.length());
        byte[] good=Files.readAllBytes(zip.toPath());try(RandomAccessFile f=new RandomAccessFile(original,"rw")){f.setLength(ORIGINAL_LIMIT+1);}
        assertThrows(IOException.class,()->LibraryArchive.revision(source));assertThrows(IOException.class,()->LibraryArchive.write(source,zip));
        assertTrue(original.delete());Files.createSymbolicLink(original.toPath(),source.image("m",0).toPath());
        assertThrows(IOException.class,()->LibraryArchive.write(source,zip));assertArrayEquals(good,Files.readAllBytes(zip.toPath()));
        Device other=new Device();Files.createSymbolicLink(other.original("m").toPath(),target.original("m").toPath());
        assertEquals(1,LibraryArchive.restore(other,zip));assertFalse(other.prefs(SCORE).contains("m"));assertTrue(Files.isSymbolicLink(other.original("m").toPath()));
    }
    @Test public void originalsAndPhotosShareTheTotalBudget()throws Exception{
        // Sparse fixtures: no bulk I/O is needed for a revision check.
        Device d=new Device();String score=source.prefs(SCORE).getString("m",null);
        for(int i=0;i<64;i++){
            String id="doc"+i;d.prefs(LIB).edit().putString("name:"+id,"Document").commit();d.prefs(SCORE).edit().putString(id,score).commit();
            try(RandomAccessFile f=new RandomAccessFile(d.original(id),"rw")){f.setLength(ORIGINAL_LIMIT);}
        }
        assertNotNull(LibraryArchive.revision(d));Files.write(d.image("doc0",0).toPath(),ONE);
        assertThrows(IOException.class,()->LibraryArchive.revision(d));
        assertThrows(IOException.class,()->LibraryArchive.write(d,zip));
    }
    // Build the foreign format directly: valid CRC even if the digest, association or length is incorrect.
    private void foreignOriginal(int length,String path,byte[] bytes,String extra)throws Exception{
        try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(zip))){
            z.putNextEntry(new ZipEntry("library.v3"));DataOutputStream out=new DataOutputStream(z);
            out.writeInt(0x564d4103);out.writeLong(987654);out.writeInt(0);out.writeInt(0);out.writeInt(0);
            out.writeInt(1);utf(out,"remote");utf(out,"score");out.writeInt(0);utf(out,"[[62,1,1,0,true]]");utf(out,"");out.writeInt(0);utf(out,"");
            out.writeInt(length);if(length>0)out.write(java.security.MessageDigest.getInstance("SHA-256").digest(ONE));z.closeEntry();
            if(path!=null){z.putNextEntry(new ZipEntry(path));z.write(bytes);z.closeEntry();}
            if(extra!=null){z.putNextEntry(new ZipEntry(extra));z.write(ONE);z.closeEntry();}
        }
    }
    @Test public void strictOriginalPathsLengthsAndDigests()throws Exception{
        String valid="originals/0.bin";
        for(String path:new String[]{null,"originals/00.bin","originals/1.bin","originals/../0.bin","/originals/0.bin","originals/remote.original","photos/0.jpg"}){
            foreignOriginal(3,path,ONE,null);reject();
        }
        for(int length:new int[]{-1,0,2,4,ORIGINAL_LIMIT+1}){foreignOriginal(length,valid,ONE,null);reject();}
        for(String extra:new String[]{"library.v1","library.v2","originals/1.bin"}){foreignOriginal(3,valid,ONE,extra);reject();}
        foreignOriginal(3,valid,TWO,null);reject();foreignOriginal(3,valid,new byte[ORIGINAL_LIMIT+1],null);reject();
        foreignOriginal(3,valid,ONE,null);assertEquals(1,LibraryArchive.restore(target,zip));assertArrayEquals(ONE,originalBytes(target,"remote"));
    }
    @Test public void unpublishedOriginalsRollBackWithAllThreePreferenceStores()throws Exception{
        Files.write(source.original("m").toPath(),BINARY);populate(false);target.song("m",69);Files.write(target.original("m").toPath(),XML);
        Map<String,?> library=target.prefs(LIB).getAll();
        for(String store:new String[]{SCORE,DRAFT,LIB}){
            target.failCommit=store;assertThrows(IOException.class,()->LibraryArchive.restore(target,zip));
            assertEquals(library,target.prefs(LIB).getAll());assertEquals(3,target.dir.list().length);
            assertArrayEquals(XML,originalBytes(target,"m"));assertEquals(1,target.prefs(SCORE).getAll().size());assertEquals(1,target.prefs(DRAFT).getAll().size());
        }
        assertEquals(1,LibraryArchive.restore(target,zip));assertEquals(0,LibraryArchive.restore(target,zip));
    }
    @Test public void interruptedJournalOnlyDeletesItsOwnUnpublishedOriginals()throws Exception{
        File journal=new File(target.dir,".violin-import.pending");target.song("live",69);
        for(String key:new String[]{"live","pending","other"})Files.write(target.original(key).toPath(),ONE);
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(journal))){
            out.writeInt(0x564d4103);utf(out,"test");out.writeInt(3);
            for(String key:new String[]{"live","pending","other"}){utf(out,key);out.writeInt(0);out.writeBoolean(!key.equals("other"));}
        }
        LibraryArchive.recover(target);LibraryArchive.recover(target);assertFalse(journal.exists());
        assertFalse(target.original("pending").exists());assertArrayEquals(ONE,originalBytes(target,"live"));assertArrayEquals(ONE,originalBytes(target,"other"));
        target.prefs(LIB).edit().putString("archive:committed","ok").commit();
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(journal))){
            out.writeInt(0x564d4103);utf(out,"ok");out.writeInt(1);utf(out,"other");out.writeInt(0);out.writeBoolean(true);
        }
        LibraryArchive.recover(target);assertFalse(journal.exists());assertArrayEquals(ONE,originalBytes(target,"other"));
    }
}
