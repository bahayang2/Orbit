package tw.local.orbitime;
import android.app.*;
import android.os.Bundle;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

public class Customize extends Activity{
    static final int[] COLORS={0xff155ad4,0xff006b5e,0xff773ac0,0xffae4100};
    static final String[] KEYS={"height","font","focus","gap","dark","dynamic","learn","compact","contrast","shortcuts"};
    static final String[] LABEL={"鍵盤高度","字體大小","焦點顏色","按鍵間距","深色模式","略過無效注音","記住常選字詞","手機直向數字","高對比","常用字串快捷列"};
    static final String[][] VALUES={{"精簡","標準","舒適","加高"},{"小","標準","大","特大"},
            {"藍色","青綠","紫色","橙色"},{"窄","標準","寬","特寬"},{"關","開"},{"關","開"},{"關","開"},{"九宮格","單列"},{"關","開"},{"關","開"}};
    private static final int MIC=KEYS.length+2;
    final Button[] buttons=new Button[KEYS.length+3];
    SharedPreferences prefs;
    private LinearLayout preview;
    private void preview(){
        preview.removeAllViews();
        boolean dark=value(4)==1,contrast=value(8)==1;
        preview.setBackgroundColor(dark?0xff171c26:0xffe8eef7);
        String[] lines=value(7)==1?new String[]{"1234567890","ㄅㄉˇˋㄓˊ","ㄆㄊㄍㄐㄔㄗ"}:new String[]{"ㄅㄉˇˋㄓˊ","ㄆㄊㄍㄐㄔㄗ","ㄇㄋㄎㄑㄕㄘ"};
        for(String line:lines){
            LinearLayout row=new LinearLayout(this);preview.addView(row,-1,dp(34+value(0)*6));
            for(char ch:line.toCharArray()){
                boolean focus=ch=='ㄓ';
                TextView key=new TextView(this);key.setGravity(Gravity.CENTER);key.setText(String.valueOf(ch));key.setTextSize(15+value(1)*2);
                key.setTextColor(focus?Color.WHITE:dark?(contrast?Color.WHITE:0xffedf3ff):(contrast?Color.BLACK:0xff192534));
                GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(6));
                bg.setColor(focus?COLORS[value(2)]:dark?0xff293342:Color.WHITE);
                if(focus)bg.setStroke(dp(2),dark?Color.WHITE:0xff10274d);
                key.setBackground(bg);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
                int gap=dp(1+value(3));lp.setMargins(gap,gap,gap,gap);row.addView(key,lp);
            }
        }
    }
    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    static boolean flag(SharedPreferences prefs,String key,boolean fallback){
        try{return prefs.getBoolean(key,fallback);}
        catch(ClassCastException damaged){return !key.equals("learn")&&fallback;}
    }
    static int scale(SharedPreferences prefs,String key){
        int fallback=key.equals("focus")?0:1;
        try{return Math.max(0,Math.min(3,prefs.getInt(key,fallback)));}
        catch(ClassCastException damaged){return fallback;}
    }
    int value(int i){
        if(i>=4)return flag(prefs,KEYS[i],i==5||i==6||i==9)?1:0;
        return scale(prefs,KEYS[i]);
    }
    void decorate(int i){
        Button b=buttons[i];
        GradientDrawable shape=new GradientDrawable();shape.setCornerRadius(dp(12));
        shape.setColor(b.hasFocus()?COLORS[value(2)]:0xff25344c);
        b.setBackground(shape);b.setTextColor(Color.WHITE);
        if(i==MIC){
            int count=RemoteVoiceKey.bindings(prefs).size();
            b.setText(count==0?"指定麥克風鍵":"指定麥克風鍵（已設定 "+count+" 個）");return;
        }
        if(i>=KEYS.length){b.setText(i==KEYS.length?"恢復預設外觀":"清除學習紀錄");return;}
        b.setContentDescription(LABEL[i]+"，"+VALUES[i][value(i)]);
        b.setText(LABEL[i]+"   ‹  "+VALUES[i][value(i)]+"  ›");
    }
    private AlertDialog current;
    @Override protected void onStop(){
        if(current!=null)current.dismiss();
        current=null;
        super.onStop();
    }
    void step(int i,int delta){
        if(current!=null&&current.isShowing())return;
        if(i==MIC){chooseMicKey();return;}
        if(i==KEYS.length){
            SharedPreferences.Editor edit=prefs.edit();
            for(int j:new int[]{0,1,2,3,4,7,8})edit.remove(KEYS[j]);
            edit.apply();for(int j=0;j<buttons.length;j++)decorate(j);preview();return;
        }
        if(i>KEYS.length){
            current=new AlertDialog.Builder(this).setTitle("清除本機選字次數？")
                    .setNegativeButton("取消",null).setPositiveButton("清除",(d,k)->{
                        if(d!=current||!current.isShowing())return;
                        getSharedPreferences("counts",0).edit().clear().apply();
                        Toast.makeText(this,"已清除選字次數",Toast.LENGTH_SHORT).show();
                    }).show();
            return;
        }
        int n=VALUES[i].length,index=(value(i)+delta+n)%n;
        if(i>=4)prefs.edit().putBoolean(KEYS[i],index==1).apply();
        else prefs.edit().putInt(KEYS[i],index).apply();
        decorate(i);preview();
    }
    private void chooseMicKey(){
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle("指定麥克風鍵")
            .setMessage("請按下遙控器的麥克風鍵再放開。這裡不會錄音。\n若系統直接開啟助手，星環就收不到該鍵。")
            .setNegativeButton("取消",null);
        if(!RemoteVoiceKey.bindings(prefs).isEmpty()){
            builder.setNeutralButton("清除自訂鍵",(d,k)->{
                if(d!=current||!current.isShowing())return;
                RemoteVoiceKey.save(prefs,null);decorate(MIC);
            });
        }
        current=builder.setOnKeyListener(new android.content.DialogInterface.OnKeyListener(){
            String pending;
            long downTime;
            public boolean onKey(android.content.DialogInterface dialog,int code,KeyEvent event){
                if(dialog!=current||!current.isShowing())return false;
                if(code==KeyEvent.KEYCODE_BACK||OrbitIME.confirm(code)
                        ||(code>=KeyEvent.KEYCODE_DPAD_UP&&code<=KeyEvent.KEYCODE_DPAD_RIGHT))return false;
                String binding=RemoteVoiceKey.binding(event);
                if(binding==null){
                    if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)
                        ((AlertDialog)dialog).setMessage("此鍵無法指定，請改按遙控器的麥克風鍵。");
                    return false;
                }
                if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){
                    pending=binding;downTime=event.getDownTime();
                }
                if(event.getAction()==KeyEvent.ACTION_UP&&binding.equals(pending)&&event.getDownTime()>=downTime){
                    pending=null;
                    if(!event.isCanceled()){
                        dialog.dismiss();
                        String name=code==KeyEvent.KEYCODE_UNKNOWN?"掃描碼 "+event.getScanCode():
                                KeyEvent.keyCodeToString(code).replace("KEYCODE_","");
                        current=new AlertDialog.Builder(Customize.this).setTitle("指定麥克風鍵？")
                            .setMessage("在星環鍵盤中按住 "+name+" 會錄音，放開後送往辨識服務。請在「語音輸入設定」確認遙控器音源。")
                            .setNegativeButton("取消",null).setPositiveButton("指定",(d,k)->{
                                if(d!=current||!current.isShowing())return;
                                RemoteVoiceKey.save(prefs,binding);decorate(MIC);
                            }).show();
                    }
                }
                return true;
            }
        }).show();
    }
    public void onCreate(Bundle b){
        super.onCreate(b);prefs=getSharedPreferences("style",0);
        ScrollView scroller=new ScrollView(this);scroller.setBackgroundColor(0xff111a2c);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        int side=dp(getResources().getConfiguration().screenWidthDp<600?16:24);
        box.setPadding(side,dp(24),side,dp(24));scroller.addView(box);
        TextView title=new TextView(this);title.setText("星環注音   /   鍵盤設定");title.setTextColor(Color.WHITE);title.setTextSize(26);box.addView(title);
        boolean wide=getResources().getConfiguration().screenWidthDp>=700;
        LinearLayout screen=new LinearLayout(this);screen.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        screen.setBackgroundColor(0xff111a2c);screen.setGravity(Gravity.CENTER);
        preview=new LinearLayout(this);preview.setOrientation(LinearLayout.VERTICAL);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        preview.setPadding(dp(6),dp(4),dp(6),dp(4));preview();
        if(!wide)screen.addView(preview,-1,-2);
        screen.addView(scroller,new LinearLayout.LayoutParams(wide?0:-1,wide?-1:0,1));
        if(wide)screen.addView(preview,new LinearLayout.LayoutParams(0,-2,1));
        for(int i=0;i<buttons.length;i++){
            final int id=i;
            Button x=buttons[i]=new Button(this);x.setTextSize(18);x.setFocusable(true);
            x.setMinimumHeight(dp(56));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);
            box.addView(x,lp);
            x.setOnClickListener(v->step(id,1));
            x.setOnFocusChangeListener((v,f)->decorate(id));
            x.setOnKeyListener((v,k,e)->{
                if(id>=KEYS.length||(k!=21&&k!=22))return false;
                if(e.getAction()==0&&e.getRepeatCount()==0)step(id,k==21?-1:1);
                return true;
            });
            decorate(i);
        }
        TextView t=new TextView(this);t.setTextSize(15);t.setTextColor(0xffb8cbe7);t.setPadding(0,dp(14),0,0);
        t.setText("點選項目或使用左右鍵調整，按返回鍵離開。設定會在下次開啟鍵盤時套用。\n選字次數只存於本機，不記錄完整輸入內容。");
        box.addView(t);setContentView(screen);buttons[0].requestFocus();
    }
}
