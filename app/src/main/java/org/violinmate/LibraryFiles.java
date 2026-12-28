package org.violinmate;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.MediaStore;
import java.util.concurrent.Executor;
import android.widget.*;
import java.io.*;
import java.util.*;

/** System document picker and camera. User documents are never overwritten without the picker. */
final class LibraryFiles {
    private static final int CAMERA=101, IMAGE=102, XML=103, WRITE_XML=104, WRITE_PDF=105,
            MORE_CAMERA=106, MORE_IMAGE=107;
    private final Main a;
    private final SharedPreferences db;
    private final ScoreView score;
    private int page;
    private boolean busy;

    private final Executor io;
    LibraryFiles(Main a,SharedPreferences db,ScoreView score) {
        this(a,db,score,r->new Thread(r,"ViolinMate-files").start());
    }
    LibraryFiles(Main a,SharedPreferences db,ScoreView score,Executor io) {
        this.a=a;this.db=db;this.score=score;this.io=io;
    }
    int count(){return db.getInt("photos:"+a.id,photo(a.id,0).isFile()?1:0);}
    private File photo(String key,int i){return new File(a.getFilesDir(),key+(i==0?"":"-"+i)+".jpg");}
    File source(int i){return photo(a.id,i);}
    int firstNote(int i){return db.getInt("pageStart:"+a.id+":"+i,i==0?0:-1);}
    int noteCount(int i){return db.getInt("pageSize:"+a.id+":"+i,-1);}
    void show(int index,boolean visible){
        int n=count();page=Math.min(Math.max(0,index),n-1);
        a.original.setImageDrawable(null);
        if(n>0 && visible){
            BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=2;
            a.original.setImageBitmap(BitmapFactory.decodeFile(photo(a.id,page).getPath(),o));
        }
        a.original.setVisibility(a.original.getDrawable()==null?android.view.View.GONE:android.view.View.VISIBLE);
        if(n>0 && visible)a.hint("原图 "+(page+1)+" / "+n+"  ·  点图放大，长按换页");
    }
    void pages(){
        if(count()==0){a.hint("暂无原图，可用「续页」添加");return;}
        String[] names=new String[count()+1];names[0]="隐藏对照图";
        for(int i=1;i<names.length;i++)names[i]="原图  ·  第 "+i+" 页";
        new AlertDialog.Builder(a).setTitle("原图对照").setItems(names,(d,i)->show(i-1,i!=0)).show();
    }
    void zoom(){
        if(page<0)return;
        ImageView im=new ImageView(a);
        im.setImageBitmap(BitmapFactory.decodeFile(photo(a.id,page).getPath()));
        HorizontalScrollView h=new HorizontalScrollView(a);ScrollView s=new ScrollView(a);
        s.addView(im);h.addView(s);
        new AlertDialog.Builder(a).setTitle("原图 "+(page+1)+" / "+count()).setView(h)
                .setNeutralButton("换页",(d,i)->pages()).setPositiveButton("返回",null).show();
    }
    void importPhoto(){pick(IMAGE);}
    void choose(){
        a.stop();
        new AlertDialog.Builder(a).setTitle("乐谱文件").setItems(new String[]{"新建空谱","拍照识谱","导入照片（可多选）","追加教材页","原图对照 / 换页","导入 MusicXML / MXL","导出 MusicXML","导出 PDF（含批注）","重命名 / 考级级别"},(d,i)->{
            switch(i){
                case 0: info(true,null,null);break;
                case 1: camera(false);break;
                case 2: pick(IMAGE);break;
                case 3: more();break;
                case 4: pages();break;
                case 5: pick(XML);break;
                case 6: export(false);break;
                case 7: export(true);break;
                case 8: info(false,null,null);break;
            }
        }).show();
    }
    void more(){
        a.stop();
        new AlertDialog.Builder(a).setTitle("追加到当前曲目末尾").setItems(new String[]{"拍下一页","从相册选择（可多选）"},(d,i)->{
            if(i==0)camera(true);else pick(MORE_IMAGE);
        }).show();
    }
    private void start(Intent intent,int code){
        if(busy){a.hint("请等待当前任务结束");return;}
        a.stop();
        try{a.startActivityForResult(intent,code);}
        catch(ActivityNotFoundException | SecurityException e){a.hint("无法打开系统相机或文件选择器");}
    }
    void camera(boolean more){
        Intent intent=new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT,Capture.PHOTO);
        intent.setClipData(ClipData.newRawUri("photo",Capture.PHOTO));
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION);
        start(intent,more?MORE_CAMERA:CAMERA);
    }
    private void pick(int code){
        boolean xml=code==XML;
        start(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(xml?"*/*":"image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,!xml),code);
    }
    private void export(boolean pdf){
        String title=a.rawTitle().replaceAll("[\\p{Cntrl}/:*?\"<>|\\\\]","_");
        if(title.length()>60)title=title.substring(0,60);
        start(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(pdf?"application/pdf":"application/vnd.recordare.musicxml+xml")
                .putExtra(Intent.EXTRA_TITLE,title+(pdf?".pdf":".musicxml")),pdf?WRITE_PDF:WRITE_XML);
    }
    private interface Work { Runnable run() throws Exception; }
    private void background(String message,Work work){
        busy=true;
        AlertDialog waiting=new AlertDialog.Builder(a).setMessage(message).setCancelable(false).show();
        io.execute(()->{
            Runnable result;
            try {result=work.run();}
            catch(Exception e){
                String detail=e.getMessage();
                result=()->a.message("操作失败",detail==null?"请检查文件和存储空间":detail.substring(0,Math.min(detail.length(),240)));
            }
            Runnable finish=result;
            a.runOnUiThread(()->{
                busy=false;
                if(!a.isFinishing()&&!a.isDestroyed()){waiting.dismiss();finish.run();}
            });
        });
    }
    void result(int code,Intent data){
        if(code<CAMERA||code>MORE_IMAGE)return;
        boolean camera=code==CAMERA||code==MORE_CAMERA;
        Uri file=camera?Capture.PHOTO:data==null?null:data.getData();
        if(code==WRITE_XML||code==WRITE_PDF){
            if(file==null)return;
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try{
                if(code==WRITE_XML)MusicXml.write(out,a.rawTitle(),score.fullNotes(),score.beats(),score.unit(),score.fifths());
                else score.pdf(out,a.rawTitle());
            }catch(Exception e){a.message("导出失败",String.valueOf(e.getMessage()));return;}
            background("正在保存…",()->{
                try(OutputStream dest=a.getContentResolver().openOutputStream(file,"wt")){
                    if(dest==null)throw new IOException("无法写入所选位置");out.writeTo(dest);
                }
                return ()->a.hint("已导出 "+(code==WRITE_XML?"MusicXML":"PDF"));
            });return;
        }
        if(code==XML){
            if(file==null)return;
            background("读取 MusicXML…",()->{
                try(InputStream in=a.getContentResolver().openInputStream(file)){
                    if(in==null)throw new IOException("无法读取乐谱");
                    MusicXml.Song song=MusicXml.read(in);
                    return ()->info(true,null,song);
                }
            });return;
        }
        ArrayList<Uri> uris=new ArrayList<>();
        if(!camera&&data!=null&&data.getClipData()!=null){
            ClipData clip=data.getClipData();
            for(int i=0;i<clip.getItemCount();i++)uris.add(clip.getItemAt(i).getUri());
        }else if(file!=null)uris.add(file);
        if(uris.isEmpty())return;
        if(uris.size()>12){a.message("照片过多","一次最多处理 12 页，可分批续页。");return;}
        boolean append=code==MORE_IMAGE||code==MORE_CAMERA;
        int left=4096-(append?score.size():0);
        background("本机识谱 · "+uris.size()+" 页，按选择器返回顺序处理…",()->{
            Pages pages=new Pages();
            for(Uri uri:uris){
                Bitmap bitmap=Photo.read(a.getContentResolver(),uri);
                try{
                    int[] notes=Scan.recognize(bitmap);pages.lengths.add(notes.length);
                    if(notes.length==0)pages.empty++;
                    if(pages.pitches.size()+notes.length>left)throw new IOException("单曲上限 4096 音，请分段导入");
                    for(int n:notes)pages.pitches.add(n);
                    File tmp=File.createTempFile("page-",".jpg",a.getCacheDir());pages.files.add(tmp);
                    try(FileOutputStream out=new FileOutputStream(tmp)){
                        if(!bitmap.compress(Bitmap.CompressFormat.JPEG,90,out))throw new IOException("无法保存照片");
                    }
                }finally{bitmap.recycle();}
            }
            return ()->{
                if(!append)info(true,pages,null);
                else new AlertDialog.Builder(a).setTitle("追加到「"+a.rawTitle()+"」").setMessage(pages.report())
                        .setNegativeButton("取消",null).setNeutralButton("只加原图",(d,i)->savePages(a.id,pages,true,false))
                        .setPositiveButton("追加",(d,i)->savePages(a.id,pages,true,true)).show();
            };
        });
    }
    private static final class Pages {
        final List<File> files=new ArrayList<>();
        final List<Integer> pitches=new ArrayList<>(), lengths=new ArrayList<>();
        int empty;
        String report(){return files.size()+" 页 · "+pitches.size()+" 个候选音，默认四分音符，请核对节奏及变音。"+(empty==0?"":"\n有 "+empty+" 页未识别出音符，保留图片。");}
    }
    private boolean savePages(String key,Pages pages,boolean append,boolean useNotes){
        int first=append?count():0;
        int[] notes=new int[useNotes?pages.pitches.size():0];
        for(int i=0;i<notes.length;i++)notes[i]=pages.pitches.get(i);
        for(int i=0;i<pages.files.size();i++){
            if(!pages.files.get(i).renameTo(photo(key,first+i))){a.message("保存失败","请检查可用存储空间后重试");return false;}
        }
        SharedPreferences.Editor metadata=db.edit().putInt("photos:"+key,first+pages.files.size());
        int offset=append?score.size():0;
        for(int i=0;i<pages.files.size();i++){
            int length=useNotes?pages.lengths.get(i):0;
            metadata.putInt("pageStart:"+key+":"+(first+i),length>0?offset:-1);
            metadata.putInt("pageSize:"+key+":"+(first+i),length);
            offset+=length;
        }
        metadata.apply();
        if(append){
            a.resetSelection();
            if(notes.length>0){int base=score.size();score.append(notes);score.anchorPhotos(base,first,pages.lengths);}
            a.reviewPhoto(first);
        }else{score.load(key,notes);if(notes.length>0)score.anchorPhotos(0,0,pages.lengths);}
        return true;
    }
    private void info(boolean fresh,Pages pages,MusicXml.Song song){
        a.stop();String key=fresh?UUID.randomUUID().toString():a.id;
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);
        EditText field=new EditText(a);field.setSingleLine();field.setHint("曲目名称");
        field.setText(!fresh?a.rawTitle():song!=null?song.title:"练习曲 "+(db.getInt("serial",0)+1));form.addView(field);
        int grade=db.getInt("grade:"+key,0);
        Spinner grades=a.spinner(form,"教材级别",new String[]{"不指定级别","3 级","4 级","5 级","6 级","7 级","8 级","9 级","10 级"},grade==0?0:grade-2);
        if(pages!=null)form.addView(a.text(pages.report(),15));
        if(song!=null)form.addView(a.text(song.notes.length+" 个音符 / 休止 · "+song.beats+"/"+song.unit+"\n"+song.warning,15));
        new AlertDialog.Builder(a).setTitle(fresh?"存入曲库":"编辑曲目信息").setView(a.scroll(form)).setNegativeButton("取消",null).setPositiveButton("保存",(d,w)->{
            String name=field.getText().toString().trim();int pos=grades.getSelectedItemPosition();
            if(pages!=null&&!savePages(key,pages,false,true))return;
            if(song!=null){score.load(key,null);score.replace(song.notes,song.beats,song.unit,song.fifths);}
            db.edit().putString("name:"+key,name.isEmpty()?"未命名":name).putInt("grade:"+key,pos==0?0:pos+2)
                    .putInt("serial",db.getInt("serial",0)+(fresh?1:0)).apply();
            if(fresh)a.open(key);else a.refresh();
            if(pages!=null)a.reviewPhoto(0);
        }).show();
    }
}
