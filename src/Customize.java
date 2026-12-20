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
    static final String[] KEYS={"height","font","focus","gap","dark","dynamic","learn"};
    static final String[] LABEL={"鍵盤高度","字體大小","焦點顏色","按鍵間距","深色模式","略過無效注音","記住常選字詞"};
    static final String[][] VALUES={{"精簡","標準","舒適","加高"},{"小","標準","大","特大"},
            {"藍色","青綠","紫色","橙色"},{"窄","標準","寬","特寬"},{"關","開"},{"關","開"},{"關","開"}};
    final Button[] buttons=new Button[8];
    SharedPreferences prefs;
    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    int value(int i){
        if(i>=4)return prefs.getBoolean(KEYS[i],i!=4)?1:0;
        return Math.max(0,Math.min(VALUES[i].length-1,prefs.getInt(KEYS[i],i==2?0:1)));
    }
    void decorate(int i){
        Button b=buttons[i];
        GradientDrawable shape=new GradientDrawable();shape.setCornerRadius(dp(12));
        shape.setColor(b.hasFocus()?COLORS[value(2)]:0xff25344c);
        b.setBackground(shape);b.setTextColor(Color.WHITE);
        if(i!=7)b.setContentDescription(LABEL[i]+"，"+VALUES[i][value(i)]);
        b.setText(i==7?"清除學習紀錄":LABEL[i]+"      ‹    "+VALUES[i][value(i)]+"    ›");
    }
    void step(int i,int delta){
        if(i==7){
            new AlertDialog.Builder(this).setTitle("清除本機選字次數？")
                    .setNegativeButton("取消",null).setPositiveButton("清除",(d,k)->{
                        getSharedPreferences("counts",0).edit().clear().apply();
                        Toast.makeText(this,"已清除選字次數",Toast.LENGTH_SHORT).show();
                    }).show();
            return;
        }
        int n=VALUES[i].length,index=(value(i)+delta+n)%n;
        if(i>=4)prefs.edit().putBoolean(KEYS[i],index==1).apply();
        else prefs.edit().putInt(KEYS[i],index).apply();
        decorate(i);
    }
    public void onCreate(Bundle b){
        super.onCreate(b);prefs=getSharedPreferences("style",0);
        ScrollView scroller=new ScrollView(this);scroller.setBackgroundColor(0xff111a2c);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        int side=dp(getResources().getConfiguration().screenWidthDp<600?16:64);
        box.setPadding(side,dp(24),side,dp(24));scroller.addView(box);
        TextView title=new TextView(this);title.setText("星環注音   /   鍵盤設定");title.setTextColor(Color.WHITE);title.setTextSize(26);box.addView(title);
        for(int i=0;i<8;i++){
            final int id=i;
            Button x=buttons[i]=new Button(this);x.setTextSize(18);x.setFocusable(true);
            x.setMinimumHeight(dp(56));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);
            box.addView(x,lp);
            x.setOnClickListener(v->step(id,1));
            x.setOnFocusChangeListener((v,f)->decorate(id));
            x.setOnKeyListener((v,k,e)->{
                if(id==7||(k!=21&&k!=22))return false;
                if(e.getAction()==0&&e.getRepeatCount()==0)step(id,k==21?-1:1);
                return true;
            });
            decorate(i);
        }
        TextView t=new TextView(this);t.setTextSize(15);t.setTextColor(0xffb8cbe7);t.setPadding(0,dp(14),0,0);
        t.setText("點選項目或使用左右鍵調整，按返回鍵離開。設定會在下次開啟鍵盤時套用。\n選字次數只存於本機，不記錄完整輸入內容。");
        box.addView(t);setContentView(scroller);buttons[0].requestFocus();
    }
}
