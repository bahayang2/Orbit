package tw.local.orbitime;

import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
import android.view.*;
import java.io.IOException;
import java.util.*;
import tw.local.orbitphone.PhraseStore;
import tw.local.orbitphone.PhraseStore.Item;
import tw.local.orbitphone.Wire;

final class Board extends ViewGroup {
    private final OrbitIME ime;
    private final android.text.TextPaint paint=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final Path iconPath=new Path();
    private final RectF drawBox=new RectF(),drawShadow=new RectF();
    final ArrayList<ArrayList<Key>> rows=new ArrayList<>();
    boolean expanded;
    private int gridIndex,preferredCell;
    private static final int GRID=24;
    private static final float[] GAPS={.032f,.054f,.082f,.11f};
    private static final float[] TEXT_SCALE={.87f,1f,1.12f,1.23f};
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",0);
    private final int[] lastRow=new int[2],lastCol={0,0};
    void rememberFocus(){
        int i=ime.zh?0:1;
        if(ime.symbols||(row==0?savedRow:row)==bottomRow)return;
        lastRow[i]=row==0?savedRow:row;lastCol[i]=row==0?savedCol:col;
    }
    void restoreFocus(){
        cancelTouch();
        int i=ime.zh?0:1;
        expanded=false;anchor=-1;
        row=lastRow[i]<1||lastRow[i]>bottomRow?letterStart():lastRow[i];
        col=lastCol[i];focusVisible=!phone;
    }
    private int savedRow=1,savedCol=0;
    int row=1,col=0;
    private float anchor=-1, step, left, right, top, padStart;
    private float headerHeight, candidateHeight;
    private boolean phone, fourRows, focusVisible=true;
    boolean phoneLayout(){return phone;}
    private static final int SHORTCUT_LIMIT=4;
    private final ArrayList<Item> shortcuts=new ArrayList<>();
    private String[] shortcutLabels;
    private boolean shortcutRow;
    String lastPhraseId;
    void reloadShortcuts(){
        if(shortcutRow){
            if(row==0){ime.beginDirectInput();leaveCandidates();}
            cancelCandidateTouch();
            clearAccessibilityTargets();
        }
        shortcuts.clear();
        shortcutLabels=null;
        if(phone||!ime.shortcutsEnabled())return;
        try{
            PhraseStore store=PhraseStore.load(ime);
            ArrayList<Item> recent=new ArrayList<>();
            for(Item entry:store.items){
                if(entry.pinned){
                    if(shortcuts.size()<SHORTCUT_LIMIT)shortcuts.add(entry);
                }else if(entry.recent>0)recent.add(entry);
            }
            recent.sort((a,b)->Long.compare(b.recent,a.recent));
            if(!recent.isEmpty()&&shortcuts.size()==SHORTCUT_LIMIT)shortcuts.remove(SHORTCUT_LIMIT-1);
            for(Item entry:recent){
                if(shortcuts.size()==SHORTCUT_LIMIT)break;
                shortcuts.add(entry);
            }
            if(shortcuts.isEmpty())return;
            shortcutLabels=new String[shortcuts.size()+1];
            for(int i=0;i<shortcuts.size();i++){
                Item entry=shortcuts.get(i);
                String pin=entry.pinned&&!entry.hidden&&!store.masked?"★  ":"";
                shortcutLabels[i]=pin+PhraseStore.shortcut(entry,store.masked);
            }
            shortcutLabels[shortcuts.size()]="更多";
        }catch(IOException damaged){
            // The full menu reports the read failure; keep typing available.
            shortcuts.clear();
        }
    }
    private boolean showShortcuts(){
        return !phone&&!compact()&&shortcutLabels!=null&&ime.phrases==null&&!ime.secure&&!ime.symbols&&!expanded
                &&ime.choices.length==0&&ime.code.isEmpty()&&ime.english.isEmpty()&&ime.hint.isEmpty()
                &&!voiceComplete&&!ime.voiceActive()&&ime.voiceField();
    }
    boolean manageShortcut(){
        if(!shortcutRow||row!=0)return false;
        openShortcut(true);
        return true;
    }
    private void openShortcut(boolean manage){
        Item selected=col<shortcuts.size()?shortcuts.get(col):null;
        leaveCandidates();
        if(showShortcuts()&&ime.shortcutsEnabled()){
            ime.openPhrases(manage&&selected==null);
            if(ime.phrases!=null&&selected!=null)ime.phrases.shortcut(selected,manage);
        }
        ime.refresh();
    }
    private boolean voiceComplete;
    private final Runnable hideComplete=()->{voiceComplete=false;update();};
    void resetVoiceInteraction(){
        if(voiceTouch!=VoiceTouch.NONE||touchEditing)cancelTouch();
        if(!voiceComplete)return;
        removeCallbacks(hideComplete);
        hideComplete.run();
    }
    void showVoiceComplete(){
        removeCallbacks(hideComplete);
        voiceComplete=true;postDelayed(hideComplete,1800);
    }
    private int numberRows, letterStart=1, bottomRow=5;
    private int pressedRow=-1, pressedCol=-1, hitRow=-1, hitCol=-1;
    static final class Key {
        final String value;
        final RectF box;
        Key(String s,RectF b){value=s;box=b;}
    }
    Board(OrbitIME service){
        super(service);ime=service;
        detectLayout();
        lastRow[0]=lastRow[1]=letterStart;savedRow=row=letterStart;
        setWillNotDraw(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private void detectLayout(){
        Configuration config=getResources().getConfiguration();
        boolean television=(config.uiMode&Configuration.UI_MODE_TYPE_MASK)==Configuration.UI_MODE_TYPE_TELEVISION;
        if(!television){
            PackageManager pm=getContext().getPackageManager();
            television=pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                    &&!pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY);
        }
        boolean was=phone;
        int oldStart=letterStart;
        phone=!television;
        fourRows=phone&&!ime.compactDigits&&config.orientation!=Configuration.ORIENTATION_LANDSCAPE;
        numberRows=phone?(fourRows?4:1):0;
        letterStart=1+numberRows;
        bottomRow=letterStart+4;
        if(was&&phone&&oldStart!=letterStart){
            int[] current=reflow(row,col,oldStart);
            row=current[0];col=current[1];anchor=-1;
            int[] saved=reflow(savedRow,savedCol,oldStart);
            savedRow=saved[0];savedCol=saved[1];
            for(int i=0;i<lastRow.length;i++){
                int[] last=reflow(lastRow[i],lastCol[i],oldStart);
                lastRow[i]=last[0];lastCol[i]=last[1];
            }
            boolean recording=voiceTouch==VoiceTouch.RECORD;
            cancelTouch();
            if(recording)ime.cancelVoice();
        }
        if(was!=phone){focusVisible=!phone;cancelTouch();}
        if(lastRow[0]==0){lastRow[0]=lastRow[1]=letterStart;savedRow=row=letterStart;}
    }
    private int[] reflow(int r,int c,int oldStart){
        if(r==0)return new int[]{r,c};
        if(r>=oldStart)return new int[]{r+letterStart-oldStart,c};
        // The strip and the four rows have the same reading order.
        int width=DIGITS[0].length;
        return fourRows?new int[]{1+c/width,c%width}:new int[]{1,(r-1)*width+c};
    }
    private int letterStart(){return letterStart;}
    private boolean touchEditing;
    boolean touchEditing(){return touchEditing;}
    void cancelSubmitTouch(){
        if(touchEditing&&pressedRow==bottomRow)cancelTouch();
    }
    private void touchEditing(boolean active){
        if(touchEditing==active)return;
        touchEditing=active;
        Remote.changed();
    }
    void cancelTouch(){
        menuDown=-1;
        cancelCandidateTouch();
        pressedRow=pressedCol=-1;voiceTouch=VoiceTouch.NONE;
        touchEditing(false);
    }
    void reset(){
        cancelTouch();
        detectLayout();expanded=false;savedRow=row=letterStart;savedCol=col=0;anchor=-1;
    }
    void update(){if(getWidth()>0)layoutKeys();requestLayout();invalidate();}
    void toCandidates(){
        if(ime.choices.length==0)return;
        cancelCandidateTouch();
        if(row!=0){savedRow=row;savedCol=col;}
        row=0;col=1;anchor=-1;update();
    }
    void openGrid(){
        if(ime.choices.length==0)return;
        expanded=true;
        cancelTouch();
        gridIndex=Math.min(ime.choices.length-1,ime.page*ime.pageSize+(row==0?Math.max(0,col-1):0));
        preferredCell=gridIndex%GRID;
        if(row!=0){savedRow=row;savedCol=col;}
        row=0;col=1;requestLayout();invalidate();Remote.changed();
    }
    void closeGrid(){
        expanded=false;row=savedRow;col=savedCol;anchor=-1;update();Remote.changed();
    }
    boolean canPage(){return expanded?ime.choices.length>GRID:ime.pages()>1;}
    void turnGrid(int d){
        cancelCandidateTouch();
        int n=(ime.choices.length+GRID-1)/GRID;
        if(n<=0){closeGrid();return;}
        gridIndex=Math.min(ime.choices.length-1,((gridIndex/GRID+n+d)%n)*GRID+preferredCell);
        requestLayout();invalidate();
    }
    private void gridMove(int k){
        cancelCandidateTouch();
        int n=ime.choices.length;
        if(n<=0)return;
        int previousPage=gridIndex/GRID;
        if(k==21||k==22)gridIndex=(gridIndex+n+(k==21?-1:1))%n;
        else if(k==20)gridIndex=gridIndex+6<n?gridIndex+6:gridIndex%6;
        else gridIndex=gridIndex>=6?gridIndex-6:gridIndex+6*((n-1-gridIndex)/6);
        preferredCell=gridIndex%GRID;
        if(gridIndex/GRID!=previousPage)requestLayout();
        invalidate();
    }
    void leaveCandidates(){
        expanded=false;
        if(row==0){row=savedRow;col=savedCol;anchor=-1;}
    }
    String key(){
        if(row<0||row>=rows.size()||col<0||col>=rows.get(row).size())return "";
        return rows.get(row).get(col).value;
    }
    String functionKey(){return row==0?"":key();}
    void activate(){
        if(ime.phrasePanel()){ime.phrases.choose(ime.phrases.index);return;}
        if(expanded){ime.select(gridIndex);return;}
        if(shortcutRow&&row==0){openShortcut(false);return;}
        if(!rows.isEmpty()&&(row==0||!ime.blocked(key())))ime.tap(key());
    }
    private boolean configPortrait(){return getResources().getConfiguration().orientation!=Configuration.ORIENTATION_LANDSCAPE;}
    private boolean compact(){
        return ime.compactKeyboard&&!phone&&!ime.phrasePanel()&&!expanded&&!ime.voiceActive();
    }
    private int visibleRows(){return compact()?Math.min(1,rows.size()):rows.size();}
    @Override protected void onMeasure(int w,int h){
        detectLayout();
        int width=MeasureSpec.getSize(w);
        android.util.DisplayMetrics dm=getResources().getDisplayMetrics();
        int screenHeight=dm.heightPixels;
        float scale=new float[]{.64f,.75f,.87f,1f}[ime.heightScale];
        int wanted;
        if(phone){
            float widthDp=width/dm.density, heightDp=screenHeight/dm.density;
            float desiredDp=configPortrait()
                    ?Math.min(heightDp*.66f,fourRows?Math.max(510,widthDp*1.30f):widthDp*1.06f)
                    :Math.min(heightDp*.68f,widthDp*.36f);
            float wantedDp=Math.min(desiredDp*scale/.75f,heightDp*.72f);
            wanted=Math.round(wantedDp*dm.density);
        }else{
            wanted=Math.min(Math.round(width*.307f),Math.round(screenHeight*.535f));
            wanted=Math.round(wanted*scale);
            if(compact())wanted=Math.round(wanted*(ime.play?1.95f/6.92f:1.28f/6.30f));
        }
        setMeasuredDimension(width,resolveSize(wanted,h));
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
        if(w!=oldw&&anchor>=0)anchor=oldw>0&&w>0?anchor*w/oldw:-1;
        layoutKeys();
    }
    private static final String[][] DIGITS=keyRows("123","456","789",".0-");
    private static final String[] DIGIT_STRIP=letters("123456789.0-");
    private static final String[][] SYMBOLS=keyRows("@#$%&-+()","!/?:;~*=<>","_[]{}|^\\'\"","，。！？「」、《》⌫");
    private static final String[][] ZHUYIN=keyRows("ㄅㄉˇˋㄓˊ˙ㄚㄞㄢㄦ","ㄆㄊㄍㄐㄔㄗㄧㄛㄟㄣ","ㄇㄋㄎㄑㄕㄘㄨㄜㄠㄤ","ㄈㄌㄏㄒㄖㄙㄩㄝㄡㄥ⌫");
    private static final String[] DAQIAN={"1234567890-","qwertyuiop","asdfghjkl;","zxcvbnm,./"};
    static String daqian(char key){
        for(int i=0;i<DAQIAN.length;i++){
            int pos=DAQIAN[i].indexOf(key);
            if(pos>=0)return ZHUYIN[i][pos];
        }
        return null;
    }
    private static final String[][] LOWER=keyRows("qwertyuiop","asdfghjkl;","⇧zxcvbnm⌫","@.-_/:?!'");
    private static final String[][] UPPER=keyRows("QWERTYUIOP","ASDFGHJKL;","⇧ZXCVBNM⌫","@.-_/:?!'");
    private static final float[] SHIFT_ROW={1.5f,1,1,1,1,1,1,1,1.5f};
    private static final float[] EVEN_ROW={};
    private static String[][] keyRows(String... lines){
        String[][] keys=new String[lines.length][];
        for(int i=0;i<lines.length;i++)keys[i]=letters(lines[i]);
        return keys;
    }
    private static String[] letters(String line){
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
    private String[] displayedChoices;
    private void layoutKeys(){
        if(displayedChoices!=ime.choices){
            cancelCandidateTouch();
            displayedChoices=ime.choices;
        }
        detectLayout();
        boolean show=showShortcuts();
        if(shortcutRow!=show){
            cancelCandidateTouch();
            clearAccessibilityTargets();
            if(shortcutRow)leaveCandidates();
            shortcutRow=show;
        }
        rows.clear();
        float w=getWidth(),h=getHeight();
        int size=OrbitIME.COUNT;
        if(phone){
            int longest=1;
            for(int i=0;i<Math.min(12,ime.choices.length);i++)longest=Math.max(longest,ime.choices[i].length());
            float dp=w/getResources().getDisplayMetrics().density;
            size=Math.max(2,Math.min(size,(int)((dp*.95f-96)/Math.max(48,Math.min(120,20*longest)))));
        }
        if(size!=ime.pageSize){
            cancelCandidateTouch();
            int index=ime.page*ime.pageSize;
            if(row==0&&!expanded&&col>0&&col<=ime.pageSize&&index+col<=ime.choices.length){
                index+=col-1;
                col=index%size+1;
                anchor=-1;
            }
            ime.page=index/size;ime.pageSize=size;
        }
        left=w*(phone?.025f:.035f);right=w-left;
        String[][] lines=ime.symbols?SYMBOLS:ime.zh?ZHUYIN:(ime.shift||ime.caps)?UPPER:LOWER;
        boolean abc=!ime.zh&&!ime.symbols;
        String select=!ime.zh||ime.symbols?"@":ime.canReselect()?"重選":
                ime.choices.length==0&&ime.canUndo()?"復原":"選字";
        if(phone){
            step=h/(fourRows?10.48f:7.48f);
            float digitStep=fourRows?Math.min(step*.99f,Math.max(step*.89f,48*getResources().getDisplayMetrics().density)):step;
            headerHeight=step*.48f;candidateHeight=h-5*step-numberRows*digitStep-headerHeight;top=headerHeight;padStart=right+1;
            int n=Math.min(ime.pageSize,ime.choices.length-ime.page*ime.pageSize);
            if(n>0){
                String[] a=new String[n+2];a[0]="‹";a[n+1]="›";
                System.arraycopy(ime.choices,ime.pageSize*ime.page,a,1,n);
                float[] weights=new float[n+2];Arrays.fill(weights,1f);float arrow=Math.min((right-left)*.18f,48*getResources().getDisplayMetrics().density);
                weights[0]=weights[n+1]=arrow*n/(right-left-2*arrow);
                addRow(left,right,headerHeight,candidateHeight,a,weights);
            }else{
                rows.add(new ArrayList<>());
                leaveCandidates();
            }
            float keysTop=headerHeight+candidateHeight;
            if(fourRows){
                for(int i=0;i<4;i++)addRow(left,right,keysTop+i*digitStep,digitStep,DIGITS[i]);
            }else{
                addRow(left,right,keysTop,digitStep,DIGIT_STRIP);
            }
            float letterTop=keysTop+numberRows*digitStep;
            for(int i=0;i<4;i++){
                addRow(left,right,letterTop+i*step,step,lines[i],abc&&i==2?SHIFT_ROW:EVEN_ROW);
            }
            String[] bottom={ime.symbols?"返回":"符號","語言",ime.zh&&!ime.symbols?"，":",","空白",
                    ime.zh&&!ime.symbols?"。":".",select,ime.editingPhrase()?"取消":"設定","送出"};
            if(ime.voiceField()&&!RemoteVoiceKey.isSk1()){
                bottom=Arrays.copyOf(bottom,9);bottom[7]="語音";bottom[8]="送出";
                addRow(left,right,letterTop+4*step,step,bottom,1.1f,1,.7f,1.7f,.7f,.95f,1,1.15f,1.15f);
            }else addRow(left,right,letterTop+4*step,step,bottom,1.1f,1,.7f,2.5f,.7f,.95f,1,1.25f);
        }else{
            step=h/(ime.play?6.92f:6.30f);top=h-step*5.23f;
            if(compact()){step=h/(ime.play?1.95f:1.28f);top=h-step*.10f;}
            int n=Math.min(ime.pageSize,ime.choices.length-ime.page*ime.pageSize);
            if(n>0){
                String[] a=new String[n+2];a[0]="‹";a[n+1]="›";
                System.arraycopy(ime.choices,ime.pageSize*ime.page,a,1,n);
                float[] weights=new float[n+2];Arrays.fill(weights,1f);weights[0]=weights[n+1]=.52f;
                addRow(left+w*.188f,right,top-step*.99f,step*.94f,a,weights);
            }else if(shortcutRow){
                float[] weights=new float[shortcutLabels.length];
                Arrays.fill(weights,1f);
                weights[weights.length-1]=.52f;
                addRow(left+w*.188f,right,top-step*.99f,step*.94f,shortcutLabels,weights);
            }else{
                rows.add(new ArrayList<>());leaveCandidates();
            }
            // Keep identical numeric columns across layouts. Use ASCII punctuation in both language modes.
            float mainEnd=left+(right-left)*.765f;
            padStart=mainEnd+w*.015f;
            for(int i=0;i<4;i++){
                float y=top+i*step;
                addRow(left,mainEnd,y,step,lines[i],abc&&i==2?SHIFT_ROW:EVEN_ROW);
                appendPad(y,DIGITS[i]);
            }
            addRow(left,mainEnd,top+step*4,step,new String[]{ime.symbols?"返回":"符號","語言",
                    ime.zh&&!ime.symbols?"，":",","←","空白","→",select,
                    ime.zh&&!ime.symbols?"。":".",ime.editingPhrase()?"取消":"設定"},1.18f,1.32f,.78f,.83f,2.53f,.83f,1,.75f,1.05f);
            appendPad(top+step*4,ime.voiceField()&&!RemoteVoiceKey.isMax1()&&!RemoteVoiceKey.isSk1()
                    ?new String[]{"語音","送出"}:new String[]{"送出"});
        }
        if(row<0||row>=rows.size()){row=letterStart;col=0;}
        if(savedRow<1||savedRow>=rows.size()){savedRow=letterStart;savedCol=0;}
        col=Math.max(0,Math.min(col,rows.get(row).size()-1));
        savedCol=Math.max(0,Math.min(savedCol,rows.get(savedRow).size()-1));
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
        focusVisible=true;
        if(ime.phrasePanel()){
            ime.phrases.move(k==19?-1:k==20?1:k==21?-PhraseMenu.VISIBLE:PhraseMenu.VISIBLE);
            return;
        }
        if(expanded){gridMove(k);return;}
        if(!shortcutRow&&showShortcuts())update();
        boolean horiz=k==21||k==22;
        int sign=(k==19||k==21)?-1:1;
        if(shortcutRow){
            if(row==0){
                if(horiz)col=(col+shortcutLabels.length+sign)%shortcutLabels.length;
                else leaveCandidates();
                invalidate();return;
            }
            if(row==letterStart&&k==KeyEvent.KEYCODE_DPAD_UP){
                savedRow=row;savedCol=col;row=col=0;anchor=-1;
                invalidate();return;
            }
        }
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
            int count=rows.size()-start;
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
                if(best>=0){if(next==bottomRow)rememberFocus();row=next;col=best;break;}
            }
        }
        invalidate();
    }
    private int color(int light,int dark){return ime.dark?dark:light;}
    private void box(Canvas c,RectF b,int fill,float radius){
        paint.setStyle(Paint.Style.FILL);paint.setColor(fill);c.drawRoundRect(b,radius,radius,paint);
    }
    private void text(Canvas c,String value,float x,float y,float size,float max,int ink,boolean strong){
        paint.setTypeface(strong?MEDIUM:Typeface.DEFAULT);
        size*=TEXT_SCALE[ime.textScale];paint.setTextSize(size);paint.setTextAlign(Paint.Align.CENTER);
        float width=paint.measureText(value);
        if(width>max)paint.setTextSize(size*max/width);
        paint.setStyle(Paint.Style.FILL);paint.setColor(ink);
        c.drawText(value,x,y-(paint.ascent()+paint.descent())/2,paint);
    }
    private void icon(Canvas c,String id,float x,float y,float u,int ink){
        c.save();c.translate(x,y);c.scale(u/24,u/24);
        paint.setColor(ink);paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeWidth(1.9f);
        Path p=iconPath;
        p.rewind();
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
    private void ring(Canvas c,RectF b,float rad){
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color(0xff10274d,0xffe5f4ff));paint.setStrokeWidth(Math.max(2,step*.049f));
        c.drawRoundRect(b,rad,rad,paint);
        if(ime.pressed()){
            float progress=Math.min(1,(android.os.SystemClock.uptimeMillis()-ime.pressStart)/430f);
            paint.setColor(0xffffd36b);paint.setStrokeWidth(step*.075f);
            c.drawLine(b.left+rad,b.bottom,b.left+rad+progress*(b.width()-2*rad),b.bottom,paint);
            if(progress<1)postInvalidateOnAnimation();
        }
        paint.setStyle(Paint.Style.FILL);
    }
    private void drawGrid(Canvas c,int ink,int mute){
        float u=getHeight()/5.4f, cell=(right-left)/6;
        int start=gridIndex/GRID*GRID;
        String code=ime.readingLabel();
        text(c,code,getWidth()*.5f,u*.61f,u*.48f,getWidth()*.32f,ink,true);
        text(c,"收合",left+cell*1.55f,u*.61f,u*.35f,cell*.9f,ink,true);
        if(ime.choices.length>GRID){
            text(c,"‹",left+cell*.18f,u*.61f,u*.65f,cell*.4f,mute,true);
            text(c,"›",right-cell*.18f,u*.61f,u*.65f,cell*.4f,mute,true);
        }
        text(c,(start/GRID+1)+" / "+((ime.choices.length+GRID-1)/GRID),right-cell*.9f,u*.61f,u*.36f,cell,mute,false);
        RectF b=drawBox;
        for(int i=0;i<GRID&&start+i<ime.choices.length;i++){
            float x=left+cell*(i%6),y=u*(1.2f+i/6);
            b.set(x,y,x+cell,y+u);b.inset(u*.055f,u*.055f);
            boolean active=gridIndex==start+i;
            box(c,b,active?ime.focusColor:color(0xffffffff,0xff293342),u*.15f);
            if(active)ring(c,b,u*.15f);
            text(c,ime.choices[start+i],b.centerX(),b.centerY(),u*.54f,cell*.85f,active?Color.WHITE:ink,true);
        }
    }
    private int menuDown=-1;
    private int menuStart(){return ime.phrases.index/PhraseMenu.VISIBLE*PhraseMenu.VISIBLE;}
    private String fit(String value,float size,float width){
        paint.setTypeface(MEDIUM);paint.setTextSize(size*TEXT_SCALE[ime.textScale]);
        return android.text.TextUtils.ellipsize(value,paint,width,android.text.TextUtils.TruncateAt.MIDDLE).toString();
    }
    // Share the same hit boxes between canvas, touch and accessibility.
    private void menu(Canvas canvas,boolean targets,float x,float y,int ink,int mute){
        PhraseMenu m=ime.phrases;
        int start=menuStart(),count=m.count();
        float u=getHeight()/6f,w=right-left;
        float size=Math.min(u*.47f,w*.067f);
        if(canvas!=null){
            text(canvas,fit(m.title(),size,w*.55f),getWidth()/2f,u*.54f,size,w*.55f,ink,true);
            text(canvas,(m.index+1)+" / "+count,right-w*.09f,u*.54f,size*.78f,w*.18f,mute,false);
            String tip=m.tip();
            text(canvas,tip,getWidth()/2f,u*5.52f,size*.76f,w*.62f,mute,false);
        }
        hitRow=-1;
        for(int j=0;j<7;j++){
            int id=j;
            RectF rect=drawBox;
            String label;
            if(j<4){
                if(start+j>=count)continue;
                label=m.label(start+j);
                float offset=(4-Math.min(4,count-start))*.5f;
                rect.set(left+w*.04f,u*(1+j+offset),right-w*.04f,u*(2+j+offset));
            }else if(j==4){
                label="返回";rect.set(left,0,left+w*.18f,u);
            }else{
                if(j==5?start==0:start+4>=count)continue;
                label=j==5?"上一頁":"下一頁";
                float a=j==5?left:right-w*.18f;
                rect.set(a,5*u,a+w*.18f,6*u);
            }
            if(targets)target(label,rect,false,()->menuTap(id));
            if(rect.contains(x,y))hitRow=j;
            if(canvas==null)continue;
            boolean selected=menuDown==j||(j<4&&start+j==m.index);
            rect.inset(u*.055f,u*.07f);
            box(canvas,rect,selected?ime.focusColor:color(0xffffffff,0xff293342),u*.15f);
            if(selected)ring(canvas,rect,u*.15f);
            float font=j<4?size:size*.8f;
            float width=rect.width()*.93f;
            text(canvas,fit(label,font,width),rect.centerX(),rect.centerY(),font,width,selected?Color.WHITE:ink,true);
        }
    }
    private void menuTap(int id){
        if(id==4)ime.phrases.back();
        else if(id>=5)ime.phrases.move(id==5?-PhraseMenu.VISIBLE:PhraseMenu.VISIBLE);
        else ime.phrases.choose(menuStart()+id);
    }
    private String draftPreview(){
        String draft=ime.draft;
        String pending=phone&&!ime.code.isEmpty()?"〔"+ime.readingLabel()+"〕":"";
        if(draft.isEmpty()&&pending.isEmpty())return ime.editingPhrase()?ime.phrases.title()+" · 輸入後選「儲存」":"輸入完成後，選「"+ime.action()+"」送出";
        int start=Math.max(0,ime.cursor-28),end=Math.min(draft.length(),ime.cursor+12);
        if(Wire.splitsPair(draft,start))start--;
        if(Wire.splitsPair(draft,end))end++;
        return draft.substring(start,ime.cursor)+pending+"│"+draft.substring(ime.cursor,end);
    }
    @Override protected void onDraw(Canvas c){
        int ink=ime.contrast?color(Color.BLACK,Color.WHITE):color(0xff192534,0xffedf3ff),mute=color(0xff475970,0xffbbcee4);
        int sub=color(0xff34485f,0xffcfe0f8);
        if(ime.contrast)mute=sub=ink;
        int accent=color(0xff154fc5,0xffa8c8ff);
        c.drawColor(color(0xffe8eef7,0xff171c26));
        if(rows.isEmpty())return;
        if(ime.phrasePanel()){menu(c,false,-1,-1,ink,mute);return;}
        if(expanded&&ime.choices.length>0){drawGrid(c,ink,mute);return;}
        float mid=getWidth()/2f, head=top-step*.52f;
        if(phone){
            float bar=headerHeight*.5f;
            if(ime.play){
                text(c,ime.hint.isEmpty()?draftPreview():ime.hint,mid,bar,step*.31f,(right-left)*.96f,accent,true);
            }else if(ime.choices.length==0){
                String help=ime.hint.isEmpty()?(ime.secure?"密碼欄位 · 已停用建議":ime.symbols?"符號與數字":ime.zh?"中文 · 大千注音":"English · QWERTY"):ime.hint;
                text(c,help,mid,headerHeight+candidateHeight*.5f,step*.38f,(right-left)*.94f,sub,true);
            }else{
                String reading=ime.readingLabel();
                text(c,reading,mid,bar,step*.36f,(right-left)*.72f,accent,true);
                text(c,(ime.page+1)+"/"+ime.pages(),right-step*.42f,bar,step*.30f,step*1.4f,sub,false);
            }
        }else{
            if(ime.play){
                String preview=draftPreview();
                if(ime.editingPhrase()&&!ime.draft.isEmpty())preview=ime.phrases.title()+"  ·  "+preview;
                text(c,preview,mid,step*.39f,step*.39f,mid*1.8f,accent,true);
            }
            if(compact()){
                float w=getWidth()*.18f;
                boolean choose=row==0&&ime.choices.length>0;
                String mode=ime.symbols?"數字":ime.zh?"大千注音":"English";
                String label=ime.choices.length>0||!ime.hint.isEmpty()||!ime.code.isEmpty()?ime.readingLabel():mode;
                text(c,fit(label,step*.41f,w*.95f),left+w/2,head-step*.15f,step*.41f,w*.95f,accent,true);
                String tip=ime.choices.length==0?"實體鍵盤":(choose?"數字選字":"↓ 選字")+"   "+(ime.page+1)+"/"+ime.pages();
                text(c,tip,left+w/2,head+step*.255f,step*.29f,w*.96f,sub,false);
                if(ime.choices.length==0){
                    String help=ime.secure?"密碼欄位 · 已停用建議":ime.symbols?"數字鍵輸入":
                            "Shift 切換中英    ·    "+(ime.zh?"空白選字    ·    Enter 確認":"直接輸入    ·    ↓ 選取建議");
                    text(c,help,mid+w*.5f,head,step*.36f,getWidth()*.71f,sub,true);
                }
            }else if(shortcutRow){
                float w=getWidth()*.18f;
                String guide=row==0?(col==shortcuts.size()?"OK 開啟清單":"OK 輸入 · 長按管理"):
                        row==letterStart?"↑ 常用字串":"首排 ↑ 常用字串";
                String hint=row==0?"↓ 返回鍵盤":RemoteVoiceKey.isSk1()?"麥克風鍵錄音，OK 送出":
                        RemoteVoiceKey.isMax1()?"按住遙控器麥克風鍵說話":"長按 OK  "+ime.holdLabel();
                text(c,guide,left+w/2,head-step*.133f,step*.36f,w*.95f,accent,true);
                text(c,hint,left+w/2,head+step*.237f,step*.30f,w*.96f,sub,false);
            }else if(ime.choices.length==0){
                String help=ime.hint;
                if(help.isEmpty()){
                    if(ime.secure)help="密碼欄位  ·  已停用建議";
                    else if(RemoteVoiceKey.isSk1()&&ime.voiceField())help="麥克風鍵錄音，OK 送出";
                    else if(RemoteVoiceKey.isMax1()&&ime.voiceField())help="按住遙控器麥克風鍵說話";
                    else help=ime.symbols?"符號與數字":ime.zh?"繁體中文  ·  大千注音":"English  ·  QWERTY";
                }
                if(ime.voiceActive()){
                    text(c,help,mid,head,step*.39f,mid*1.44f,accent,true);
                    text(c,"返回 取消",right-step*1.28f,head,step*.30f,step*2.56f,sub,false);
                }else{
                    text(c,help,mid,head,step*.365f,mid*.94f,sub,true);
                    text(c,"長按返回  刪除",left+step*1.28f,head,step*.30f,step*2.56f,sub,false);
                    text(c,voiceComplete?"語音已完成":"長按 OK  "+ime.holdLabel(),right-step*1.54f,head,step*.30f,step*3.12f,sub,false);
                }
            }else{
                String reading=ime.readingLabel();
                float w=getWidth()*.18f;
                text(c,reading,left+w/2,head-step*.133f,step*.40f,w*.95f,accent,true);
                text(c,(row==0?"OK 選取 · 頻道翻頁":"長按 OK "+ime.holdLabel())+"   "+(ime.page+1)+"/"+ime.pages(),left+w/2,head+step*.237f,step*.31f,w*.96f,sub,false);
            }
        }
        RectF b=drawBox,shadow=drawShadow;
        float gap=GAPS[ime.gapScale]*step;
        for(int r=0;r<visibleRows();r++)for(int i=0;i<rows.get(r).size();i++){
            Key key=rows.get(r).get(i);String v=key.value;
            boolean sel=((focusVisible||compact())&&row==r&&col==i)||(r==pressedRow&&i==pressedCol);
            boolean fn=r==bottomRow||v.equals("⌫")||v.equals("⇧");
            boolean action=r>0&&v.equals("送出");
            boolean digit=phone?(r>0&&r<letterStart):(r>0&&r<bottomRow&&key.box.left>=padStart);
            boolean quietDigit=phone&&digit;
            boolean shortcut=r==0&&shortcutRow;
            boolean arrow=r==0&&!shortcut&&(i==0||i==rows.get(r).size()-1);
            b.set(key.box);b.inset(gap*.85f,gap);
            boolean blocked=r>0&&ime.blocked(v);
            float x=b.centerX(),y=b.centerY(),rad=step*(action?.44f:.155f);
            int fg=sel?0xffffffff:action?color(0xff08357b,0xffd9eaff):r==0&&(shortcut?i==shortcuts.size():i==1)?accent:quietDigit?mute:ink;
            if(blocked){
                fg=color(0xff8997a8,0xff798594);
                box(c,b,color(0xffe0e7f0,0xff202735),rad);
                if(sel){
                    paint.setStyle(Paint.Style.STROKE);paint.setColor(ime.focusColor);paint.setStrokeWidth(step*.045f);
                    c.drawRoundRect(b,rad,rad,paint);
                }
            }else if(sel){
                b.inset(-Math.min(gap*.6f,step*.033f),-Math.min(gap*.6f,step*.033f));
                box(c,b,ime.pressed()?0xff143e99:ime.focusColor,rad);
            }else if(r>0){
                shadow.set(b);shadow.offset(0,step*.032f);
                box(c,shadow,color(0xffbac6d6,0xff0e1319),rad);
                box(c,b,action?color(0xffb6d4ff,0xff31568c):quietDigit?color(0xffe1ecff,0xff2e4058):digit?color(0xffd5e6ff,0xff304562):fn?color(0xffd5e1f2,0xff37455b):color(0xffffffff,0xff293342),rad);
            }else if(shortcut){
                box(c,b,color(0xffffffff,0xff293342),rad);
            }else if(i==1){
                box(c,b,color(0xffcce2ff,0xff243f62),step*.18f);
            }else if(phone&&!arrow){
                box(c,b,color(0xfff9fbff,0xff202a36),step*.24f);
            }
            if(sel)ring(c,b,rad);
            else if(ime.contrast&&r>0&&!blocked){
                paint.setStyle(Paint.Style.STROKE);paint.setColor(ink);paint.setStrokeWidth(Math.max(1,step*.022f));
                c.drawRoundRect(b,rad,rad,paint);paint.setStyle(Paint.Style.FILL);
            }
            if(!sel&&!blocked&&ime.dynamic&&r>0&&!ime.code.isEmpty()&&v.length()==1&&(Words.phoneme(v.charAt(0))||Words.tone(v.charAt(0))))fg=ime.contrast?ink:accent;
            float max=b.width()*.9f;
            if(r==0&&ime.pages()==1&&arrow)continue;
            if(shortcut){
                text(c,fit(v,step*.39f,max),x,y,step*.39f,max,fg,true);
            }else if(r==0&&!arrow){
                if(compact()&&row==0){
                    text(c,String.valueOf(i),b.left+b.width()*.12f,y,step*.31f,max*.19f,sel?fg:mute,true);
                    text(c,v,x+b.width()*.075f,y,step*.46f,max*.75f,fg,true);
                }else text(c,v,x,y,step*(phone?.48f:.49f),max,fg,true);
            }else if(v.equals("語言")){
                if(phone)text(c,ime.zh?"ABC":"注音",x,y,step*.36f,max,fg,true);
                else{
                    icon(c,v,x-max*.29f,y,step*.395f,fg);
                    text(c,ime.zh?"ABC":"注音",x+max*.18f,y,step*.333f,max*.56f,fg,true);
                }
            }else if("ˊˇˋ˙".contains(v)||v.equals("⌫")||v.equals("⇧")||v.equals("←")||v.equals("→")||arrow)
                icon(c,v,x,y,step*.49f,fg);
            else if(v.equals("空白")){
                String s=!ime.code.isEmpty()&&ime.choices.length>0?"選取  "+ime.choices[ime.page*ime.pageSize]:ime.symbols?"空白":ime.zh?"中文（台灣）":"English";
                text(c,s,x,y,step*(phone?.35f:.34f),max,sel?fg:mute,true);
            }else if(v.equals("語音")){
                text(c,ime.voiceLabel(),x,y,step*.39f,max,sel?fg:accent,true);
            }else if(action){
                String s=ime.action();
                if(s.equals("搜尋")&&!phone)icon(c,s,x-max*.245f,y,step*.405f,fg);
                text(c,s,x+(s.equals("搜尋")&&!phone?max*.145f:0),y,step*(phone?.40f:.375f),max*(phone?.88f:.68f),fg,true);
            }else{
                float size=phone?(fn?.44f:quietDigit?.49f:.50f):(fn?.435f:.61f);
                text(c,v.equals("設定")?"常用":v,x,y,step*size,max,fg,sel||(digit&&!phone));
            }
        }
        if(phone&&!ime.secure&&pressedRow>=letterStart&&pressedRow<bottomRow&&pressedCol<rows.get(pressedRow).size()){
            Key k=rows.get(pressedRow).get(pressedCol);
            if(k.value.length()==1&&!"⇧⌫".contains(k.value)){
                float x=Math.max(step*.6f,Math.min(getWidth()-step*.6f,k.box.centerX()));
                float y=k.box.top-step*.62f;
                b.set(x-step*.56f,y-step*.56f,x+step*.56f,y+step*.56f);
                box(c,b,ime.focusColor,step*.2f);text(c,k.value,x,y,step*.74f,step,Color.WHITE,true);
            }
        }
    }
    private boolean locate(float x,float y){
        hitRow=hitCol=-1;
        for(int r=0;r<visibleRows();r++)for(int i=0;i<rows.get(r).size();i++)
            if(rows.get(r).get(i).box.contains(x,y)){hitRow=r;hitCol=i;return true;}
        return false;
    }
    private int gridDown=-1;
    private boolean candidatePress;
    private void cancelCandidateTouch(){
        gridDown=-1;
        if(candidatePress)pressedRow=pressedCol=-1;
        candidatePress=false;
        swiping=false;
    }
    private float startX,startY;
    private boolean swiping;
    private enum VoiceTouch { NONE, RECORD, STOP, ORIGINAL }
    private VoiceTouch voiceTouch=VoiceTouch.NONE;
    private int gridHit(float x,float y){
        x=(x-left)*6/(right-left);y/=getHeight()/5.4f;
        if(x<0||x>=6||y<0||y>=5.2f)return -1;
        if(y<1.2f){
            if(x>=1&&x<5)return GRID+2;
            if(ime.choices.length<=GRID)return -1;
            return x<1?GRID:GRID+1;
        }
        int cell=(int)(y-1.2f)*6+(int)x;
        return gridIndex/GRID*GRID+cell<ime.choices.length?cell:-1;
    }
    private void gridTap(int id){
        if(id==GRID)turnGrid(-1);
        else if(id==GRID+1)turnGrid(1);
        else if(id==GRID+2)closeGrid();
        else if(id>=0)ime.select(gridIndex/GRID*GRID+id);
    }
    private void tapKey(int r,int i){
        String v=rows.get(r).get(i).value;
        if(r>0&&ime.blocked(v))return;
        if(r==0&&row!=0){savedRow=row;savedCol=col;}
        if(r==bottomRow)rememberFocus();
        focusVisible=false;row=r;col=i;anchor=-1;activate();
    }
    // Keep native accessibility targets aligned with the canvas, not a second touch handler.
    @Override public boolean onInterceptTouchEvent(MotionEvent e){return true;}
    private int targets;
    private String[] accessibleChoices;
    private String accessibleDraft;
    private String accessibleVoice;
    void voiceChanged(){
        if(shortcutRow){update();return;}
        if(accessibleVoice!=null&&!accessibleVoice.equals(ime.voiceLabel()))requestLayout();
        invalidate();
    }
    void clearAccessibilityTargets(){
        accessibleDraft=null;
        // Same-label buttons must not carry queued clicks into a different editor.
        if(getChildCount()>0)removeViewsInLayout(0,getChildCount());
    }
    private boolean acceptsInput(){
        return ime.board==this&&ime.sessionActive&&ime.isInputViewShown();
    }
    private void target(String name,RectF rect,boolean candidate,Runnable action){
        int slot=targets++;
        android.widget.Button button=(android.widget.Button)getChildAt(slot);
        if(button!=null&&((candidate&&accessibleChoices!=ime.choices)||!name.contentEquals(button.getContentDescription()))){
            removeViewsInLayout(slot,1);
            button=null;
        }
        if(button==null){
            button=new android.widget.Button(getContext());button.setBackground(null);
            button.setFocusable(false);button.setStateListAnimator(null);
            addViewInLayout(button,slot,new LayoutParams(0,0),true);
        }
        button.setContentDescription(name);
        button.setOnClickListener(v->{
            if(!acceptsInput()||v.getParent()!=this||isLayoutRequested())return;
            ime.beginDirectInput();
            action.run();
        });
        button.measure(MeasureSpec.makeMeasureSpec(Math.round(rect.width()),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.round(rect.height()),MeasureSpec.EXACTLY));
        button.layout(Math.round(rect.left),Math.round(rect.top),Math.round(rect.right),Math.round(rect.bottom));
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        targets=0;
        accessibleVoice=null;
        android.view.accessibility.AccessibilityManager manager=getContext().getSystemService(android.view.accessibility.AccessibilityManager.class);
        if(manager!=null&&manager.isEnabled()){
            if(ime.phrasePanel()){
                menu(null,true,-1,-1,0,0);
            }else if(expanded){
                float u=getHeight()/5.4f,w=(right-left)/6;
                if(ime.choices.length>GRID)target("上一頁",new RectF(left,0,left+w,u*1.2f),true,()->turnGrid(-1));
                target("收合",new RectF(left+w,0,right-w,u*1.2f),true,this::closeGrid);
                if(ime.choices.length>GRID)target("下一頁",new RectF(right-w,0,right,u*1.2f),true,()->turnGrid(1));
                for(int i=0;i<GRID&&gridIndex/GRID*GRID+i<ime.choices.length;i++){
                    int index=gridIndex/GRID*GRID+i;
                    float x=left+w*(i%6),y=u*(1.2f+i/6);
                    target(ime.choices[index],new RectF(x,y,x+w,y+u),true,()->ime.select(index));
                }
        }else for(int j=0;j<visibleRows();j++)for(int k=0;k<rows.get(j).size();k++){
                int line=j,index=k;
                Key key=rows.get(j).get(k);String name=key.value;
                if(j>0&&ime.blocked(name))continue;
                if(j==0&&!shortcutRow&&(k==0||k==rows.get(j).size()-1)){
                    if(ime.pages()==1)continue;
                    name=k==0?"上一頁":"下一頁";
                }else if(j>0)switch(name){
                    case "設定":name="常用";break;
                    case "⌫":name="退格";break;
                    case "←":name="游標左移";break;
                    case "→":name="游標右移";break;
                    case "ˊ":name="二聲";break;
                    case "ˇ":name="三聲";break;
                    case "ˋ":name="四聲";break;
                    case "˙":name="輕聲";break;
                    case "⇧":name=ime.caps?"解除大寫鎖定":ime.shift?"鎖定大寫":"大寫";break;
                    case "語言":name=ime.zh?"切換英文":"切換注音";break;
                    case "語音":
                        accessibleVoice=ime.voiceLabel();
                        name=accessibleVoice.equals("語音")?"開始語音輸入":
                                accessibleVoice.equals("錄音中")?"結束錄音":accessibleVoice;
                        break;
                    case "送出":
                        name=ime.action();
                        if(ime.play&&accessibleDraft!=ime.draft&&getChildAt(targets)!=null)
                            removeViewsInLayout(targets,1);
                        break;
                    case "空白":if(!ime.code.isEmpty()&&ime.choices.length>0)name="選取"+ime.choices[ime.page*ime.pageSize];break;
                }
                target(name,key.box,j==0,()->tapKey(line,index));
            }
        }
        if(getChildCount()>targets)removeViewsInLayout(targets,getChildCount()-targets);
        accessibleChoices=targets==0?null:ime.choices;
        accessibleDraft=targets==0?null:ime.draft;
    }
    private boolean stayedNear(MotionEvent event){
        if(pressedRow<0||pressedRow>=rows.size()||pressedCol>=rows.get(pressedRow).size())return false;
        RectF b=rows.get(pressedRow).get(pressedCol).box;
        float d=Math.min(b.width(),b.height())*.10f;
        int history=event.getHistorySize();
        for(int i=0;i<=history;i++){
            float x=i==history?event.getX():event.getHistoricalX(i);
            float y=i==history?event.getY():event.getHistoricalY(i);
            if(!(x>=b.left-d&&x<b.right+d&&y>=b.top-d&&y<b.bottom+d))return false;
        }
        return true;
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(!acceptsInput()){cancelTouch();return false;}
        int action=e.getActionMasked();float x=e.getX(),y=e.getY();
        if(voiceTouch==VoiceTouch.RECORD||voiceTouch==VoiceTouch.STOP){
            if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN||!stayedNear(e)){
                boolean startedHere=voiceTouch==VoiceTouch.RECORD;
                cancelTouch();
                if(startedHere)ime.cancelVoice();
            }else if(action==MotionEvent.ACTION_UP){
                cancelTouch();ime.finishVoice();
            }
            invalidate();return true;
        }
        if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN){
            cancelTouch();invalidate();return true;
        }
        if(ime.phrasePanel()){
            menu(null,false,x,y,0,0);
            if(action==MotionEvent.ACTION_DOWN){ime.beginDirectInput();menuDown=hitRow;}
            else if(hitRow!=menuDown)menuDown=-1;
            else if(action==MotionEvent.ACTION_UP&&menuDown>=0){
                int id=menuDown;menuDown=-1;
                int n=menuStart()+id;
                if(id<PhraseMenu.VISIBLE&&ime.phrases.canManage(n)&&e.getEventTime()-e.getDownTime()>=430)
                    ime.phrases.manage(n);
                else menuTap(id);
            }
            invalidate();return true;
        }
        if(expanded&&ime.choices.length==0){closeGrid();return true;}
        for(int i=0;i<e.getHistorySize()&&(gridDown>=0||swiping);i++){
            float hy=e.getHistoricalY(i);
            if(expanded&&gridHit(e.getHistoricalX(i),hy)!=gridDown)gridDown=-1;
            if(Math.abs(hy-startY)>step*.7f)swiping=false;
        }
        if(expanded){
            int hit=gridHit(x,y);
            if(action==MotionEvent.ACTION_DOWN){
                if(hit>=0)ime.beginDirectInput();
                gridDown=hit;
            }
            else if(action==MotionEvent.ACTION_UP){
                if(hit==gridDown)gridTap(hit);
                gridDown=-1;
            }else if(hit!=gridDown)gridDown=-1;
            return true;
        }
        if(action==MotionEvent.ACTION_DOWN){
            cancelTouch();
            if(locate(x,y)){
                String v=rows.get(hitRow).get(hitCol).value;
                if(hitRow>0&&ime.blocked(v))return true;
                if(hitRow==0&&!shortcutRow&&ime.pages()==1&&(hitCol==0||hitCol==rows.get(0).size()-1))return true;
                ime.beginDirectInput();
                pressedRow=hitRow;pressedCol=hitCol;
                // Finish the local edit before accepting a phone command at the new cursor.
                touchEditing(hitRow>0&&(v.equals("⌫")||v.equals("送出")||v.equals("←")||v.equals("→")||v.equals("復原")));
                candidatePress=hitRow==0||v.equals("空白")||v.equals("選字")||v.equals("重選")||v.equals("復原");
                swiping=phone&&hitRow==0&&ime.pages()>1;startX=x;startY=y;
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if(hitRow>0&&v.equals("語音")){
                    if(ime.polishing())voiceTouch=VoiceTouch.ORIGINAL;
                    else if(ime.voiceActive())voiceTouch=VoiceTouch.STOP;
                    else{ime.beginVoice();voiceTouch=VoiceTouch.RECORD;}
                }
            }
        }else if(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP){
            if(Math.abs(y-startY)>step*.7f)swiping=false;
            if(!stayedNear(e)){pressedRow=pressedCol=-1;touchEditing(false);}
            if(action==MotionEvent.ACTION_UP){
                int pr=pressedRow,pc=pressedCol;pressedRow=pressedCol=-1;
                if(swiping&&Math.abs(x-startX)>step){focusVisible=false;ime.flip(x<startX?1:-1);}
                else if(pr==0&&shortcutRow&&e.getEventTime()-e.getDownTime()>=430){
                    if(row!=0){savedRow=row;savedCol=col;}
                    row=0;col=pc;openShortcut(true);
                }else if(pr>0&&rows.get(pr).get(pc).value.equals("設定")&&e.getEventTime()-e.getDownTime()>=430){
                    ime.openPhrases(true);ime.refresh();
                }else if(pr>=0&&(voiceTouch!=VoiceTouch.ORIGINAL||ime.polishing()))tapKey(pr,pc);
                voiceTouch=VoiceTouch.NONE;
                touchEditing(false);
                swiping=false;
            }
        }
        invalidate();return true;
    }
}
