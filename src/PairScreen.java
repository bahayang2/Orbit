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
import tw.local.orbitphone.PairStore;

public final class PairScreen extends Activity implements Remote.Pairing {
    private ImageView image;
    private TextView title,detail;
    private Button renew,revoke,done;
    private int size;
    private boolean unreadable;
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
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(36),0,0,0);
        title=label(box,26,Color.WHITE);
        detail=label(box,17,0xffc6d8f9);
        done=button(box,"完成",v->finish());
        renew=button(box,"重新產生 QR Code",v->confirm(true));
        revoke=button(box,"關閉並撤銷",v->confirm(false));
        root.addView(box,metrics.widthPixels*43/100,-2);
        setContentView(root);
    }
    @Override protected void onStart(){
        super.onStart();
        unreadable=!Remote.restore(this);
        if(unreadable){
            message("無法讀取配對","請先重新啟動電視。若仍無法讀取，可撤銷舊授權後重新配對。");
            renew.setText("撤銷並重新配對");
            done.requestFocus();
        }else if(Remote.key()==null)generate();
        else paired();
    }
    @Override protected void onStop(){
        clear();
        super.onStop();
    }
    private void clear(){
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
        renew.setText(linked?"撤銷並重新配對":"重新產生 QR Code");
        revoke.setVisibility(linked?View.VISIBLE:View.GONE);
        (linked?done:renew).requestFocus();
    }
    private boolean revokeKey(){
        Remote.configure(null);
        if(PairStore.clear(this)){unreadable=false;return true;}
        message("撤銷失敗","請檢查儲存空間並重試。");
        return false;
    }
    @Override public boolean persist(String value){return PairStore.save(this,value,null);}
    @Override public void storageFailed(){
        PairStore.clear(this);
        message("電視無法儲存配對","請檢查電視的可用儲存空間，重新啟動後再配對。");
    }
    @Override public void paired(){
        message("已記住配對","開啟星環鍵盤後，手機會自動連線。換手機請選「撤銷並重新配對」。");
    }
    @Override public void unavailable(){
        if(Remote.key()!=null)
            message("手機接收未確認","電視已儲存配對。請先查看手機，若無法連線，請撤銷並重新配對。");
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
        if(renewPair&&Remote.key()==null&&!unreadable){generate();return;}
        String original=Remote.key();
        confirmation=new android.app.AlertDialog.Builder(this)
            .setTitle(renewPair?"撤銷並重新配對？":"關閉手機輸入？")
            .setMessage("原手機將無法再連線，必須重新掃描配對碼。")
            .setNegativeButton("取消",null).setPositiveButton(renewPair?"重新配對":"撤銷",(d,k)->{
                if(d!=confirmation||!confirmation.isShowing()||!java.util.Objects.equals(original,Remote.key()))return;
                confirmation=null;
                if(renewPair)generate();else if(revokeKey())finish();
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
        if(!revokeKey())return;
        String payload=new Invite(ip,Remote.invite(this,tvName())).encode();
        try{
            image.setImageBitmap(render(matrix(payload,size)));
        }catch(WriterException e){unavailable();return;}
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        image.setVisibility(View.VISIBLE);
        title.setText("掃描配對手機");
        detail.setText("將手機連到與電視相同的網路。\n開啟「星環手機輸入」，按「掃描 QR Code」對準左方圖案。\n\n配對碼限用一次，2 分鐘內有效。請勿分享。");
        renew.setText("重新產生 QR Code");
        done.setVisibility(View.GONE);
        revoke.setVisibility(View.VISIBLE);
        renew.requestFocus();
        image.postDelayed(expired,Remote.VALID_MS);
    }
}
