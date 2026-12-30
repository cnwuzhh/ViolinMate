package org.violinmate;

import static org.violinmate.Lang.tr;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import java.util.concurrent.Executor;
import android.widget.*;
import java.io.*;
import java.util.*;

/** MusicXML exchange and optional reference images. User documents are never overwritten without the picker. */
final class LibraryFiles {
    private static final int XML=103, WRITE_XML=104, WRITE_PDF=105, MORE_IMAGE=107,
            WRITE_MXL=108, WRITE_ORIGINAL=109;
    private static final int MAX_INPUT=8*1024*1024;
    private final Main a;
    private final SharedPreferences db;
    private final ScoreView score;
    private int page;
    private boolean busy;
    // Only retained across the external document picker, never persisted as library data.
    private String pendingBook="";
    void saveImport(Bundle state){state.putString("pendingBook",pendingBook);}
    void restoreImport(Bundle state){if(state!=null)pendingBook=state.getString("pendingBook","");}
    void cancelImport(){pendingBook="";}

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
        if(n>0 && visible){
            String description=tr("原图 ", "Source ")+(page+1)+" / "+n
                    +tr("  ·  点图放大，长按换页", " · Tap to zoom, hold to switch pages");
            a.original.setContentDescription(description);
            a.hint(description);
        }
    }
    void pages(){
        if(count()==0){a.hint(tr("暂无原图，可用「关联教材原图」添加", "No images yet. Choose Attach reference images."));return;}
        String[] names=new String[count()+1];names[0]=tr("隐藏对照图", "Hide source image");
        for(int i=1;i<names.length;i++)names[i]=tr("原图  ·  第 "+i+" 页", "Source · Page "+i);
        new AlertDialog.Builder(a).setTitle(tr("原图对照", "Source images")).setItems(names,(d,i)->show(i-1,i!=0)).show();
    }
    void zoom(){
        if(page<0)return;
        ImageView im=new ImageView(a);
        im.setContentDescription(tr("乐谱原图，第 "+(page+1)+" 页", "Source image, page "+(page+1)));
        im.setImageBitmap(BitmapFactory.decodeFile(photo(a.id,page).getPath()));
        HorizontalScrollView h=new HorizontalScrollView(a);ScrollView s=new ScrollView(a);
        s.addView(im);h.addView(s);
        new AlertDialog.Builder(a).setTitle(tr("原图 ", "Source ")+(page+1)+" / "+count()).setView(h)
                .setNeutralButton(tr("换页", "Switch page"),(d,i)->pages()).setPositiveButton(tr("返回", "Back"),null).show();
    }
    private File original(String id){return new File(a.getFilesDir(),id+".original");}
    private String importLabel(){return tr("导入 MusicXML / MXL","Import MusicXML / MXL");}
    void newScore(String book){
        cancelImport();
        new AlertDialog.Builder(a).setTitle(tr("新建 / 导入","New / Import"))
            .setItems(new String[]{importLabel(),tr("新建空谱","New score")},(d,i)->{
                if(i==0){pendingBook=book==null?"":book;pick(XML);}
                else info(true,null,book);
            }).show();
    }
    void choose(){
        a.stop();cancelImport();
        ArrayList<String> menu=new ArrayList<>(Arrays.asList(importLabel(),tr("新建空谱","New score"),
                tr("导出当前谱 · MusicXML","Export current MusicXML"),tr("导出当前谱 · MXL（压缩）","Export current MXL (compressed)"),
                tr("导出 PDF（含批注）","Export PDF with annotations"),tr("关联教材原图（可多选）","Attach reference images"),
                tr("原图对照 / 换页","View or switch source pages"),tr("重命名 / 考级级别","Rename or set grade")));
        if(original(a.id).isFile()){
            menu.add(tr("原样导出源文件","Export unchanged original"));
            menu.add(tr("从原文件重新导入为新曲","Reimport original as a new score"));
        }
        new AlertDialog.Builder(a).setTitle(tr("乐谱文件","Score files")).setItems(menu.toArray(new String[0]),(d,i)->{
            switch(i){
                case 0:pick(XML);break;
                case 1:info(true,null,"");break;
                case 2:export(WRITE_XML);break;
                case 3:export(WRITE_MXL);break;
                case 4:export(WRITE_PDF);break;
                case 5:more();break;
                case 6:pages();break;
                case 7:info(false,null,"");break;
                case 8:export(WRITE_ORIGINAL);break;
                case 9:readXml(null,original(a.id),new CatalogStore.Item(db,a.id).book);break;
            }
        }).show();
    }
    void more(){a.stop();cancelImport();pick(MORE_IMAGE);}
    private void start(Intent intent,int code){
        if(busy){a.hint(tr("请等待当前任务结束", "Wait for the current task to finish."));return;}
        a.stop();
        try{a.startActivityForResult(intent,code);}
        catch(ActivityNotFoundException | SecurityException e){cancelImport();a.hint(tr("无法打开系统文件选择器", "Cannot open the file picker."));}
    }
    private void pick(int code){
        boolean xml=code==XML;
        start(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(xml?"*/*":"image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,!xml),code);
    }
    private void export(int code){
        String title=a.rawTitle().replaceAll("[\\p{Cntrl}/:*?<>|]","_").replace((char)92,'_').replace((char)34,'_');
        if(title.length()>60)title=title.substring(0,60);
        boolean raw=code==WRITE_ORIGINAL,mxl=code==WRITE_MXL;
        if(raw)try(InputStream in=new FileInputStream(original(a.id))){mxl=in.read()=='P'&&in.read()=='K';}
        catch(IOException e){a.message(tr("原文件不可用","Original unavailable"),errorDetail(e));return;}
        String ext=code==WRITE_PDF?".pdf":mxl?".mxl":".musicxml";
        String mime=code==WRITE_PDF?"application/pdf":mxl?"application/vnd.recordare.musicxml":"application/vnd.recordare.musicxml+xml";
        start(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime)
                .putExtra(Intent.EXTRA_TITLE,title+(raw?"-original":"")+ext),code);
    }
    private static String errorDetail(Exception e){
        String detail=e.getMessage();
        if(detail==null||detail.trim().isEmpty())return tr("请检查文件和存储空间", "Check the file and available storage.");
        return detail.substring(0,Math.min(detail.length(),240));
    }
    private interface Work { Runnable run() throws Exception; }
    private void background(String message,Work work){background(message,work,()->{});}
    private void background(String message,Work work,Runnable discard){
        busy=true;
        AlertDialog waiting=new AlertDialog.Builder(a).setMessage(message).setCancelable(false).show();
        io.execute(()->{
            Runnable result;
            try {result=work.run();}
            catch(Exception e){
                discard.run();
                result=()->a.message(tr("操作失败", "Operation failed"),errorDetail(e));
            }
            Runnable finish=result;
            a.runOnUiThread(()->{
                busy=false;
                if(!a.isFinishing()&&!a.isDestroyed()){waiting.dismiss();finish.run();}
                else discard.run();
            });
        });
    }
    void result(int code,Intent data){
        String book=pendingBook;cancelImport();
        Uri file=data==null?null:data.getData();
        if(code==XML){if(file!=null)readXml(file,null,book);return;}
        if(code==MORE_IMAGE){if(data!=null&&a.id!=null)attach(data);return;}
        if(file==null||a.id==null||!(code==WRITE_XML||code==WRITE_MXL||code==WRITE_PDF||code==WRITE_ORIGINAL))return;
        String id=a.id,title=a.rawTitle();
        // Snapshot the editor on the UI thread. Serialize, compress and write off it.
        String snapshot=code==WRITE_XML||code==WRITE_MXL?score.snapshot():null;
        CatalogStore.Item item=new CatalogStore.Item(db,id);
        ByteArrayOutputStream pdf=new ByteArrayOutputStream();
        if(code==WRITE_PDF)try{score.pdf(pdf,a.displayTitle());}
        catch(Exception e){a.message(tr("导出失败","Export failed"),errorDetail(e));return;}
        background(tr("正在保存…","Saving…"),()->{
            byte[] bytes;
            if(code==WRITE_ORIGINAL){try(InputStream in=new FileInputStream(original(id))){bytes=readSource(in);}}
            else if(code==WRITE_PDF)bytes=pdf.toByteArray();
            else{
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                ScoreData music=ScoreData.decode(snapshot);music.prepare();
                music.writeXml(out,title,item.composer,item.op,item.tempo,code==WRITE_MXL);
                bytes=out.toByteArray();
            }
            try(OutputStream dest=a.getContentResolver().openOutputStream(file,"wt")){
                if(dest==null)throw new IOException(tr("无法写入所选位置","Cannot write to the selected location."));dest.write(bytes);
            }
            return ()->a.hint(tr("已导出 ","Exported ")+(code==WRITE_ORIGINAL?tr("原文件","original"):code==WRITE_PDF?"PDF":code==WRITE_MXL?"MXL":"MusicXML"));
        });
    }
    private static byte[] readSource(InputStream in)throws IOException{
        if(in==null)throw new IOException(tr("无法打开原文件","Cannot open source file."));
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] block=new byte[16384];
        for(int n;(n=in.read(block))!=-1;){
            if(n>MAX_INPUT-bytes.size())throw new IOException(tr("乐谱文件不能超过 8 MiB","Score file exceeds 8 MiB."));
            bytes.write(block,0,n);
        }
        return bytes.toByteArray();
    }
    private static final class Import {
        MusicXml.Song song;File staged;
        void discard(){if(staged!=null&&staged.isFile())staged.delete();}
    }
    private void readXml(Uri file,File source,String book){
        Import incoming=new Import();
        background(tr("读取 MusicXML / MXL…","Reading MusicXML / MXL…"),()->{
            byte[] bytes;
            try(InputStream in=source!=null?new FileInputStream(source):a.getContentResolver().openInputStream(file)){
                bytes=readSource(in);
            }
            incoming.song=MusicXml.readBytesScore(bytes);
            incoming.staged=File.createTempFile("import-",".tmp",a.getCacheDir());
            try(OutputStream out=new FileOutputStream(incoming.staged)){out.write(bytes);}
            return ()->info(true,incoming,book);
        },incoming::discard);
    }
    private void attach(Intent data){
        ArrayList<Uri> uris=new ArrayList<>();ClipData clip=data.getClipData();
        if(clip!=null){for(int i=0;i<clip.getItemCount();i++){
            Uri u=clip.getItemAt(i).getUri();if(u!=null)uris.add(u);
        }}else if(data.getData()!=null)uris.add(data.getData());
        if(uris.isEmpty())return;
        if(uris.size()>12){a.message(tr("图片过多","Too many images"),tr("每次最多关联 12 张原图。","Attach up to 12 images at a time."));return;}
        String id=a.id;ArrayList<File> staged=new ArrayList<>();
        Runnable discard=()->{for(File tmp:staged)if(tmp.isFile())tmp.delete();};
        background(tr("读取参考图…","Reading reference images…"),()->{
            for(Uri uri:uris){
                Bitmap bitmap=Photo.read(a.getContentResolver(),uri);
                try{
                    File tmp=File.createTempFile("reference-",".jpg",a.getCacheDir());staged.add(tmp);
                    try(OutputStream out=new FileOutputStream(tmp)){
                        if(!bitmap.compress(Bitmap.CompressFormat.JPEG,90,out))throw new IOException(tr("无法保存图片","Cannot save image."));
                    }
                }finally{bitmap.recycle();}
            }
            return ()->new AlertDialog.Builder(a).setTitle(tr("关联教材原图","Attach reference images"))
                .setMessage(tr("为「"+a.displayTitle()+"」添加 "+staged.size()+" 张参考图。仅用于手动对照，不会生成或改写音符。",
                        "Attach "+staged.size()+" image(s) to “"+a.displayTitle()+"” for visual comparison only. Notes will not change."))
                .setNegativeButton(tr("取消","Cancel"),null).setPositiveButton(tr("关联","Attach"),(d,i)->{
                    if(!id.equals(a.id))return;
                    int first=count();SharedPreferences.Editor edit=db.edit();
                    for(int j=0;j<staged.size();j++){
                        File target=photo(id,first+j);
                        if(target.exists()||!staged.get(j).renameTo(target)){
                            for(int k=0;k<j;k++)photo(id,first+k).delete();
                            a.hint(tr("未能关联原图","Could not attach images"));return;
                        }
                        edit.putInt("pageStart:"+id+":"+(first+j),-1).putInt("pageSize:"+id+":"+(first+j),0);
                    }
                    CatalogStore.Item item=new CatalogStore.Item(db,id);item.write(edit);
                    edit.putInt("photos:"+id,first+staged.size()).apply();a.reviewPhoto(first);
                }).setOnDismissListener(d->discard.run()).show();
        },discard);
    }
    private static String clean(String input,int limit){
        String text=input==null?"":input.replaceAll("\\p{Cc}"," ").trim();
        if(text.length()<=limit)return text;
        return text.substring(0,Character.isHighSurrogate(text.charAt(limit-1))?limit-1:limit);
    }
    private EditText field(LinearLayout form,String label,String value,String tag,int limit){
        EditText field=new EditText(a);field.setSingleLine();field.setHint(label);field.setContentDescription(label);field.setTag(tag);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});field.setText(clean(value,limit));form.addView(field);return field;
    }
    private void previewPart(Import incoming,LinearLayout preview){
        preview.removeAllViews();MusicXml.Song song=incoming.song;
        if(song.partNames.length>1){
            Button parts=new Button(a);parts.setTag("importPart");parts.setAllCaps(false);
            parts.setBackground(a.box(0xffe3f4ef));parts.setTextColor(0xff00695f);parts.setMinimumHeight(a.dp(46));
            parts.setText(tr("切换分谱 · ","Choose part · ")+(song.partIndex+1)+". "+song.partNames[song.partIndex]+"  ▾");
            parts.setOnClickListener(v->{
                String[] labels=new String[song.partNames.length];
                for(int i=0;i<labels.length;i++)labels[i]=(i+1)+". "+song.partNames[i];
                new AlertDialog.Builder(a).setTitle(tr("选择要练习的分谱","Select a part to practice"))
                    .setSingleChoiceItems(labels,song.partIndex,(d,i)->{
                        d.dismiss();if(i==song.partIndex)return;
                        background(tr("读取分谱…","Reading part…"),()->{
                            MusicXml.Song selected;
                            try(InputStream in=new FileInputStream(incoming.staged)){selected=MusicXml.readBytesScore(readSource(in),i);}
                            return ()->{incoming.song=selected;previewPart(incoming,preview);};
                        });
                    }).setNegativeButton(tr("取消","Cancel"),null).show();
            });
            preview.addView(parts,-1,-2);
        }
        String keyName=song.fifths==0?tr("无升降","No sharps/flats"):Math.abs(song.fifths)+(song.fifths>0?"♯":"♭");
        String details=song.notes.length+tr(" 个音符 / 休止 · "," notes / rests · ")+song.beats+"/"+song.unit+" · "+keyName;
        if(!song.movement.isEmpty()&&!song.movement.equals(song.title))details+="\n"+song.movement;
        if(!song.tempoText.isEmpty()&&!song.movement.contains(song.tempoText))details+="\n"+song.tempoText;
        if(song.tempo>0)details+=((song.movement.isEmpty()&&song.tempoText.isEmpty())?"\n":" · ")+tr("四分音符 = ","Quarter note = ")+song.tempo;
        TextView summary=a.text(details,15);summary.setTag("importSummary");preview.addView(summary);
        ScoreData part=new ScoreData();part.meter(song.beats,song.unit,song.fifths);
        for(int i=0;i<Math.min(24,song.notes.length);i++){
            ScoreData.Note note=new ScoreData.Note(song.notes[i]);note.boundary=song.boundaries[i];note.join=song.joins[i];note.tie=song.ties[i];part.notes.add(note);
        }
        part.prepare();
        View music=new View(a){
            final ScorePage page=new ScorePage();float scale=1;
            @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
                if(w<=0||h<=0)return;
                page.layout(part,460,26);scale=Math.min(w/300f,h/page.row);
                page.layout(part,w/scale,26);
            }
            @Override protected void onDraw(Canvas c){
                if(page.rows()==0)return;
                c.save();c.scale(scale,scale);page.draw(c,0,1,-1,-1,-1,null);c.restore();
            }
        };
        music.setBackgroundColor(0xffffffff);music.setContentDescription(tr("分谱开头预览","Beginning of the selected part"));
        preview.addView(music,-1,a.dp(124));
        String message=song.warning;
        if(song.composer.length()>256||song.opus.length()>256)message+=tr("\n曲库中的作曲家和作品编号最多保留 256 字符。","\nComposer and work number are limited to 256 characters in this library.");
        if(!message.isEmpty()){
            TextView warning=a.text(message.trim(),14);warning.setTag("importWarning");warning.setTextColor(0xff9e4919);preview.addView(warning);
        }
        preview.addView(a.text(tr("练习谱仅取所选分谱的首声部。原文件另存，可随时原样导出。",
                    "Practice uses the first voice of the selected part. The original file is kept for unchanged export."),14));
    }
    private void info(boolean fresh,Import incoming,String targetBook){
        a.stop();String key=fresh?UUID.randomUUID().toString():a.id;
        MusicXml.Song song=incoming==null?null:incoming.song;
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(a.dp(12),0,a.dp(12),0);
        String initial=!fresh?a.displayTitle():song!=null&&!song.title.isEmpty()?song.title:tr("练习曲 ","Etude ")+(db.getInt("serial",0)+1);
        EditText title=field(form,tr("曲目名称","Title"),initial,"importTitle",512);
        form.setFocusableInTouchMode(true);form.requestFocus();
        if(incoming!=null){
            LinearLayout preview=new LinearLayout(a);preview.setOrientation(LinearLayout.VERTICAL);form.addView(preview);
            previewPart(incoming,preview);
        }
        if(song!=null)form.addView(a.text(tr("作曲家 · 作品编号","Composer · Work number"),13));
        EditText composer=song==null?null:field(form,tr("作曲家","Composer"),song.composer,"importComposer",256);
        EditText opus=song==null?null:field(form,tr("作品编号","Work number"),song.opus,"importOpus",256);
        int grade=db.getInt("grade:"+key,0);
        String[] levels=new String[9];levels[0]=tr("不指定级别","Unspecified");
        for(int i=1;i<levels.length;i++)levels[i]=tr((i+2)+" 级","Grade "+(i+2));
        Spinner grades=a.spinner(form,tr("教材级别","Grade"),levels,grade<3?0:grade-2);
        List<String> books=new ArrayList<>();books.add("");books.addAll(CatalogStore.books(a));
        String[] labels=books.toArray(new String[0]);labels[0]=tr("未归类","Unfiled");
        Spinner book=fresh?a.spinner(form,tr("所属教材","Book"),labels,Math.max(0,books.indexOf(targetBook))):null;
        if(book!=null)book.setTag("importBook");
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(fresh?tr("存入曲库","Add to library"):tr("编辑曲目信息","Edit score details"))
                .setView(a.scroll(form)).setNegativeButton(tr("取消","Cancel"),null)
                .setPositiveButton(tr("保存","Save"),(d,w)->{
                    String name=clean(title.getText().toString(),512);int pos=grades.getSelectedItemPosition();
                    if(!fresh&&name.equals(initial))name=a.rawTitle();
                    if(fresh)a.saveProgress();
                    SharedPreferences.Editor edit=db.edit();
                    if(fresh){
                        CatalogStore.Item item=new CatalogStore.Item(db,key);item.src=song==null?3:2;
                        item.book=books.get(book.getSelectedItemPosition());
                        if(song!=null){
                            File dest=original(key);
                            if(dest.exists()||!incoming.staged.renameTo(dest)){
                                a.message(tr("导入失败","Import failed"),tr("无法保留原文件，请检查设备存储。","Cannot store the original. Check available space."));return;
                            }
                            item.composer=clean(composer.getText().toString(),256);item.op=clean(opus.getText().toString(),256);
                            MusicXml.Song chosen=incoming.song;
                            long tempo=Math.round(chosen.tempo*(chosen.unit/4.0));
                            if(tempo>=30&&tempo<=240)item.tempo=(int)tempo;
                            score.load(key,null);score.replace(chosen);
                        }
                        item.write(edit);edit.putInt("serial",db.getInt("serial",0)+1);
                    }
                    edit.putString("name:"+key,name.isEmpty()?tr("未命名","Untitled"):name).putInt("grade:"+key,pos==0?0:pos+2).apply();
                    if(fresh)a.open(key);else a.refresh();
                }).create();
        if(incoming!=null)dialog.setOnDismissListener(d->incoming.discard());dialog.show();
    }
}
