package tw.local.orbitime;

import android.app.Activity;
import android.graphics.*;
import android.net.*;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.net.*;
import java.util.Collections;
import tw.local.orbitphone.Invite;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PairScreen extends Activity implements Remote.Pairing {
    private ImageView image;
    private TextView title,detail;
    private Button renew,revoke,done;
    private LinearLayout rows;
    private ScrollView list;
    private final Map<String,Button> buttons=new LinkedHashMap<>();
    private final Runnable update=this::updateStatus;
    private int size;
    private boolean unreadable,resumed;
    private android.app.AlertDialog confirmation;
    private final Runnable expired=()->{
        if(Remote.awaitingScan(this))message("配對碼已過期","請重新產生 QR Code。");
    };

    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(LinearLayout box,int sp,int color){
        TextView text=new TextView(this);
        text.setTextSize(sp);
        text.setTextColor(color);
        text.setPadding(0,0,0,dp(14));
        box.addView(text);
        return text;
    }
    private Button button(LinearLayout box,String text,View.OnClickListener action){
        Button b=new Button(this);
        b.setText(text);
        b.setTextSize(16);
        b.setOnClickListener(action);
        box.addView(b,new LinearLayout.LayoutParams(-1,dp(48)));
        return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout root=new LinearLayout(this);
        root.setBackgroundColor(0xff111a2c);
        root.setGravity(Gravity.CENTER);
        android.util.DisplayMetrics metrics=getResources().getDisplayMetrics();
        size=Math.min(metrics.heightPixels*7/10,metrics.widthPixels*2/5);
        image=new ImageView(this);
        image.setContentDescription("星環手機配對 QR Code");
        root.addView(image,size,size);
        list=new ScrollView(this);
        rows=new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(8),dp(8),dp(8),dp(8));
        list.addView(rows);
        list.setVisibility(View.GONE);
        root.addView(list,metrics.widthPixels*42/100,metrics.heightPixels*7/10);
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(36),0,0,0);
        title=label(box,26,Color.WHITE);
        detail=label(box,17,0xffc6d8f9);
        done=button(box,"完成",v->finish());
        renew=button(box,"重新產生 QR Code",v->confirm(true));
        revoke=button(box,"解除所有配對",v->confirm(false));
        root.addView(box,metrics.widthPixels*43/100,-2);
        setContentView(root);
    }
    @Override protected void onStart(){
        super.onStart();
        Remote.observer=update;
        unreadable=!Remote.restore(this);
        if(unreadable){
            message("無法讀取配對","請先重新啟動電視。若仍無法讀取，可撤銷舊授權後重新配對。");
            renew.setText("撤銷並重新配對");
            done.requestFocus();
        }else if(Remote.key()==null)generate();
        else paired();
    }
    @Override protected void onStop(){
        if(Remote.observer==update)Remote.observer=null;
        clear();
        super.onStop();
    }
    @Override protected void onResume(){
        super.onResume();
        resumed=true;
    }
    @Override protected void onPause(){
        resumed=false;
        Remote.clearRead();
        super.onPause();
    }
    private void clear(){
        Remote.clearRead();
        if(confirmation!=null){
            confirmation.dismiss();
            confirmation=null;
        }
        Remote.endInvite(this);
        image.removeCallbacks(expired);
        image.setImageDrawable(null);
        image.setVisibility(View.GONE);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void message(String heading,String text){
        clear();
        title.setText(heading);
        detail.setText(text);
        done.setVisibility(View.VISIBLE);
        boolean linked=Remote.key()!=null;
        renew.setText(linked?"新增手機":"重新產生 QR Code");
        revoke.setVisibility(linked||unreadable?View.VISIBLE:View.GONE);
        showPhones();
        (linked?done:renew).requestFocus();
    }
    private void showPhones(){
        rows.removeAllViews();buttons.clear();
        list.setVisibility(Remote.phones().isEmpty()?View.GONE:View.VISIBLE);
        for(String id:Remote.phones().keySet()){
            Button row=button(rows,"",v->manage(id));
            row.setSingleLine(true);
            row.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.setAllCaps(false);
            row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            buttons.put(id,row);
        }
        updateStatus();
    }
    private void updateStatus(){
        buttons.forEach((id,b)->b.setText((Remote.online(id)?"●  已連線    ":"○  未連線    ")+Remote.phones().get(id)));
    }
    private void manage(String id){
        String name=Remote.phones().get(id);
        if(name==null)return;
        boolean approved=Remote.canRead(id);
        confirmation=new android.app.AlertDialog.Builder(this).setTitle(name)
            .setItems(new String[]{"重新命名","解除這支手機的配對",approved?"取消讀取授權":"允許讀取常用字串"},(d,i)->{
                if(i==0)rename(id,name);
                else if(i==2){
                    if(!approved)confirmRead(id,name);
                    else if(Remote.canRead(id))Remote.clearRead();
                }
                else confirmation=new android.app.AlertDialog.Builder(this)
                    .setTitle("解除「"+name+"」的配對？").setMessage("這支手機將立即中斷連線，其他手機不受影響。")
                    .setNegativeButton("取消",null).setPositiveButton("解除配對",(dialog,k)->change(id,null)).show();
            }).setNegativeButton("取消",null).show();
    }
    private void confirmRead(String id,String name){
        confirmation=new android.app.AlertDialog.Builder(this)
            .setTitle("允許「"+name+"」讀取全部常用字串？")
            .setMessage("包含隱藏的原文、別名與分類。僅限這支手機在 60 秒內讀取一次。離開配對頁即取消授權。")
            .setNegativeButton("取消",null).setPositiveButton("允許一次",(dialog,k)->{
                if(!resumed||dialog!=confirmation||!confirmation.isShowing()||isFinishing()||
                        Remote.observer!=update||!name.equals(Remote.phones().get(id)))return;
                if(Remote.approveRead(id))Toast.makeText(this,"請在 60 秒內從這支手機讀取，並留在配對頁。",Toast.LENGTH_LONG).show();
            }).show();
        confirmation.getButton(-2).requestFocus();
    }
    private void rename(String id,String name){
        EditText field=new EditText(this);
        field.setSingleLine();field.setText(name);field.selectAll();
        confirmation=new android.app.AlertDialog.Builder(this).setTitle("重新命名手機").setView(field)
            .setNegativeButton("取消",null).setPositiveButton("儲存",null).show();
        confirmation.getButton(-1).setOnClickListener(v->{
            String value=Invite.cleanLabel(field.getText().toString(),40);
            if(value.isEmpty()){field.setError("請輸入名稱");return;}
            if(duplicate(id,value)){field.setError("已使用這個名稱");return;}
            change(id,value);
        });
        field.requestFocus();
    }
    private boolean duplicate(String id,String value){
        for(Map.Entry<String,String> e:Remote.phones().entrySet())
            if(!e.getKey().equals(id)&&e.getValue().equals(value))return true;
        return false;
    }
    private void change(String id,String value){
        Map<String,String> next=new LinkedHashMap<>(Remote.phones());
        if(!next.containsKey(id))return;
        if(value==null)next.remove(id);else next.put(id,value);
        if(!Remote.save(this,next)){storageFailed();return;}
        paired();
        if(buttons.containsKey(id))buttons.get(id).requestFocus();
    }
    private boolean revokeKey(){
        if(Remote.save(this,Collections.emptyMap())){unreadable=false;return true;}
        message("撤銷失敗","請檢查儲存空間並重試。");
        return false;
    }
    @Override public boolean persist(String value){return persist(value,"");}
    @Override public boolean persist(String value,String label){
        Map<String,String> next=new LinkedHashMap<>(Remote.phones());
        String base=label.isEmpty()?"手機":label;
        String name=label.isEmpty()?"手機 1":label;
        for(int n=2;duplicate(value,name);n++)name=Invite.cleanLabel(base,30)+" "+n;
        next.put(value,name);
        return Remote.save(this,next);
    }
    @Override public void storageFailed(){
        message("電視無法儲存配對","請檢查電視的可用儲存空間，重新啟動後再配對。");
    }
    @Override public void paired(){
        if(Remote.phones().isEmpty())message("尚未配對手機","選擇「重新產生 QR Code」新增手機。");
        else message("已配對手機 · "+Remote.phones().size()+" 支",
            "選擇左側手機可允許讀取常用字串、重新命名或解除配對。\n開啟星環鍵盤後，已連線的手機都能輸入。");
    }
    @Override public void unavailable(){
        if(Remote.key()!=null)
            message("手機接收未確認","請檢查手機是否已配對，必要時再新增手機。其他授權不受影響。");
        else message("無法啟動配對","請確認網路連線後再試。");
    }
    private String tvName(){
        String name=null;
        try{name=Settings.Global.getString(getContentResolver(),Settings.Global.DEVICE_NAME);}
        catch(RuntimeException ignored){}
        return Invite.displayName(name,Build.MODEL,Build.MANUFACTURER);
    }
    private String localAddress(){
        ConnectivityManager cm=getSystemService(ConnectivityManager.class);
        Network active=cm.getActiveNetwork();
        if(active==null)return null;
        LinkProperties links=cm.getLinkProperties(active);
        if(links!=null)for(LinkAddress link:links.getLinkAddresses()){
            InetAddress ip=link.getAddress();
            if(ip instanceof Inet4Address&&ip.isSiteLocalAddress())return ip.getHostAddress();
        }
        return null;
    }
    static BitMatrix matrix(String code,int size)throws WriterException{
        return new QRCodeWriter().encode(code,BarcodeFormat.QR_CODE,size,size,
            Collections.singletonMap(EncodeHintType.ERROR_CORRECTION,ErrorCorrectionLevel.Q));
    }
    static Bitmap render(BitMatrix bits){
        int width=bits.getWidth(),height=bits.getHeight();
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.RGB_565);
        // Bound scratch space on 4K TVs without crossing into native code for every row.
        int[] pixels=new int[width*16];
        for(int top=0;top<height;top+=16){
            int rows=Math.min(16,height-top);
            for(int y=0;y<rows;y++)for(int x=0;x<width;x++)
                pixels[y*width+x]=bits.get(x,top+y)?Color.BLACK:Color.WHITE;
            bitmap.setPixels(pixels,0,width,0,top,width,rows);
        }
        return bitmap;
    }
    private void confirm(boolean renewPair){
        if(confirmation!=null&&confirmation.isShowing())return;
        if(renewPair&&!unreadable&&(Remote.key()==null||Remote.awaitingScan(this))){generate();return;}
        String original=Remote.key();
        confirmation=new android.app.AlertDialog.Builder(this)
            .setTitle(renewPair&&!unreadable?"另外新增手機？":"解除所有手機的配對？")
            .setMessage(renewPair&&!unreadable?"已儲存的配對將保留。":"所有手機將立即斷線，必須重新掃描配對碼。")
            .setNegativeButton("取消",null).setPositiveButton(renewPair?"產生配對碼":"解除所有配對",(d,k)->{
                if(d!=confirmation||!confirmation.isShowing()||!java.util.Objects.equals(original,Remote.key()))return;
                confirmation=null;
                if(renewPair){if(!unreadable||revokeKey())generate();}
                else if(revokeKey())finish();
            }).show();
        confirmation.getButton(-2).requestFocus();
    }
    private void generate(){
        String ip=localAddress();
        if(ip==null){
            message("找不到區域網路","請將電視與手機連至同一個私人網路，再重新產生配對碼。");
            return;
        }
        clear();
        list.setVisibility(View.GONE);
        String payload=new Invite(ip,Remote.invite(this,tvName())).encode();
        try{
            image.setImageBitmap(render(matrix(payload,size)));
        }catch(WriterException e){unavailable();return;}
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        image.setVisibility(View.VISIBLE);
        title.setText("掃描配對手機");
        detail.setText("將手機連到與電視相同的網路。\n開啟「星環手機輸入」，按「掃描 QR Code」對準左方圖案。\n\n配對碼限用一次，2 分鐘內有效。請勿分享。");
        renew.setText("重新產生 QR Code");
        done.setVisibility(View.VISIBLE);
        revoke.setVisibility(View.GONE);
        renew.requestFocus();
        image.postDelayed(expired,Remote.VALID_MS);
    }
}
