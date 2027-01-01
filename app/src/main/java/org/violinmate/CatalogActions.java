package org.violinmate;

import android.app.AlertDialog;
import android.text.InputFilter;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.util.*;
import static org.violinmate.CatalogScreen.*;
import static org.violinmate.CatalogStore.*;
import static org.violinmate.Lang.tr;

/** Secondary actions live here so they never occupy the practice screen. */
final class CatalogActions {
    private final CatalogScreen c;
    private final Main a;
    private final CatalogStore store;
    private AlertDialog current;
    CatalogActions(CatalogScreen screen){c=screen;a=c.a;store=c.store;}
    void close(){if(current!=null)current.dismiss();current=null;}
    private AlertDialog.Builder dialog(String title){
        close();return new AlertDialog.Builder(a,android.R.style.Theme_Material_Light_Dialog_Alert).setTitle(title).setNegativeButton(tr("取消","Cancel"),null);
    }
    private void confirm(String title,String message,String ok,Runnable run){
        current=dialog(title).setMessage(message).setPositiveButton(ok,(d,w)->run.run()).show();
    }
    private void pick(String title,List<String> names,java.util.function.IntConsumer action){
        current=dialog(title).setItems(names.toArray(new String[0]),(d,i)->action.accept(i)).show();
    }
    private void accept(String title,LinearLayout form,String ok,Runnable run){
        current=dialog(title).setView(a.scroll(form)).setPositiveButton(ok,null).show();
        current.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->run.run());
    }
    private LinearLayout form(){LinearLayout p=c.col();c.pad(p,16,10);return p;}
    private void done(String message){close();c.clearSelection();c.refresh(true);if(message!=null)c.toast(message);}
    private boolean empty(Collection<String> ids){if(!ids.isEmpty())return false;c.toast(tr("请先勾选曲谱","Select scores first"));return true;}
    void add(){
        List<String> choices=Arrays.asList(tr("导入 MusicXML / MXL 或新建曲谱","Import MusicXML / MXL or create score"),tr("新建教材","New book"),tr("新建练习单","New practice list"),tr("Nextcloud 同步与恢复","Nextcloud backup and restore"));
        pick(tr("新建 / 导入","New / Import"),choices,i->{
            if(i==0){c.dismiss();a.newFromCatalog(c.filter==BOOK?c.book:"");}
            else if(i==3){CloudDialog.show(a);}
            else group(i==1,null);
        });
    }
    void filters(){
        LinearLayout p=form();
        Spinner g=a.spinner(p,tr("教材级别","Grade"),grades(true),c.grade<0?0:c.grade==0?1:c.grade-1);
        List<String> status=new ArrayList<>(Arrays.asList(states()));status.add(0,tr("全部状态","All statuses"));
        Spinner s=a.spinner(p,tr("练习状态","Status"),status.toArray(new String[0]),c.status+1);
        Spinner src=a.spinner(p,tr("曲谱来源","Source"),new String[]{tr("所有来源","Any source"),tr("内置 / 本地","Built-in / Local"),tr("旧版图谱","Legacy image score"),"MusicXML",tr("手工编谱","Manual")},c.source+1);
        Spinner order=a.spinner(p,tr("排序方式","Sort by"),new String[]{tr("默认 / 教材序号","Default / book order"),tr("级别从低到高","Grade"),tr("曲名","Title"),tr("最近打开","Last opened")},c.sort);
        p.addView(c.button(tr("清除筛选和排序","Reset filters and order"),()->{c.grade=c.status=c.source=-1;c.sort=0;close();c.clearSelection();c.refresh(false);},0));
        accept(tr("筛选与排序","Filter and sort"),p,tr("应用","Apply"),()->{
            int n=g.getSelectedItemPosition();c.grade=n==0?-1:n==1?0:n+1;c.status=s.getSelectedItemPosition()-1;c.source=src.getSelectedItemPosition()-1;c.sort=order.getSelectedItemPosition();
            close();c.clearSelection();c.refresh(false);
        });
    }
    private static String[] grades(boolean all){
        List<String> labels=new ArrayList<>();if(all)labels.add(tr("全部级别","All grades"));labels.add(tr("未分级","Ungraded"));
        for(int n=3;n<=10;n++)labels.add(tr(n+" 级","Grade "+n));return labels.toArray(new String[0]);
    }
    private EditText field(LinearLayout p,String title,String value,int limit,boolean number){
        p.addView(a.text(title,14));EditText input=new EditText(a);input.setSingleLine();input.setTextSize(16);
        if(number)input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});input.setText(value);input.setContentDescription(title);p.addView(input,-1,-2);return input;
    }
    private int number(EditText e){try{return Integer.parseInt(e.getText().toString());}catch(NumberFormatException ex){return 0;}}
    private String value(EditText e){return e.getText().toString().trim();}
    private String optional(int value){return value==0?"":String.valueOf(value);}
    void group(boolean book,String previous){group(book,previous,null);}
    private void group(boolean book,String previous,Collection<String> move){
        LinearLayout p=form();String label=book?tr("教材名称","Book name"):tr("练习单名称","List name");
        EditText name=field(p,label,previous==null?"":previous,64,false);name.setTag("catGroupName");
        String heading=previous==null?(book?tr("新建教材","New book"):tr("新建练习单","New list")):tr("重命名","Rename");
        accept(heading,p,tr("保存","Save"),()->{
            String next=value(name);
            if(!store.group(book,previous,next,false)){name.setError(tr("请输入有效且不重复的名称（不可用 @ 开头）","Use a unique name not starting with @"));return;}
            if(move!=null)store.change(move,m->{if(book)m.book=next;else m.lists.add(next);});
            close();if(book)c.openBook(next);else c.openQueue(next);
        });
    }
    void groupMenu(boolean book,String name){
        List<String> menu=new ArrayList<>();menu.add(tr("重命名","Rename"));
        menu.add(book?tr("解散教材，保留曲谱","Remove book, keep scores"):tr("删除练习单，保留曲谱","Delete list, keep scores"));
        if(book)menu.add(tr("删除教材，曲谱移至回收站","Remove book and move scores to trash"));
        pick(name,menu,i->{
            if(i==0){group(book,name);return;}
            confirm(menu.get(i),i==2?tr("原图、草稿和标注保留在回收站，恢复后曲目将未归类。","Photos, drafts and notes stay in Trash. Restored scores will be unfiled."):
                tr("将移除「"+name+"」，不会删除任何曲谱。","Remove “"+name+"”? No scores will be deleted."),tr("确认","Confirm"),()->{
                    store.group(book,name,null,i==2);if(!book)c.queue=DEFAULT;c.navigate(book?ALL:QUEUE);
                });
        });
    }
    void lists(){
        List<String> names=store.names(false);List<String> labels=new ArrayList<>();
        for(String name:names)labels.add((c.queue.equals(name)?"✓  ":"")+listLabel(name));
        labels.add(tr("＋ 新建练习单","＋ New list"));if(!DEFAULT.equals(c.queue))labels.add(tr("管理当前练习单","Manage current list"));
        pick(tr("练习单","Practice lists"),labels,i->{if(i<names.size())c.openQueue(names.get(i));else if(i==names.size())group(false,null);else groupMenu(false,c.queue);});
    }
    void move(){
        if(empty(c.selected))return;List<String> books=store.names(true);List<String> labels=new ArrayList<>(books);
        labels.add(tr("未归类","Unfiled"));labels.add(tr("＋ 新建教材","＋ New book"));
        pick(tr("归入教材","Move to book"),labels,i->{
            if(i>books.size()){group(true,null,new ArrayList<>(c.selected));return;}
            store.change(c.selected,m->m.book=i==books.size()?"":books.get(i));done(tr("已更新教材归属","Book updated"));
        });
    }
    void chooseQueue(Collection<String> ids){
        if(empty(ids))return;List<String> names=store.names(false);List<String> labels=new ArrayList<>();
        for(String n:names)labels.add(listLabel(n));labels.add(tr("＋ 新建练习单","＋ New list"));
        pick(tr("加入练习单","Add to practice list"),labels,i->{if(i==names.size())group(false,null,new ArrayList<>(ids));else membership(ids,names.get(i),true);});
    }
    void membership(Collection<String> ids,String queue,boolean add){
        if(empty(ids))return;
        store.change(ids,m->{if(add)m.lists.add(queue);else m.lists.remove(queue);});
        if(add){c.queue=queue;store.device.edit().putString("queue",queue).apply();}
        done(add?tr("已加入：","Added to: ")+listLabel(queue):tr("已移出练习单，原谱保留","Removed from list. Score kept."));
    }
    void setState(){
        if(empty(c.selected))return;
        pick(tr("练习状态","Status"),Arrays.asList(states()),i->{store.change(c.selected,m->m.state=i);done(null);});
    }
    void trash(Collection<String> ids,boolean trash){
        if(empty(ids))return;List<String> keys=new ArrayList<>(ids);
        confirm(trash?tr("移至回收站？","Move to trash?"):tr("恢复曲谱？","Restore scores?"),keys.size()+tr(" 首曲谱。"," score(s). ")+
            (trash?tr("原图、手写批注和草稿会一起保留，可在回收站中恢复。","Photos, ink and drafts are kept. Restore from Trash at any time."):
            tr("恢复到原有分类和练习单。","Restore to the original book and lists.")),trash?tr("移至回收站","Move to trash"):tr("恢复","Restore"),()->{
                store.change(keys,m->m.trash=trash);done(trash?tr("已移至回收站","Moved to trash"):tr("已恢复","Restored"));
            });
    }
    void details(Item m){
        LinearLayout p=form();detailContent(p,m);current=dialog(tr("曲目详情","Score details")).setView(a.scroll(p)).show();
    }
    private void info(LinearLayout p,String label,String value){
        if(value.isEmpty())return;LinearLayout r=c.line();r.addView(c.text(label,13,DIM,false),c.dp(90),-2);c.weight(r,c.text(value,14,INK,true));p.addView(r);c.space(p,9);
    }
    private void action(LinearLayout p,String title,Runnable run,int style){p.addView(c.button(title,run,style),-1,-2);c.space(p,6);}
    void detailContent(LinearLayout p,Item m){
        String name=c.titleOf(m);p.addView(c.text(name,19,INK,true));c.space(p,4);
        p.addView(c.text(c.marker(m)+c.groupOf(m)+(m.number>0?"   № "+m.number:"")+(m.page>0?tr("   第 "+m.page+" 页","   p. "+m.page):""),14,DIM,false));
        c.space(p,12);p.addView(CatalogArt.preview(a,m.id,false),-1,c.dp(112));c.space(p,14);
        int grade=c.grades.get(m.id);info(p,tr("教材级别","Grade"),grade==0?tr("未分级","Ungraded"):tr(grade+" 级",String.valueOf(grade)));
        info(p,tr("来源","Source"),m.source());info(p,tr("状态","Status"),states()[m.state]);
        info(p,tr("作曲家","Composer"),m.composer);info(p,tr("作品号","Opus"),m.op);info(p,tr("类型","Type"),m.kind);info(p,tr("标签","Tags"),m.tags);
        if(m.tempo>0)info(p,tr("练习速度","Tempo"),m.tempo+" BPM");
        if(new java.io.File(a.getFilesDir(),m.id+".original").isFile())info(p,tr("原文件","Original"),tr("已保留 · 可导出","Kept · Exportable"));
        int photos=store.db.getInt("photos:"+m.id,0);if(photos>0)info(p,tr("原图","Photos"),String.valueOf(photos));
        TextView stats=c.text(tr("正在读取谱面…","Reading score…"),13,DIM,false);p.addView(stats);c.space(p,15);
        // Keep only a view reference for asynchronous rendering; never load the practice view here.
        bindMetrics(m.id,stats);
        if(m.trash){action(p,tr("恢复曲谱","Restore"),()->trash(Collections.singleton(m.id),false),1);return;}
        action(p,tr("打开练习","Open score"),()->c.launch(m,false,false),1);
        if(photos>0)action(p,tr("原图校对","Review source"),()->c.launch(m,false,true),3);
        action(p,tr("编辑曲目信息","Edit details"),()->edit(m),3);
        action(p,tr("加入练习单","Add to list"),()->chooseQueue(Collections.singleton(m.id)),3);
        if(m.lists.contains(c.queue))action(p,tr("移出：","Remove from: ")+listLabel(c.queue),()->membership(Collections.singleton(m.id),c.queue,false),0);
        String saved=a.getSharedPreferences("violin_score_v1",0).getString(m.id,"");
        if(saved.contains("\"duetPart\":"))info(p,tr("练习方式","Practice"),tr("单练 / 合练","Solo / Duet"));
        else action(p,tr("启用合练 / 关联总谱","Enable duet / Link score"),()->{
            c.dismiss();a.openFromCatalog(m.id,true,false);if(m.id.equals(a.id))a.files.enableDuet();
        },0);
        action(p,tr("导出乐谱 / 关联原图","Export / Attach images"),()->{c.dismiss();a.filesFromCatalog(m.id);},0);
        action(p,tr("复制曲谱","Duplicate"),()->copy(m),0);
        action(p,tr("移至回收站","Move to trash"),()->trash(Collections.singleton(m.id),true),4);
    }
    private static final java.util.concurrent.ExecutorService METRICS=java.util.concurrent.Executors.newSingleThreadExecutor();
    private void bindMetrics(String id,TextView stats){
        String raw=a.getSharedPreferences("violin_score_v1",0).getString(id,"");
        java.lang.ref.WeakReference<TextView> ref=new java.lang.ref.WeakReference<>(stats);
        METRICS.execute(()->{
            String label;
            try{
                ScoreData s=ScoreData.decode(raw);s.prepare(); // derive bar indexes after decoding
                int bars=s.notes.get(s.last()).bar+1;
                String key=new String[]{"C♭","G♭","D♭","A♭","E♭","B♭","F","C","G","D","A","E","B","F♯","C♯"}[s.fifths+7];
                label=bars+tr(" 小节   "," bars   ")+s.beats+"/"+s.unit+tr("   调号 ","   Key ")+key;
            }catch(org.json.JSONException|RuntimeException bad){label=tr("暂无谱面信息","No score information");}
            final String value=label;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{TextView view=ref.get();if(view!=null)view.setText(value);});
        });
    }
    private void copy(Item m){
        String name=c.titleOf(m);
        confirm(tr("复制曲谱","Duplicate score"),tr("保留原曲名，复制正式谱、批注和原图，不包含未完成的草稿。","Keep the title and copy the saved score, ink and photos, excluding an unfinished draft."),tr("复制","Copy"),()->{
            current=dialog(tr("正在复制…","Copying…")).setNegativeButton(null,null).setCancelable(false).show();
            CloudSync.io.execute(()->{
                try{String key=store.copy(m.id,name);a.runOnUiThread(()->{if(c.window.isShowing()){close();c.navigate(ALL);c.focus=key;c.refresh(false);c.toast(tr("已创建副本","Copy created"));}});}
                catch(IOException|RuntimeException error){a.runOnUiThread(()->{if(c.window.isShowing()){close();c.toast(tr("复制失败，请检查原图和存储空间","Copy failed. Check photos and available storage."));}});}
            });
        });
    }
    private void edit(Item m){
        LinearLayout p=form();String initial=c.titleOf(m);EditText title=field(p,tr("曲名","Title"),initial,512,false);title.setTag("catEditName");
        List<String> names=store.names(true);names.add(0,tr("未归类","Unfiled"));
        Spinner book=a.spinner(p,tr("教材","Book"),names.toArray(new String[0]),Math.max(0,names.indexOf(m.book)));
        Spinner grade=a.spinner(p,tr("教材级别","Grade"),grades(false),Math.max(0,c.grades.get(m.id)-2));
        Spinner state=a.spinner(p,tr("练习状态","Status"),states(),m.state);
        EditText no=field(p,tr("教材序号","Number in book"),optional(m.number),6,true);
        EditText page=field(p,tr("教材页码","Book page"),optional(m.page),6,true);
        EditText bpm=field(p,tr("本曲速度（30–240，留空跟随全局）","Tempo (30–240, blank for global)"),optional(m.tempo),3,true);
        EditText composer=field(p,tr("作曲家","Composer"),m.composer,256,false);
        EditText op=field(p,tr("作品编号","Opus"),m.op,256,false);EditText kind=field(p,tr("曲目类型","Type"),m.kind,256,false);
        EditText tags=field(p,tr("技巧标签（用空格分隔）","Skill tags (space separated)"),m.tags,256,false);
        accept(tr("编辑曲目信息","Edit details"),p,tr("保存","Save"),()->{
            if(value(title).isEmpty()){title.setError(tr("请输入曲名","Enter a title"));return;}
            if(!value(bpm).isEmpty()&&(number(bpm)<30||number(bpm)>240)){bpm.setError("30–240 BPM");return;}
            int index=book.getSelectedItemPosition();m.book=index==0?"":names.get(index);m.state=state.getSelectedItemPosition();
            m.number=number(no);m.page=number(page);m.tempo=number(bpm);m.composer=value(composer);m.op=value(op);m.kind=value(kind);m.tags=value(tags);
            int g=grade.getSelectedItemPosition();String raw=value(title).equals(initial)?store.db.getString("name:"+m.id,initial):value(title);
            store.edit(m,raw,g==0?0:g+2);done(tr("已保存","Saved"));
        });
    }
}
