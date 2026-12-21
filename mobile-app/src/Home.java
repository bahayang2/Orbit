package tw.local.orbitphone;

import android.app.Activity;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import static tw.local.orbitphone.Style.*;

public final class Home extends Activity {
    private static final int SCAN=1, LIMIT=65536;
    private final SpeechInput speech=new SpeechInput(this);
    private String address,secret,token,lastTarget,tvId;
    private java.util.List<PairStore.Pair> pairs=new java.util.ArrayList<>();
    private String destination="",destinationApp="";
    private String draftApp,draftTv,draftTarget;
    private android.app.AlertDialog confirmation;
    private int generation,bytes;
    private boolean foreground,sending,joining,privateDestination,voiceHeld;
    private TextView status,count,notice,voiceStatus;
    private LinearLayout input;
    private EditText draft;
    private Button scan,send,forget,picker,voice;
    private final Button[] edits=new Button[Wire.Edit.values().length];
    private final java.util.ArrayDeque<Wire.Edit> pending=new java.util.ArrayDeque<>();
    private Link link;
    private ConnectivityManager.NetworkCallback callback;
    private long draftRevision,sentRevision=-1;

    private String versionText(){
        try{
            android.content.pm.PackageInfo p=getPackageManager().getPackageInfo(getPackageName(),0);
            return "v"+p.versionName;
        }catch(android.content.pm.PackageManager.NameNotFoundException e){return "v?";}
    }

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        Style ui=new Style(this);
        ScrollView page=new ScrollView(this);
        page.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        page.setFillViewport(true);
        LinearLayout box=new LinearLayout(this){
            @Override protected void onMeasure(int w,int h){
                int limit=Math.min(MeasureSpec.getSize(w),ui.dp(MAX_WIDTH));
                super.onMeasure(MeasureSpec.makeMeasureSpec(limit,MeasureSpec.EXACTLY),h);
            }
        };
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(ui.dp(XL),ui.dp(XL),ui.dp(XL),ui.dp(XL));
        page.addView(box,new ScrollView.LayoutParams(-1,-2,Gravity.CENTER_HORIZONTAL));
        LinearLayout heading=new LinearLayout(this);heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setBaselineAligned(true);
        TextView title=ui.line("星環手機輸入",TITLE,WHITE);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setCompoundDrawablesRelativeWithIntrinsicBounds(getApplicationInfo().icon,0,0,0);
        title.setCompoundDrawablePadding(ui.dp(MD));
        heading.addView(title,new LinearLayout.LayoutParams(-2,-2));
        TextView version=ui.line(versionText(),NOTE,MUTED);
        version.setGravity(Gravity.CENTER_VERTICAL);
        version.setPadding(ui.dp(MD),0,0,0);
        version.setTranslationY(ui.dp(2));
        heading.addView(version,new LinearLayout.LayoutParams(-2,-2));
        ui.add(box,heading,0);
        picker=ui.button("",false,v->choose());
        ui.add(box,picker,MD);
        status=ui.line("",BODY,ACCENT);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.add(box,status,LG);
        notice=ui.line("",BODY,MUTED);
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.add(box,notice,SM);
        input=new LinearLayout(this);
        input.setOrientation(LinearLayout.VERTICAL);
        ui.add(box,input,MD);
        draft=ui.field("輸入或貼上文字",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                EditorInfo.IME_ACTION_NONE,true);
        draft.setMaxLines(8);
        draft.setVerticalScrollBarEnabled(true);
        draft.setOnTouchListener((v,event)->{
            if(v.canScrollVertically(-1)||v.canScrollVertically(1))
                v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        ui.add(input,draft,0);
        voice=ui.button("按住語音輸入",false,v->{
            if(speech.polishing())speech.useOriginal();
            else if(speech.active())speech.stop();
            else beginVoice();
        });
        voice.setOnTouchListener((v,event)->{
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                if(speech.finishing()){
                    if(speech.polishing())speech.useOriginal();
                    return true;
                }
                v.getParent().requestDisallowInterceptTouchEvent(true);
                voiceHeld=true;v.setPressed(true);beginVoice();
            }else if(voiceHeld){
                boolean cancel=action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN||
                    !stayedInside(v,event);
                if(cancel||action==MotionEvent.ACTION_UP){
                    voiceHeld=false;v.setPressed(false);
                    if(!cancel)speech.stop();
                    else if(speech.active()){speech.cancel();showVoiceStatus("已取消語音輸入。");}
                }
            }
            return true;
        });
        ui.add(input,voice,XS);
        voiceStatus=ui.line(SpeechInput.PRIVACY,NOTE,MUTED);
        voiceStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.add(input,voiceStatus,XS);
        count=ui.line("",NOTE,MUTED);
        count.setGravity(Gravity.END);
        ui.add(input,count,XS);
        send=ui.button("送到電視",true,v->send(null));
        ui.add(input,send,SM);
        LinearLayout controls=new LinearLayout(this);
        String[] labels={"← 左移","→ 右移","⌫ 退格"};
        for(Wire.Edit edit:Wire.Edit.values()){
            int i=edit.ordinal();
            Button button=ui.button(labels[i],false,v->send(edit));
            button.setPadding(ui.dp(XS),ui.dp(MD),ui.dp(XS),ui.dp(MD));
            button.setContentDescription("電視"+labels[i].substring(2));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
            if(i>0)lp.leftMargin=ui.dp(SM);
            controls.addView(button,lp);
            edits[i]=button;
        }
        ui.add(input,controls,SM);
        ui.add(input,ui.line("已記住這台電視。草稿不會儲存，請勿傳送密碼。",NOTE,MUTED),MD);
        scan=ui.button("",true,v->{
            if(!joining&&!sending)startActivityForResult(new Intent(this,Scan.class),SCAN);
        });
        ui.add(box,scan,XL);
        forget=ui.button("解除配對",false,v->{
            if(tvId==null)return;
            String id=tvId;
            android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this)
                .setTitle("解除與「"+nameOf(id)+"」的配對？")
                .setMessage(address+"\n下次連線需重新掃碼。"+(bytes>0?"未送出的草稿也會清除。":""))
                .setNegativeButton("取消",null).setPositiveButton("解除配對",(d,k)->{
                    if(id.equals(tvId)&&!sending&&!joining)removeCurrent();
                }).show();
            dialog.getButton(-2).requestFocus();
        });
        ui.add(box,forget,SM);
        ui.add(box,ui.button("語音輸入設定",false,v->startActivity(new Intent(this,VoiceSetup.class))),SM);
        draft.addTextChangedListener(new TextWatcher(){
            private int removed;
            public void beforeTextChanged(CharSequence s,int start,int count,int after){
                removed=draftBytes(s,start,count);
            }
            public void onTextChanged(CharSequence s,int start,int before,int count){
                draftRevision++;
                dismissConfirmation();
                bytes+=draftBytes(s,start,count)-removed;
            }
            public void afterTextChanged(Editable s){
                if(speech.active()){speech.cancel();voiceStatus.setText("草稿已變更，已取消語音輸入。");}
                if(s.length()==0){draftApp=draftTv=draftTarget=null;}
                else if(draftApp==null){
                    draftApp=token==null?"":destinationApp;draftTv=tvId;draftTarget=token;
                }
                refresh();
            }
        });
        welcome("連接你的電視");
        reload();
        setContentView(page);
    }
    private void removeCurrent(){
        if(!PairStore.remove(this,tvId)){
            notice.setText("解除配對失敗，請檢查儲存空間後重試。");
            return;
        }
        disconnect();
        draft.setText("");
        pairs=PairStore.list(this);
        tvId=pairs.isEmpty()?null:PairStore.active(this);
        secret=address=null;
        if(tvId!=null){
            if(!activate(tvId))return;
            status.setText("正在連接已配對的電視…");
            notice.setText("請在電視開啟星環鍵盤。");
            refresh();
            checkTarget();
        }else welcome("已解除此手機的配對");
    }
    private static int draftBytes(CharSequence text,int start,int count){
        int size=0;
        for(int i=Math.max(0,start-1);i<start+count;i++){
            char c=text.charAt(i);
            if(c<0x80)size++;
            else if(c<0x800)size+=2;
            else if(Character.isLowSurrogate(c))size++;
            else if(Character.isHighSurrogate(c))
                size+=i+1<text.length()&&Character.isLowSurrogate(text.charAt(i+1))?3:1;
            else size+=3;
        }
        return size;
    }
    private boolean pairListUnavailable;
    private void reload(){
        pairListUnavailable=!PairStore.readable(this);
        if(pairListUnavailable)welcome("無法讀取配對清單，已停止寫入。請重啟再試，勿清除資料。");
        pairs=PairStore.list(this);
        tvId=pairs.isEmpty()?null:PairStore.active(this);
        secret=address=null;
        if(tvId!=null&&activate(tvId)){
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            status.setText("正在連接已配對的電視…");
            notice.setText("請在電視開啟星環鍵盤。");
        }
        refresh();
    }
    private String hostOf(String id){
        for(PairStore.Pair pair:pairs)if(pair.id.equals(id))return pair.host;
        return "";
    }
    private String nameOf(String id){
        for(PairStore.Pair pair:pairs)if(pair.id.equals(id))return pair.name;
        return "";
    }
    private boolean activate(String id){
        try{secret=PairStore.secret(this,id);}
        catch(IllegalStateException e){
            tvId=null;secret=address=null;
            welcome(e.getMessage());
            return false;
        }
        tvId=id;address=hostOf(id);
        return true;
    }
    private void choose(){
        if(pairs.isEmpty()||joining||sending)return;
        String[] names=new String[pairs.size()];
        int checked=0;
        for(int i=0;i<pairs.size();i++){
            names[i]=pairs.get(i).name+" · "+(pairs.get(i).id.equals(tvId)?address:pairs.get(i).host);
            if(pairs.get(i).id.equals(tvId))checked=i;
        }
        String[] ids=new String[pairs.size()];
        for(int i=0;i<pairs.size();i++)ids[i]=pairs.get(i).id;
        new android.app.AlertDialog.Builder(this)
            .setTitle("選擇電視")
            .setNeutralButton("管理名稱",(dialog,which)->new android.app.AlertDialog.Builder(this)
                .setTitle("選擇要命名的電視").setItems(names,(d,index)->rename(ids[index]))
                .setNegativeButton("取消",null).show())
            .setSingleChoiceItems(names,checked,(dialog,which)->{
                dialog.dismiss();
                switchTo(ids[which]);
            })
            .setNegativeButton("取消",null)
            .show();
    }
    private void rename(String id){
        EditText label=new EditText(this);
        label.setSingleLine();label.setText(nameOf(id));label.selectAll();
        label.setHint("留空恢復電視名稱");
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this)
            .setTitle("手機上的電視名稱").setMessage(hostOf(id)+" · 最多 40 字，留空恢復原名")
            .setView(label).setNegativeButton("取消",null).setPositiveButton("儲存",null).show();
        dialog.getButton(-1).setOnClickListener(v->{
            if(!PairStore.rename(this,id,label.getText().toString())){
                label.setError("無法儲存，請檢查名稱或裝置空間。");return;
            }
            pairs=PairStore.list(this);refresh();dialog.dismiss();
        });
    }
    private void switchTo(String id){
        if(id.equals(tvId)&&secret!=null)return;
        String next;
        try{next=PairStore.secret(this,id);}
        catch(IllegalStateException e){
            new android.app.AlertDialog.Builder(this)
                .setTitle("無法讀取「"+nameOf(id)+"」的配對")
                .setMessage("請先重啟手機再試。若仍無法連線，可移除此筆記錄後重新掃描。其他電視和草稿會保留。")
                .setNegativeButton("保留",null)
                .setPositiveButton("移除此筆",(d,k)->{
                    if(joining||sending||id.equals(tvId))return;
                    if(!PairStore.remove(this,id)){
                        notice.setText("移除失敗，請檢查儲存空間後重試。");return;
                    }
                    pairs=PairStore.list(this);
                    if(secret==null)welcome("已移除無法讀取的配對");
                    else{notice.setText("已移除無法讀取的配對。");refresh();}
                }).show();
            return;
        }
        if(!PairStore.select(this,id)){notice.setText("無法儲存選擇，請重試。");return;}
        disconnect();
        tvId=id;secret=next;address=hostOf(id);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        status.setText("正在連接「"+nameOf(id)+"」…");
        notice.setText("已切換電視，請確認電視上的輸入位置。");
        refresh();
        checkTarget();
    }
    private void welcome(String message){
        status.setText(message);
        notice.setText("手機和電視請連到同一個網路。\n\n在電視開啟「星環注音 TV」，選擇「手機輸入」，再用手機掃描畫面上的 QR Code。");
        refresh();
    }
    private static boolean stayedInside(View button,MotionEvent event){
        // A single batched move can include both leaving and re-entering the button.
        int history=event.getHistorySize();
        for(int i=0;i<=history;i++){
            float x=i==history?event.getX():event.getHistoricalX(i);
            float y=i==history?event.getY():event.getHistoricalY(i);
            if(x<0||y<0||x>=button.getWidth()||y>=button.getHeight())return false;
        }
        return true;
    }
    private void beginVoice(){
        if(!foreground||secret==null||sending||joining||privateDestination||speech.active())return;
        int start=draft.getSelectionStart(),end=draft.getSelectionEnd();
        String tv=tvId,target=token;
        speech.start(this::showVoiceStatus,(text,notice)->{
            if(!foreground||privateDestination||!java.util.Objects.equals(tv,tvId)||
                    (target!=null&&!target.equals(token))||
                    start!=draft.getSelectionStart()||end!=draft.getSelectionEnd()){
                showVoiceStatus("輸入位置已變更，未將語音加入草稿。");return;
            }
            Editable value=draft.getText();
            int from=start<0||end<0?value.length():Math.min(start,end);
            int to=start<0||end<0?value.length():Math.max(start,end);
            int newBytes=bytes+text.getBytes(StandardCharsets.UTF_8).length-
                value.subSequence(from,to).toString().getBytes(StandardCharsets.UTF_8).length;
            if(newBytes>LIMIT){showVoiceStatus("草稿超過上限，未加入語音文字。");return;}
            value.replace(from,to,text);
            if(target==null)draftApp=""; // An unbound draft still requires destination confirmation.
            draft.setSelection(from+text.length());
            showVoiceStatus(notice+"已加入草稿；確認後再傳送至電視。");
        });
    }
    private void showVoiceStatus(String message){
        boolean meter=message.contains("dBFS");
        voiceStatus.setAccessibilityLiveRegion(meter?View.ACCESSIBILITY_LIVE_REGION_NONE:View.ACCESSIBILITY_LIVE_REGION_POLITE);
        voiceStatus.setText(message);
        if(!meter)refresh();
    }
    private void refresh(){
        boolean linked=secret!=null;
        input.setVisibility(linked?View.VISIBLE:View.GONE);
        picker.setVisibility(pairs.isEmpty()?View.GONE:View.VISIBLE);
        picker.setText(tvId==null?"選擇電視":"電視："+nameOf(tvId)+"　切換");
        picker.setEnabled(!joining&&!sending&&!pairs.isEmpty());
        forget.setText(pairs.size()>1?"解除這台配對":"解除配對");
        forget.setVisibility(linked?View.VISIBLE:View.GONE);
        forget.setEnabled(!sending&&!joining);
        send.setText(linked?"傳送至 "+nameOf(tvId):"送到電視");
        scan.setText(linked?"新增電視":"掃描 QR Code");
        scan.setEnabled(!pairListUnavailable&&!joining&&!sending);
        boolean ready=linked&&foreground&&!joining&&token!=null;
        boolean editing=!pending.isEmpty();
        for(Button button:edits)button.setEnabled(ready&&(!sending||editing)&&pending.size()<12);
        send.setEnabled(ready&&!sending&&!speech.active()&&bytes>0&&bytes<=LIMIT);
        voice.setEnabled(linked&&foreground&&!joining&&!sending&&!privateDestination);
        voice.setText(speech.polishing()?"使用原文，跳過潤稿":speech.finishing()?"正在處理…":
            speech.active()?"放開轉寫，滑出取消":"按住語音輸入");
        count.setText((bytes>LIMIT?"超出上限  ":"")+bytes+" / "+LIMIT+" 位元組");
        count.setTextColor(bytes>LIMIT?ERROR:MUTED);
    }
    private void disconnect(){
        generation++;
        closeLink();
        secret=address=token=lastTarget=null;
        joining=false;
    }
    @Override protected void onResume(){
        super.onResume();
        foreground=true;
        checkTarget();
    }
    @Override protected void onPause(){
        foreground=false;
        generation++;
        if(joining){
            joining=false;
            if(secret==null)welcome("連接你的電視");
            else notice.setText("已取消新增電視。");
        }
        closeLink();
        refresh();
        super.onPause();
    }
    private void closeLink(){
        if(speech.active()){speech.cancel();voiceStatus.setText("已取消語音輸入。");}
        dismissConfirmation();
        if(bytes>0)draftApp="";
        if(callback!=null){
            getSystemService(ConnectivityManager.class).unregisterNetworkCallback(callback);
            callback=null;
        }
        if(link!=null){link.stop();link=null;}
        if(sending)notice.setText("無法確認是否送達，請先核對電視畫面。");
        sending=false;
        sentRevision=-1;
        token=null;privateDestination=false;
        pending.clear();
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=SCAN)return;
        if(result!=RESULT_OK){
            String error=data==null?null:data.getStringExtra("error");
            if(error!=null)notice.setText(error);
            return;
        }
        Invite invite=Invite.parse(data==null?null:data.getStringExtra("qr"));
        if(invite==null){
            notice.setText("不是有效的星環配對碼。請掃描電視「手機輸入」畫面上的 QR Code。");
            return;
        }
        java.util.ArrayList<PairStore.Pair> matches=new java.util.ArrayList<>();
        for(PairStore.Pair pair:pairs)if(pair.host.equals(invite.address))matches.add(pair);
        if(matches.isEmpty()){join(invite,null);return;}
        String[] options=new String[matches.size()+1];
        options[0]="另存新電視，保留原配對";
        for(int i=0;i<matches.size();i++)options[i+1]="更新「"+matches.get(i).name+"」的配對";
        new android.app.AlertDialog.Builder(this).setTitle("已有電視使用 "+invite.address)
            .setItems(options,(dialog,index)->join(invite,index==0?null:matches.get(index-1).id))
            .setNegativeButton("取消",null).show();
    }
    private void join(Invite invite,String replaceId){
        if(joining||sending||pairListUnavailable)return;
        generation++;
        closeLink();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        joining=true;
        status.setText("正在驗證電視…");
        notice.setText("請保持電視配對畫面開啟。");
        refresh();
        network(invite::exchange,value->{
            joining=false;
            if(value.isEmpty()||"STORE_FAILED".equals(value)){
                String problem=value.isEmpty()?"連線失敗或配對碼已失效。請確認網路並在電視重新產生配對碼。"
                    :"電視無法儲存配對。請檢查電視儲存空間，重啟電視後再試。";
                if(secret==null)welcome(problem);
                else{
                    notice.setText(problem);
                    refresh();
                    checkTarget();
                }
                return;
            }
            String name=invite.name.isEmpty()?"電視":invite.name;
            String id=PairStore.add(this,name,invite.address,value,replaceId);
            if(id==null){
                disconnect();
                welcome("無法安全儲存配對，請檢查裝置儲存空間後重新配對。");
                return;
            }
            pairs=PairStore.list(this);
            lastTarget=null;draftTv=null;
            tvId=id;
            address=invite.address;
            secret=value;
            status.setText("已配對「"+nameOf(id)+"」，等候電視鍵盤");
            notice.setText("請在電視按「完成」，再開啟要輸入的欄位。");
            refresh();
            checkTarget();
        });
    }
    private interface Request {String run()throws IOException,GeneralSecurityException;}
    private void network(Request operation,java.util.function.Consumer<String> action){
        int id=generation;
        new Thread(()->{
            String response;
            try{response=operation.run();}
            catch(IOException|GeneralSecurityException|SecurityException e){response="";}
            String value=response;
            runOnUiThread(()->{
                if(id==generation&&!isDestroyed()&&!isFinishing())action.accept(value);
            });
        },"OrbitPhone").start();
    }
    private void checkTarget(){
        if(!foreground||joining||link!=null||secret==null)return;
        int epoch=++generation;
        link=new Link(address,secret,new Link.Listener(){
            private void ui(Runnable task){
                runOnUiThread(()->{if(epoch==generation&&link!=null)task.run();});
            }
            public void state(String host,String reply){ui(()->showState(host,reply));}
            public void result(String reply){ui(()->ack(reply));}
            public void interrupted(){ui(()->{pending.clear();refresh();});}
        });
        Link current=link;
        current.start();
        callback=new ConnectivityManager.NetworkCallback(){
            private Network previous;
            @Override public void onAvailable(Network next){
                if(previous!=null&&!previous.equals(next))current.networkChanged();
                previous=next;
            }
            @Override public void onLost(Network old){
                if(old.equals(previous))current.networkChanged();
            }
        };
        getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(callback);
    }
    private void showState(String host,String reply){
            dismissConfirmation();
            String previous=token;
            token=null;
            if(reply.startsWith("READY ")){
                if(!address.equals(host)){address=host;PairStore.updateHost(this,tvId,address);pairs=PairStore.list(this);}
                String[] fields=reply.split("\n",4);
                token=fields[0].substring(6);
                destinationApp=fields[1];
                destination=fields[2]+" · "+fields[3];
                if(lastTarget!=null&&!lastTarget.equals(token)&&bytes>0)
                    notice.setText("電視已切換輸入欄。請確認新位置後再送出。");
                else if(lastTarget==null)notice.setText("確認電視上的輸入位置後再送出。");
                lastTarget=token;
            }
            if(token==null||!token.equals(previous))pending.clear();
            privateDestination=reply.equals("BLOCKED");
            if(privateDestination&&speech.active()){
                speech.cancel();voiceStatus.setText("電視目前是私人欄位，已取消語音輸入。");
            }
            String label;
            switch(reply){
                case "BLOCKED":label="私人欄位 · 請用電視鍵盤輸入";break;
                case "BUSY":label="請先完成電視選字";break;
                case "OFF":label="電視鍵盤已關閉";break;
                case "REVOKED":label="電視已撤銷配對，請重新掃描";break;
                case "CONNECTING":label="正在連線…";break;
                case "DISCONNECTED":label="連線中斷，正在重新連線…";break;
                case "WAITING":label="等候連線，請確認網路和電視鍵盤";break;
                default:label=token==null?"等待電視鍵盤":destination+" · 已就緒";
            }
            status.setText(label);
            refresh();
    }
    private void dismissConfirmation(){
        if(confirmation!=null){confirmation.dismiss();confirmation=null;}
    }
    private void send(Wire.Edit edit){
        if(!(edit==null?send:edits[edit.ordinal()]).isEnabled())return;
        if(edit==null&&(!tvId.equals(draftTv)||!token.equals(draftTarget)||!destinationApp.equals(draftApp)||destinationApp.equals("unknown"))){
            String expected=token;
            long expectedRevision=draftRevision;
            confirmation=new android.app.AlertDialog.Builder(this)
                .setTitle("確認送出位置")
                .setMessage("要將手機草稿送到「"+nameOf(tvId)+" · "+address+"」的「"+destination+"」嗎？\n"+destinationApp)
                .setNegativeButton("取消",null)
                .setPositiveButton("確認送出",(dialog,which)->{
                    if(foreground&&send.isEnabled()&&expected.equals(token)&&expectedRevision==draftRevision)
                        transmit();
                }).show();
            return;
        }
        if(edit!=null){
            pending.addLast(edit);
            if(sending){refresh();return;}
        }
        transmit();
    }
    private void transmit(){
        if(link==null||token==null){
            sending=false;notice.setText("尚未連線電視，請稍候再送。");refresh();return;
        }
        Wire.Edit edit=pending.peekFirst();
        boolean typing=edit==null;
        if(typing)getSystemService(InputMethodManager.class).hideSoftInputFromWindow(draft.getWindowToken(),0);
        sentRevision=typing?draftRevision:-1;
        String request=typing?"TEXT "+token+"\n"+draft.getText():edit.request(token);
        sending=true;
        notice.setText(typing?"正在送出文字…":"正在操作電視…");
        refresh();
        link.send(token,request);
    }
    private void ack(String reply){
            boolean typing=sentRevision!=-1;
            boolean unchanged=sentRevision==draftRevision;
            sentRevision=-1;
            sending=false;
            if(typing?("OK".equals(reply)||"DRAFT".equals(reply)):"EDITED".equals(reply)||"BOUNDARY".equals(reply)){
                if(!typing){
                    pending.pollFirst();
                    if(!pending.isEmpty()){transmit();return;}
                }
                if(typing&&unchanged)draft.setText("");
                notice.setText(!typing?"電視已接收操作。":"OK".equals(reply)?"電視已接收文字。":"已放入電視草稿，請在電視按「搜尋」。");
                if(typing&&!unchanged&&bytes>0)notice.append("已保留編輯後的草稿。");
                if(reply.equals("BOUNDARY"))notice.setText("已到文字邊界。");
            }else{
                pending.clear();
                if("BLOCKED".equals(reply))notice.setText("私人欄位不接受手機輸入。");
                else if("STALE".equals(reply))notice.setText("電視已切換輸入欄，未送出。請確認新位置後再送。");
                else if("BUSY".equals(reply))notice.setText("電視忙碌中，請完成選字後再送。");
                else if("FAILED".equals(reply)||"OFF".equals(reply))notice.setText("電視無法執行，請確認輸入欄。");
                else notice.setText("無法確認是否送達。請核對電視畫面，以免重複輸入。");
            }
            refresh();
    }
}
