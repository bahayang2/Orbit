package tw.local.orbitime;

import android.view.*;
import android.graphics.*;
import java.util.*;

final class Board extends View {
    private final OrbitIME ime;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final ArrayList<ArrayList<Key>> rows=new ArrayList<>();
    boolean expanded;
    private int gridIndex;
    private static final int GRID=24;
    private final int[] lastRow={1,1},lastCol={0,0};
    void rememberFocus(){
        int i=ime.zh?0:1;
        if(ime.symbols||(row==0?savedRow:row)==5)return;
        lastRow[i]=row==0?savedRow:row;lastCol[i]=row==0?savedCol:col;
    }
    void restoreFocus(){
        int i=ime.zh?0:1;
        expanded=false;anchor=-1;row=lastRow[i];col=lastCol[i];
    }
    private int savedRow=1,savedCol=0;
    int row=1,col=0;
    private float anchor=-1, step, left, right, top, padStart;
    private static final class Key {
        final String value;
        final RectF box;
        Key(String s,RectF b){value=s;box=b;}
    }
    Board(OrbitIME service){
        super(service);ime=service;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription("星環注音鍵盤");
    }
    void reset(){expanded=false;savedRow=row=1;savedCol=col=0;anchor=-1;}
    void update(){if(getWidth()>0)layoutKeys();invalidate();}
    void toCandidates(){
        if(ime.choices.length==0)return;
        if(row!=0){savedRow=row;savedCol=col;}
        row=0;col=1;anchor=-1;update();
    }
    void openGrid(){
        if(ime.choices.length==0)return;
        gridIndex=Math.min(ime.choices.length-1,ime.page*6+(row==0?Math.max(0,col-1):0));
        if(row!=0){savedRow=row;savedCol=col;}
        row=0;col=1;expanded=true;invalidate();Remote.changed();
    }
    void closeGrid(){
        expanded=false;row=savedRow;col=savedCol;anchor=-1;update();Remote.changed();
    }
    void turnGrid(int d){
        int n=(ime.choices.length+GRID-1)/GRID;
        gridIndex=Math.min(ime.choices.length-1,((gridIndex/GRID+n+d)%n)*GRID+gridIndex%GRID);
        invalidate();
    }
    private void gridMove(int k){
        int n=ime.choices.length;
        if(k==21||k==22)gridIndex=(gridIndex+n+(k==21?-1:1))%n;
        else if(k==20)gridIndex=gridIndex+6<n?gridIndex+6:gridIndex%6;
        else gridIndex=gridIndex>=6?gridIndex-6:gridIndex+6*((n-1-gridIndex)/6);
        invalidate();
    }
    void leaveCandidates(){
        expanded=false;
        if(row==0){row=savedRow;col=savedCol;anchor=-1;}
    }
    String key(){return rows.isEmpty()?"":rows.get(row).get(col).value;}
    void activate(){
        if(expanded){ime.select(gridIndex);return;}
        if(!rows.isEmpty()&&(row==0||!ime.blocked(key())))ime.tap(key());
    }
    @Override protected void onMeasure(int w,int h){
        int width=MeasureSpec.getSize(w),height=getResources().getDisplayMetrics().heightPixels;
        int wanted=Math.min(Math.round(width*.307f),Math.round(height*.535f));
        setMeasuredDimension(width,resolveSize(Math.round(wanted*new float[]{.64f,.75f,.87f,1f}[ime.heightScale]),h));
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){layoutKeys();}
    private String[] letters(String line){
        String[] out=new String[line.length()];
        for(int i=0;i<out.length;i++)out[i]=line.substring(i,i+1);
        return out;
    }
    private void addRow(float from,float to,float y,float height,String[] values,float... weights){
        ArrayList<Key> keys=new ArrayList<>();
        float total=0;
        for(int i=0;i<values.length;i++)total+=i<weights.length?weights[i]:1;
        float x=from;
        for(int i=0;i<values.length;i++){
            float w=(to-from)*(i<weights.length?weights[i]:1)/total;
            keys.add(new Key(values[i],new RectF(x,y,x+w,y+height)));x+=w;
        }
        rows.add(keys);
    }
    private void layoutKeys(){
        rows.clear();
        float w=getWidth(),h=getHeight();
        left=w*.035f;right=w-left;
        step=h/(ime.play?6.92f:6.30f);top=h-step*5.23f;
        int n=Math.min(OrbitIME.COUNT,ime.choices.length-ime.page*OrbitIME.COUNT);
        if(n>0){
            String[] a=new String[n+2];a[0]="‹";a[n+1]="›";
            System.arraycopy(ime.choices,OrbitIME.COUNT*ime.page,a,1,n);
            float[] weights=new float[n+2];Arrays.fill(weights,1f);weights[0]=weights[n+1]=.52f;
            addRow(left+w*.188f,right,top-step*.99f,step*.94f,a,weights);
        }else{
            rows.add(new ArrayList<>());leaveCandidates();
        }
        // Keep identical numeric columns across layouts. Use ASCII punctuation in both language modes.
        float mainEnd=left+(right-left)*.765f;
        padStart=mainEnd+w*.015f;
        String[] digits={"123","456","789",".0-"};
        String[] lines=ime.symbols?new String[]{"@#$%&-+()","!/?:;~*=<>","_[]{}|^\\'\"","，。！？「」、《》"}:
                ime.zh?new String[]{"ㄅㄉˇˋㄓˊ˙ㄚㄞㄢㄦ","ㄆㄊㄍㄐㄔㄗㄧㄛㄟㄣ","ㄇㄋㄎㄑㄕㄘㄨㄜㄠㄤ","ㄈㄌㄏㄒㄖㄙㄩㄝㄡㄥ"}:
                new String[]{"qwertyuiop","asdfghjkl","zxcvbnm","@.-_/:?!'"};
        boolean abc=!ime.zh&&!ime.symbols;
        for(int i=0;i<4;i++){
            String line=lines[i];
            if(abc&&(ime.shift||ime.caps))line=line.toUpperCase(Locale.US);
            float y=top+i*step;
            if(abc&&i==2){
                String[] a={"⇧","","","","","","","","⌫"};
                System.arraycopy(letters(line),0,a,1,7);
                addRow(left,mainEnd,y,step,a,1.5f,1,1,1,1,1,1,1,1.5f);
            }else if(i==3&&!abc){
                String[] a=Arrays.copyOf(letters(line),line.length()+1);a[line.length()]="⌫";
                addRow(left,mainEnd,y,step,a);
            }else addRow(left,mainEnd,y,step,letters(line));
            appendPad(y,letters(digits[i]));
        }
        addRow(left,mainEnd,top+step*4,step,new String[]{ime.symbols?"返回":"符號","語言",
                ime.zh&&!ime.symbols?"，":",","←","空白","→",ime.zh&&!ime.symbols?(ime.canReselect()?"重選":"選字"):"@",
                ime.zh&&!ime.symbols?"。":"."},1.18f,1.32f,.78f,.83f,3.58f,.83f,1,.75f);
        appendPad(top+step*4,new String[]{"送出"});
        col=Math.min(col,rows.get(row).size()-1);
    }
    private void appendPad(float y,String[] labels){
        ArrayList<Key> rowKeys=rows.get(rows.size()-1);
        float width=(right-padStart)/labels.length;
        for(int i=0;i<labels.length;i++){
            float start=padStart+i*width;
            rowKeys.add(new Key(labels[i],new RectF(start,y,start+width,y+step)));
        }
    }
    void move(int k){
        if(rows.isEmpty())return;
        if(expanded){gridMove(k);return;}
        boolean horiz=k==21||k==22;
        int sign=(k==19||k==21)?-1:1;
        if(horiz){
            int n=rows.get(row).size();
            if(row==0&&ime.pages()==1)col=1+(col-1+n-2+sign)%(n-2);
            else if(row==0&&col==n-2&&sign==1) {ime.flip(1);return;}
            else if(row==0&&col==1&&sign==-1){
                ime.flip(-1);col=rows.get(0).size()-2;
            }else{
                for(int steps=0;steps<n;steps++){
                    col=(col+n+sign)%n;
                    if(row==0||!ime.blocked(key()))break;
                }
            }
            anchor=-1;
        }else{
            if(anchor<0)anchor=rows.get(row).get(col).box.centerX();
            int start=ime.choices.length>0?0:1;
            int count=6-start;
            for(int j=1;j<=count;j++){
                int next=start+(row-start+j*sign+count)%count;
                if(next==0){toCandidates();return;}
                float min=Float.MAX_VALUE;
                int best=-1;
                for(int x=0;x<rows.get(next).size();x++){
                    Key item=rows.get(next).get(x);
                    if(ime.blocked(item.value)||(item.box.left>=padStart)!=(anchor>=padStart))continue;
                    float d=Math.abs(item.box.centerX()-anchor);
                    if(d<min){min=d;best=x;}
                }
                if(best>=0){if(next==5)rememberFocus();row=next;col=best;break;}
            }
        }
        invalidate();
    }
    private int color(int light,int dark){return ime.dark?dark:light;}
    private void box(Canvas c,RectF b,int fill,float radius){
        paint.setStyle(Paint.Style.FILL);paint.setColor(fill);c.drawRoundRect(b,radius,radius,paint);
    }
    private void text(Canvas c,String value,float x,float y,float size,float max,int ink,boolean strong){
        paint.setTypeface(strong?Typeface.create("sans-serif-medium",0):Typeface.DEFAULT);
        size*=new float[]{.87f,1f,1.12f,1.23f}[ime.textScale];paint.setTextSize(size);paint.setTextAlign(Paint.Align.CENTER);
        float width=paint.measureText(value);
        if(width>max)paint.setTextSize(size*max/width);
        paint.setStyle(Paint.Style.FILL);paint.setColor(ink);
        c.drawText(value,x,y-(paint.ascent()+paint.descent())/2,paint);
    }
    private void icon(Canvas c,String id,float x,float y,float u,int ink){
        c.save();c.translate(x,y);c.scale(u/24,u/24);
        paint.setColor(ink);paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeWidth(1.9f);
        Path p=new Path();
        if("ˊˇˋ˙".contains(id)){
            paint.setStrokeWidth(2.8f);
            if(id.equals("˙")){paint.setStyle(Paint.Style.FILL);c.drawCircle(0,0,3.2f,paint);}
            if(id.equals("ˊ"))c.drawLine(-5,5,5,-5,paint);
            if(id.equals("ˋ"))c.drawLine(-5,-5,5,5,paint);
            if(id.equals("ˇ")){p.moveTo(-7,-4);p.lineTo(0,4);p.lineTo(7,-4);c.drawPath(p,paint);}
        }else if(id.equals("⌫")){
            p.moveTo(-11,0);p.lineTo(-5,-8);p.lineTo(10,-8);p.lineTo(10,8);p.lineTo(-5,8);p.close();
            c.drawPath(p,paint);c.drawLine(-1,-3,5,3,paint);c.drawLine(-1,3,5,-3,paint);
        }else if(id.equals("語言")){
            c.drawCircle(0,0,10,paint);c.drawOval(-4.4f,-10,4.4f,10,paint);c.drawLine(-10,0,10,0,paint);
        }else if(id.equals("⇧")){
            p.moveTo(-10,1);p.lineTo(0,-9);p.lineTo(10,1);p.lineTo(5,1);p.lineTo(5,7);p.lineTo(-5,7);p.lineTo(-5,1);p.close();
            if(ime.shift||ime.caps)paint.setStyle(Paint.Style.FILL);
            c.drawPath(p,paint);if(ime.caps)c.drawLine(-6,10,6,10,paint);
        }else if(id.equals("搜尋")){
            c.drawCircle(-2,-2,7,paint);c.drawLine(3,3,10,10,paint);
        }else{
            if(id.equals("←")||id.equals("‹"))c.scale(-1,1);
            if(id.equals("←")||id.equals("→"))c.drawLine(-9,0,8,0,paint);
            else c.translate(-4,0);
            p.moveTo(2,-6);p.lineTo(8,0);p.lineTo(2,6);c.drawPath(p,paint);
        }
        paint.setStyle(Paint.Style.FILL);c.restore();
    }
    private void drawGrid(Canvas c,int ink,int mute){
        float u=getHeight()/5.4f, cell=(right-left)/6;
        int start=gridIndex/GRID*GRID;
        String code=!ime.code.isEmpty()?ime.code:!ime.english.isEmpty()?ime.english:"聯想詞";
        text(c,code,getWidth()*.5f,u*.61f,u*.48f,getWidth()*.58f,ink,true);
        text(c,"‹",left+cell*.18f,u*.61f,u*.65f,cell*.4f,mute,true);
        text(c,"›",right-cell*.18f,u*.61f,u*.65f,cell*.4f,mute,true);
        text(c,(start/GRID+1)+" / "+((ime.choices.length+GRID-1)/GRID),right-cell*.9f,u*.61f,u*.36f,cell,mute,false);
        for(int i=0;i<GRID&&start+i<ime.choices.length;i++){
            float x=left+cell*(i%6),y=u*(1.2f+i/6);
            RectF b=new RectF(x,y,x+cell,y+u);b.inset(u*.055f,u*.055f);
            boolean active=gridIndex==start+i;
            box(c,b,active?ime.focusColor:color(0xffffffff,0xff293342),u*.15f);
            text(c,ime.choices[start+i],b.centerX(),b.centerY(),u*.54f,cell*.85f,active?Color.WHITE:ink,true);
        }
    }
    @Override protected void onDraw(Canvas c){
        int ink=color(0xff192534,0xffedf3ff),mute=color(0xff475970,0xffbbcee4);
        int accent=color(0xff154fc5,0xffa8c8ff);
        c.drawColor(color(0xffe8eef7,0xff171c26));
        if(rows.isEmpty())return;
        if(expanded&&ime.choices.length>0){drawGrid(c,ink,mute);return;}
        float mid=getWidth()/2f, head=top-step*.52f;
        if(ime.play){
            int a=Math.max(0,ime.cursor-28),b=Math.min(ime.draft.length(),ime.cursor+12);
            String preview=ime.draft.isEmpty()?"輸入完成後，選「搜尋」送出":ime.draft.substring(a,ime.cursor)+"│"+ime.draft.substring(ime.cursor,b);
            text(c,preview,mid,step*.39f,step*.39f,mid*1.8f,accent,true);
        }
        if(ime.choices.length==0){
            String help=ime.hint.isEmpty()?(ime.secure?"密碼欄位  ·  已停用建議":ime.symbols?"符號與數字":ime.zh?"繁體中文  ·  大千注音":"English  ·  QWERTY"):ime.hint;
            text(c,help,mid,head,step*.365f,mid*.94f,mute,true);
            text(c,"長按返回  刪除",left+step*1.28f,head,step*.30f,step*2.56f,mute,false);
            text(c,"長按空白  切換語言",right-step*1.54f,head,step*.30f,step*3.12f,mute,false);
        }else{
            String reading=!ime.hint.isEmpty()?ime.hint:!ime.code.isEmpty()?ime.code:!ime.english.isEmpty()?ime.english:"聯想詞";
            float w=getWidth()*.18f;
            text(c,reading,left+w/2,head-step*.133f,step*.40f,w*.95f,accent,true);
            text(c,(row==0?"OK 確認":"長按 OK 展開")+"   "+(ime.page+1)+"/"+ime.pages(),left+w/2,head+step*.237f,step*.236f,w*.92f,mute,false);
        }
        for(int r=0;r<rows.size();r++)for(int i=0;i<rows.get(r).size();i++){
            Key key=rows.get(r).get(i);String v=key.value;
            boolean sel=row==r&&col==i,fn=r==5||v.equals("⌫")||v.equals("⇧");
            boolean action=v.equals("送出");
            boolean digit=r>0&&r<5&&key.box.left>=padStart;
            float gap=new float[]{.032f,.054f,.082f,.11f}[ime.gapScale]*step;
            RectF b=new RectF(key.box);b.inset(gap*.85f,gap);
            boolean blocked=r>0&&ime.blocked(v);
            float x=b.centerX(),y=b.centerY(),rad=step*(action?.44f:.155f);
            int fg=sel?0xffffffff:action?color(0xff08357b,0xffd9eaff):r==0&&i==1?accent:ink;
            if(blocked){
                fg=color(0xff8997a8,0xff798594);
                box(c,b,color(0xffe0e7f0,0xff202735),rad);
                if(sel){
                    paint.setStyle(Paint.Style.STROKE);paint.setColor(ime.focusColor);paint.setStrokeWidth(step*.045f);
                    c.drawRoundRect(b,rad,rad,paint);
                }
            }else if(sel){
                b.inset(-step*.025f,-step*.018f);
                box(c,b,ime.pressed()?0xff143e99:ime.focusColor,rad);
            }else if(r>0){
                RectF shadow=new RectF(b);shadow.offset(0,step*.032f);
                box(c,shadow,color(0xffbac6d6,0xff0e1319),rad);
                box(c,b,action?color(0xffb6d4ff,0xff31568c):digit?color(0xffd5e6ff,0xff304562):fn?color(0xffd5e1f2,0xff37455b):color(0xffffffff,0xff293342),rad);
            }
            float max=b.width()*.9f;
            if(r==0&&ime.pages()==1&&(v.equals("‹")||v.equals("›"))&&!sel)continue;
            if(v.equals("語言")){
                icon(c,v,x-max*.29f,y,step*.395f,fg);
                text(c,ime.zh?"ABC":"注音",x+max*.18f,y,step*.333f,max*.56f,fg,true);
            }else if("ˊˇˋ˙".contains(v)||v.equals("⌫")||v.equals("⇧")||v.equals("←")||v.equals("→")||v.equals("‹")||v.equals("›"))
                icon(c,v,x,y,step*.49f,fg);
            else if(v.equals("空白")){
                String s=!ime.code.isEmpty()?"選取  "+ime.choices[ime.page*OrbitIME.COUNT]:ime.symbols?"空白":ime.zh?"中文（台灣）":"English";
                text(c,s,x,y,step*.34f,max,sel?fg:mute,true);
            }else if(action){
                String s=ime.action();
                if(s.equals("搜尋"))icon(c,s,x-max*.245f,y,step*.405f,fg);
                text(c,s,x+(s.equals("搜尋")?max*.145f:0),y,step*.375f,max*.68f,fg,true);
            }else text(c,v,x,y,step*(fn?.435f:r==0?.49f:.61f),max,fg,sel||digit||r==0);
        }
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_UP){
            if(expanded){
                float y=e.getY()/(getHeight()/5.4f);
                float x=(e.getX()-left)*6/(right-left);
                if(y<1.2f){
                    if(x<1)turnGrid(-1);else if(x>5)turnGrid(1);else closeGrid();
                }else if(x>=0&&x<6&&y<5.2f)ime.select(gridIndex/GRID*GRID+(int)(y-1.2f)*6+(int)x);
                return true;
            }
            for(int r=0;r<rows.size();r++)for(int i=0;i<rows.get(r).size();i++)
                if(rows.get(r).get(i).box.contains(e.getX(),e.getY())){
                    if(r>0&&ime.blocked(rows.get(r).get(i).value))return true;
                    if(r==0&&row!=0){savedRow=row;savedCol=col;}
                    if(r==5)rememberFocus();row=r;col=i;anchor=-1;activate();invalidate();return true;
                }
        }
        return true;
    }
}
