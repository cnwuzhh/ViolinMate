package org.violinmate;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Consumer;
import static org.violinmate.Lang.tr;

/** Library metadata is additive. No backfill or rewriting legacy scores at startup. */
final class CatalogStore {
    static final String BOOKS="catalogBooks", LISTS="catalogLists", DEFAULT="@default";
    static final int NEW=0, LEARNING=1, REVIEW=2, LEARNED=3, PROOF=4;
    final SharedPreferences db,device,drafts;
    final Context context;
    CatalogStore(Context c){
        context=c.getApplicationContext();db=library(context);
        device=context.getSharedPreferences("catalog_device",0);
        drafts=context.getSharedPreferences("violin_score_drafts_v1",0);
    }
    static SharedPreferences library(Context c){return c.getSharedPreferences("library",0);}
    static boolean preset(String id){return "scale".equals(id)||"rieding".equals(id)||"study03".equals(id);}
    static String[] states(){return new String[]{tr("未开始","New"),tr("练习中","Learning"),tr("待复习","Review"),tr("已掌握","Learned"),tr("待校对","To check")};}
    static String listLabel(String name){return DEFAULT.equals(name)?tr("我的练习单","My practice list"):name;}
    static final class Item {
        final String id;
        final JSONObject json;
        final LinkedHashSet<String> lists=new LinkedHashSet<>();
        String book,composer,tags,kind,op;
        int number,page,tempo,state,src;
        boolean fav,trash;
        Item(SharedPreferences db,String key){
            id=key;
            JSONObject obj;
            try{obj=new JSONObject(db.getString("catalog:"+id,"{}"));}catch(JSONException bad){obj=new JSONObject();}
            json=obj;
            book=obj.optString("book");composer=obj.optString("composer");tags=obj.optString("tags");
            kind=obj.optString("kind");op=obj.optString("op");number=obj.optInt("number");page=obj.optInt("page");
            tempo=obj.optInt("tempo");fav=obj.optBoolean("fav");trash=obj.optBoolean("trash");
            src=obj.optInt("src",db.getInt("photos:"+id,0)>0?1:0);
            state=ScoreData.bound(obj.optInt("state",src==1?PROOF:NEW),0,PROOF);
            JSONArray arr=obj.optJSONArray("lists");
            if(arr!=null)for(int i=0;i<arr.length();i++)lists.add(arr.optString(i));
        }
        String source(){
            if(src==1)return tr("旧版图谱","Legacy image score");
            if(src==2)return "MusicXML";
            if(src==3)return tr("手工编谱","Manual");
            return preset(id)?tr("内置曲谱","Built-in"):tr("本地曲谱","Local");
        }
        void write(SharedPreferences.Editor out){
            try{
                json.put("book",book).put("composer",composer).put("tags",tags).put("kind",kind).put("op",op)
                    .put("number",number).put("page",page).put("tempo",tempo).put("state",state).put("src",src)
                    .put("fav",fav).put("trash",trash).put("lists",new JSONArray(lists));
                out.putString("catalog:"+id,json.toString());
            }catch(JSONException impossible){throw new IllegalStateException(impossible);}
        }
    }
    static boolean trashed(Context c,String id){return id!=null&&new Item(library(c),id).trash;}
    static int tempo(Context c,String id){return id==null?0:new Item(library(c),id).tempo;}
    static void setTempo(Context c,String id,int bpm){new CatalogStore(c).change(Collections.singleton(id),m->m.tempo=bpm);}
    static void finishProof(Context c,String id){
        CatalogStore store=new CatalogStore(c);
        if(id!=null&&new Item(store.db,id).state==PROOF)store.change(Collections.singleton(id),m->m.state=LEARNING);
    }
    static void markProof(Context c,String id){new CatalogStore(c).change(Collections.singleton(id),m->m.state=PROOF);}
    static List<String> books(Context c){return new CatalogStore(c).names(true);}
    List<String> names(boolean book){
        ArrayList<String> result=new ArrayList<>(db.getStringSet(book?BOOKS:LISTS,Collections.emptySet()));
        result.sort(String.CASE_INSENSITIVE_ORDER);if(!book)result.add(0,DEFAULT);return result;
    }
    List<Item> all(){
        List<Item> result=new ArrayList<>();
        for(String key:db.getAll().keySet())if(key.startsWith("name:"))result.add(new Item(db,key.substring(5)));
        return result;
    }
    void change(Collection<String> ids,Consumer<Item> mutation){
        SharedPreferences.Editor editor=db.edit();
        for(String id:ids)if(db.contains("name:"+id)){
            Item item=new Item(db,id);mutation.accept(item);item.write(editor);
        }
        editor.apply();
    }
    // null old = create, null replacement = remove. Include trashed rows so restore
    // never resurrects a stale reference. No file moves for renames or regrouping.
    boolean group(boolean book,String old,String replacement,boolean trashMembers){
        String key=book?BOOKS:LISTS;
        Set<String> groups=new LinkedHashSet<>(db.getStringSet(key,Collections.emptySet()));
        if(DEFAULT.equals(old)||old!=null&&!groups.remove(old))return false;
        if(replacement!=null&&(replacement.trim().isEmpty()||replacement.length()>64||replacement.startsWith("@")
                ||replacement.equals(listLabel(DEFAULT))||replacement.matches(".*\\p{Cntrl}.*")||groups.size()>=512||!groups.add(replacement)))return false;
        SharedPreferences.Editor out=db.edit().putStringSet(key,groups);
        if(old!=null)for(Item m:all()){
            if(book&&old.equals(m.book)){
                m.book=replacement==null?"":replacement;
                if(trashMembers)m.trash=true;
            }else if(!book&&m.lists.remove(old)){
                if(replacement!=null)m.lists.add(replacement);
            }else continue;
            m.write(out);
        }
        out.apply();return true;
    }
    void edit(Item m,String raw,int grade){
        SharedPreferences.Editor e=db.edit().putString("name:"+m.id,raw).putInt("grade:"+m.id,grade);
        m.write(e);e.apply();
    }
    private static void copyFile(File src,File dst,List<File> created)throws IOException{
        try(java.io.InputStream in=Files.newInputStream(src.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS);
            java.io.OutputStream out=Files.newOutputStream(dst.toPath(),java.nio.file.StandardOpenOption.CREATE_NEW)){
            created.add(dst);byte[] buffer=new byte[16384];
            for(int n;(n=in.read(buffer))!=-1;)out.write(buffer,0,n);
        }
    }
    // Worker only. Copy the committed score (including ink and source anchors),
    // not an unfinished editing session. Publish the library entry last.
    String copy(String id,String title)throws IOException{
        String target=UUID.randomUUID().toString();
        SharedPreferences scores=context.getSharedPreferences("violin_score_v1",0);
        String raw=scores.getString(id,null);
        if(raw==null||!id.matches("[a-zA-Z0-9_-]{1,128}"))throw new IOException();
        File root=context.getFilesDir();int count=db.getInt("photos:"+id,new File(root,id+".jpg").isFile()?1:0);
        if(count<0||count>8192)throw new IOException();
        ArrayList<File> created=new ArrayList<>();boolean complete=false;
        try{
            SharedPreferences.Editor out=db.edit().putString("name:"+target,title).putInt("grade:"+target,db.getInt("grade:"+id,0)).putInt("photos:"+target,count);
            out.putString("catalog:"+target,db.getString("catalog:"+id,"{}"));
            File original=new File(root,id+".original");
            if(Files.exists(original.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)){
                if(!Files.isRegularFile(original.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)||original.length()<1||original.length()>8*1024*1024)throw new IOException();
                copyFile(original,new File(root,target+".original"),created);
            }
            for(int i=0;i<count;i++){
                String suffix=(i==0?"":"-"+i)+".jpg";
                copyFile(new File(root,id+suffix),new File(root,target+suffix),created);
                for(String prefix:new String[]{"pageStart:","pageSize:"})if(db.contains(prefix+id+":"+i))
                    out.putInt(prefix+target+":"+i,db.getInt(prefix+id+":"+i,-1));
            }
            if(!scores.edit().putString(target,raw).commit()||!out.commit())throw new IOException();
            complete=true;return target;
        }finally{
            if(!complete){
                SharedPreferences.Editor undo=db.edit();
                for(String prefix:new String[]{"name:","grade:","photos:","catalog:"})undo.remove(prefix+target);
                for(int i=0;i<count;i++)undo.remove("pageStart:"+target+":"+i).remove("pageSize:"+target+":"+i);
                undo.commit();scores.edit().remove(target).commit();for(File f:created)f.delete();
            }
        }
    }
}
