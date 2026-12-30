package org.violinmate;

import static org.violinmate.Lang.tr;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.net.Uri;
import android.os.Bundle;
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
    // Only retained across the external camera/document picker, never persisted as library data.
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
        if(count()==0){a.hint(tr("暂无原图，可用「续页」添加", "No source images. Use Append pages to add one."));return;}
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
    void importPhoto(){pick(IMAGE);}
    void newScore(String book){
        cancelImport();
        new AlertDialog.Builder(a).setTitle(tr("新建 / 导入","New / Import"))
            .setItems(new String[]{tr("新建空谱","New score"),tr("拍照识谱","Scan with camera"),
                    tr("导入照片（可多选）","Import photos"),tr("导入 MusicXML / MXL","Import MusicXML / MXL")},(d,i)->{
                pendingBook=book==null?"":book;
                if(i==0)info(true,null,null);
                else if(i==1)camera(false);
                else pick(i==2?IMAGE:XML);
            }).show();
    }
    void choose(){
        a.stop();cancelImport();
        new AlertDialog.Builder(a).setTitle(tr("乐谱文件", "Score files")).setItems(new String[]{
                tr("新建空谱", "New score"),tr("拍照识谱", "Scan with camera"),
                tr("导入照片（可多选）", "Import photos"),tr("追加教材页", "Append pages"),
                tr("原图对照 / 换页", "View or switch source pages"),
                tr("导入 MusicXML / MXL", "Import MusicXML / MXL"),tr("导出 MusicXML", "Export MusicXML"),
                tr("导出 PDF（含批注）", "Export PDF with annotations"),tr("重命名 / 考级级别", "Rename or set grade")},(d,i)->{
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
        new AlertDialog.Builder(a).setTitle(tr("追加到当前曲目末尾", "Append to this score")).setItems(new String[]{tr("拍下一页", "Photograph next page"),tr("从相册选择（可多选）", "Choose photos")},(d,i)->{
            if(i==0)camera(true);else pick(MORE_IMAGE);
        }).show();
    }
    private void start(Intent intent,int code){
        if(busy){a.hint(tr("请等待当前任务结束", "Wait for the current task to finish."));return;}
        a.stop();
        try{a.startActivityForResult(intent,code);}
        catch(ActivityNotFoundException | SecurityException e){cancelImport();a.hint(tr("无法打开系统相机或文件选择器", "Cannot open the camera or file picker."));}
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
        if(code<CAMERA||code>MORE_IMAGE)return;
        String targetBook=pendingBook;cancelImport();
        boolean camera=code==CAMERA||code==MORE_CAMERA;
        Uri file=camera?Capture.PHOTO:data==null?null:data.getData();
        if(code==WRITE_XML||code==WRITE_PDF){
            if(file==null)return;
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try{
                if(code==WRITE_XML)MusicXml.write(out,a.rawTitle(),score.fullNotes(),score.beats(),score.unit(),score.fifths());
                else score.pdf(out,a.displayTitle());
            }catch(Exception e){a.message(tr("导出失败", "Export failed"),errorDetail(e));return;}
            background(tr("正在保存…", "Saving…"),()->{
                try(OutputStream dest=a.getContentResolver().openOutputStream(file,"wt")){
                    if(dest==null)throw new IOException(tr("无法写入所选位置", "Cannot write to the selected location."));out.writeTo(dest);
                }
                return ()->a.hint(tr("已导出 ", "Exported ")+(code==WRITE_XML?"MusicXML":"PDF"));
            });return;
        }
        if(code==XML){
            if(file==null)return;
            background(tr("读取 MusicXML…", "Reading MusicXML…"),()->{
                try(InputStream in=a.getContentResolver().openInputStream(file)){
                    if(in==null)throw new IOException(tr("无法读取乐谱", "Cannot read the score."));
                    MusicXml.Song song=MusicXml.read(in);
                    return ()->info(true,null,song,targetBook);
                }
            });return;
        }
        ArrayList<Uri> uris=new ArrayList<>();
        if(!camera&&data!=null&&data.getClipData()!=null){
            ClipData clip=data.getClipData();
            for(int i=0;i<clip.getItemCount();i++)uris.add(clip.getItemAt(i).getUri());
        }else if(file!=null)uris.add(file);
        if(uris.isEmpty())return;
        if(uris.size()>12){a.message(tr("照片过多", "Too many photos"),tr("一次最多处理 12 页，可分批续页。", "Select up to 12 pages at a time. You can append more later."));return;}
        boolean append=code==MORE_IMAGE||code==MORE_CAMERA;
        Pages pages=new Pages(4096-(append?score.size():0));
        background(tr("本机识谱 · "+uris.size()+" 页，按选择器返回顺序处理…",
                "Scanning locally in the order provided by the picker · Pages: "+uris.size()+"…"),()->{
            for(Uri uri:uris){
                Bitmap bitmap=Photo.read(a.getContentResolver(),uri);
                File tmp;
                try{
                    tmp=File.createTempFile("page-",".jpg",a.getCacheDir());pages.files.add(tmp);
                    try(FileOutputStream out=new FileOutputStream(tmp)){
                        if(!bitmap.compress(Bitmap.CompressFormat.JPEG,90,out))throw new IOException(tr("无法保存照片", "Cannot save the photo."));
                    }
                }finally{bitmap.recycle();}
                // JPEG compression can change the candidate list. Scan the exact bytes
                // that will be opened again by ProofView, before making a thumbnail.
                Bitmap jpeg=ProofView.decode(tmp);
                if(jpeg==null)throw new IOException(tr("无法读取保存的照片", "Cannot read the stored image."));
                try{pages.items.add(new Sheet(jpeg));}finally{jpeg.recycle();}
            }
            return ()->{
                if(!append){info(true,pages,null,targetBook);return;}
                LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);
                pages.addControls(form);
                AlertDialog dialog=new AlertDialog.Builder(a).setTitle(tr("追加到「"+a.displayTitle()+"」", "Append to “"+a.displayTitle()+"”"))
                        .setView(a.scroll(form)).setNegativeButton(tr("取消", "Cancel"),null)
                        .setNeutralButton(tr("只加原图", "Images only"),(d,i)->savePages(a.id,pages,true,false))
                        .setPositiveButton(tr("追加", "Append"),(d,i)->savePages(a.id,pages,true,true)).show();
                pages.bind(dialog);
            };
        },pages::discard);
    }

    /** One complete image, with a contiguous interval of non-empty staff lines. */
    private static final class Sheet {
        final List<Scan.Head> heads;
        final Bitmap thumb;
        final int width,height,lines;
        final int[] starts;
        int from,to;
        Sheet(Bitmap jpeg){
            heads=Scan.locate(jpeg);width=jpeg.getWidth();height=jpeg.getHeight();
            lines=heads.isEmpty()?0:heads.get(heads.size()-1).line+1;
            starts=new int[lines+1];starts[lines]=heads.size();
            for(int i=heads.size()-1;i>=0;i--)starts[heads.get(i).line]=i;
            from=lines==0?0:ScoreData.bound(Scan.suggestedLine(heads),0,lines-1);to=lines-1;
            // A 12-page import retains only bounded previews, never full photos.
            float factor=Math.min(1f,640f/Math.max(width,height));
            thumb=Bitmap.createBitmap(Math.max(1,Math.round(width*factor)),Math.max(1,Math.round(height*factor)),Bitmap.Config.RGB_565);
            Canvas canvas=new Canvas(thumb);
            canvas.drawBitmap(jpeg,null,new android.graphics.Rect(0,0,thumb.getWidth(),thumb.getHeight()),new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        int count(){return starts[to+1]-starts[from];}
    }
    private final class Preview extends View {
        final Sheet sheet;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final RectF box=new RectF();
        Preview(Sheet sheet){super(a);this.sheet=sheet;setBackgroundColor(0xfff1f6f4);}
        @Override protected void onDraw(Canvas canvas){
            float scale=Math.min((float)getWidth()/sheet.width,(float)getHeight()/sheet.height);
            float w=sheet.width*scale,h=sheet.height*scale;
            canvas.translate((getWidth()-w)/2,(getHeight()-h)/2);
            box.set(0,0,w,h);paint.setColor(0xffffffff);canvas.drawBitmap(sheet.thumb,null,box,paint);
            float dp=getResources().getDisplayMetrics().density;
            for(int i=0;i<sheet.lines;i++){
                float top=h,bottom=0;
                for(int j=sheet.starts[i];j<sheet.starts[i+1];j++){
                    Scan.Head head=sheet.heads.get(j);
                    top=Math.min(top,(Math.min(head.bottom-4*head.gap,head.y)-head.gap)*scale);
                    bottom=Math.max(bottom,(Math.max(head.bottom,head.y)+head.gap)*scale);
                }
                top=Math.max(0,top);bottom=Math.min(h,bottom);
                boolean on=i>=sheet.from&&i<=sheet.to;
                box.set(0,top,w,bottom);paint.setStyle(Paint.Style.FILL);paint.setColor(on?0x3036bb87:0x99ffffff);canvas.drawRect(box,paint);
                if(on){
                    paint.setColor(0xff00695f);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.5f*dp);canvas.drawRect(box,paint);
                    paint.setStyle(Paint.Style.FILL);canvas.drawRect(0,top,4*dp,bottom,paint);
                }
            }
        }
    }
    private final class Pages {
        final List<File> files=new ArrayList<>();
        final List<Sheet> items=new ArrayList<>();
        final int capacity;
        LinearLayout pane;
        TextView summary;
        Button save;
        Pages(int capacity){this.capacity=capacity;}
        void discard(){for(File tmp:files)if(tmp.isFile())tmp.delete();}
        int count(){int total=0;for(Sheet s:items)total+=s.count();return total;}
        void bind(AlertDialog dialog){
            save=dialog.getButton(AlertDialog.BUTTON_POSITIVE);save.setEnabled(count()<=capacity);
            dialog.setOnDismissListener(d->discard());
        }
        void addControls(LinearLayout form){
            summary=a.text("",14);summary.setTag("scanSummary");form.addView(summary);
            pane=new LinearLayout(a);pane.setOrientation(LinearLayout.VERTICAL);form.addView(pane);
            showPage(0);
        }
        void showPage(int index){
            pane.removeAllViews();Sheet sheet=items.get(index);
            if(items.size()>1){
                LinearLayout nav=new LinearLayout(a);nav.setGravity(Gravity.CENTER_VERTICAL);
                Button prev=new Button(a),next=new Button(a);
                prev.setText(tr("上一页","Prev"));next.setText(tr("下一页","Next"));
                prev.setEnabled(index>0);next.setEnabled(index+1<items.size());
                prev.setTag("scanPrev");next.setTag("scanNext");
                prev.setOnClickListener(v->showPage(index-1));next.setOnClickListener(v->showPage(index+1));
                TextView page=a.text((index+1)+" / "+items.size(),15);page.setGravity(Gravity.CENTER);
                nav.addView(prev);nav.addView(page,new LinearLayout.LayoutParams(0,-2,1));nav.addView(next);pane.addView(nav);
            }
            Preview preview=new Preview(sheet);preview.setTag("scanPreview");
            pane.addView(preview,-1,a.dp(Math.min(300,Math.max(156,a.getResources().getConfiguration().screenHeightDp/3))));
            TextView selection=a.text("",14);pane.addView(selection);
            Runnable update=()->{
                int total=count();boolean fits=total<=capacity;
                if(save!=null)save.setEnabled(fits);
                int empty=0;for(Sheet item:items)if(item.lines==0)empty++;
                String message=tr("共选 "+total+" 个候选音符或休止符。时值为估算，请校对节奏和变音。",
                        total+" candidate notes/rests selected. Durations are estimates. Check rhythm and accidentals.");
                if(empty>0)message+=tr("\n"+empty+" 页未识别到音符，将保留原图，请手动录入。",
                        "\nPages without detected notes: "+empty+". Images kept; enter notes manually.");
                if(!fits)message+=tr("\n最多还能导入 "+capacity+" 个，请缩小范围。", "\nSelect at most "+capacity+" items to fit this score.");
                summary.setText(message);summary.setTextColor(fits?0xff203543:0xffad301f);
                String label=sheet.lines==0?tr("本页无候选，请手动录入。","No candidates on this page. Enter notes manually."):
                        tr("绿框：第 "+(sheet.from+1)+"–"+(sheet.to+1)+" 行 · 已选 "+sheet.count()+" / "+sheet.heads.size()+" 个候选",
                           "Green: lines "+(sheet.from+1)+"–"+(sheet.to+1)+" · "+sheet.count()+" / "+sheet.heads.size()+" candidates");
                selection.setText(label);selection.setTextColor(0xff00695f);preview.setContentDescription(label);preview.invalidate();
            };
            update.run();if(sheet.lines<=1)return;
            String[] labels=new String[sheet.lines];
            for(int j=0;j<labels.length;j++)labels[j]=tr("第 "+(j+1)+" 行", "Line "+(j+1));
            Spinner from=a.spinner(pane,tr("起始谱行","From"),labels,sheet.from);
            Spinner to=a.spinner(pane,tr("结束谱行","To"),labels,sheet.to);
            from.setTag("scanFrom");to.setTag("scanTo");
            from.setContentDescription(tr("起始谱行","First staff line"));to.setContentDescription(tr("结束谱行","Last staff line"));
            AdapterView.OnItemSelectedListener listener=new AdapterView.OnItemSelectedListener(){
                public void onNothingSelected(AdapterView<?> parent){}
                public void onItemSelected(AdapterView<?> parent,View view,int pos,long id){
                    if(parent==from){sheet.from=pos;if(pos>sheet.to){sheet.to=pos;to.setSelection(pos);}}
                    else {sheet.to=pos;if(pos<sheet.from){sheet.from=pos;from.setSelection(pos);}}
                    update.run();
                }
            };
            from.setOnItemSelectedListener(listener);to.setOnItemSelectedListener(listener);
        }
    }
    private boolean savePages(String key,Pages pages,boolean append,boolean useNotes){
        int first=append?count():0,offset=append?score.size():0;
        int[][] notes=new int[useNotes?pages.count():0][];
        int k=0;
        SharedPreferences.Editor metadata=db.edit().putInt("photos:"+key,first+pages.files.size());
        for(int i=0;i<pages.files.size();i++){
            if(!pages.files.get(i).renameTo(photo(key,first+i))){
                for(int j=0;j<i;j++)photo(key,first+j).renameTo(pages.files.get(j));
                a.message(tr("保存失败", "Save failed"),tr("请检查可用存储空间后重试", "Check available storage and try again."));return false;
            }
            Sheet sheet=pages.items.get(i);int length=useNotes?sheet.count():0;
            metadata.putInt("pageStart:"+key+":"+(first+i),length>0?offset+k:-1);
            metadata.putInt("pageSize:"+key+":"+(first+i),length);
            for(int j=0;j<length;j++){
                int source=sheet.starts[sheet.from]+j;
                Scan.Head head=sheet.heads.get(source);
                notes[k++]=new int[]{head.pitch,head.ticks,first+i,source};
            }
        }
        metadata.apply();
        if(append)a.resetSelection();
        score.importPhotoNotes(key,append,notes);
        if(append){CatalogStore.markProof(a,key);a.reviewPhoto(first);}
        return true;
    }
    private void info(boolean fresh,Pages pages,MusicXml.Song song){
        String targetBook=pendingBook;cancelImport();info(fresh,pages,song,targetBook);
    }
    private void info(boolean fresh,Pages pages,MusicXml.Song song,String targetBook){
        a.stop();String key=fresh?UUID.randomUUID().toString():a.id;
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);
        EditText field=new EditText(a);field.setSingleLine();field.setHint(tr("曲目名称", "Title"));
        String initial=!fresh?a.displayTitle():song!=null?song.title:tr("练习曲 ", "Etude ")+(db.getInt("serial",0)+1);
        field.setText(initial);form.addView(field);
        int grade=db.getInt("grade:"+key,0);
        String[] levels=new String[9];levels[0]=tr("不指定级别", "Unspecified");
        for(int i=1;i<levels.length;i++)levels[i]=tr((i+2)+" 级", "Grade "+(i+2));
        Spinner grades=a.spinner(form,tr("教材级别", "Grade"),levels,grade==0?0:grade-2);
        List<String> books=new ArrayList<>();books.add("");
        Spinner book;
        if(fresh){
            books.addAll(CatalogStore.books(a));
            if(!books.contains(targetBook))books.add(targetBook);
            String[] labels=books.toArray(new String[0]);labels[0]=tr("未归类","Unfiled");
            book=a.spinner(form,tr("所属教材","Book"),labels,books.indexOf(targetBook));book.setTag("importBook");
        }else book=null;
        if(pages!=null)pages.addControls(form);
        if(song!=null)form.addView(a.text(song.notes.length+tr(" 个音符 / 休止 · ", " notes / rests · ")+song.beats+"/"+song.unit+"\n"+song.warning,15));
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(fresh?tr("存入曲库", "Add to library"):tr("编辑曲目信息", "Edit score details")).setView(a.scroll(form)).setNegativeButton(tr("取消", "Cancel"),null).setPositiveButton(tr("保存", "Save"),(d,w)->{
            String name=field.getText().toString().trim();int pos=grades.getSelectedItemPosition();
            // Saving only the grade must not replace the preset title with its translation.
            if(!fresh&&name.equals(initial))name=a.rawTitle();
            if(fresh)a.saveProgress(); // the import below may rebind the shared ScoreView
            if(pages!=null&&!savePages(key,pages,false,true))return;
            if(song!=null){score.load(key,null);score.replace(song.notes,song.beats,song.unit,song.fifths);}
            db.edit().putString("name:"+key,name.isEmpty()?tr("未命名", "Untitled"):name).putInt("grade:"+key,pos==0?0:pos+2)
                    .putInt("serial",db.getInt("serial",0)+(fresh?1:0)).apply();
            if(fresh){
                CatalogStore.imported(a,key,books.get(book.getSelectedItemPosition()),pages!=null?1:song!=null?2:3);
                a.open(key);
            }else a.refresh();
            if(pages!=null)a.reviewPhoto(0);
        }).show();
        if(pages!=null)pages.bind(dialog);
    }
}
