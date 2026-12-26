package tw.local.orbitime;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import tw.local.orbitphone.PhraseStore;
import tw.local.orbitphone.PhraseStore.Item;

final class PhraseMenu {
    enum Page { INSERT, RECENT, FREQUENT, CATEGORIES, CATEGORY, MANAGE, ACTIONS, DELETE, EDIT, DISCARD }
    private enum Edit { TEXT, NAME, CATEGORY, COPY }
    static final int VISIBLE=4;
    private final OrbitIME ime;
    private final PhraseStore store;
    private final ArrayList<Item> items;
    private final ArrayList<Item> recent=new ArrayList<>();
    private final ArrayList<Item> frequent=new ArrayList<>();
    private final LinkedHashMap<String,ArrayList<Item>> groups=new LinkedHashMap<>();
    private final ArrayList<String> categories=new ArrayList<>();
    private final ArrayList<Page> links=new ArrayList<>();
    private int category,returnIndex;
    private Item deleted;
    private int deletedIndex;
    private final boolean zh,shift,caps,symbols,play;
    private final String draft;
    private final int cursor,row,col;
    Page page;
    int index;
    private int item,preferred;
    private Edit field;
    private final boolean directManage;
    private Page origin;
    private int originIndex;
    private String initial="";
    String notice="";

    PhraseMenu(OrbitIME ime,boolean manage) throws IOException {
        this.ime=ime;
        store=PhraseStore.load(ime);
        items=store.items;
        directManage=manage;
        page=manage?Page.MANAGE:Page.INSERT;
        rebuild();
        if(!manage){
            for(int i=0;i<items.size();i++)if(items.get(i).id.equals(ime.board.lastPhraseId))index=i;
            preferred=index%VISIBLE;
        }
        zh=ime.zh;shift=ime.shift;caps=ime.caps;symbols=ime.symbols;
        play=ime.play;draft=ime.draft;cursor=ime.cursor;
        row=ime.board.row;col=ime.board.col;
    }
    private void rebuild(){
        recent.clear();
        frequent.clear();
        groups.clear();
        for(Item entry:items){
            if(entry.recent>0)recent.add(entry);
            if(entry.uses>0)frequent.add(entry);
            if(!store.masked&&!entry.hidden&&!entry.category.isEmpty())
                groups.computeIfAbsent(entry.category,key->new ArrayList<>()).add(entry);
        }
        recent.sort((a,b)->Long.compare(b.recent,a.recent));
        frequent.sort((a,b)->a.uses==b.uses?Long.compare(b.recent,a.recent):Long.compare(b.uses,a.uses));
        categories.clear();
        categories.addAll(groups.keySet());
        links.clear();
        if(!recent.isEmpty())links.add(Page.RECENT);
        links.add(Page.MANAGE);
        if(!frequent.isEmpty())links.add(Page.FREQUENT);
        if(!categories.isEmpty())links.add(Page.CATEGORIES);
    }
    private ArrayList<Item> entries(){
        switch(page){
            case RECENT:return recent;
            case FREQUENT:return frequent;
            case CATEGORY:return groups.get(categories.get(category));
            default:return items;
        }
    }
    boolean editing(){return page==Page.EDIT;}
    boolean hasDraft(){return editing()||page==Page.DISCARD;}
    int count(){
        switch(page){
            case INSERT:return Math.max(1,items.size())+links.size();
            case RECENT:case FREQUENT:case CATEGORY:return entries().size();
            case CATEGORIES:return categories.size();
            case MANAGE:return items.size()+(deleted==null?2:3);
            case ACTIONS:return 9;
            default:return 2;
        }
    }
    String title(){return title(page);}
    private String title(Page target){
        switch(target){
            case INSERT:return items.isEmpty()?"尚無常用字串":"常用字串";
            case RECENT:return "最近使用";
            case FREQUENT:return "使用頻率";
            case CATEGORIES:return "依分類瀏覽";
            case CATEGORY:return categories.get(category);
            case MANAGE:return "管理常用字串";
            case ACTIONS:return display(items.get(item));
            case DELETE:return "確定刪除「"+display(items.get(item))+"」？";
            case DISCARD:return "尚未儲存，要放棄修改嗎？";
            default:
                if(field==Edit.NAME)return "顯示名稱（清空可移除）";
                if(field==Edit.CATEGORY)return "分類（清空可移除）";
                if(field==Edit.COPY)return "複製字串 · 修改內容後儲存";
                return item<0?"新增常用字串":"編輯常用字串";
        }
    }
    private String display(Item entry){
        String number=store.masked||entry.hidden?"第 "+(items.indexOf(entry)+1)+" 筆 · ":"";
        return (entry.pinned?"★  ":"")+number+PhraseStore.display(entry,store.masked);
    }
    String tip(){
        if(!notice.isEmpty())return notice;
        switch(page){
            case INSERT:case RECENT:case FREQUENT:case CATEGORY:
                if(items.isEmpty())return "僅存於此裝置，請勿儲存密碼";
                if(page==Page.INSERT&&index>=items.size())return "OK 開啟 · 返回鍵盤";
                Page next=upLink();
                String shortcut=next==null?"":"↑ "+title(next)+" · ";
                return shortcut+"OK 輸入 · 長按管理"+(count()>VISIBLE?" · 左右翻頁":"");
            case CATEGORIES:return "OK 查看分類 · 返回清單";
            case MANAGE:return "選取字串即可管理"+(count()>VISIBLE?" · 左右翻頁":"");
            case ACTIONS:return "上下選取 · 左右翻頁";
            default:return "";
        }
    }
    String label(int n){
        switch(page){
            case INSERT:
                if(n<items.size())return display(items.get(n));
                if(items.isEmpty()&&n==0)return "新增第一筆字串";
                return title(links.get(n-Math.max(1,items.size())));
            case RECENT:case CATEGORY:return display(entries().get(n));
            case FREQUENT:return display(frequent.get(n))+" · "+frequent.get(n).uses+" 次";
            case CATEGORIES:return categories.get(n)+" · "+groups.get(categories.get(n)).size()+" 筆";
            case MANAGE:
                if(n==0)return "＋ 新增字串";
                if(n==items.size()+1)return store.masked?"清單遮蔽：開啟 · 按下關閉":"清單遮蔽：關閉 · 按下開啟";
                if(n==items.size()+2)return "復原刪除";
                return display(items.get(n-1));
            case ACTIONS:
                switch(n){
                    case 0:return "編輯內容";
                    case 1:return "顯示名稱";
                    case 2:return items.get(item).pinned?"取消置頂":"置頂";
                    case 3:return "上移";
                    case 4:return "下移";
                    case 5:return "刪除";
                    case 6:return "分類";
                    case 7:return items.get(item).hidden?"取消隱藏":"隱藏內容";
                    default:return "複製字串";
                }
            case DISCARD:return n==0?"繼續編輯":"放棄修改";
            case DELETE:return n==0?"取消":"確認刪除";
            default:throw new IllegalStateException();
        }
    }
    private Page upLink(){
        if(index!=0)return null;
        if(page==Page.INSERT&&!recent.isEmpty())return Page.RECENT;
        if((page==Page.INSERT||page==Page.RECENT)&&!frequent.isEmpty())return Page.FREQUENT;
        if((page==Page.INSERT||page==Page.RECENT||page==Page.FREQUENT)&&!categories.isEmpty())return Page.CATEGORIES;
        return null;
    }
    void move(int delta){
        notice="";
        Page next=delta==-1?upLink():null;
        if(next!=null){
            if(page==Page.INSERT)returnIndex=0;
            show(next,0);
            return;
        }
        if(Math.abs(delta)==VISIBLE){
            int start=index/VISIBLE*VISIBLE+delta;
            if(start<0||start>=count())return;
            int keep=preferred;
            show(page,Math.min(count()-1,start+keep));
            preferred=keep;
        }else show(page,Math.max(0,Math.min(count()-1,index+delta)));
    }
    private void show(Page next,int focus){
        page=next;index=focus;preferred=focus%VISIBLE;
        ime.board.cancelTouch();
        ime.board.clearAccessibilityTargets();
        ime.refresh();
    }
    void back(){
        notice="";
        switch(page){
            case INSERT:
                if(index<items.size())ime.board.lastPhraseId=items.get(index).id;
                ime.closePhrases();break;
            case RECENT:case FREQUENT:case CATEGORIES:show(Page.INSERT,returnIndex);break;
            case CATEGORY:show(Page.CATEGORIES,category);break;
            case MANAGE:
                if(directManage)ime.closePhrases();else show(Page.INSERT,0);
                break;
            case ACTIONS:show(origin,originIndex);break;
            case DELETE:show(Page.ACTIONS,5);break;
            case EDIT:
                if(!initial.equals(ime.draft)||!ime.code.isEmpty())show(Page.DISCARD,0);
                else leaveEdit();
                break;
            case DISCARD:show(Page.EDIT,0);break;
        }
    }
    private void leaveEdit(){
        restore();
        if(item<0)show(Page.MANAGE,0);
        else show(Page.ACTIONS,field==Edit.NAME?1:field==Edit.CATEGORY?6:field==Edit.COPY?8:0);
    }
    boolean canManage(int n){
        return (page==Page.INSERT||page==Page.RECENT||page==Page.FREQUENT||page==Page.CATEGORY)
                &&n>=0&&n<entries().size();
    }
    void manage(int n){
        origin=page;originIndex=n;
        item=page==Page.MANAGE?n-1:items.indexOf(entries().get(n));
        show(Page.ACTIONS,0);
    }
    void shortcut(Item selected,boolean manage){
        // A sync may have changed the library between painting a shortcut and pressing OK.
        for(int i=0;i<items.size();i++){
            Item entry=items.get(i);
            if(!entry.id.equals(selected.id)||!entry.text.equals(selected.text)
                    ||!entry.name.equals(selected.name)||entry.hidden!=selected.hidden)continue;
            index=i;preferred=i%VISIBLE;
            if(manage)manage(i);else choose(i);
            return;
        }
        notice="常用字串已變更，請重新選取";
    }
    void choose(int n){
        notice="";
        switch(page){
            case INSERT:
                if(n<items.size())ime.insertPhrase(items.get(n).text);
                else if(items.isEmpty()&&n==0)edit(-1,Edit.TEXT);
                else{
                    returnIndex=n;
                    show(links.get(n-Math.max(1,items.size())),0);
                }
                break;
            case RECENT:case FREQUENT:case CATEGORY:ime.insertPhrase(entries().get(n).text);break;
            case CATEGORIES:category=n;show(Page.CATEGORY,0);break;
            case MANAGE:
                if(n==0)edit(-1,Edit.TEXT);
                else if(n==items.size()+1){
                    store.masked=!store.masked;
                    if(!persist())store.masked=!store.masked;
                    else rebuild();
                    show(page,n);
                }else if(n==items.size()+2)undoDelete();
                else manage(n);
                break;
            case ACTIONS:
                if(n<2)edit(item,n==1?Edit.NAME:Edit.TEXT);
                else if(n==5)show(Page.DELETE,0);
                else if(n==6)edit(item,Edit.CATEGORY);
                else if(n==8)edit(item,Edit.COPY);
                else changeItem(n);
                break;
            case DELETE:
                if(n==0){back();return;}
                Item removed=items.remove(item);
                if(!persist()){items.add(item,removed);show(page,0);return;}
                deleted=removed;deletedIndex=item;
                rebuild();
                notice="已刪除 · 按 OK 復原";
                show(Page.MANAGE,items.size()+2);
                break;
            case DISCARD:if(n==0)back();else leaveEdit();break;
            case EDIT:break;
        }
    }
    private void undoDelete(){
        items.add(deletedIndex,deleted);
        if(!persist()){
            items.remove(deletedIndex);
            show(Page.MANAGE,items.size()+2);
            return;
        }
        int restored=items.indexOf(deleted);
        deleted=null;
        rebuild();
        notice="已復原刪除";
        show(Page.MANAGE,restored+1);
    }
    void used(String text){
        for(int i=0;i<items.size();i++){
            Item entry=items.get(i);
            if(!entry.text.equals(text))continue;
            ime.board.lastPhraseId=entry.id;
            items.set(i,entry.used(System.currentTimeMillis()));
            if(!persist())ime.hint="已輸入，未更新最近使用";
            return;
        }
    }
    private void changeItem(int action){
        Item entry=items.get(item);
        int to=item+(action==3?-1:1);
        ArrayList<Item> before=new ArrayList<>(items);
        if(action==2||action==7){
            entry=entry.with(entry.text,entry.name,action==2?!entry.pinned:entry.pinned,
                    entry.category,action==7?!entry.hidden:entry.hidden);
            items.set(item,entry);
        }else if(to<0||to>=items.size()||items.get(to).pinned!=entry.pinned){
            notice="已到同組邊界";show(page,action);return;
        }else Collections.swap(items,item,to);
        if(!persist()){items.clear();items.addAll(before);show(page,action);return;}
        rebuild();
        notice=action==7?(entry.hidden?"已隱藏內容":"已取消隱藏"):"已更新排序";
        show(Page.MANAGE,items.indexOf(entry)+1);
    }
    private void edit(int at,Edit mode){
        item=at;
        field=mode;
        // Borrow the local search editor; never send edits to the host field.
        ime.play=true;ime.symbols=false;ime.shift=ime.caps=false;
        initial=at<0?"":mode==Edit.NAME?items.get(at).name:
                mode==Edit.CATEGORY?items.get(at).category:items.get(at).text;
        ime.draft=initial;
        ime.cursor=ime.draft.length();
        ime.board.reset();
        show(Page.EDIT,0);
    }
    void restore(){
        ime.resetPhraseInput();
        ime.zh=zh;ime.shift=shift;ime.caps=caps;ime.symbols=symbols;
        ime.play=play;ime.draft=draft;ime.cursor=cursor;
        ime.board.reset();ime.board.row=row;ime.board.col=col;
    }
    void save(){
        String value=ime.draft;
        boolean content=field==Edit.TEXT||field==Edit.COPY;
        if(content&&value.codePoints().allMatch(c->Character.isWhitespace(c)||Character.isSpaceChar(c))){
            ime.hint="請輸入文字，不能只有空白";return;
        }
        for(int i=0;content&&i<items.size();i++)if((i!=item||field==Edit.COPY)&&items.get(i).text.equals(value)){
            ime.hint="這筆字串已存在";return;
        }
        Item old=item<0?null:items.get(item);
        boolean add=old==null||field==Edit.COPY;
        Item next;
        if(old==null)next=new Item(value,"",false,"",false);
        else if(add)next=new Item(value,old.name,old.pinned,old.category,old.hidden);
        else next=old.with(content?value:old.text,field==Edit.NAME?value:old.name,old.pinned,
                    field==Edit.CATEGORY?value.trim():old.category,old.hidden);
        if(add)items.add(next);else items.set(item,next);
        if(!persist()){
            if(add)items.remove(items.size()-1);else items.set(item,old);
            ime.hint=notice;return;
        }
        item=items.indexOf(next);
        rebuild();
        restore();
        notice="已儲存";
        show(Page.MANAGE,item+1);
    }
    private boolean persist(){
        try{store.save();return true;}
        catch(IOException e){notice=e.getMessage();return false;}
    }
}
