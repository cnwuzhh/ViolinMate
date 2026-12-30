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
                if(code==WRITE_XML)score.writeXml(out,a.rawTitle());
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
        Pages pages=new Pages(4096-(append?score.size():0),append);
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
                        .setPositiveButton(tr("追加", "Append"),null).show();
                pages.bind(dialog,()->savePages(a.id,pages,true,true));
            };
        },pages::discard);
    }

    /** Keep unknown separate from an explicitly printed natural key signature. */
    static final class Signature {
        int beats,unit,fifths=99,number;
        String title;
        boolean conflict;
        void include(int b,int u,int f){
            if(b>0&&u>0){
                if(beats==0){beats=b;unit=u;}
                else if(beats!=b||unit!=u)conflict=true;
            }
            if(f>=-7&&f<=7){
                if(fifths==99)fifths=f;
                else if(fifths!=f)conflict=true;
            }
        }
        void include(Signature other){
            include(other.beats,other.unit,other.fifths);conflict|=other.conflict;
            if(title==null)title=other.title;
            if(number==0)number=other.number;
        }
        boolean start(){return beats>0||number>0;}
        String detected(){
            String unknown=tr("未识别","not detected");
            return tr("拍号：","Meter: ")+(beats==0?unknown:beats+"/"+unit)+"   "+tr("调号：","Key: ")+(fifths==99?unknown:keyLabel(fifths));
        }
    }
    static String keyLabel(int f){
        if(f==0)return tr("无升降","No sharps/flats");
        String name=Math.abs(f)+tr(f>0?" 升":" 降",f>0?(f==1?" sharp":" sharps"):(f==-1?" flat":" flats"));
        return name+(f==1?" · F♯":f==-1?" · B♭":"");
    }
    /** One complete image. The selected range never changes page-local head indices. */
    static final class Sheet {
        final List<Scan.Head> heads;
        final Bitmap thumb;
        final int width,height,lines;
        final int[] starts;
        final Signature[] headers;
        final List<Integer> sections=new ArrayList<>();
        int from,to;
        Sheet(Bitmap jpeg){this(jpeg,Scan.locate(jpeg));}
        Sheet(Bitmap jpeg,List<Scan.Head> found){
            heads=found;width=jpeg.getWidth();height=jpeg.getHeight();
            lines=heads.isEmpty()?0:heads.get(heads.size()-1).line+1;
            starts=new int[lines+1];starts[lines]=heads.size();headers=new Signature[lines];
            for(int i=0;i<lines;i++)headers[i]=new Signature();
            for(int i=heads.size()-1;i>=0;i--){
                Scan.Head h=heads.get(i);starts[h.line]=i;
                Signature sig=headers[h.line];sig.include(h.beats,h.unit,h.fifths);
                if(h.title!=null&&!h.title.trim().isEmpty())sig.title=h.title.trim();
                if(h.number>0)sig.number=h.number;
            }
            from=lines==0?0:ScoreData.bound(Scan.suggestedLine(heads),0,lines-1);to=lines-1;
            // A repeated clef/key is normal on every staff. A new printed meter
            // is a candidate start, including a repeat of the very same meter.
            if(lines>0)sections.add(from);
            for(int i=from+1;i<lines;i++)if(headers[i].start())sections.add(i);
            // A 12-page import retains only bounded previews, never full photos.
            float factor=Math.min(1f,640f/Math.max(width,height));
            thumb=Bitmap.createBitmap(Math.max(1,Math.round(width*factor)),Math.max(1,Math.round(height*factor)),Bitmap.Config.RGB_565);
            Canvas canvas=new Canvas(thumb);
            canvas.drawBitmap(jpeg,null,new android.graphics.Rect(0,0,thumb.getWidth(),thumb.getHeight()),new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        int count(){return starts[to+1]-starts[from];}
        int endOf(int section){return section+1<sections.size()?sections.get(section+1)-1:lines-1;}
        void select(int section){from=sections.get(section);to=endOf(section);}
        int exactSection(){
            int i=sections.indexOf(from);
            return i>=0&&to==endOf(i)?i:sections.size();
        }
        Signature signature(){
            Signature sig=new Signature();
            if(lines==0)return sig;
            // Starting midway through a piece inherits its header, not one
            // from a different piece or the small introductory exercises.
            int start=from;
            while(start>0&&!headers[start].start()&&start!=sections.get(0))start--;
            if(start<from){
                sig.include(headers[start]);
                // If a key change preceded the selected lines, only the last key is relevant.
                for(int i=start+1;i<from;i++)if(headers[i].fifths!=99)sig.fifths=headers[i].fifths;
            }
            for(int line=from;line<=to;line++){
                if(line>from&&headers[line].start())sig.conflict=true;
                sig.include(headers[line]);
            }
            return sig;
        }
    }
    private final class Preview extends View {
        final Sheet sheet;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final RectF box=new RectF();
        Preview(Sheet sheet){super(a);this.sheet=sheet;setBackgroundColor(0xfff1f6f4);}
        @Override protected void onDraw(Canvas canvas){
            float dp=getResources().getDisplayMetrics().density;
            float margin=sheet.lines>1?22*dp:0;
            float scale=Math.min(Math.max(1,getWidth()-margin)/sheet.width,(float)getHeight()/sheet.height);
            float w=sheet.width*scale,h=sheet.height*scale;
            canvas.translate(Math.max(margin,(getWidth()-w)/2),(getHeight()-h)/2);
            box.set(0,0,w,h);paint.setColor(0xffffffff);canvas.drawBitmap(sheet.thumb,null,box,paint);
            float lastLabel=-10*dp;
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
                float middle=(top+bottom)/2;
                if(margin>0&&middle-lastLabel>=10*dp){
                    paint.setTextSize(10*dp);paint.setTextAlign(Paint.Align.RIGHT);
                    paint.setColor(on?0xff00695f:0xff667872);
                    canvas.drawText(String.valueOf(i+1),-4*dp,middle+3*dp,paint);lastLabel=middle;
                }
                if(on){
                    paint.setColor(0xff00695f);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.5f*dp);canvas.drawRect(box,paint);
                    paint.setStyle(Paint.Style.FILL);canvas.drawRect(0,top,4*dp,bottom,paint);
                }
            }
        }
    }
    final class Pages {
        final List<File> files=new ArrayList<>();
        final List<Sheet> items=new ArrayList<>();
        final int capacity;
        final boolean append;
        final List<String> meters=new ArrayList<>(Arrays.asList("4/4","2/4","3/4","6/8","3/8","2/2","4/2","5/4","6/4","7/4","9/8","12/8"));
        LinearLayout pane;
        TextView summary,signature;
        Spinner meter,key;
        // Page indices refer to the picker order until savePages compacts the
        // included photos. Each sheet keeps its own absolute line/head indices.
        int firstPage,lastPage;
        LinearLayout endpoints;
        Button save;
        boolean conflict,customTitle,settingTitle;
        int number;
        EditText title;
        String fallback;
        Signature lastSuggestion;
        void titleField(EditText field){
            title=field;fallback=field.getText().toString();
            field.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){}
                public void afterTextChanged(android.text.Editable s){if(!settingTitle)customTitle=true;}
            });
        }
        Pages(int capacity,boolean append){this.capacity=capacity;this.append=append;}
        void discard(){for(File tmp:files)if(tmp.isFile())tmp.delete();}
        List<Sheet> selectedPages(){return items.subList(firstPage,lastPage+1);}
        int count(){int total=0;for(Sheet s:selectedPages())total+=s.count();return total;}
        int beats(){return append?score.beats():Integer.parseInt(meter.getSelectedItem().toString().split("/")[0]);}
        int unit(){return append?score.unit():Integer.parseInt(meter.getSelectedItem().toString().split("/")[1]);}
        int fifths(){return append?score.fifths():key.getSelectedItemPosition()-7;}
        String warning(){
            return append?tr("与当前曲谱的拍号或调号冲突，或选区跨段。建议分次导入。继续将沿用当前曲谱。",
                    "Conflicting signatures or multiple sections. Import separately if possible. Appending keeps the existing score settings."):
                    tr("选区跨段或调拍号不一致，建议分次导入。继续将统一使用所选调拍号。",
                    "Multiple sections or conflicting signatures. Import separately if possible. Continuing applies one meter and key to all.");
        }
        void bind(AlertDialog dialog,Runnable submit){
            save=dialog.getButton(AlertDialog.BUTTON_POSITIVE);save.setEnabled(count()<=capacity);
            dialog.setOnDismissListener(d->discard());
            save.setOnClickListener(v->{
                Runnable finish=()->{if(dialog.isShowing()){submit.run();dialog.dismiss();}};
                if(!conflict){finish.run();return;}
                new AlertDialog.Builder(a).setTitle(tr("确认合并为一首？","Combine into one score?"))
                    .setMessage(warning()+"\n"+beats()+"/"+unit()+" · "+keyLabel(fifths()))
                    .setNegativeButton(tr("返回调整","Adjust"),null)
                    .setPositiveButton(tr("仍然合并","Combine anyway"),(d,w)->finish.run()).show();
            });
        }
        private Spinner inlineOption(LinearLayout row,String label,String tag,String[] labels,int selected){
            Spinner s=new Spinner(a);
            s.setAdapter(new ArrayAdapter<>(a,android.R.layout.simple_spinner_dropdown_item,labels));
            s.setTag(tag);s.setContentDescription(label);s.setSelection(selected);
            if(row.getOrientation()==LinearLayout.VERTICAL)row.addView(s,-1,a.dp(44));
            else row.addView(s,new LinearLayout.LayoutParams(0,a.dp(48),1));
            return s;
        }
        private Spinner option(LinearLayout row,String label,String tag,String[] labels,int selected){
            LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
            box.addView(a.text(label,13));row.addView(box,new LinearLayout.LayoutParams(0,-2,1));
            return inlineOption(box,label,tag,labels,selected);
        }
        private String[] lines(Sheet sheet){
            if(sheet.lines==0)return new String[]{tr("仅原图","Image only")};
            String[] labels=new String[sheet.lines];
            for(int i=0;i<labels.length;i++)labels[i]=tr("第 "+(i+1)+" 行","Line "+(i+1));
            return labels;
        }
        private void rebuildEndpoints(){
            if(endpoints==null)return;
            endpoints.removeAllViews();
            String[] labels=new String[items.size()];
            for(int i=0;i<labels.length;i++)labels[i]=tr("第 "+(i+1)+" 页","Page "+(i+1));
            endpoint(true,labels);endpoint(false,labels);
        }
        private void endpoint(boolean start,String[] labels){
            int index=start?firstPage:lastPage;Sheet page=items.get(index);
            LinearLayout row=new LinearLayout(a);endpoints.addView(row,-1,-2);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView edge=a.text(start?tr("起始","From"):tr("结束","To"),15);edge.setTextColor(0xff00695f);
            row.addView(edge,a.dp(60),-2);
            Spinner pages=inlineOption(row,start?tr("起始页","Start page"):tr("结束页","End page"),
                    start?"scanStartPage":"scanEndPage",labels,index);
            Spinner line=inlineOption(row,start?tr("起始行","Start line"):tr("结束行","End line"),
                    start?"scanStartLine":"scanEndLine",lines(page),Math.max(0,start?page.from:page.to));
            line.setEnabled(page.lines>0);
            AdapterView.OnItemSelectedListener listener=new AdapterView.OnItemSelectedListener(){
                public void onNothingSelected(AdapterView<?> parent){}
                public void onItemSelected(AdapterView<?> parent,View view,int pos,long id){
                    if(row.getParent()!=endpoints||pos<0||pos!=parent.getSelectedItemPosition())return;
                    if(parent==pages){
                        if(pos==index)return;
                        // When a boundary moves, the former edge becomes a full
                        // continuation. Do not carry an old partial edge inward.
                        if(start){
                            page.from=0;firstPage=pos;
                            if(firstPage>lastPage){items.get(lastPage).to=items.get(lastPage).lines-1;lastPage=firstPage;}
                        }else{
                            page.to=page.lines-1;lastPage=pos;
                            if(lastPage<firstPage){items.get(firstPage).from=0;firstPage=lastPage;}
                        }
                    }else{
                        if(page.lines==0||pos==(start?page.from:page.to))return;
                        if(start){page.from=pos;page.to=Math.max(page.to,pos);}
                        else {page.to=pos;page.from=Math.min(page.from,pos);}
                    }
                    rebuildEndpoints();updateSignature(false);showPage(start?firstPage:lastPage);
                }
            };
            pages.setOnItemSelectedListener(listener);line.setOnItemSelectedListener(listener);
        }
        private String location(int index,boolean start){
            Sheet sheet=items.get(index);int line=1+(start?sheet.from:sheet.to);
            String page=tr("第 "+(index+1)+" 页","Page "+(index+1));
            return page+(sheet.lines==0?tr("（仅原图）"," (image only)"):tr("第 "+line+" 行",", line "+line));
        }
        void addControls(LinearLayout form){
            firstPage=0;lastPage=items.size()-1;
            if(items.size()>1){
                // Suggestions about preliminary exercises only apply to the
                // first page. Never silently omit the top of a continuation.
                for(int i=1;i<items.size();i++)items.get(i).from=0;
                TextView caption=a.text(tr("导入范围 · 按照片顺序编号","Range · Pages in picker order"),14);
                caption.setTextColor(0xff00695f);form.addView(caption);
                endpoints=new LinearLayout(a);endpoints.setOrientation(LinearLayout.VERTICAL);form.addView(endpoints);
                rebuildEndpoints();
            }
            if(items.size()==1&&items.get(0).sections.size()>1)items.get(0).select(0);
            for(Sheet s:items)for(Signature h:s.headers)if(h.beats>0){
                String time=h.beats+"/"+h.unit;if(!meters.contains(time))meters.add(time);
            }
            summary=a.text("",14);summary.setTag("scanSummary");form.addView(summary);
            signature=a.text("",14);signature.setTag("scanSignature");form.addView(signature);
            pane=new LinearLayout(a);pane.setOrientation(LinearLayout.VERTICAL);form.addView(pane);
            if(!append){
                LinearLayout row=new LinearLayout(a);form.addView(row,-1,-2);
                String[] keys=new String[15];for(int i=0;i<keys.length;i++)keys[i]=keyLabel(i-7);
                meter=option(row,tr("拍号","Meter"),"scanMeter",meters.toArray(new String[0]),0);
                key=option(row,tr("调号","Key"),"scanKey",keys,7);
            }
            updateSignature(true);
            showPage(0);
        }
        void updateSignature(boolean reset){
            Signature sig=new Signature();
            for(Sheet page:selectedPages()){
                Signature part=page.signature();
                if(sig.number>0&&part.number>0&&sig.number!=part.number)sig.conflict=true;
                sig.include(part);
            }
            number=sig.number;
            if(title!=null&&!customTitle){
                String proposed=sig.title==null?fallback:sig.title;
                if(!proposed.contentEquals(title.getText())){settingTitle=true;title.setText(proposed);settingTitle=false;}
            }
            String text=sig.detected();
            if(append){
                text+=tr("\n续页沿用：","\nKeeping score: ")+beats()+"/"+unit()+" · "+keyLabel(fifths());
                sig.include(beats(),unit(),fifths());
            }else{
                String time=sig.beats==0?"4/4":sig.beats+"/"+sig.unit;
                int fifths=sig.fifths==99?0:sig.fifths;
                if(reset||lastSuggestion==null||sig.beats!=lastSuggestion.beats||sig.unit!=lastSuggestion.unit)
                    meter.setSelection(meters.indexOf(time));
                if(reset||lastSuggestion==null||sig.fifths!=lastSuggestion.fifths)key.setSelection(fifths+7);
                lastSuggestion=sig;
                if(sig.beats==0||sig.fifths==99)text+=tr("\n临时建议：","\nProvisional: ")+time+" · "+keyLabel(fifths)+tr("，请核对。",". Please check.");
            }
            conflict=sig.conflict;
            signature.setText(conflict?text+"\n"+warning():text);signature.setTextColor(conflict?0xffa44011:0xff00695f);
        }
        void showPage(int index){
            pane.removeAllViews();Sheet sheet=items.get(index);
            if(items.size()>1){
                LinearLayout nav=new LinearLayout(a);nav.setGravity(Gravity.CENTER_VERTICAL);
                Button prev=new Button(a),next=new Button(a);
                prev.setText(tr("上一页","Prev"));next.setText(tr("下一页","Next"));
                prev.setEnabled(index>firstPage);next.setEnabled(index<lastPage);
                prev.setTag("scanPrev");next.setTag("scanNext");
                prev.setOnClickListener(v->showPage(index-1));next.setOnClickListener(v->showPage(index+1));
                TextView page=a.text(tr("第 "+(index+1)+" / "+items.size()+" 页","Page "+(index+1)+" / "+items.size()),15);
                page.setTag("scanCurrentPage");page.setGravity(Gravity.CENTER);
                nav.addView(prev);nav.addView(page,new LinearLayout.LayoutParams(0,-2,1));nav.addView(next);pane.addView(nav);
                if(firstPage==lastPage)nav.setVisibility(View.GONE);
            }
            Preview preview=new Preview(sheet);preview.setTag("scanPreview");
            pane.addView(preview,-1,a.dp(Math.min(238,Math.max(115,a.getResources().getConfiguration().screenHeightDp/4))));
            TextView selection=a.text("",14);pane.addView(selection);
            Runnable update=()->{
                int total=count();boolean fits=total<=capacity;
                if(save!=null)save.setEnabled(fits);
                int empty=0;for(Sheet item:selectedPages())if(item.lines==0)empty++;
                String message=tr("共选 "+total+" 个候选音符或休止符。时值为估算，请校对节奏和变音。",
                        total+" candidate notes/rests selected. Durations are estimates. Check rhythm and accidentals.");
                if(items.size()>1)message=location(firstPage,true)+" → "+location(lastPage,false)+"\n"
                        +tr("保留 "+(lastPage-firstPage+1)+" 张原图 · 共选 "+total+" 个音符或休止符",
                            "Keep "+(lastPage-firstPage+1)+" images · "+total+" notes/rests");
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
            String[] labels=lines(sheet);
            Spinner section;
            if(items.size()==1&&sheet.sections.size()>1){
                String[] parts=new String[sheet.sections.size()+1];
                for(int j=0;j<sheet.sections.size();j++){
                    int begin=sheet.sections.get(j)+1,end=sheet.endOf(j)+1;
                    Signature header=sheet.headers[begin-1];
                    String piece=header.number>0?tr("第 "+header.number+" 首","No. "+header.number):tr("第 "+(j+1)+" 段","Part "+(j+1));
                    parts[j]=piece+(header.beats>0?" · "+header.beats+"/"+header.unit:"")+tr("（"+begin+"–"+end+" 行）"," (lines "+begin+"–"+end+")");
                }
                parts[parts.length-1]=tr("手动选行","Custom lines");
                section=a.spinner(pane,tr("本页选曲","Piece"),parts,sheet.exactSection());section.setTag("scanSection");
            }else section=null;
            LinearLayout range=new LinearLayout(a);pane.addView(range,-1,-2);
            if(items.size()>1&&firstPage==lastPage)range.setVisibility(View.GONE);
            Spinner from=option(range,items.size()>1?tr("本页从","Page from"):tr("起始谱行","From"),"scanFrom",labels,sheet.from);
            Spinner to=option(range,items.size()>1?tr("本页至","Page to"):tr("结束谱行","To"),"scanTo",labels,sheet.to);
            AdapterView.OnItemSelectedListener listener=new AdapterView.OnItemSelectedListener(){
                public void onNothingSelected(AdapterView<?> parent){}
                public void onItemSelected(AdapterView<?> parent,View view,int pos,long id){
                    // Ignore stale layout callbacks from a previous page or a programmatic change.
                    if(pos<0||pos!=parent.getSelectedItemPosition()||preview.getParent()!=pane)return;
                    if(parent==section){
                        if(pos>=sheet.sections.size()||pos==sheet.exactSection())return;
                        sheet.select(pos);from.setSelection(sheet.from);to.setSelection(sheet.to);
                    }else{
                        if(parent==from){
                            if(sheet.from==pos)return;
                            sheet.from=pos;if(pos>sheet.to){sheet.to=pos;to.setSelection(pos);}
                        }else{
                            if(sheet.to==pos)return;
                            sheet.to=pos;if(pos<sheet.from){sheet.from=pos;from.setSelection(pos);}
                        }
                        if(section!=null)section.setSelection(sheet.exactSection());
                    }
                    if(index==firstPage||index==lastPage)rebuildEndpoints();
                    updateSignature(parent==section);update.run();
                }
            };
            if(section!=null)section.setOnItemSelectedListener(listener);
            from.setOnItemSelectedListener(listener);to.setOnItemSelectedListener(listener);
        }
    }
    private boolean savePages(String key,Pages pages,boolean append,boolean useNotes){
        int first=append?count():0,offset=append?score.size():0;
        int beats=pages.beats(),unit=pages.unit(),fifths=pages.fifths();
        // One contiguous musical timeline, even if a bar crosses a page boundary.
        List<Scan.Head> selected=new ArrayList<>();
        List<Sheet> included=pages.selectedPages();
        List<File> images=pages.files.subList(pages.firstPage,pages.lastPage+1);
        if(useNotes)for(Sheet sheet:included)
            selected.addAll(sheet.heads.subList(sheet.starts[sheet.from],sheet.starts[sheet.to+1]));
        int[] pitches=selected.isEmpty()?new int[0]:Scan.applyKey(selected,fifths,beats,unit);
        int[][] notes=new int[selected.size()][];
        int k=0;
        SharedPreferences.Editor metadata=db.edit().putInt("photos:"+key,first+images.size());
        for(int i=0;i<images.size();i++){
            if(!images.get(i).renameTo(photo(key,first+i))){
                for(int j=0;j<i;j++)photo(key,first+j).renameTo(images.get(j));
                a.message(tr("保存失败", "Save failed"),tr("请检查可用存储空间后重试", "Check available storage and try again."));return false;
            }
            Sheet sheet=included.get(i);int length=useNotes?sheet.count():0;
            metadata.putInt("pageStart:"+key+":"+(first+i),length>0?offset+k:-1);
            metadata.putInt("pageSize:"+key+":"+(first+i),length);
            for(int j=0;j<length;j++){
                int source=sheet.starts[sheet.from]+j;
                Scan.Head head=sheet.heads.get(source);
                notes[k]=new int[]{pitches[k],head.ticks,first+i,source,(offset+k>0&&head.barStart)?1:0,head.join};k++;
            }
        }
        metadata.apply();
        if(append)a.resetSelection();
        score.importPhotoNotes(key,append,notes,beats,unit,fifths);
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
        if(pages!=null){field.setTag("scanTitle");pages.titleField(field);pages.addControls(form);}
        if(song!=null)form.addView(a.text(song.notes.length+tr(" 个音符 / 休止 · ", " notes / rests · ")+song.beats+"/"+song.unit+"\n"+song.warning,15));
        Runnable submit=()->{
            String name=field.getText().toString().trim();int pos=grades.getSelectedItemPosition();
            // Saving only the grade must not replace the preset title with its translation.
            if(!fresh&&name.equals(initial))name=a.rawTitle();
            if(fresh)a.saveProgress(); // the import below may rebind the shared ScoreView
            if(pages!=null&&!savePages(key,pages,false,true))return;
            if(song!=null){score.load(key,null);score.replace(song);}
            db.edit().putString("name:"+key,name.isEmpty()?tr("未命名", "Untitled"):name).putInt("grade:"+key,pos==0?0:pos+2)
                    .putInt("serial",db.getInt("serial",0)+(fresh?1:0)).apply();
            if(fresh){
                CatalogStore.imported(a,key,books.get(book.getSelectedItemPosition()),pages!=null?1:song!=null?2:3);
                if(pages!=null&&pages.number>0)CatalogStore.setNumber(a,key,pages.number);
                a.open(key);
            }else a.refresh();
            if(pages!=null)a.reviewPhoto(0);
        };
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(fresh?tr("存入曲库", "Add to library"):tr("编辑曲目信息", "Edit score details"))
                .setView(a.scroll(form)).setNegativeButton(tr("取消", "Cancel"),null)
                .setPositiveButton(tr("保存", "Save"),pages==null?(d,w)->submit.run():null).show();
        if(pages!=null)pages.bind(dialog,submit);
    }
}
