package tw.local.orbitphone;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Style {
    static final int WHITE=0xffffffff, MUTED=0xffb8cbe7, ACCENT=0xff89baff, SUCCESS=0xff81ebcf,
            WARNING=0xffffd599, ERROR=0xffffb3ae, SURFACE=0xff22324c, EDGE=0xff3a4d69,
            BLUE=0xff2355d3, RIPPLE=0x33ffffff;
    static final int TITLE=26, SECTION=20, INPUT=18, BODY=16, NOTE=14;
    static final int XS=4, SM=8, MD=12, LG=16, XL=24, TOUCH=52, MAX_WIDTH=560;
    private static final int RADIUS=12, HAIRLINE=1, OUTLINE=2;
    private final Activity activity;

    Style(Activity activity){this.activity=activity;}
    int dp(int value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    void add(LinearLayout parent,View child,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(gap);
        parent.addView(child,lp);
    }
    TextView line(String text,int size,int color){
        TextView v=new TextView(activity);
        v.setText(text);v.setTextSize(size);v.setTextColor(color);
        if(size>=SECTION)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        return v;
    }
    private GradientDrawable shape(int fill,int stroke,int width){
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(dp(RADIUS));bg.setColor(fill);bg.setStroke(dp(width),stroke);
        return bg;
    }
    private StateListDrawable states(int fill){
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{-android.R.attr.state_enabled},shape(SURFACE,SURFACE,HAIRLINE));
        bg.addState(new int[]{android.R.attr.state_focused},shape(fill,ACCENT,OUTLINE));
        bg.addState(new int[0],shape(fill,fill==BLUE?BLUE:EDGE,HAIRLINE));
        return bg;
    }
    EditText field(String hint,int inputType,int action,boolean multi){
        EditText v=new EditText(activity);
        v.setSingleLine(!multi);v.setInputType(inputType);
        v.setImeOptions(action|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        v.setSaveEnabled(false);v.setId(View.generateViewId());
        v.setHint(hint);v.setHintTextColor(MUTED);v.setTextColor(WHITE);v.setTextSize(INPUT);
        v.setBackground(states(SURFACE));v.setMinHeight(dp(TOUCH));
        v.setPadding(dp(LG),dp(MD),dp(LG),dp(MD));
        v.setGravity(Gravity.START|(multi?Gravity.TOP:Gravity.CENTER_VERTICAL));
        if(multi)v.setMinLines(6);
        return v;
    }
    Button button(String text,boolean primary,View.OnClickListener action){
        Button v=new Button(activity);
        v.setText(text);v.setTextSize(BODY);v.setAllCaps(false);
        v.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},
                new int[]{MUTED,primary?WHITE:ACCENT}));
        v.setStateListAnimator(null);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(RIPPLE),states(primary?BLUE:SURFACE),null));
        v.setMinHeight(dp(TOUCH));v.setPadding(dp(LG),dp(MD),dp(LG),dp(MD));
        v.setOnClickListener(action);
        return v;
    }
}
