package org.violinmate;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.util.JsonReader;
import android.util.JsonToken;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.*;

/** Offline, additive backup. Run on a worker with normal library writes suspended.
 * One bounded index and ordinal file entries. V2 adds two sorted sets before
 * the song count and one catalog string per song. V3 follows each such string
 * with a 32-bit original byte length (0 = absent), then, if present, the SHA-256
 * digest of originals/N.bin (zero-based order of present originals). Original
 * MusicXML/MXL bytes are opaque: never unzip, parse or execute them here.
 * Neither archive paths nor remote file names are ever used as extraction targets.
 */
final class LibraryArchive {
    private LibraryArchive() {}
    static final class Info {
        final int songs, photos;
        final long created;
        private Info(int songs,int photos,long created){this.songs=songs;this.photos=photos;this.created=created;}
    }
    private static final int MAGIC=0x564d4101, MIB=1024*1024;
    private static final int MAX_INDEX=12*MIB, MAX_IMAGE=16*MIB, MAX_ORIGINAL=8*MIB, MAX_TOTAL=512*MIB;
    private static final int MAX_SONGS=4096,MAX_PAGES=8192;
    private static final String INDEX="library.v1", INDEX2="library.v2", INDEX3="library.v3", TOKEN="archive:committed";
    private static final int MAGIC2=0x564d4102, MAGIC3=0x564d4103, MAX_NAMES=512, MAX_NAME=64, MAX_META=256*1024, MAX_CATALOG=4*MIB;
    private static final String BOOKS="catalogBooks", LISTS="catalogLists", CATALOG="catalog:", DEFAULT="@default";
    private static final String[] SETTINGS={"tempo","hz","pre","division","step","violin","click","serial","last"};
    private static final int[] MIN={30,440,0,1,0}, MAX={240,443,2,4,10};
    private static IOException bad(){return new IOException(Lang.tr("备份格式不支持或数据损坏","Unsupported or damaged backup"));}
    private static IOException limit(){return new IOException(Lang.tr("曲库或文件超过备份限制","Library or file exceeds backup limits"));}
    private static IOException io(Throwable cause){return new IOException(Lang.tr("备份读写失败，请检查文件及可用空间","Backup I/O failed. Check the file and available space"),cause);}
    private static void check(boolean ok)throws IOException{if(!ok)throw bad();}
    private static int bound(int n,int max)throws IOException{if(n<0||n>max)throw limit();return n;}
    private static void id(String key)throws IOException{check(key.matches("[A-Za-z0-9_-]{1,128}"));}
    private static MessageDigest hash(){
        try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    private static void text(DataOutput out,String s)throws IOException{
        byte[] b=s.getBytes(StandardCharsets.UTF_8);out.writeInt(b.length);out.write(b);
    }
    private static String text(DataInput in,int max)throws IOException{
        byte[] bytes=new byte[bound(in.readInt(),max)];in.readFully(bytes);
        String s=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        for(int i=0;i<s.length();i++){char c=s.charAt(i);check(c>=32||c=='\n'||c=='\r'||c=='\t');check(c!=0xfffe&&c!=0xffff);}
        return s;
    }
    private static String label(String value,int max,boolean empty)throws IOException{
        bound(value.length(),max);check(empty||!value.trim().isEmpty());
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);check(!Character.isISOControl(c)&&c!=0xfffe&&c!=0xffff);
            if(Character.isHighSurrogate(c))check(++i<value.length()&&Character.isLowSurrogate(value.charAt(i)));
            else check(!Character.isLowSurrogate(c));
        }
        return value;
    }
    private static String field(JsonReader in,int max)throws IOException{
        check(in.peek()==JsonToken.STRING);return label(in.nextString(),max,true);
    }
    private static String groupName(String value)throws IOException{
        check(!value.startsWith("@"));return label(value,MAX_NAME,false);
    }
    // Parse only the allowed flat schema. JSONObject alone accepts duplicate
    // keys, comments, coerced values and trailing data in Android's parser.
    private static String metadata(String raw,boolean protectVisible,Book references)throws IOException{
        bound(raw.length(),MAX_META);bound(raw.getBytes(StandardCharsets.UTF_8).length,MAX_META);
        try(JsonReader in=new JsonReader(new StringReader(raw))){
            JSONObject result=new JSONObject();in.beginObject();
            while(in.hasNext()){
                String key=in.nextName();check(!result.has(key));
                switch(key){
                    case "book":{
                        String name=field(in,MAX_NAME);
                        if(!name.isEmpty()){
                            groupName(name);
                            if(references!=null&&!references.books.contains(name))references.addName(references.books,name);
                        }
                        result.put(key,name);break;
                    }
                    case "composer":case "tags":case "kind":case "op":result.put(key,field(in,256));break;
                    case "lists":{
                        in.beginArray();Set<String> names=new LinkedHashSet<>();
                        while(in.hasNext()){
                            String name=field(in,MAX_NAME);check(names.add(name));
                            if(!DEFAULT.equals(name)){
                                groupName(name);
                                if(references!=null&&!references.lists.contains(name))references.addName(references.lists,name);
                            }
                            bound(names.size(),MAX_NAMES+1);
                        }
                        in.endArray();check(names.size()<=MAX_NAMES||names.contains(DEFAULT));
                        result.put(key,new JSONArray(names));break;
                    }
                    case "fav":case "trash":{
                        check(in.peek()==JsonToken.BOOLEAN);boolean flag=in.nextBoolean();
                        result.put(key,flag&&!(protectVisible&&key.equals("trash")));break;
                    }
                    case "state":case "src":case "number":case "page":case "tempo":{
                        check(in.peek()==JsonToken.NUMBER);String number=in.nextString();
                        check(number.matches("0|[1-9][0-9]{0,5}"));
                        int max=key.equals("state")?4:key.equals("src")?3:key.equals("tempo")?400:999999;
                        result.put(key,bound(Integer.parseInt(number),max));break;
                    }
                    default:throw bad();
                }
            }
            in.endObject();check(in.peek()==JsonToken.END_DOCUMENT);
            String clean=result.toString();bound(clean.getBytes(StandardCharsets.UTF_8).length,MAX_META);return clean;
        }catch(JSONException|IllegalStateException e){throw bad();}
    }
    private static class Attachment {
        final String entry;
        final int max;
        File file;
        byte[] digest;
        Attachment(String entry,int max){this.entry=entry;this.max=max;}
        byte[] stamp(){return ByteBuffer.allocate(16).putLong(file.length()).putLong(file.lastModified()).array();}
    }
    private static final class Page extends Attachment {
        int start,size;
        Page(int number){super("photos/"+number+".jpg",MAX_IMAGE);}
    }
    private static final class Original extends Attachment {
        final int length;
        long modified;
        Original(int number,int length){super("originals/"+number+".bin",MAX_ORIGINAL);this.length=length;}
        @Override byte[] stamp(){return ByteBuffer.allocate(8).putLong(modified).array();} // length already encoded
    }
    private static final class Song {
        String key,title,score,draft,catalog="";
        int grade;
        Original original;
        final List<Page> pages=new ArrayList<>();
        // Distinguish intentional variations (title, grade, draft, annotations, original
        // image bytes and anchors), but never include device IDs or copy suffixes.
        String fingerprint()throws IOException{
            MessageDigest md=hash();
            try(DataOutputStream out=new DataOutputStream(new java.security.DigestOutputStream(SINK,md))){
                // Older installs normalize v1 arrays on first open. Match the normalized
                // representation without changing which stored bytes get backed up.
                String canonical=score;
                if(score.trim().startsWith("["))try{
                    ScoreData d=ScoreData.decode(score);d.prepare();canonical=d.encode();
                }catch(JSONException ignored){/* An unreadable local entry is still reserved. */}
                encode(out,canonical);
                // Keep existing fingerprints/aliases byte-identical when no
                // original exists. Different originals must never be collapsed.
                if(original!=null)out.write(original.digest);
            }
            return Base64.getEncoder().encodeToString(md.digest());
        }
        void encode(DataOutputStream out,String stored)throws IOException{
            text(out,title);out.writeInt(grade);text(out,stored);text(out,draft);out.writeInt(pages.size());
            for(Page p:pages){out.writeInt(p.start);out.writeInt(p.size);out.write(p.digest);}
        }
    }
    private static final OutputStream SINK=new OutputStream(){public void write(int b){}public void write(byte[] b,int off,int len){}};
    private static final class Book {
        long created=System.currentTimeMillis();int photos,originals;
        final List<Song> songs=new ArrayList<>();
        final Map<String,String> prefs=new TreeMap<>();
        final Set<String> books=new TreeSet<>(),lists=new TreeSet<>();
        int catalogBytes;
        void charge(String value)throws IOException{
            catalogBytes=bound(catalogBytes+value.getBytes(StandardCharsets.UTF_8).length,MAX_CATALOG);
        }
        void addName(Set<String> names,String name)throws IOException{
            check(names.add(groupName(name)));bound(names.size(),MAX_NAMES);charge(name);
        }
        void readNames(DataInputStream in,Set<String> names)throws IOException{
            int count=bound(in.readInt(),MAX_NAMES);
            for(int i=0;i<count;i++)addName(names,text(in,MAX_NAME*4));
        }
        // A foreign snapshot may reference a group absent from its directory.
        // Reconstruct it on decode without changing local revision semantics.
        void setCatalog(Song song,String raw,boolean importing)throws IOException{
            song.catalog=metadata(raw,false,importing?this:null);charge(song.catalog);
        }
        int version(){return originals>0?MAGIC3:catalogBytes>0?MAGIC2:MAGIC;}
        String index(){return version()==MAGIC3?INDEX3:version()==MAGIC2?INDEX2:INDEX;}
        Info info(){return new Info(songs.size(),photos,created);}
        void encode(DataOutputStream out)throws IOException{
            boolean extended=version()!=MAGIC;
            out.writeInt(version());out.writeLong(created);out.writeInt(prefs.size());
            for(Map.Entry<String,String> e:prefs.entrySet()){text(out,e.getKey());text(out,e.getValue());}
            if(extended)for(Set<String> names:Arrays.asList(books,lists)){
                out.writeInt(names.size());for(String name:names)text(out,name);
            }
            out.writeInt(songs.size());for(Song s:songs){
                text(out,s.key);s.encode(out,s.score);if(extended)text(out,s.catalog);
                if(originals>0){
                    out.writeInt(s.original==null?0:s.original.length);
                    if(s.original!=null)out.write(s.original.digest);
                }
            }
        }
    }
    private static final class Store {
        final SharedPreferences library,scores,drafts;
        final File dir,journal;
        Store(Context c){
            dir=c.getFilesDir();journal=new File(dir,".violin-import.pending");
            library=c.getSharedPreferences("library",0);
            scores=c.getSharedPreferences("violin_score_v1",0);
            drafts=c.getSharedPreferences("violin_score_drafts_v1",0);
        }
        File image(String id,int page){return new File(dir,id+(page==0?"":"-"+page)+".jpg");}
        File original(String id){return new File(dir,id+".original");}
    }
    private static Book snapshot(Store db,boolean strict)throws IOException{
        Book book=new Book();Map<String,?> lib=db.library.getAll();
        for(String k:SETTINGS)if(lib.containsKey(k))book.prefs.put(k,String.valueOf(lib.get(k)));
        for(String name:db.library.getStringSet(BOOKS,Collections.emptySet()))book.addName(book.books,name);
        for(String name:db.library.getStringSet(LISTS,Collections.emptySet()))book.addName(book.lists,name);
        long bytes=0;
        for(String key:new TreeSet<>(lib.keySet()))if(key.startsWith("name:")){
            Song s=new Song();s.key=key.substring(5);id(s.key);s.title=(String)lib.get(key);
            s.score=db.scores.getString(s.key,"");s.draft=db.drafts.getString(s.key,"");
            s.grade=db.library.getInt("grade:"+s.key,0);
            int count=bound(db.library.getInt("photos:"+s.key,db.image(s.key,0).isFile()?1:0),MAX_PAGES-book.photos);
            boolean complete=!s.score.isEmpty();
            for(int i=0;i<count;i++){
                Page p=new Page(book.photos++);p.file=db.image(s.key,i);
                p.start=db.library.getInt("pageStart:"+s.key+":"+i,i==0?0:-1);
                p.size=db.library.getInt("pageSize:"+s.key+":"+i,-1);
                if(!Files.isRegularFile(p.file.toPath(),LinkOption.NOFOLLOW_LINKS))complete=false;
                if(strict){bound((int)Math.min(Integer.MAX_VALUE,p.file.length()),MAX_IMAGE);bytes+=p.file.length();if(bytes>MAX_TOTAL)throw limit();}
                s.pages.add(p);
            }
            if(!complete){if(strict)throw new IOException(Lang.tr("本地曲谱或原图缺失，未生成备份","A local score or photo is missing; no backup created"));continue;}
            File original=db.original(s.key);
            BasicFileAttributes attrs;
            try{attrs=Files.readAttributes(original.toPath(),BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);}
            catch(NoSuchFileException absent){attrs=null;}
            if(attrs!=null){
                long length=attrs.size();
                if(!attrs.isRegularFile()||length<=0||length>MAX_ORIGINAL){
                    if(strict)throw length>MAX_ORIGINAL?limit():bad();
                    continue; // reserve this ID but never read an invalid local attachment
                }
                if(strict&&(bytes+=length)>MAX_TOTAL)throw limit();
                s.original=new Original(book.originals++,(int)length);s.original.file=original;
                s.original.modified=attrs.lastModifiedTime().toMillis();
            }
            if(lib.containsKey(CATALOG+s.key))book.setCatalog(s,(String)lib.get(CATALOG+s.key),false);
            book.songs.add(s);bound(book.songs.size(),MAX_SONGS);
        }
        // Preserve the historical last pointer only for a legacy v1 snapshot.
        // Catalog recency, per-device cursors and other library keys stay local.
        if(book.version()!=MAGIC||!lib.containsKey("name:"+book.prefs.get("last")))book.prefs.remove("last");
        return book;
    }
    /** Immutable attachments: stat only for dirty checks, hash when backing up or merging. */
    static synchronized String revision(Context c)throws IOException{
        try{
            Store db=new Store(c);Book book=snapshot(db,true);book.created=0;book.prefs.remove("last");
            for(Song s:book.songs){
                for(Page p:s.pages)p.digest=p.stamp();
                if(s.original!=null)s.original.digest=s.original.stamp();
            }
            MessageDigest md=hash();try(DataOutputStream out=new DataOutputStream(new java.security.DigestOutputStream(SINK,md))){book.encode(out);}
            return Base64.getEncoder().encodeToString(md.digest());
        }catch(RuntimeException e){throw io(e);}
    }
    private static final class Budget extends FilterOutputStream {
        private long remaining;
        Budget(OutputStream out,long max){super(out);remaining=max;}
        @Override public void write(int b)throws IOException{if(--remaining<0)throw limit();out.write(b);}
        @Override public void write(byte[] b,int off,int n)throws IOException{if((remaining-=n)<0)throw limit();out.write(b,off,n);}
    }
    private static byte[] copyAttachment(InputStream in,OutputStream out,long size,long crc,Attachment item)throws IOException{
        if(size<=0||size>item.max)throw limit();
        if(item instanceof Original)check(size==((Original)item).length);
        byte[] data=new byte[32768];MessageDigest digest=hash();CRC32 sum=new CRC32();long count=0;
        for(int n;(n=in.read(data))!=-1;){
            if((count+=n)>size)throw limit();digest.update(data,0,n);sum.update(data,0,n);out.write(data,0,n);
        }
        check(count==size&&(crc<0||sum.getValue()==crc));return digest.digest();
    }
    private static byte[] localAttachment(Attachment item,OutputStream out)throws IOException{
        try(InputStream in=Files.newInputStream(item.file.toPath(),LinkOption.NOFOLLOW_LINKS)){
            return copyAttachment(in,out,item.file.length(),-1,item);
        }
    }
    private static void storeAttachment(ZipOutputStream zip,Attachment item)throws IOException{
        zip.putNextEntry(new ZipEntry(item.entry));item.digest=localAttachment(item,zip);zip.closeEntry();
    }
    static synchronized void write(Context c,File dest)throws IOException{
        File tmp=null;
        try{
            Store db=new Store(c);recoverPending(db);Book b=snapshot(db,true);
            File output=dest.getAbsoluteFile();
            File canonical=output.getCanonicalFile();
            check(!canonical.equals(db.journal.getCanonicalFile()));
            check(!output.getName().endsWith(".original")&&!canonical.getName().endsWith(".original"));
            for(Song s:b.songs)for(Page p:s.pages)check(!p.file.getCanonicalFile().equals(canonical));
            tmp=File.createTempFile("vm-archive-",".tmp",output.getParentFile());
            try(FileOutputStream fos=new FileOutputStream(tmp);ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(fos))){
                zip.setLevel(Deflater.BEST_SPEED);
                for(Song s:b.songs){
                    for(Page p:s.pages)storeAttachment(zip,p);
                    if(s.original!=null)storeAttachment(zip,s.original);
                }
                zip.putNextEntry(new ZipEntry(b.index()));DataOutputStream data=new DataOutputStream(new Budget(zip,MAX_INDEX));
                b.encode(data);data.flush();zip.closeEntry();zip.finish();zip.flush();fos.getFD().sync();
            }
            // Never replace a previous known-good backup with an unreadable one.
            inspect(c,tmp);
            Files.move(tmp.toPath(),output.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            tmp=null;
        }catch(IOException|RuntimeException e){throw io(e);}finally{if(tmp!=null)tmp.delete();}
    }
    private static int le16(byte[] b,int p){return (b[p]&255)|((b[p+1]&255)<<8);}
    private static long le32(byte[] b,int p){return le16(b,p)|((long)le16(b,p+2)<<16);}
    // Reject multiple disks, ZIP64, comments/trailers and excessive central directories
    // before handing a caller-supplied file to ZipFile (which indexes entries eagerly).
    private static int preflight(File f)throws IOException{
        try(RandomAccessFile in=new RandomAccessFile(f,"r")){
            long n=in.length();if(n>MAX_TOTAL+MAX_INDEX+4*MIB)throw limit();check(n>22);
            byte[] end=new byte[22];in.seek(n-22);in.readFully(end);
            check(le32(end,0)==0x06054b50L&&le32(end,4)==0&&le16(end,20)==0);
            int count=bound(le16(end,10),MAX_PAGES+MAX_SONGS+1);check(count>0&&le16(end,8)==count);
            long len=le32(end,12);check(len<=2*MIB&&len+le32(end,16)==n-22);
            return count;
        }
    }
    // JSONTokener is recursive. Reject excessive nesting and oversized tokens first.
    private static void checkDepth(String s)throws IOException{
        int depth=0,tokens=0;boolean quoted=false;
        for(int i=0;i<s.length();i++){
            char ch=s.charAt(i);
            if(quoted){if(ch=='\\')i++;else if(ch=='"')quoted=false;continue;}
            if(ch=='"')quoted=true;
            else if(ch=='{'||ch=='['){if(++depth>12)throw limit();}
            else if(ch=='}'||ch==']')check(--depth>=0);
            else if(ch==','&&++tokens>350000)throw limit();
            else check(ch!='\''&&ch!='/'&&ch!='#'&&ch!=';');
        }
        check(!quoted&&depth==0);
    }
    private static void score(String raw)throws IOException,JSONException{
        checkDepth(raw);ScoreData score=ScoreData.decode(raw);bound(score.notes.size(),4096);
        for(ScoreData.Note n:score.notes)check(n.ticks>0&&n.ticks<=4096);
        for(ScoreData.Stroke ink:score.ink)check(ink.xy.size()%2==0);
    }
    private static void draft(String raw)throws IOException,JSONException{
        if(raw.isEmpty())return;
        checkDepth(raw);JSONObject draft=new JSONObject(raw);
        for(String k:new String[]{"base","current"})score(draft.getJSONObject(k).getString("score"));
        for(String k:new String[]{"undo","redo"}){
            JSONArray stack=draft.getJSONArray(k);bound(stack.length(),40);
            for(int i=0;i<stack.length();i++)score(stack.getJSONObject(i).getString("score"));
        }
    }
    private static void validatePreference(String key,String value)throws IOException{
        int i=Arrays.asList(SETTINGS).indexOf(key);check(i>=0);
        if(i<MIN.length){int v=Integer.parseInt(value);check(v>=MIN[i]&&v<=MAX[i]);}
        else if(key.equals("last"))id(value);
        else if(key.equals("serial"))bound(Integer.parseInt(value),1000000000);
        else check("true".equals(value)||"false".equals(value));
    }
    private static Book decode(DataInputStream in,int version)throws IOException,JSONException{
        boolean extended=version!=MAGIC;
        check(in.readInt()==version);Book b=new Book();b.created=in.readLong();check(b.created>0);
        int settings=bound(in.readInt(),SETTINGS.length);
        for(int i=0;i<settings;i++){
            String key=text(in,32),value=text(in,128);validatePreference(key,value);check(b.prefs.put(key,value)==null);
        }
        if(extended){
            check(!b.prefs.containsKey("last"));b.readNames(in,b.books);b.readNames(in,b.lists);
        }
        Set<String> ids=new HashSet<>();int songs=bound(in.readInt(),MAX_SONGS);
        for(int i=0;i<songs;i++){
            Song s=new Song();s.key=text(in,128);id(s.key);check(ids.add(s.key));s.title=text(in,65536);
            s.grade=bound(in.readInt(),10);s.score=text(in,4*MIB);score(s.score);s.draft=text(in,8*MIB);draft(s.draft);
            int photos=bound(in.readInt(),MAX_PAGES-b.photos);
            for(int j=0;j<photos;j++){
                Page p=new Page(b.photos++);p.start=in.readInt();p.size=in.readInt();check(p.start>=-1&&p.start<=4096&&p.size>=-1&&p.size<=4096);
                p.digest=new byte[32];in.readFully(p.digest);s.pages.add(p);
            }
            if(extended){
                String raw=text(in,MAX_META);if(!raw.isEmpty())b.setCatalog(s,raw,true);
            }
            if(version==MAGIC3){
                int length=bound(in.readInt(),MAX_ORIGINAL);
                if(length>0){
                    s.original=new Original(b.originals++,length);
                    s.original.digest=new byte[32];in.readFully(s.original.digest);
                }
            }
            b.songs.add(s);
        }
        check(!b.prefs.containsKey("last")||ids.contains(b.prefs.get("last")));check(in.read()==-1);return b;
    }
    private static Book read(ZipFile zip,int count)throws IOException,JSONException{
        check(zip.size()==count);Enumeration<? extends ZipEntry> entries=zip.entries();Set<String> seen=new HashSet<>();
        int version=0;ZipEntry index=null;
        long total=0;while(entries.hasMoreElements()){
            ZipEntry e=entries.nextElement();String k=e.getName();check(seen.add(k)&&!e.isDirectory());
            check(e.getMethod()==ZipEntry.DEFLATED||e.getMethod()==ZipEntry.STORED);
            check(e.getSize()>0&&e.getCompressedSize()>0&&e.getCrc()>=0);
            if(INDEX.equals(k)||INDEX2.equals(k)||INDEX3.equals(k)){
                check(index==null);index=e;version=INDEX.equals(k)?MAGIC:INDEX2.equals(k)?MAGIC2:MAGIC3;
                if(e.getSize()>MAX_INDEX)throw limit();
            }else{
                boolean original=k.matches("originals/(0|[1-9][0-9]{0,3})\\.bin");
                check(original||k.matches("photos/(0|[1-9][0-9]{0,3})\\.jpg"));
                if(e.getSize()>(original?MAX_ORIGINAL:MAX_IMAGE)||(total+=e.getSize())>MAX_TOTAL)throw limit();
            }
        }
        check(index!=null);Book book;
        final long indexSize=index.getSize();
        CRC32 crc=new CRC32();
        try(InputStream stream=zip.getInputStream(index)){
            InputStream limited=new FilterInputStream(stream){
                private long left=indexSize;
                public int read(byte[] b,int off,int len)throws IOException{
                    int n=super.read(b,off,(int)Math.min(len,left+1));
                    if(n>0&&(left-=n)<0)throw limit();if(n<0)check(left==0);return n;
                }
            };
            book=decode(new DataInputStream(new CheckedInputStream(new BufferedInputStream(limited),crc)),version);
        }
        check(crc.getValue()==index.getCrc()&&book.photos+book.originals+1==count);
        for(Song s:book.songs)if(s.original!=null)verifyAttachment(zip,s.original,SINK);
        for(Song s:book.songs)for(Page p:s.pages){
            verifyAttachment(zip,p,SINK);
            // Bound decoded image memory, not just compressed file size. Existing
            // imports are downsampled to a maximum side of about 3000 pixels.
            BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
            try(InputStream in=zip.getInputStream(zip.getEntry(p.entry))){
                BitmapFactory.decodeStream(in,null,o);
            }
            if(o.outWidth>8192||o.outHeight>8192||(long)o.outWidth*o.outHeight>16000000L)throw limit();
        }
        return book;
    }
    private static void verifyAttachment(ZipFile zip,Attachment item,OutputStream out)throws IOException{
        ZipEntry e=zip.getEntry(item.entry);check(e!=null);
        try(InputStream in=zip.getInputStream(e)){
            check(Arrays.equals(item.digest,copyAttachment(in,out,e.getSize(),e.getCrc(),item)));
        }
    }
    static synchronized Info inspect(Context c,File file)throws IOException{
        try{int n=preflight(file);try(ZipFile zip=new ZipFile(file)){return read(zip,n).info();}}
        catch(IOException|JSONException|RuntimeException e){throw new IOException(Lang.tr("备份损坏、格式错误或超过大小限制","Damaged, unsupported or oversized backup"),e);}
    }
    // All keys are staged under previously unused IDs. The library preference file
    // is the visibility/commit point; it is replaced last, including its token.
    private static final class Plan {
        final String token=UUID.randomUUID().toString();
        final List<Song> add=new ArrayList<>();
        final Map<String,String> redirect=new HashMap<>();
        final Map<String,Object> publish=new HashMap<>();
    }
    private static boolean available(Store db,Set<String> ids,Set<String> paths,String id,int pages){
        if(ids.contains(id)||db.scores.contains(id)||db.drafts.contains(id)
                ||!Files.notExists(db.original(id).toPath(),LinkOption.NOFOLLOW_LINKS))return false;
        for(int j=0;j<Math.max(1,pages);j++){
            File target=db.image(id,j);
            if(paths.contains(target.getName())||Files.exists(target.toPath(),LinkOption.NOFOLLOW_LINKS))return false;
        }
        return true;
    }
    private static void mergeNames(Plan plan,Book local,String key,Set<String> names,Set<String> incoming)throws IOException{
        int before=names.size();
        for(String name:incoming)if(!names.contains(name))local.addName(names,name);
        if(names.size()!=before)plan.publish.put(key,names);
    }
    private static void mergeCatalog(Plan plan,Book local,Store db,String id,Song s)throws IOException{
        String key=CATALOG+id;
        if(s.catalog.isEmpty()||db.library.contains(key)||plan.publish.containsKey(key))return;
        // A remote recycle-bin entry may seed descriptors on an existing score,
        // but cannot silently remove that score from the visible local library.
        String value=db.library.contains("name:"+id)?metadata(s.catalog,true,null):s.catalog;
        local.charge(value);plan.publish.put(key,value);
    }
    private static boolean legacyId(String id){
        return !id.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }
    private static String alias(String id,String fingerprint){
        return UUID.nameUUIDFromBytes((id+":"+fingerprint).getBytes(StandardCharsets.UTF_8)).toString();
    }
    private static Plan plan(Store db,Book incoming)throws IOException{
        Plan plan=new Plan();Map<String,String> existing=new HashMap<>();
        Map<String,List<String>> byContent=new HashMap<>();
        Set<String> reserved=new HashSet<>(),used=new HashSet<>();
        for(Song s:incoming.songs)reserved.add(s.key);
        Set<String> ids=new HashSet<>(),paths=new HashSet<>();
        for(String k:db.library.getAll().keySet()){
            String[] fields=k.split(":",3);
            if(fields.length>1&&Arrays.asList("name","grade","photos","pageStart","pageSize","catalog").contains(fields[0]))ids.add(fields[1]);
        }
        Book current=snapshot(db,false);
        mergeNames(plan,current,BOOKS,current.books,incoming.books);
        mergeNames(plan,current,LISTS,current.lists,incoming.lists);
        for(Song local:current.songs){
            for(Page p:local.pages)p.digest=localAttachment(p,SINK);
            if(local.original!=null)local.original.digest=localAttachment(local.original,SINK);
            String value=local.fingerprint();existing.put(local.key,value);
            byContent.computeIfAbsent(value,k->new ArrayList<>()).add(local.key);
        }
        for(Song s:incoming.songs){
            String fingerprint=s.fingerprint(),match=null;
            // Reserve exact IDs first. Distinct originals may be byte-identical,
            // including photos and title; never reuse one for a second entry.
            if(fingerprint.equals(existing.get(s.key)))match=s.key;
            else for(String candidate:byContent.getOrDefault(fingerprint,Collections.emptyList())){
                if(used.contains(candidate))continue;
                // Old pre-UUID libraries used content to identify remapped copies.
                // Modern documents only match an ID or its conflict alias.
                if(alias(s.key,fingerprint).equals(candidate)||alias(candidate,fingerprint).equals(s.key)
                        ||(!reserved.contains(candidate)&&legacyId(s.key)&&legacyId(candidate))){match=candidate;break;}
            }
            if(match!=null)used.add(match);
            if(match!=null){mergeCatalog(plan,current,db,match,s);plan.redirect.put(s.key,match);continue;}
            String id=s.key;
            if(!available(db,ids,paths,id,s.pages.size())){
                id=alias(s.key,fingerprint);
                while(reserved.contains(id)||!available(db,ids,paths,id,s.pages.size()))id=UUID.randomUUID().toString();
            }
            ids.add(id);plan.redirect.put(s.key,id);
            mergeCatalog(plan,current,db,id,s);
            plan.publish.put("name:"+id,s.title);plan.publish.put("grade:"+id,s.grade);plan.publish.put("photos:"+id,s.pages.size());
            for(int j=0;j<s.pages.size();j++){
                Page p=s.pages.get(j);p.file=db.image(id,j);paths.add(p.file.getName());
                plan.publish.put("pageStart:"+id+":"+j,p.start);plan.publish.put("pageSize:"+id+":"+j,p.size);
            }
            if(s.original!=null)s.original.file=db.original(id);
            s.key=id;plan.add.add(s);
        }
        // Keep device preferences and selection. Seed only missing settings; never
        // decrease the serial used to suggest a new document number.
        for(Map.Entry<String,String> e:incoming.prefs.entrySet()){
            String k=e.getKey(),v=e.getValue();
            if(k.equals("serial")){
                int n=Integer.parseInt(v);if(n>db.library.getInt(k,-1))plan.publish.put(k,n);
            }else if(!db.library.contains(k)){
                if(k.equals("last"))plan.publish.put(k,plan.redirect.get(v));
                else if(k.equals("violin")||k.equals("click"))plan.publish.put(k,Boolean.valueOf(v));
                else plan.publish.put(k,Integer.valueOf(v));
            }
        }
        return plan;
    }
    private static void commit(SharedPreferences.Editor editor)throws IOException{
        if(!editor.commit())throw new IOException(Lang.tr("曲库写入失败，请检查剩余空间","Library write failed; check available storage"));
    }
    @SuppressWarnings("unchecked") // SharedPreferences sets are always Set<String>.
    private static void put(SharedPreferences.Editor e,String key,Object value){
        if(value==null)e.remove(key);
        else if(value instanceof Boolean)e.putBoolean(key,(Boolean)value);
        else if(value instanceof Integer)e.putInt(key,(Integer)value);
        else if(value instanceof Set)e.putStringSet(key,new HashSet<>((Set<String>)value));
        else e.putString(key,(String)value);
    }
    private static void journal(Store db,Plan plan)throws IOException{
        File tmp=File.createTempFile(".vm-journal-",".tmp",db.dir);
        try{
            try(FileOutputStream stream=new FileOutputStream(tmp);DataOutputStream out=new DataOutputStream(new BufferedOutputStream(stream))){
                boolean originals=false;
                for(Song s:plan.add)if(s.original!=null){originals=true;break;}
                out.writeInt(originals?MAGIC3:MAGIC);text(out,plan.token);out.writeInt(plan.add.size());
                for(Song s:plan.add){
                    text(out,s.key);out.writeInt(s.pages.size());
                    if(originals)out.writeBoolean(s.original!=null);
                }
                out.flush();stream.getFD().sync();
            }
            Files.move(tmp.toPath(),db.journal.toPath(),StandardCopyOption.ATOMIC_MOVE);
        }finally{tmp.delete();}
    }
    static synchronized void recover(Context c)throws IOException{
        try{recoverPending(new Store(c));}catch(IOException|RuntimeException e){throw io(e);}
    }
    private static void recoverPending(Store db)throws IOException{recoverPending(db,null);}
    private static void recoverPending(Store db,Set<File> created)throws IOException{
        if(!db.journal.exists())return;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(db.journal)))){
            int version=in.readInt();check(version==MAGIC||version==MAGIC3);String token=text(in,128);
            if(!token.equals(db.library.getString(TOKEN,""))){
                SharedPreferences.Editor scores=db.scores.edit(),drafts=db.drafts.edit();
                int count=bound(in.readInt(),MAX_SONGS),remaining=MAX_PAGES;
                for(int i=0;i<count;i++){
                    String id=text(in,128);id(id);int pages=bound(in.readInt(),remaining);remaining-=pages;
                    boolean hasOriginal=version==MAGIC3&&bound(in.readUnsignedByte(),1)==1;
                    if(db.library.contains("name:"+id))continue;
                    if(hasOriginal){
                        File original=db.original(id);
                        if(created==null||created.contains(original))Files.deleteIfExists(original.toPath());
                    }
                    for(int j=0;j<pages;j++){
                        File image=db.image(id,j);
                        if(created==null||created.contains(image))Files.deleteIfExists(image.toPath());
                    }
                    scores.remove(id);drafts.remove(id);
                }
                commit(scores);commit(drafts);
            }
        }
        Files.deleteIfExists(db.journal.toPath());
    }
    private static void installAttachment(ZipFile zip,Attachment item,Set<File> created)throws IOException{
        // Atomically create and open the file. Never truncate an existing path,
        // even when another writer claimed it after restore planning.
        try(FileChannel out=FileChannel.open(item.file.toPath(),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){
            created.add(item.file);verifyAttachment(zip,item,Channels.newOutputStream(out));out.force(true);
        }
    }
    private static int install(Store db,ZipFile zip,Plan plan)throws IOException{
        if(plan.add.isEmpty()&&plan.publish.isEmpty())return 0;
        Map<String,?> old=db.library.getAll();plan.publish.put(TOKEN,plan.token);
        SharedPreferences.Editor library=db.library.edit(),scores=db.scores.edit(),drafts=db.drafts.edit();
        for(Map.Entry<String,Object> entry:plan.publish.entrySet())put(library,entry.getKey(),entry.getValue());
        Set<File> created=new HashSet<>();journal(db,plan);boolean publishing=false;
        try{
            for(Song s:plan.add){
                for(Page p:s.pages)installAttachment(zip,p,created);
                if(s.original!=null)installAttachment(zip,s.original,created);
                scores.putString(s.key,s.score);if(!s.draft.isEmpty())drafts.putString(s.key,s.draft);
            }
            commit(scores);commit(drafts);publishing=true;commit(library);
        }catch(IOException|RuntimeException failure){
            try{
                // Android commit() can update memory even when a disk write fails.
                if(publishing){SharedPreferences.Editor undo=db.library.edit();for(String k:plan.publish.keySet())put(undo,k,old.get(k));commit(undo);}
                recoverPending(db,created);
            }catch(IOException|RuntimeException rollback){failure.addSuppressed(rollback);}
            throw failure;
        }
        // A left-over committed journal is harmless and removed by the next operation.
        db.journal.delete();return plan.add.size();
    }
    static synchronized int restore(Context c,File file)throws IOException{
        try{
            Store db=new Store(c);recoverPending(db);int count=preflight(file);
            try(ZipFile zip=new ZipFile(file)){
                Book book=read(zip,count);return install(db,zip,plan(db,book));
            }
        }catch(JSONException|RuntimeException|IOException e){throw io(e);}
    }
}
