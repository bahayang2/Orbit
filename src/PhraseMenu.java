package tw.local.orbitime;

import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.ArrayList;

final class PhraseMenu {
    enum Page { SETTINGS, INSERT, MANAGE, ACTIONS, DELETE, EDIT }
    static final int VISIBLE=4;
    private final OrbitIME ime;
    private final SharedPreferences prefs;
    private final ArrayList<String> items=new ArrayList<>();
    private final boolean zh,shift,caps,symbols,play;
    private final String draft;
    private final int cursor,row,col;
    Page page=Page.SETTINGS;
    int index;
    private int item;
    String notice="";

    PhraseMenu(OrbitIME ime) throws JSONException {
        this.ime=ime;
        prefs=ime.getSharedPreferences("phrases",0);
        JSONArray stored=new JSONArray(prefs.getString("items","[]"));
        for(int n=0;n<stored.length();n++){
            Object value=stored.get(n);
            if(!(value instanceof String))throw new JSONException("Invalid phrase");
            items.add((String)value);
        }
        zh=ime.zh;shift=ime.shift;caps=ime.caps;symbols=ime.symbols;
        play=ime.play;draft=ime.draft;cursor=ime.cursor;
        row=ime.board.row;col=ime.board.col;
    }
    boolean editing(){return page==Page.EDIT;}
    int count(){
        switch(page){
            case INSERT:return Math.max(1,items.size());
            case MANAGE:return items.size()+1;
            default:return 2;
        }
    }
    String title(){
        switch(page){
            case SETTINGS:return "設定";
            case INSERT:return items.isEmpty()?"尚無常用字串":"輸入常用字串";
            case MANAGE:return "管理常用字串";
            case ACTIONS:return items.get(item);
            case DELETE:return "確定刪除「"+items.get(item)+"」？";
            default:return item<0?"新增常用字串":"編輯常用字串";
        }
    }
    String label(int n){
        switch(page){
            case SETTINGS:return n==0?"輸入常用字串":"管理常用字串";
            case INSERT:return items.isEmpty()?"新增第一筆字串":items.get(n);
            case MANAGE:return n==0?"＋ 新增字串":items.get(n-1);
            case ACTIONS:return n==0?"編輯":"刪除";
            case DELETE:return n==0?"取消":"確認刪除";
            default:throw new IllegalStateException();
        }
    }
    void move(int delta){
        show(page,Math.max(0,Math.min(count()-1,index+delta)));
    }
    private void show(Page next,int focus){
        page=next;index=focus;
        ime.board.cancelTouch();
        ime.board.clearAccessibilityTargets();
        ime.refresh();
    }
    void back(){
        notice="";
        switch(page){
            case SETTINGS:ime.closePhrases();break;
            case INSERT:show(Page.SETTINGS,0);break;
            case MANAGE:show(Page.SETTINGS,1);break;
            case ACTIONS:show(Page.MANAGE,item+1);break;
            case DELETE:show(Page.ACTIONS,0);break;
            case EDIT:restore();show(Page.MANAGE,item+1);break;
        }
    }
    void choose(int n){
        notice="";
        switch(page){
            case SETTINGS:show(n==0?Page.INSERT:Page.MANAGE,0);break;
            case INSERT:
                if(items.isEmpty())edit(-1);
                else ime.insertPhrase(items.get(n));
                break;
            case MANAGE:
                if(n==0)edit(-1);
                else{item=n-1;show(Page.ACTIONS,0);}
                break;
            case ACTIONS:
                if(n==0)edit(item);else show(Page.DELETE,0);
                break;
            case DELETE:
                if(n==0){back();return;}
                items.remove(item);
                persist();
                notice="已刪除";
                show(Page.MANAGE,Math.min(item+1,items.size()));
                break;
            case EDIT:break;
        }
    }
    private void edit(int at){
        item=at;
        // Borrow the local search editor; never send edits to the host field.
        ime.play=true;ime.symbols=false;ime.shift=ime.caps=false;
        ime.draft=at<0?"":items.get(at);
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
        if(value.codePoints().allMatch(c->Character.isWhitespace(c)||Character.isSpaceChar(c))){
            ime.hint="請輸入文字，不能只有空白";return;
        }
        if(item<0){item=items.size();items.add(value);}
        else items.set(item,value);
        persist();
        restore();
        notice="已儲存";
        show(Page.MANAGE,item+1);
    }
    private void persist(){
        prefs.edit().putString("items",new JSONArray(items).toString()).apply();
    }
}
