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
    TextView line(String text,int size,int color){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);
        return v;
    }
    public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff111a2c);root.setPadding(dp(58),dp(26),dp(58),dp(20));
        root.addView(line("星環注音 TV",28,Color.WHITE));
        TextView tip=line("用方向鍵移動，按 OK 輸入。試試 ㄓㄐㄌ 找周杰倫，長按 OK 展開選字。",17,0xffc6d8f9);
        tip.setPadding(0,dp(8),0,dp(16));root.addView(tip);
        EditText field=new EditText(this);field.setHint("在這裡試打中文和英文");field.setTextSize(24);
        field.setSingleLine();field.setSaveEnabled(false);field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setPadding(dp(18),0,dp(18),0);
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
        root.addView(field,new LinearLayout.LayoutParams(-1,dp(64)));
        LinearLayout bar=new LinearLayout(this);bar.setPadding(0,dp(14),0,dp(14));
        for(String s:new String[]{"試打鍵盤","鍵盤設定","切換輸入法","啟用鍵盤","手機輸入"}){
            Button button=new Button(this);button.setText(s);button.setTextSize(16);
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
            bar.addView(button,new LinearLayout.LayoutParams(0,dp(52),1));
        }
        root.addView(bar);
        root.addView(line("空白鍵選第一個候選，選錯可按「重選」。短按返回取消，長按返回刪一字。",16,0xff9cb4d6));
        setContentView(root);field.requestFocus();
    }
}
