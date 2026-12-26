package tw.local.orbitphone;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.text.method.PasswordTransformationMethod;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import static java.nio.charset.StandardCharsets.UTF_8;
import static tw.local.orbitphone.Style.*;
import tw.local.orbitphone.PhraseStore.Item;

public final class PhraseScreen extends Activity {
    static final int PICK_PHRASE=2;
    static final String EXTRA_PHRASE="tw.local.orbitphone.PHRASE";
    private static final int IMPORT=1, EXPORT=2, RESTORE=3, BACKUP=4, LIMIT=1024*1024;
    private static final long RETRY_MS=5000;
    private static final Executor IO=Executors.newSingleThreadExecutor();
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private Style ui;
    private LinearLayout root,body;
    private ListView list;
    private TextView status,notice,summary,empty;
    private EditText name,text,category;
    private CheckBox pin,hidden;
    private Button manage;
    private AlertDialog dialog;
    private Session state;

    static final class Draft {
        final Item original;
        String text,name,category;
        boolean pinned,hidden;
        Draft(Item item){
            original=item;
            text=item==null?"":item.text;
            name=item==null?"":item.name;
            pinned=item!=null&&item.pinned;
            category=item==null?"":item.category;
            hidden=item!=null&&item.hidden;
        }
        static Draft duplicate(Item item){
            Draft copy=new Draft(null);
            copy.name=item.name;
            copy.text=item.text;
            copy.category=item.category;
            copy.hidden=item.hidden;
            copy.pinned=item.pinned;
            return copy;
        }
        boolean dirty(){
            return original==null?!text.isEmpty()||!name.isEmpty()||pinned||hidden||!category.isEmpty():
                !text.equals(original.text)||!name.equals(original.name)||pinned!=original.pinned||
                !category.equals(original.category)||hidden!=original.hidden;
        }
        String validate(List<Item> items){
            if(text.codePoints().allMatch(c->Character.isWhitespace(c)||Character.isSpaceChar(c)))
                return "請輸入字串內容。";
            for(Item item:items)if(item!=original&&item.text.equals(text))
                return "已有相同內容，請直接編輯原本的字串。";
            return null;
        }
        void apply(List<Item> items){
            if(original==null)items.add(new Item(text,name.trim(),pinned,category.trim(),hidden));
            else items.set(items.indexOf(original),original.with(text,name.trim(),pinned,category.trim(),hidden));
        }
    }

    enum Order {
        MANUAL("手動排序"), PINNED("已置頂"), RECENT("最近使用"), FREQUENT("使用次數");
        final String label;
        Order(String label){this.label=label;}
    }
    static final class Filters {
        String query="",category;
        Order order=Order.MANUAL;
        List<Item> apply(List<Item> items,boolean masked){
            String term=query.trim().toLowerCase(Locale.ROOT);
            List<Item> result=new ArrayList<>();
            for(Item item:items){
                if(category!=null&&!item.category.equals(category))continue;
                if(order==Order.PINNED&&!item.pinned)continue;
                if(!term.isEmpty()&&!item.category.toLowerCase(Locale.ROOT).contains(term)){
                    if(masked||item.hidden)continue;
                    if(!item.name.toLowerCase(Locale.ROOT).contains(term)&&
                       !item.text.toLowerCase(Locale.ROOT).contains(term))continue;
                }
                result.add(item);
            }
            if(order==Order.RECENT)result.sort((a,b)->Long.compare(b.recent,a.recent));
            if(order==Order.FREQUENT)result.sort((a,b)->Long.compare(b.uses,a.uses));
            return result;
        }
        boolean manual(){return order==Order.MANUAL||order==Order.PINNED;}
    }

    private interface Job { String run(Context app,PhraseStore store)throws IOException; }
    private static final class ReadFailure extends IOException {
        ReadFailure(IOException failure){super(failure.getMessage(),failure);}
    }

    // Only the worker owns the mutable store while busy. Never retain a View across rotation.
    private static final class Session {
        PhraseScreen visible;
        PhraseStore store;
        Draft draft;
        final Filters filters=new Filters();
        final Set<String> selected=new HashSet<>();
        boolean busy,failed,selecting;
        int scroll,picker,offset;
        byte[] output;
        String exported;
        Consumer<PhraseScreen> next;
        Map<Integer,Item> removed;
        String message="",delivery="";
        void submit(Context app,Job job,String failure,Consumer<PhraseScreen> success){
            if(busy)return;
            busy=true;
            if(visible!=null)visible.render();
            IO.execute(()->{
                PhraseStore current=store;
                String result;
                boolean error=false;
                try{
                    if(current==null)current=PhraseStore.load(app);
                    result=job.run(app,current);
                }catch(IOException|RuntimeException bad){
                    result=bad instanceof ReadFailure?"讀取失敗："+bad.getMessage():failure;
                    error=true;
                }
                PhraseStore loaded=current;
                String note=result;
                boolean rejected=error;
                MAIN.post(()->{
                    store=loaded;
                    busy=false;
                    failed=rejected;
                    message=note;
                    if(!failed){
                        draft=null;
                        next=success;
                    }
                    if(visible!=null){
                        visible.refresh();
                        visible.resumeScreen();
                    }
                });
            });
        }
    }

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        state=(Session)getLastNonConfigurationInstance();
        if(state==null)state=new Session();
        ui=new Style(this);
        root=new LinearLayout(this){
            @Override protected void onMeasure(int w,int h){
                int width=Math.min(MeasureSpec.getSize(w),ui.dp(MAX_WIDTH));
                super.onMeasure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),h);
            }
        };
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad=ui.dp(LG);
        root.setPadding(pad,ui.dp(SM),pad,ui.dp(SM));
        FrameLayout frame=new FrameLayout(this);
        frame.addView(root,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER_HORIZONTAL));
        setContentView(frame);
        if(state.store==null&&!state.busy)load();
    }
    private void load(){
        state.submit(getApplicationContext(),(app,store)->"","無法讀取手機清單，請重試。",null);
    }
    @Override protected void onStart(){
        super.onStart();
        state.visible=this;
        refresh();
        resumeScreen();
    }
    private void resumeScreen(){
        Consumer<PhraseScreen> next=state.next;
        state.next=null;
        render();
        if(next!=null)next.accept(this);
    }
    @Override protected void onStop(){
        capture();
        state.visible=null;
        generation++;
        MAIN.removeCallbacks(poll);
        if(dialog!=null)dialog.dismiss();
        super.onStop();
    }
    @Override public Object onRetainNonConfigurationInstance(){return state;}

    private void capture(){
        if(text!=null&&state.draft!=null){
            state.draft.name=name.getText().toString();
            state.draft.text=text.getText().toString();
            state.draft.pinned=pin.isChecked();
            state.draft.category=category.getText().toString();
            state.draft.hidden=hidden.isChecked();
        }else if(list!=null&&list.getChildCount()>0){
            state.offset=list.getFirstVisiblePosition();
            state.scroll=list.getChildAt(0).getTop();
        }
    }
    private void render(){
        root.removeAllViews();
        body=root;
        list=null;
        text=name=category=null;
        boolean editing=state.draft!=null;
        if(editing||state.busy||state.store==null){
            String title=editing?(state.draft.original==null?"新增字串":"編輯字串"):"常用字串";
            ui.add(root,ui.line(title,TITLE,WHITE),0);
        }else toolbar();
        notice=ui.line(state.busy?"處理中…":state.message,BODY,state.failed?WARNING:SUCCESS);
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.add(root,notice,SM);
        notice.setVisibility(notice.length()==0?View.GONE:View.VISIBLE);
        if(state.busy)return;
        if(state.store==null){add("重新載入",true,v->load());return;}
        if(editing){
            ScrollView page=new ScrollView(this);
            body=new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            page.addView(body);
            root.addView(page,new LinearLayout.LayoutParams(-1,0,1));
            editor(state.draft);
        }else library();
        if(notice.length()>0)notice.announceForAccessibility(notice.getText());
    }
    private Button add(String label,boolean primary,View.OnClickListener click){
        Button button=ui.button(label,primary,click);
        ui.add(body,button,SM);
        return button;
    }
    private void row(View... views){
        LinearLayout line=new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setBaselineAligned(false);
        for(View view:views){
            boolean fixed=view instanceof Button;
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(fixed?-2:0,-2,fixed?0:1);
            if(line.getChildCount()>0)lp.leftMargin=ui.dp(SM);
            line.addView(view,lp);
        }
        ui.add(body,line,SM);
    }
    private Button compact(String title,boolean primary,View.OnClickListener click){
        Button button=ui.button(title,primary,click);
        button.setMinimumWidth(ui.dp(TOUCH));
        button.setMinWidth(ui.dp(TOUCH));
        button.setPadding(ui.dp(SM),ui.dp(SM),ui.dp(SM),ui.dp(SM));
        return button;
    }
    private void toolbar(){
        summary=ui.line("",BODY,WHITE);
        summary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        if(state.selecting){
            manage=compact("管理",true,v->batch());
            row(summary,compact("全選",false,v->{
                for(Item item:shown)state.selected.add(item.id);
                rows.notifyDataSetChanged();
                counts();
            }),manage,compact("取消",false,v->select(false)));
        }else{
            row(ui.line("常用字串",SECTION,WHITE),compact("多選",false,v->select(true)),
                compact("更多",false,v->more()),compact("新增",true,v->edit(new Draft(null))));
        }
    }
    private void counts(){
        if(state.selecting){
            summary.setText("已選 "+state.selected.size()+" 筆");
            manage.setEnabled(!state.selected.isEmpty());
        }else summary.setText(shown.size()+" 筆 · 點選加入草稿"+(state.store.masked?" · 已遮罩":""));
    }
    private List<Item> shown;
    private BaseAdapter rows;
    private void library(){
        Filters filters=state.filters;
        EditText search=ui.field("搜尋別名或內容",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                EditorInfo.IME_ACTION_SEARCH,false);
        search.setContentDescription("搜尋別名、可見內容或分類");
        search.setText(filters.query);
        Button filter=compact("分類",false,v->categories());
        if(filters.category!=null)filter.setText(filters.category.isEmpty()?"未分類":filters.category);
        filter.setMaxLines(1);
        filter.setMaxWidth(ui.dp(TOUCH*2));
        filter.setEllipsize(TextUtils.TruncateAt.END);
        filter.setContentDescription("篩選分類："+(filters.category==null?"全部":filter.getText()));
        row(search,filter);
        Button sort=compact(filters.order.label,false,v->orders());
        if(state.selecting)row(ui.line("符合條件的字串",NOTE,MUTED),sort);
        else row(summary,sort);
        if(state.removed!=null){
            Button undo=compact("復原刪除",false,v->undo());
            row(ui.line("已刪除 "+state.removed.size()+" 筆",BODY,WARNING),undo);
        }
        list=new ListView(this);
        list.setItemsCanFocus(true);
        list.setDivider(null);
        list.setDividerHeight(ui.dp(SM));
        list.setOnDragListener(this::drag);
        root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        empty=ui.line("",BODY,MUTED);
        empty.setGravity(Gravity.CENTER);
        root.addView(empty,new LinearLayout.LayoutParams(-1,0,1));
        list.setEmptyView(empty);
        shown=filters.apply(state.store.items,state.store.masked);
        rows=new BaseAdapter(){
            public int getCount(){return shown.size();}
            public Item getItem(int i){return shown.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View recycled,ViewGroup parent){return entry(getItem(i),i);}
        };
        list.setAdapter(rows);
        updateResults();
        if(!shown.isEmpty())list.setSelectionFromTop(Math.min(state.offset,shown.size()-1),state.scroll);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable s){
                if(state.busy||list==null||!search.isAttachedToWindow())return;
                filters.query=s.toString();
                shown=filters.apply(state.store.items,state.store.masked);
                rows.notifyDataSetChanged();
                list.setSelection(0);
                updateResults();
            }
        });
    }
    private void updateResults(){
        counts();
        empty.setText(state.store.items.isEmpty()?"按「新增」建立第一筆字串，或從「更多」匯入備份。":
            "沒有符合的字串。請更換分類、排序或搜尋詞。\n遮罩中的內容不會被搜尋。");
    }
    private void categories(){
        List<String> labels=new ArrayList<>(),values=new ArrayList<>();
        values.add(null);
        labels.add("全部分類");
        Set<String> unique=new LinkedHashSet<>();
        for(Item item:state.store.items)unique.add(item.category);
        for(String value:unique){
            values.add(value);
            labels.add(value.isEmpty()?"未分類":value);
        }
        show(new AlertDialog.Builder(this).setTitle("篩選分類").setSingleChoiceItems(
            labels.toArray(new String[0]),values.indexOf(state.filters.category),(d,i)->{
                d.dismiss();
                state.filters.category=values.get(i);
                resetResults();
            }));
    }
    private void orders(){
        List<String> labels=new ArrayList<>();
        for(Order order:Order.values())labels.add(order.label);
        show(new AlertDialog.Builder(this).setTitle("顯示方式").setSingleChoiceItems(
            labels.toArray(new String[0]),state.filters.order.ordinal(),(d,i)->{
                d.dismiss();
                state.filters.order=Order.values()[i];
                resetResults();
            }));
    }
    private void resetResults(){
        state.offset=state.scroll=0;
        state.message="";
        render();
    }
    private View entry(Item item,int position){
        boolean masked=state.store.masked||item.hidden;
        String label=(item.pinned?"置頂 · ":"")+(item.category.isEmpty()?"":item.category+" · ")+
            (masked?"第 "+(position+1)+" 筆 · 已遮罩":PhraseStore.display(item,false));
        if(state.filters.order==Order.FREQUENT)label+=" · "+item.uses+" 次";
        if(state.selecting){
            CheckBox choice=check(label,state.selected.contains(item.id));
            choice.setMaxLines(3);
            choice.setEllipsize(TextUtils.TruncateAt.END);
            choice.setOnCheckedChangeListener((v,checked)->{
                if(checked)state.selected.add(item.id);else state.selected.remove(item.id);
                counts();
            });
            return choice;
        }
        LinearLayout line=new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        Button entry=ui.button(label,false,v->use(item));
        entry.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        entry.setMaxLines(3);
        entry.setEllipsize(TextUtils.TruncateAt.END);
        entry.setContentDescription(label+"，加入首頁草稿");
        line.addView(entry,new LinearLayout.LayoutParams(0,-2,1));
        Button options=compact("管理",false,v->options(item,position));
        String hint="管理第 "+(position+1)+" 筆";
        if(state.filters.manual()){
            hint+="，長按拖曳排序";
            options.setOnLongClickListener(v->v.startDragAndDrop(ClipData.newPlainText("排序",""),
                new View.DragShadowBuilder(v),item,0));
        }
        options.setContentDescription(hint);
        options.setTooltipText(hint);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
        lp.leftMargin=ui.dp(SM);
        line.addView(options,lp);
        return line;
    }
    private void select(boolean enabled){
        capture();
        state.selected.clear();
        state.selecting=enabled;
        state.message="";
        render();
    }
    private View dropTarget;
    private boolean drag(View view,DragEvent event){
        if(!(event.getLocalState() instanceof Item)||state.busy||state.selecting||view!=list)return false;
        Item item=(Item)event.getLocalState();
        if(event.getAction()==DragEvent.ACTION_DRAG_STARTED)return state.filters.manual()&&shown.contains(item);
        if(dropTarget!=null){dropTarget.setAlpha(1);dropTarget=null;}
        if(event.getAction()!=DragEvent.ACTION_DRAG_LOCATION&&event.getAction()!=DragEvent.ACTION_DROP)return true;
        int y=(int)event.getY();
        int index=list.pointToPosition((int)event.getX(),y);
        if(event.getAction()==DragEvent.ACTION_DROP){
            if(index<0||index>=shown.size())return false;
            Item target=shown.get(index);
            if(item.pinned!=target.pinned){
                Toast.makeText(this,"請在同一個置頂群組內移動。",Toast.LENGTH_SHORT).show();
                return false;
            }
            if(item!=target)move(item,target);
        }else{
            if(index>=0&&index<shown.size()&&shown.get(index).pinned==item.pinned){
                dropTarget=list.getChildAt(index-list.getFirstVisiblePosition());
                if(dropTarget!=null)dropTarget.setAlpha(.7f);
            }
            int edge=ui.dp(XL);
            if(y<edge)list.scrollListBy(-ui.dp(SM));
            else if(y>list.getHeight()-edge)list.scrollListBy(ui.dp(SM));
        }
        return true;
    }
    private void move(Item item,Item target){
        List<Item> visible=new ArrayList<>(shown);
        int from=visible.indexOf(item),to=visible.indexOf(target);
        if(from<0||to<0||item.pinned!=target.pinned)return;
        visible.add(to,visible.remove(from));
        save(s->reorder(s.items,visible));
    }
    // Reorder only the matching slots; a category filter must not move unrelated rows.
    static void reorder(List<Item> items,List<Item> visible){
        Set<Item> moving=new HashSet<>(visible);
        int next=0;
        for(int i=0;i<items.size();i++)if(moving.contains(items.get(i)))items.set(i,visible.get(next++));
    }
    static List<Item> selected(List<Item> items,Set<String> ids){
        List<Item> result=new ArrayList<>();
        for(Item item:items)if(ids.contains(item.id))result.add(item);
        return result;
    }
    private void batch(){
        List<Item> items=selected(state.store.items,state.selected);
        if(items.isEmpty())return;
        menu("管理已選的 "+items.size()+" 筆",Arrays.asList("同步到電視","置頂","取消置頂",
                "遮罩內容","取消遮罩","刪除"),
            Arrays.asList(()->choose(items),()->mark(items,true,null),()->mark(items,false,null),
                ()->mark(items,null,true),()->mark(items,null,false),()->delete(items)));
    }
    private void mark(List<Item> items,Boolean pinned,Boolean hidden){
        Set<Item> chosen=new HashSet<>(items);
        save(s->s.items.replaceAll(item->chosen.contains(item)?item.with(item.text,item.name,
            pinned==null?item.pinned:pinned,item.category,hidden==null?item.hidden:hidden):item));
    }
    private void delete(List<Item> items){
        confirm("刪除 "+items.size()+" 筆字串？","只會從手機移除。下一次刪除前可在此頁復原，電視與待傳送項目不受影響。","刪除",()->{
            Set<Item> chosen=new HashSet<>(items);
            Map<Integer,Item> removed=new LinkedHashMap<>();
            for(int i=0;i<state.store.items.size();i++){
                Item item=state.store.items.get(i);
                if(chosen.contains(item))removed.put(i,item);
            }
            save(s->s.items.removeAll(chosen),screen->{
                screen.state.removed=removed;
                screen.select(false);
            });
        });
    }
    static void restoreRemoved(List<Item> items,Map<Integer,Item> removed){
        for(Map.Entry<Integer,Item> entry:removed.entrySet())
            items.add(Math.min(entry.getKey(),items.size()),entry.getValue());
    }
    private void undo(){
        Map<Integer,Item> removed=state.removed;
        save(s->restoreRemoved(s.items,removed),screen->{
            screen.state.removed=null;
            screen.state.message="已復原 "+removed.size()+" 筆。";
            screen.render();
        });
    }
    private void options(Item item,int index){
        List<Item> one=Collections.singletonList(item);
        ArrayList<String> labels=new ArrayList<>();
        ArrayList<Runnable> actions=new ArrayList<>();
        labels.add("加入首頁草稿");actions.add(()->use(item));
        labels.add("編輯");actions.add(()->edit(new Draft(item)));
        labels.add("複製為新字串");actions.add(()->edit(Draft.duplicate(item)));
        labels.add("同步到電視");actions.add(()->choose(one));
        labels.add(item.pinned?"取消置頂":"置頂");
        actions.add(()->mark(one,!item.pinned,null));
        labels.add(item.hidden?"取消個別遮罩":"個別遮罩");
        actions.add(()->mark(one,null,!item.hidden));
        if(state.filters.manual())for(int step:new int[]{-1,1}){
            int to=index+step;
            if(to<0||to>=shown.size()||shown.get(to).pinned!=item.pinned)continue;
            labels.add(step<0?"上移":"下移");
            actions.add(()->move(item,shown.get(to)));
        }
        labels.add("刪除");
        actions.add(()->delete(one));
        menu("第 "+(index+1)+" 筆字串",labels,actions);
    }
    private void edit(Draft draft){
        capture();
        state.draft=draft;
        state.message=draft.original==null&&!draft.text.isEmpty()?"請修改內容後另存新字串。":"";
        state.failed=false;
        render();
    }
    private void use(Item item){
        if(item.text.getBytes(UTF_8).length>Home.LIMIT){
            show(new AlertDialog.Builder(this).setTitle("字串超出傳送上限")
                .setMessage("請先縮短內容至 "+Home.LIMIT+" 位元組以內。首頁草稿未變更。"));
            return;
        }
        Runnable append=()->save(s->s.items.set(s.items.indexOf(item),item.used(System.currentTimeMillis())),screen->{
            screen.setResult(RESULT_OK,new Intent().putExtra(EXTRA_PHRASE,item.text));
            screen.finish();
        });
        if(item.hidden||state.store.masked)confirm("將原文加入草稿？",
            "首頁會顯示未遮罩的內容，接在原有草稿之後。按下傳送才會送到電視。","加入草稿",append);
        else append.run();
    }
    private static final ActionMode.Callback NO_SELECTION_MENU=new ActionMode.Callback(){
        public boolean onCreateActionMode(ActionMode mode,Menu menu){return false;}
        public boolean onPrepareActionMode(ActionMode mode,Menu menu){return false;}
        public boolean onActionItemClicked(ActionMode mode,MenuItem item){return false;}
        public void onDestroyActionMode(ActionMode mode){}
    };
    @Override public boolean dispatchKeyShortcutEvent(KeyEvent event){
        int key=event.getKeyCode();
        if(state.draft!=null&&event.isCtrlPressed()&&
                (key==KeyEvent.KEYCODE_C||key==KeyEvent.KEYCODE_X||key==KeyEvent.KEYCODE_INSERT))return true;
        return super.dispatchKeyShortcutEvent(event);
    }
    private EditText field(String label,String initial,boolean multi){
        int type=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|
            (multi?InputType.TYPE_TEXT_FLAG_MULTI_LINE:0);
        EditText input=ui.field("",type,multi?EditorInfo.IME_ACTION_NONE:EditorInfo.IME_ACTION_NEXT,multi);
        TextView heading=ui.line(label,BODY,MUTED);
        heading.setLabelFor(input.getId());
        ui.add(body,heading,LG);
        input.setText(initial);
        input.setLongClickable(false);
        input.setCustomSelectionActionModeCallback(NO_SELECTION_MENU);
        input.setCustomInsertionActionModeCallback(NO_SELECTION_MENU);
        input.setOnKeyListener((v,key,e)->key==KeyEvent.KEYCODE_COPY||key==KeyEvent.KEYCODE_CUT||
            (e.isCtrlPressed()&&(key==KeyEvent.KEYCODE_C||key==KeyEvent.KEYCODE_X||key==KeyEvent.KEYCODE_INSERT))||
            (e.isShiftPressed()&&key==KeyEvent.KEYCODE_FORWARD_DEL));
        input.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public boolean performAccessibilityAction(View host,int action,Bundle args){
                if(action==android.view.accessibility.AccessibilityNodeInfo.ACTION_COPY||
                   action==android.view.accessibility.AccessibilityNodeInfo.ACTION_CUT)return false;
                return super.performAccessibilityAction(host,action,args);
            }
        });
        ui.add(body,input,XS);
        return input;
    }
    private CheckBox check(String label,boolean checked){
        CheckBox box=new CheckBox(this);
        box.setText(label);
        box.setTextSize(BODY);
        box.setTextColor(WHITE);
        box.setMinHeight(ui.dp(TOUCH));
        box.setChecked(checked);
        return box;
    }
    private void editor(Draft draft){
        name=field("別名（選填）",draft.name,false);
        category=field("分類（選填）",draft.category,false);
        text=field("字串內容",draft.text,true);
        CheckBox hide=check("編輯時隱藏輸入內容",false);
        hide.setOnCheckedChangeListener((v,hidden)->{
            for(EditText field:new EditText[]{name,text}){
                int cursor=field.getSelectionStart();
                field.setTransformationMethod(hidden?PasswordTransformationMethod.getInstance():null);
                if(cursor>=0)field.setSelection(cursor);
            }
        });
        hide.setChecked(state.store.masked||draft.hidden);
        ui.add(body,hide,SM);
        hidden=check("在清單中遮罩這筆字串",draft.hidden);
        ui.add(body,hidden,0);
        pin=check("置頂",draft.pinned);
        ui.add(body,pin,0);
        row(ui.button("取消",false,v->onBackPressed()),ui.button("儲存",true,v->{
            capture();
            String problem=draft.validate(state.store.items);
            if(problem!=null){text.requestFocus();text.setError(problem);return;}
            save(s->draft.apply(s.items));
        }));
    }
    @Override public void onBackPressed(){
        if(state.busy&&state.draft!=null)return;
        if(state.draft==null){
            if(state.selecting&&!state.busy)select(false);else super.onBackPressed();
            return;
        }
        capture();
        if(state.draft.dirty())confirm("捨棄未儲存的變更？","返回清單後無法復原這次編輯。","捨棄",this::discard);
        else discard();
    }
    private void discard(){state.draft=null;state.message="";render();}

    private void runJob(Job job,String failure){
        capture();
        state.submit(getApplicationContext(),job,failure,null);
    }
    private void save(Consumer<PhraseStore> change){save(change,null);}
    private void save(Consumer<PhraseStore> change,Consumer<PhraseScreen> success){
        capture();
        state.submit(getApplicationContext(),(app,s)->{
            ArrayList<Item> before=new ArrayList<>(s.items);
            boolean masked=s.masked;
            try{
                change.accept(s);
                s.save();
            }catch(IOException|RuntimeException failure){
                s.items.clear();
                s.items.addAll(before);
                s.masked=masked;
                throw failure;
            }
            return "已儲存。";
        },"未能儲存。請確認內容不重複，若清單已變更請重新開啟。",success);
    }
    private void show(AlertDialog.Builder builder){
        if(state.visible!=this||state.busy)return;
        dialog=builder.setNegativeButton("取消",null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }
    private void confirm(String title,String message,String yes,Runnable action){
        show(new AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setPositiveButton(yes,(d,i)->{if(d==dialog&&dialog.isShowing()&&state.visible==this)action.run();}));
    }
    private void menu(String title,List<String> labels,List<Runnable> actions){
        show(new AlertDialog.Builder(this).setTitle(title).setItems(labels.toArray(new String[0]),
            (d,i)->{if(d==dialog&&dialog.isShowing()&&state.visible==this)actions.get(i).run();}));
    }

    private final Runnable poll=this::refresh;
    private List<PairStore.Pair> pairs;
    private volatile int generation;
    private void refresh(){
        MAIN.removeCallbacks(poll);
        int ticket=++generation;
        Context app=getApplicationContext();
        IO.execute(()->{
            if(ticket!=generation)return;
            List<PairStore.Pair> list=null;
            String info;
            try{
                PhraseSync.retry(app);
                list=PairStore.listOrNull(app);
                info=PhraseSync.status(app);
                if(list==null)info="無法讀取配對。\n"+info;
                else if(list.isEmpty())info="尚未配對。可回首頁掃碼配對電視。\n"+info;
                else if(TextUtils.isEmpty(info))info="已配對 "+list.size()+" 台電視。";
            }catch(RuntimeException unavailable){info="暫時無法取得電視狀態。";}
            String message=info;
            List<PairStore.Pair> targets=list;
            MAIN.post(()->{
                if(state.visible!=this||ticket!=generation)return;
                pairs=targets;
                state.delivery=message;
                if(status!=null&&!message.contentEquals(status.getText()))status.setText(message);
                MAIN.postDelayed(poll,RETRY_MS);
            });
        });
    }
    private static String target(PairStore.Pair pair,int index){
        return (index+1)+" · "+pair.name+(pair.host.isEmpty()?"":"（"+pair.host+"）");
    }
    private void more(){
        List<String> labels=new ArrayList<>();
        List<Runnable> actions=new ArrayList<>();
        if(!state.store.items.isEmpty()){
            labels.add(state.store.masked?"解除全域遮罩":"遮罩全部內容");
            actions.add(()->save(s->s.masked=!s.masked));
            labels.add("同步全部到電視（"+state.store.items.size()+" 筆）");
            actions.add(()->choose(new ArrayList<>(state.store.items)));
        }
        labels.add("從電視讀取");actions.add(()->television(true));
        labels.add("傳送狀態與取消");actions.add(this::delivery);
        labels.add("備份與還原");actions.add(this::files);
        labels.add("返回首頁");actions.add(this::finish);
        menu("更多操作",labels,actions);
    }
    private List<PairStore.Pair> targets(){
        List<PairStore.Pair> all=pairs;
        if(all==null||all.isEmpty()){
            show(new AlertDialog.Builder(this).setTitle("選擇電視")
                .setMessage(all==null?"尚未取得配對清單，請稍後重試。":"請先回首頁掃碼配對電視。"));
            return null;
        }
        return all;
    }
    private void delivery(){
        status=ui.line(state.delivery.isEmpty()?"正在查詢…":state.delivery,BODY,WHITE);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        int pad=ui.dp(XL);
        status.setPadding(pad,ui.dp(MD),pad,ui.dp(MD));
        ScrollView page=new ScrollView(this);
        page.addView(status);
        show(new AlertDialog.Builder(this).setTitle("傳送狀態").setView(page)
            .setNeutralButton("全部停止",(d,i)->confirm("停止所有待傳送項目？","已送出的內容無法撤回。","停止傳送",
                ()->runJob((app,s)->{PhraseSync.cancel(app);return "已停止待傳送項目。";},"取消失敗，請重新確認傳送狀態。")))
            .setPositiveButton("選擇電視停止",(d,i)->television(false)));
        dialog.setOnDismissListener(d->status=null);
    }
    private void television(boolean pull){
        List<PairStore.Pair> all=targets();
        if(all==null)return;
        List<String> labels=new ArrayList<>();
        List<Runnable> actions=new ArrayList<>();
        for(int i=0;i<all.size();i++){
            PairStore.Pair pair=all.get(i);
            String name=target(pair,i);
            labels.add(name);
            if(pull)actions.add(()->confirm("從電視讀取字串？",name+
                "\n\n在電視「手機輸入」選擇這支手機，按「允許讀取常用字串」→「允許一次」。"+
                "請停留在配對頁，於 60 秒內讀取。\n\n包含隱藏內容，只新增，不覆寫手機字串。","讀取",()->
                    runJob((app,s)->{
                        String json;
                        try{json=PhraseSync.fetch(app,pair);}
                        catch(IOException failure){throw new ReadFailure(failure);}
                        return merged(s,json);
                    },"無法合併，請檢查手機清單後再試。")));
            else actions.add(()->confirm("停止這台電視的待傳送項目？",name+
                "\n其他電視不受影響，已送出的內容無法撤回。","停止傳送",()->
                    runJob((app,s)->{
                        PhraseSync.cancel(app,pair.id);
                        return "已停止這台電視的待傳送項目。";
                    },"取消失敗，請重新確認傳送狀態。")));
        }
        menu(pull?"選擇來源電視":"選擇要停止傳送的電視",labels,actions);
    }
    private static String merged(PhraseStore store,String json)throws IOException{
        return "已新增 "+store.mergeJson(json,false)+" 筆，未覆寫原有字串。";
    }
    private void choose(List<Item> items){
        List<PairStore.Pair> all=targets();
        if(all==null)return;
        String[] labels=new String[all.size()];
        for(int i=0;i<labels.length;i++)labels[i]=target(all.get(i),i);
        boolean[] checked=new boolean[all.size()];
        show(new AlertDialog.Builder(this).setTitle("選擇接收電視（可多選）")
            .setMultiChoiceItems(labels,checked,(d,i,on)->{
                checked[i]=on;
                boolean any=false;
                for(boolean choice:checked)any|=choice;
                ((AlertDialog)d).getButton(-1).setEnabled(any);
            }).setPositiveButton("預覽",(d,which)->{
                if(d!=dialog||state.visible!=this)return;
                List<PairStore.Pair> selected=new ArrayList<>();
                List<String> names=new ArrayList<>();
                for(int i=0;i<checked.length;i++)if(checked[i]){
                    selected.add(all.get(i));
                    names.add(labels[i]);
                }
                if(!selected.isEmpty())preview(items,selected,TextUtils.join("\n",names));
            }));
        dialog.getButton(-1).setEnabled(false);
    }
    static String previewLabels(List<Item> items,boolean masked){
        List<String> lines=new ArrayList<>();
        for(int i=0;i<items.size();i++){
            Item item=items.get(i);
            String label=masked||item.hidden?"已遮罩":PhraseStore.display(item,true);
            lines.add("第 "+(i+1)+" 筆 · "+label);
        }
        return TextUtils.join("\n",lines);
    }
    private void preview(List<Item> items,List<PairStore.Pair> selected,String names){
        CheckBox update=check("也更新相同識別碼的字串",false);
        ScrollView page=new ScrollView(this);
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad=ui.dp(XL);
        box.setPadding(pad,ui.dp(SM),pad,0);
        page.addView(box);
        ui.add(box,ui.line(names,BODY,WHITE),0);
        ui.add(box,ui.line("預設只新增。勾選更新會覆寫對應的內容、別名、分類與置頂設定，不會解除電視原有的遮罩。",BODY,MUTED),MD);
        ui.add(box,update,XS);
        ui.add(box,ui.line("包含遮罩字串的原文與別名。離線時會排隊重試。",BODY,WARNING),SM);
        ui.add(box,ui.line(previewLabels(items,state.store.masked),BODY,WHITE),MD);
        show(new AlertDialog.Builder(this).setTitle("同步 "+items.size()+" 筆到 "+selected.size()+" 台電視")
            .setView(page).setPositiveButton("確認傳送",(d,i)->{
                if(d!=dialog||state.visible!=this)return;
                boolean overwrite=update.isChecked();
                runJob((app,s)->{
                    PhraseSync.send(app,selected,s.exportJson(items),overwrite);
                    return "已排入 "+selected.size()+" 台電視的傳送佇列。";
                },"無法加入佇列。請確認配對，或減少字串至 1 MiB 以內。");
            }));
    }

    private void files(){
        List<String> labels=new ArrayList<>();
        List<Runnable> actions=new ArrayList<>();
        if(!state.store.items.isEmpty()){
            labels.add("密碼加密備份（全部）");actions.add(this::backup);
            labels.add("匯出未加密 JSON（全部）");actions.add(()->plaintext(EXPORT));
        }
        labels.add("還原加密備份");actions.add(()->confirm("還原加密備份？",
            "請選擇可信的備份檔，再輸入備份密碼。只新增字串，不覆寫手機資料。","選擇檔案",()->file(RESTORE)));
        labels.add("匯入未加密 JSON");actions.add(()->plaintext(IMPORT));
        menu("備份與還原",labels,actions);
    }
    private void plaintext(int request){
        boolean out=request==EXPORT;
        confirm(out?"匯出未加密的全部字串？":"匯入未加密的 JSON？",
            "檔案含完整原文、別名與遮罩字串，任何能讀取檔案的人都能查看。上限 1 MiB。"+
            (out?"建議改用密碼加密備份。":"請只選可信來源。只新增，不覆寫。"),
            out?"仍要匯出":"選擇檔案",()->file(request));
    }
    private void backup(){
        capture();
        Session session=state;
        session.submit(getApplicationContext(),(app,s)->{
            String json=s.exportJson();
            if(json.getBytes(UTF_8).length>LIMIT)throw new IOException();
            session.exported=json;
            return "";
        },"無法備份。請確認字串總量不超過 1 MiB。",screen->{
            String json=session.exported;
            session.exported=null;
            PhraseBackup.export(screen,json,data->{
                if(session.visible!=screen||session.busy||session.picker!=0||data==null)return;
                session.output=data;
                screen.file(BACKUP);
            });
        });
    }
    private void file(int request){
        capture();
        boolean out=request==EXPORT||request==BACKUP;
        Intent intent=new Intent(out?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(request==BACKUP?"application/octet-stream":
                request==RESTORE?"*/*":"application/json");
        if(out)intent.putExtra(Intent.EXTRA_TITLE,request==BACKUP?"Orbit-phrases.orbit":"Orbit-phrases.json");
        state.picker=request;
        try{startActivityForResult(intent,request);}
        catch(ActivityNotFoundException|SecurityException failure){
            state.picker=0;
            state.output=null;
            state.failed=true;
            state.message="無法開啟系統檔案選擇器。";
            render();
        }
    }
    static String readJson(InputStream stream)throws IOException{
        if(stream==null)throw new IOException();
        return VoiceApi.readText(VoiceApi.bounded(stream,LIMIT));
    }
    static byte[] readBackup(InputStream stream)throws IOException{
        if(stream==null)throw new IOException();
        InputStream bounded=VoiceApi.bounded(stream,PhraseBackup.MAX_BYTES);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        byte[] chunk=new byte[8192];
        for(int n;(n=bounded.read(chunk))!=-1;)bytes.write(chunk,0,n);
        if(bytes.size()==0)throw new IOException();
        return bytes.toByteArray();
    }
    private void restore(Uri uri){
        Session session=state;
        session.submit(getApplicationContext(),(app,s)->{
            try(InputStream in=app.getContentResolver().openInputStream(uri)){
                session.output=readBackup(in);
            }
            return "";
        },"無法讀取加密備份。請確認檔案有效，且備份內容未超過 1 MiB。",screen->{
            byte[] encrypted=session.output;
            session.output=null;
            PhraseBackup.restore(screen,encrypted,json->{
                if(session.visible!=screen||session.busy||session.picker!=0||json==null)return;
                screen.runJob((app,s)->merged(s,json),"無法還原，請確認備份內容及手機儲存空間。");
            });
        });
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=state.picker||request==0)return;
        state.picker=0;
        byte[] encrypted=state.output;
        state.output=null;
        if(result!=RESULT_OK)return;
        Uri uri=data==null?null:data.getData();
        if(uri==null||!"content".equals(uri.getScheme())){
            state.failed=true;
            state.message="未取得有效的文件，請重新選擇。";
            if(state.visible==this)render();
            return;
        }
        if(request==RESTORE)restore(uri);
        else if(request==IMPORT)runJob((app,s)->{
            String json;
            try(InputStream in=app.getContentResolver().openInputStream(uri)){json=readJson(in);}
            return merged(s,json);
        },"匯入失敗。請確認為有效的 Orbit JSON，且不超過 1 MiB。");
        else runJob((app,s)->{
            byte[] bytes=request==BACKUP?encrypted:s.exportJson().getBytes(UTF_8);
            if(bytes==null||bytes.length==0||bytes.length>(request==BACKUP?PhraseBackup.MAX_BYTES:LIMIT))
                throw new IOException();
            try(OutputStream out=app.getContentResolver().openOutputStream(uri,"wt")){
                if(out==null)throw new IOException();
                out.write(bytes);
            }
            return request==BACKUP?"已匯出加密備份。":"已匯出未加密的 JSON，請妥善保管。";
        },"匯出失敗。請檢查寫入權限、可用空間及備份大小。");
    }
}
