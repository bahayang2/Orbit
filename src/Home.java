package tw.local.orbitime;
import android.app.Activity;
import android.os.Bundle;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.content.Intent;
import android.provider.Settings;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

public class Home extends Activity {
    private Button phone;
    @Override protected void onResume(){
        super.onResume();
        Remote.restore(this);
        phone.setText(Remote.key()==null?"手機輸入":"手機：開");
    }
    int dp(int d){return Math.round(d*getResources().getDisplayMetrics().density);}
    private String versionText(){
        try{
            android.content.pm.PackageInfo p=getPackageManager().getPackageInfo(getPackageName(),0);
            return "v"+p.versionName;
        }catch(android.content.pm.PackageManager.NameNotFoundException e){return "v?";}
    }
    TextView line(String text,int size,int color){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);
        return v;
    }
    public void onCreate(Bundle b){
        super.onCreate(b);
        boolean compact=getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density<600;
        ScrollView page=new ScrollView(this);page.setFillViewport(true);page.setBackgroundColor(0xff111a2c);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff111a2c);
        root.setPadding(dp(compact?24:58),dp(compact?18:26),dp(compact?24:58),dp(compact?16:20));
        LinearLayout heading=new LinearLayout(this);heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setBaselineAligned(true);
        heading.addView(line("星環注音 TV",compact?24:28,Color.WHITE));
        TextView version=line(versionText(),compact?14:15,0xff9cb4d6);
        version.setPadding(dp(compact?8:12),0,0,0);version.setTranslationY(dp(2));heading.addView(version);
        root.addView(heading);
        TextView tip=line(compact?"試打注音、英文和數字，點按候選字選詞。":"用方向鍵移動，按 OK 輸入。試試 ㄓㄐㄌ 找周杰倫，長按 OK 展開選字。",compact?15:17,0xffc6d8f9);
        tip.setPadding(0,dp(compact?6:8),0,dp(compact?10:16));root.addView(tip);
        EditText field=new EditText(this);field.setHint("在這裡試打中文和英文");field.setTextSize(compact?22:24);
        field.setSingleLine();field.setSaveEnabled(false);field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setPadding(dp(compact?14:18),0,dp(compact?14:18),0);
        field.setOnFocusChangeListener((v,f)->{
            GradientDrawable g=new GradientDrawable();g.setCornerRadius(dp(12));g.setColor(0xff22324c);
            g.setStroke(dp(2),f?0xff89baff:0xff3a4d69);v.setBackground(g);
        });
        InputMethodManager imm=getSystemService(InputMethodManager.class);
        field.setOnKeyListener((v,k,e)->{
            if(k!=23&&k!=66)return false;
            if(e.getAction()==KeyEvent.ACTION_UP)imm.showSoftInput(field,InputMethodManager.SHOW_IMPLICIT);
            return true;
        });
        root.addView(field,new LinearLayout.LayoutParams(-1,dp(compact?56:64)));
        LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(0,dp(compact?10:14),0,dp(compact?4:14));
        String[][] groups=compact
                ?new String[][]{{"試打鍵盤","鍵盤設定","切換輸入法"},{"啟用鍵盤","手機輸入"}}
                :new String[][]{{"試打鍵盤","鍵盤設定","切換輸入法","啟用鍵盤","手機輸入"}};
        for(int g=0;g<groups.length;g++){
            LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp=new LinearLayout.LayoutParams(-1,-2);
            if(g>0)rowLp.topMargin=dp(8);
            bar.addView(row,rowLp);
            for(String s:groups[g]){
                Button button=new Button(this);button.setText(s);button.setTextSize(compact?15:16);
                button.setAllCaps(false);button.setSingleLine(true);
                if(compact)button.setPadding(dp(4),0,dp(4),0);
                if(s.equals("手機輸入"))phone=button;
                button.setOnClickListener(v->{
                    if(s.equals("試打鍵盤")){field.requestFocus();imm.showSoftInput(field,0);}
                    else if(s.equals("手機輸入"))startActivity(new Intent(this,PairScreen.class));
                    else if(s.equals("切換輸入法"))imm.showInputMethodPicker();
                    else if(s.equals("啟用鍵盤")){
                        Intent i=new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS);
                        if(i.resolveActivity(getPackageManager())!=null)startActivity(i);
                        else Toast.makeText(this,"請到系統設定的鍵盤選單啟用",Toast.LENGTH_LONG).show();
                    }else{
                        startActivity(new Intent(this,Customize.class));
                    }
                });
                row.addView(button,new LinearLayout.LayoutParams(0,dp(compact?48:52),1));
            }
        }
        root.addView(bar);
        root.addView(line(compact?"點按候選字選詞；選錯可按「重選」。按「符號」切換標點與符號。":"空白鍵選第一個候選，選錯可按「重選」。短按返回取消，長按返回刪一字。",compact?14:16,0xff9cb4d6));
        page.addView(root,new ScrollView.LayoutParams(-1,-2));
        setContentView(page);field.requestFocus();
    }
}
