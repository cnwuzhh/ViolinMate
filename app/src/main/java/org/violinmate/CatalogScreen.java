package org.violinmate;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;
import static org.violinmate.Lang.tr;
import static org.violinmate.CatalogStore.*;

/** A full-window destination sharing one library and one selection model. */
final class CatalogScreen {
    static final int ALL=0,RECENT=1,FAV=2,CHECK=3,DRAFT=4,QUEUE=5,BIN=6,BOOK=7;
    static final int GREEN=0xff006d63, INK=0xff183731, DIM=0xff536961, MINT=0xffe0f2ec, WHITE=Color.WHITE, PALE=0xfff4f8f7, BORDER=0xffdae6e2;
    private static final String KEY="catalogScreen";
    private static final Map<Main,CatalogScreen> active=new WeakHashMap<>();
    final Main a;
    final CatalogStore store;
    final CatalogActions actions;
    final Dialog window;
    final int width,height;
    final boolean phone,wide,shortScreen;
    final LinkedHashSet<String> selected=new LinkedHashSet<>();
    final List<Item> rows=new ArrayList<>(),items=new ArrayList<>();
    final Map<String,String> titles=new HashMap<>(),markers=new HashMap<>();
    final Map<String,Integer> grades=new HashMap<>(),counts=new HashMap<>();
    final Map<String,Long> times=new HashMap<>();
    final int[] totals=new int[8];
    final String[] categories={tr("全部曲目","All scores"),tr("最近打开","Recent"),tr("我的收藏","Favorites"),tr("待校对","To check"),tr("编辑草稿","Drafts"),tr("练习单","Practice lists"),tr("回收站","Trash")};
    int tab,filter,sort,grade=-1,status=-1,source=-1;
    String book="",queue=DEFAULT,focus="",query="";
    boolean selecting,keyboardOpen;
    LinearLayout root,body,main,rail,context,controls,bulk,head;
    EditText search;
    ListView list;
    ScoreAdapter adapter;
    int offset,position;
    private final Handler handler=new Handler(Looper.getMainLooper());
    final Runnable runSearch=()->refresh(false);
    static void show(Main a){if(!active.containsKey(a))new CatalogScreen(a,null);}
    static void release(Main a){CatalogScreen c=active.remove(a);if(c!=null)c.dismiss();}
    static boolean wasOpen(Bundle state){return state!=null&&state.containsKey(KEY);}
    static void restore(Main a,Bundle state){if(wasOpen(state)&&!active.containsKey(a))new CatalogScreen(a,state.getBundle(KEY));}
    static void save(Main a,Bundle state){
        CatalogScreen c=active.get(a);if(c==null)return;Bundle b=new Bundle();
        b.putInt("tab",c.tab);b.putInt("filter",c.filter);b.putString("query",c.query);
        b.putString("book",c.book);b.putString("queue",c.queue);b.putString("focus",c.focus);
        b.putInt("grade",c.grade);b.putInt("sort",c.sort);b.putInt("status",c.status);b.putInt("source",c.source);
        b.putInt("position",c.list.getFirstVisiblePosition());b.putInt("offset",c.list.getChildCount()==0?0:c.list.getChildAt(0).getTop());
        if(c.selected.size()<=300)b.putStringArrayList("selected",new ArrayList<>(c.selected));
        state.putBundle(KEY,b);
    }
    private CatalogScreen(Main activity,Bundle state){
        a=activity;store=new CatalogStore(a);actions=new CatalogActions(this);
        width=a.getResources().getConfiguration().screenWidthDp;height=a.getResources().getConfiguration().screenHeightDp;
        phone=width<650;wide=width>=930;shortScreen=height<500;
        tab=store.device.getInt("tab",0);queue=store.device.getString("queue",DEFAULT);
        if(state!=null){
            tab=state.getInt("tab");filter=state.getInt("filter");query=state.getString("query","");
            focus=state.getString("focus","");book=state.getString("book","");queue=state.getString("queue",DEFAULT);
            grade=state.getInt("grade",-1);sort=state.getInt("sort");status=state.getInt("status",-1);source=state.getInt("source",-1);
            position=state.getInt("position");offset=state.getInt("offset");
            if(state.getStringArrayList("selected")!=null)selected.addAll(state.getStringArrayList("selected"));selecting=!selected.isEmpty();
        }
        window=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar){
            @Override public void onBackPressed(){back();}
            @Override public void onWindowFocusChanged(boolean focused){
                super.onWindowFocusChanged(focused);
                if(focused)Main.immersive(getWindow());
            }
        };
        active.put(a,this);
        window.setOnDismissListener(d->{handler.removeCallbacks(runSearch);if(active.get(a)==this)active.remove(a);});
        window.setCanceledOnTouchOutside(false);
        build();window.setContentView(root);
        // Do not relayout when a swipe temporarily reveals the system bars.
        // Reserve only the same cutout as practice plus any search keyboard.
        root.setOnApplyWindowInsetsListener((view,insets)->{
            int l=0,t=0,r=0,b=0;
            if(Build.VERSION.SDK_INT>=28&&insets.getDisplayCutout()!=null){
                DisplayCutout cut=insets.getDisplayCutout();
                l=cut.getSafeInsetLeft();t=cut.getSafeInsetTop();r=cut.getSafeInsetRight();b=cut.getSafeInsetBottom();
            }
            if(Build.VERSION.SDK_INT>=30){
                int keyboard=insets.getInsets(WindowInsets.Type.ime()).bottom;
                b=Math.max(b,keyboard);
                // Some IMEs reveal navigation without changing window focus.
                if(keyboardOpen&&keyboard==0)view.post(()->{if(window.isShowing())Main.immersive(window.getWindow());});
                keyboardOpen=keyboard>0;
            }
            view.setPadding(l,t,r,b);return insets;
        });
        Window w=window.getWindow();w.setLayout(-1,-1);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        Main.immersive(w);
        window.show();
        Main.immersive(w);
        if(position>0||offset!=0)list.setSelectionFromTop(position,offset);
    }
    void dismiss(){active.remove(a);handler.removeCallbacks(runSearch);actions.close();window.dismiss();}
    void back(){
        if(selecting){clearSelection();refresh(true);return;}
        if(filter!=ALL||hasFilters()||!query.isEmpty()){navigate(ALL);return;}
        dismiss();a.exitCatalog();
    }
    int dp(int v){return a.dp(v);}
    LinearLayout col(){LinearLayout r=new LinearLayout(a);r.setOrientation(LinearLayout.VERTICAL);return r;}
    LinearLayout line(){LinearLayout r=new LinearLayout(a);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    void weight(LinearLayout parent,View v){parent.addView(v,parent.getOrientation()==1?new LinearLayout.LayoutParams(-1,0,1):new LinearLayout.LayoutParams(0,-2,1));}
    void fill(LinearLayout parent,View v){parent.addView(v,new LinearLayout.LayoutParams(0,-1,1));}
    void space(LinearLayout p,int h){p.addView(new View(a),dp(h),dp(h));}
    void rule(LinearLayout p){View v=new View(a);v.setBackgroundColor(BORDER);p.addView(v,-1,Math.max(1,dp(1)));}
    GradientDrawable bg(int color,boolean edge){GradientDrawable g=a.box(color);if(edge)g.setStroke(Math.max(1,dp(1)),BORDER);return g;}
    TextView text(String s,int size,int color,boolean strong){
        TextView t=a.text(s,size);t.setTextColor(color);pad(t,0,0);t.setIncludeFontPadding(false);
        if(strong)t.setTypeface(Typeface.DEFAULT_BOLD);return t;
    }
    TextView title(String s,int size){TextView t=text(s,size,INK,true);t.setMaxLines(1);t.setEllipsize(TextUtils.TruncateAt.END);return t;}
    Button button(String label,Runnable act,int style){
        Button b=new Button(a);b.setAllCaps(false);b.setText(label);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(44));b.setMinimumHeight(dp(44));
        b.setTextSize(phone?13:14);b.setTypeface(Typeface.DEFAULT_BOLD);b.setMaxLines(2);b.setEllipsize(TextUtils.TruncateAt.END);b.setIncludeFontPadding(false);
        b.setStateListAnimator(null);b.setTextColor(style==1?WHITE:style==4?0xffa13427:style==0?INK:GREEN);
        b.setBackground(bg(style==1?GREEN:style==2?MINT:style==3?WHITE:Color.TRANSPARENT,style==3));
        pad(b,phone?8:12,4);b.setOnClickListener(v->act.run());return b;
    }
    Button icon(String glyph,String desc,Runnable action){Button b=button(glyph,action,0);b.setTextSize(21);pad(b,0,0);b.setContentDescription(desc);return b;}
    LinearLayout strip(LinearLayout p){HorizontalScrollView s=new HorizontalScrollView(a);s.setHorizontalScrollBarEnabled(false);LinearLayout row=line();s.addView(row);p.addView(s,-1,-2);return row;}
    void tag(View v,String key){v.setTag(key);}
    void toast(String s){Toast.makeText(a,s,Toast.LENGTH_SHORT).show();}
    String titleOf(Item m){return titles.get(m.id);}
    // Display-only, never used as a lookup key or written into titles. Group
    // before filtering so the identifier is stable across search and Trash.
    private void markNames(){
        markers.clear();
        Map<String,List<String>> groups=new HashMap<>();
        for(Item item:items)groups.computeIfAbsent(titleOf(item),t->new ArrayList<>()).add(item.id);
        for(List<String> ids:groups.values())if(ids.size()>1){
            Collections.sort(ids);
            Set<Integer> used=new HashSet<>();
            for(String id:ids){
                int n=id.hashCode()&0xfffff;
                while(!used.add(n))n=(n+1)&0xfffff;
                markers.put(id,String.format(Locale.ROOT,"#%05X  ",n));
            }
        }
    }
    String marker(Item m){return markers.getOrDefault(m.id,"");}
    String groupOf(Item m){return m.book.isEmpty()?tr("未归类","Unfiled"):m.book;}
    long recent(Item m){return times.get(m.id);}
    void launch(Item m,boolean resume,boolean proof){dismiss();a.openFromCatalog(m.id,resume,proof);}
    private void build(){
        root=col();tag(root,"catalogRoot");root.setBackgroundColor(WHITE);root.setFocusableInTouchMode(true);root.requestFocus();
        LinearLayout top=line();root.addView(top,-1,-2);pad(top,phone?4:14,6);
        top.addView(icon("‹",tr("返回","Back"),this::back),dp(40),dp(44));
        if(width>=850){top.addView(title(tr("曲库","Library"),20));space(top,16);}
        LinearLayout tabs=line();tabs.setBackground(bg(PALE,false));pad(tabs,3,2);
        if(phone)weight(top,tabs);else top.addView(tabs,dp(width>=900?286:240),-2);
        String[] labels={tr("书架","Books"),tr("练习","Practice"),tr("整理","Manage")};
        for(int j=0;j<labels.length;j++){
            final int i=j;Button b=button(labels[i],()->{tab=i;store.device.edit().putInt("tab",tab).apply();goTab();},0);
            tag(b,"catTab"+i);pad(b,1,1);b.setTextSize(width<375?12:14);weight(tabs,b);
        }
        search=new EditText(a);search.setSingleLine();search.setTextSize(15);search.setText(query);search.setTextColor(INK);search.setHintTextColor(DIM);
        search.setHint(tr("搜索曲名、教材、作曲家、标签…","Title, book, composer or tag…"));search.setBackground(null);pad(search,4,0);search.setGravity(Gravity.CENTER_VERTICAL);search.setIncludeFontPadding(false);
        search.setMinHeight(0);search.setMinimumHeight(0);search.setHeight(dp(42));tag(search,"catSearch");
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);search.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout find=line();find.setBackground(bg(PALE,false));weight(find,search);pad(find,8,0);
        Button clear=icon("×",tr("清空搜索","Clear search"),()->search.setText(""));find.addView(clear,dp(36),dp(40));
        clear.setVisibility(query.isEmpty()?View.INVISIBLE:View.VISIBLE);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){} public void onTextChanged(CharSequence s,int start,int before,int count){} public void afterTextChanged(Editable e){
            query=e.toString();clear.setVisibility(query.isEmpty()?View.INVISIBLE:View.VISIBLE);handler.removeCallbacks(runSearch);clearSelection();handler.postDelayed(runSearch,110);
        }});
        if(!phone){space(top,14);top.addView(find,new LinearLayout.LayoutParams(0,dp(44),1));space(top,6);}
        Button cloud=icon("☁",tr("Nextcloud 同步","Nextcloud sync"),()->{CloudDialog.show(a);});tag(cloud,"catCloud");
        if(wide){cloud.setText("Nextcloud");cloud.setTextSize(14);pad(cloud,12,0);}
        top.addView(cloud,wide?-2:dp(40),dp(44));
        Button add=button(phone?"＋":tr("＋ 新建 / 导入","＋ New / Import"),()->actions.add(),1);tag(add,"catAdd");add.setContentDescription(tr("新建或导入","New or import"));
        if(phone){add.setTextSize(21);pad(add,0,0);}top.addView(add,phone?dp(42):-2,dp(44));
        if(phone){LinearLayout box=col();box.addView(find,-1,dp(44));box.setPadding(dp(12),0,dp(12),dp(7));root.addView(box);}
        rule(root);body=line();weight(root,body);goTab();
    }
    private void goTab(){
        for(int j=0;j<3;j++){
            Button b=root.findViewWithTag("catTab"+j);b.setSelected(tab==j);b.setTextColor(tab==j?GREEN:DIM);b.setBackground(bg(tab==j?WHITE:PALE,tab==j));
        }
        body.removeAllViews();rail=null;context=null;
        if(wide&&tab==0){rail=col();pad(rail,12,16);ScrollView sc=a.scroll(rail);sc.setBackgroundColor(PALE);body.addView(sc,dp(190),-1);}
        main=col();main.setPadding(dp(phone?12:22),dp(shortScreen?3:10),dp(phone?12:22),0);fill(body,main);
        controls=col();main.addView(controls,-1,-2);
        list=new ListView(a);list.setDivider(null);list.setSelector(android.R.color.transparent);list.setVerticalScrollBarEnabled(true);
        tag(list,"catRows");head=col();list.addHeaderView(head,null,false);adapter=new ScoreAdapter();list.setAdapter(adapter);weight(main,list);
        bulk=col();main.addView(bulk,-1,-2);
        if(wide&&tab!=0){context=col();pad(context,18,18);ScrollView sc=a.scroll(context);sc.setBackgroundColor(tab==1?0xfff4f6fc:PALE);body.addView(sc,dp(tab==1?264:294),-1);}
        refresh(false);
    }
    void clearSelection(){selecting=false;selected.clear();}
    boolean hasFilters(){return grade!=-1||status!=-1||source!=-1;}
    void navigate(int section){
        filter=section;clearSelection();grade=status=source=-1;sort=0;focus="";
        search.setText("");handler.removeCallbacks(runSearch);refresh(false);
    }
    void openBook(String name){book=name;navigate(BOOK);}
    void openQueue(String name){queue=name;store.device.edit().putString("queue",queue).apply();navigate(QUEUE);}
    private boolean belongs(Item m,int section){
        if(m.trash||section==BIN)return m.trash&&section==BIN;
        switch(section){case RECENT:return recent(m)>0;case FAV:return m.fav;case CHECK:return m.state==PROOF;
            case DRAFT:return store.drafts.contains(m.id);case QUEUE:return m.lists.contains(queue);case BOOK:return m.book.equals(book);default:return true;}
    }
    void refresh(boolean keep){
        if(!active.containsKey(a))return;
        int first=keep?list.getFirstVisiblePosition():0,top=keep&&list.getChildCount()>0?list.getChildAt(0).getTop():0;
        if(!store.names(false).contains(queue))queue=DEFAULT;
        items.clear();items.addAll(store.all());titles.clear();grades.clear();counts.clear();times.clear();rows.clear();Arrays.fill(totals,0);
        String key=query.trim().toLowerCase(Locale.ROOT);
        for(Item m:items){
            titles.put(m.id,a.displayTitle(m.id));int g=store.db.getInt("grade:"+m.id,0);grades.put(m.id,g);
            times.put(m.id,store.device.getLong("recent:"+m.id,0));
            if(!m.trash)counts.put(m.book,counts.getOrDefault(m.book,0)+1);
            for(int i=0;i<categories.length;i++)if(belongs(m,i))totals[i]++;
            if(!belongs(m,filter)||grade!=-1&&g!=grade||status!=-1&&status!=m.state||source!=-1&&source!=m.src)continue;
            String haystack=titleOf(m)+" "+groupOf(m)+" "+m.composer+" "+m.tags+" "+m.kind+" "+m.op+" "+m.source()+" "+m.number+" "+g+"级";
            if(key.isEmpty()||haystack.toLowerCase(Locale.ROOT).contains(key))rows.add(m);
        }
        markNames();
        Comparator<Item> name=(l,r)->titleOf(l).compareToIgnoreCase(titleOf(r));
        Comparator<Item> order=Comparator.comparingInt((Item m)->m.number==0?Integer.MAX_VALUE:m.number).thenComparing(name);
        if(sort==1)order=Comparator.comparingInt((Item m)->grades.get(m.id)).thenComparing(name);
        else if(sort==2)order=name;
        else if(sort==3||filter==RECENT)order=Comparator.comparingLong((Item m)->recent(m)).reversed().thenComparing(name);
        // Equal titles are independent scores. Also keep their positions stable on reload.
        rows.sort(order.thenComparing(m->m.id));Set<String> visible=new HashSet<>();for(Item m:rows)visible.add(m.id);selected.retainAll(visible);
        if(!visible.contains(focus))focus=rows.isEmpty()?"":rows.get(0).id;
        renderControls();renderHead();renderContext();renderBulk();adapter.notifyDataSetChanged();list.setSelectionFromTop(first,top);
    }
    private void renderControls(){
        controls.removeAllViews();if(rail!=null){rail.removeAllViews();}
        LinearLayout r=rail!=null?rail:strip(controls);
        for(int i=0;i<categories.length;i++){
            final int k=i;Button b=button(categories[i]+(rail==null?"":"   "+totals[i]),()->navigate(k),k==filter?2:0);tag(b,"catGroup"+i);
            if(rail!=null){b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);rail.addView(b,-1,-2);}else r.addView(b);
            if(k==filter&&rail==null)b.post(()->{if(b.isAttachedToWindow())((HorizontalScrollView)r.getParent()).scrollTo(Math.max(0,b.getLeft()-dp(80)),0);});
        }
        if(rail!=null){space(rail,14);rule(rail);space(rail,12);rail.addView(text(tr("我的教材","Books"),13,DIM,true));
            for(String n:store.names(true)){Button b=button(n,()->openBook(n),filter==BOOK&&book.equals(n)?2:0);b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);rail.addView(b,-1,-2);}
            rail.addView(button(tr("＋ 新建教材","＋ New book"),()->actions.group(true,null),0),-1,-2);
        }
        LinearLayout bar=line();controls.addView(bar,-1,-2);
        if(filter==BOOK||filter==QUEUE)bar.addView(icon("‹",tr("全部曲目","All scores"),()->navigate(ALL)),dp(32),dp(44));
        String caption=filter==BOOK?(book.isEmpty()?tr("未归类","Unfiled"):book):filter==QUEUE?listLabel(queue):categories[filter];
        TextView heading=title(caption+"  "+rows.size(),phone?16:19);weight(bar,heading);tag(heading,"catHeading");
        if(filter==BOOK&&!book.isEmpty())bar.addView(icon("⋯",tr("管理教材","Manage book"),()->actions.groupMenu(true,book)),dp(40),dp(44));
        if(filter==QUEUE)bar.addView(button(tr("切换 / 管理","Lists"),()->actions.lists(),0));
        bar.addView(button(tr("筛选","Filter")+(hasFilters()?" •":""),()->actions.filters(),hasFilters()?2:0));
        Button multi=button(selecting?tr("取消","Cancel"):tr("多选","Select"),()->{if(selecting)clearSelection();else selecting=true;refresh(true);},3);tag(multi,"catMulti");bar.addView(multi);
        space(controls,4);rule(controls);
    }
    private void renderHead(){
        head.removeAllViews();boolean home=filter==ALL&&!hasFilters()&&query.isEmpty()&&!selecting;
        if(home&&tab==0){
            List<String> books=store.names(true);if(counts.getOrDefault("",0)>0)books.add("");
            LinearLayout r=line();head.addView(r);weight(r,title(tr("我的教材","My books"),18));
            r.addView(button(tr("＋ 新建教材","＋ New book"),()->actions.group(true,null),0));
            LinearLayout shelf=strip(head);int size=phone?Math.max(128,(width-36)/2):Math.max(166,Math.min(208,(width-(wide?274:82))/4));
            for(int i=0;i<books.size();i++){
                String name=books.get(i);String label=name.isEmpty()?tr("未归类","Unfiled"):name;
                LinearLayout item=col();tag(item,"catBook"+i);item.setContentDescription(label);item.addView(CatalogArt.cover(a,label,i),-1,dp(phone?116:150));
                TextView n=text(counts.getOrDefault(name,0)+tr(" 首曲谱"," scores"),13,DIM,false);n.setGravity(Gravity.CENTER);item.addView(n,-1,dp(32));
                item.setOnClickListener(v->openBook(name));if(!name.isEmpty())item.setOnLongClickListener(v->{actions.groupMenu(true,name);return true;});
                shelf.addView(item,dp(size),-2);space(shelf,12);
            }
            space(head,6);rule(head);
        }
        if(home&&tab==1){
            Item last=null;for(Item m:rows)if(last==null||recent(m)>recent(last))last=m;
            if(last!=null&&recent(last)>0)hero(last);
            if(context==null)head.addView(button(listLabel(queue)+"  "+totals[QUEUE]+"   ›",()->navigate(QUEUE),3),-1,-2);
        }
        if(home&&tab==0&&!shortScreen){LinearLayout section=line();weight(section,title(tr("曲目列表","Scores"),16));section.setMinimumHeight(dp(38));head.addView(section);}
        if(tab==2&&!rows.isEmpty()){
            LinearLayout r=line();r.setBackgroundColor(PALE);head.addView(r,-1,dp(42));
            Button all=icon(selected.size()==rows.size()?"☑":"□",tr("全选","Select all"),this::selectAll);tag(all,"catSelectAll");r.addView(all,dp(44),dp(42));
            weight(r,text(tr("曲名 / 教材","Title / Book"),13,DIM,true));
            if(!phone)r.addView(text(tr("来源","Source"),13,DIM,true),dp(100),-2);
            if(width>=400)r.addView(text(tr("状态","Status"),13,DIM,true),dp(84),-2);
            r.addView(text(tr("操作","Actions"),13,DIM,true),dp(82),-2);
        }
        if(rows.isEmpty()){
            TextView empty=text(!query.isEmpty()||hasFilters()?tr("没有匹配的曲目","No matches"):filter==BIN?tr("回收站是空的","Trash is empty"):filter==QUEUE?tr("在全部曲目中多选，加入这张练习单。","Select scores in All scores and add them to this list."):tr("这里还没有曲谱","No scores here yet"),16,DIM,false);
            empty.setGravity(Gravity.CENTER);pad(empty,12,32);head.addView(empty,-1,-2);
            if(filter==BOOK)head.addView(button(tr("导入这本教材","Import into this book"),()->actions.add(),3));
            else if(filter!=ALL||!query.isEmpty()||hasFilters())head.addView(button(tr("查看全部曲目","Show all scores"),()->navigate(ALL),3));
        }
    }
    private void hero(Item m){
        if(shortScreen){
            LinearLayout compact=line();head.addView(compact);weight(compact,title(marker(m)+titleOf(m),16));
            Button start=button(tr("继续练习","Resume"),()->launch(m,true,false),1);tag(start,"catResume");compact.addView(start);return;
        }
        space(head,10);LinearLayout r=phone?col():line();r.setBackground(bg(0xffeaf0fd,false));pad(r,16,14);head.addView(r,-1,-2);
        LinearLayout copy=col();if(phone)r.addView(copy,-1,-2);else weight(r,copy);
        int bar=store.device.getInt("bar:"+m.id,0)+1;
        copy.addView(text(tr("上次停在第 "+bar+" 小节","Last position: bar "+bar),14,0xff305686,false));space(copy,5);
        copy.addView(title(titleOf(m),phone?19:22));copy.addView(text(marker(m)+groupOf(m),14,DIM,false));space(copy,10);
        Button start=button(tr("继续练习","Resume"),()->launch(m,true,false),1);tag(start,"catResume");start.setBackground(bg(0xff234981,false));copy.addView(start);
        space(r,10);View music=CatalogArt.preview(a,m.id,false);
        if(phone)r.addView(music,-1,dp(98));else r.addView(music,new LinearLayout.LayoutParams(0,dp(116),1));
        space(head,12);
    }
    void renderContext(){
        if(context==null)return;context.removeAllViews();
        if(tab==1){
            context.addView(title(listLabel(queue),19));context.addView(button(tr("切换 / 管理练习单","Manage lists"),()->actions.lists(),0));rule(context);
            ArrayList<Item> members=new ArrayList<>();for(Item m:items)if(belongs(m,QUEUE))members.add(m);
            members.sort(Comparator.comparingInt((Item m)->m.number==0?Integer.MAX_VALUE:m.number).thenComparing(this::titleOf,String.CASE_INSENSITIVE_ORDER).thenComparing(m->m.id));
            int i=0;for(Item m:members){
                LinearLayout r=line();context.addView(r,-1,-2);r.addView(text(String.valueOf(++i)+"  ",17,DIM,true));
                Button open=button(marker(m)+titleOf(m),()->actions.details(m),0);open.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);weight(r,open);
                r.addView(icon("−",tr("移出练习单","Remove from list"),()->actions.membership(Collections.singleton(m.id),queue,false)),dp(40),dp(48));rule(context);
                if(i==12)break;
            }
            space(context,12);context.addView(button(tr("查看练习单","View list")+"  "+totals[QUEUE],()->navigate(QUEUE),3),-1,-2);
            space(context,12);context.addView(text(tr("从练习单移除不会删除原谱。","Removing a score from a list keeps the original."),13,DIM,false));
        }else if(selecting){context.addView(title(tr("批量整理","Organize"),20));space(context,14);context.addView(text(tr("已选 ","Selected: ")+selected.size(),16,GREEN,true));}
        else for(Item m:rows)if(m.id.equals(focus)){actions.detailContent(context,m);break;}
    }
    void selectAll(){if(rows.isEmpty())return;if(selected.size()==rows.size())clearSelection();else{selecting=true;for(Item m:rows)selected.add(m.id);}refresh(true);}
    void toggle(String id){if(!selected.add(id))selected.remove(id);selecting=true;refresh(true);}
    void renderBulk(){
        bulk.removeAllViews();if(!selecting)return;
        LinearLayout r=strip(bulk);r.setBackgroundColor(MINT);
        r.addView(button((selected.size()==rows.size()&&!rows.isEmpty()?tr("全不选","None"):tr("全选","All"))+"  "+selected.size(),this::selectAll,2));
        if(filter!=BIN){
            r.addView(button(tr("归入教材","Move to book"),()->actions.move(),0));
            r.addView(button(tr("加入练习单","Add to list"),()->actions.chooseQueue(selected),0));
            if(filter==QUEUE)r.addView(button(tr("移出练习单","Remove from list"),()->actions.membership(selected,queue,false),0));
            r.addView(button(tr("更改状态","Set status"),()->actions.setState(),0));
        }
        r.addView(button(filter==BIN?tr("恢复","Restore"):tr("移至回收站","Move to trash"),()->actions.trash(selected,filter!=BIN),filter==BIN?1:4));
    }
    private final class ScoreAdapter extends BaseAdapter {
        public int getCount(){return rows.size();}
        public Item getItem(int i){return rows.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View convert,ViewGroup parent){
            Item m=rows.get(i);LinearLayout outer=col(),r=line();outer.addView(r,-1,-2);rule(outer);pad(r,2,7);tag(outer,"catRow:"+m.id);
            boolean checked=selected.contains(m.id),manage=tab==2;
            if(checked||manage&&context!=null&&!selecting&&focus.equals(m.id))r.setBackgroundColor(MINT);
            if(selecting||manage){Button check=icon(checked?"☑":"□",tr("选择 ","Select ")+marker(m)+titleOf(m),()->toggle(m.id));tag(check,"catCheck:"+m.id);r.addView(check,dp(42),dp(48));}
            else if(width>=460){r.addView(CatalogArt.preview(a,m.id,true),dp(80),dp(52));space(r,12);}
            LinearLayout desc=col();weight(r,desc);desc.setMinimumHeight(dp(54));desc.setGravity(Gravity.CENTER_VERTICAL);
            String prefix=m.number==0||titleOf(m).matches("^(第\\s*"+m.number+"\\s*首|"+m.number+"[.、 ]).*" )?"":m.number+". ";desc.addView(title(prefix+titleOf(m),phone?15:16));space(desc,4);
            int g=grades.get(m.id);String label=states()[m.state];
            String meta=marker(m)+groupOf(m)+(g==0?"":"   "+tr(g+" 级","Grade "+g))+(store.drafts.contains(m.id)?tr("   草稿","   Draft"):"");
            boolean duet=a.getSharedPreferences("violin_score_v1",0).getString(m.id,"").contains("\"duetPart\":");
            if(duet){
                String part=store.device.getBoolean("piano:"+m.id,false)?tr("钢琴","Piano"):tr("小提琴","Violin");
                int bar=store.device.getInt("bar:"+m.id,-1);
                meta=tr("双分谱","Duet")+" · "+part+(bar<0?"":" · "+Main.barLabel(bar+1))+"   "+meta;
            }
            if(width<400)meta+="   "+label;
            TextView sub=text(meta,13,DIM,false);tag(sub,"catMeta:"+m.id);sub.setSingleLine();sub.setEllipsize(TextUtils.TruncateAt.END);desc.addView(sub);
            if(manage&&!phone)r.addView(text(m.source(),13,DIM,false),dp(100),-2);
            if(width>=400){TextView status=text(label,12,m.state==PROOF?0xff854708:GREEN,true);status.setBackground(bg(m.state==PROOF?0xffffefda:MINT,false));status.setGravity(Gravity.CENTER);r.addView(status,dp(78),dp(28));space(r,4);}
            if(!m.trash&&!selecting){Button star=icon(m.fav?"★":"☆",m.fav?tr("取消收藏","Unfavorite"):tr("收藏","Favorite"),()->{store.change(Collections.singleton(m.id),v->v.fav=!v.fav);refresh(true);});star.setTextColor(m.fav?0xffa9630f:DIM);tag(star,"catFav:"+m.id);r.addView(star,dp(42),dp(46));}
            if(!selecting)r.addView(icon("⋯",tr("详情","Details"),()->actions.details(m)),dp(40),dp(46));
            outer.setOnLongClickListener(v->{toggle(m.id);return true;});
            outer.setOnClickListener(v->{if(selecting)toggle(m.id);else if(manage&&context!=null){focus=m.id;notifyDataSetChanged();renderContext();}
                else if(m.trash||manage)actions.details(m);else launch(m,tab==1||duet,m.state==PROOF&&store.db.getInt("photos:"+m.id,0)>0);});
            return outer;
        }
    }
}
