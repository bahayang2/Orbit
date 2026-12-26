package tw.local.orbitphone;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import static java.nio.charset.StandardCharsets.UTF_8;
import static tw.local.orbitphone.Style.*;

public final class PhraseBackup {
    private PhraseBackup(){}

    // V1: magic/version, salt, nonce (all AAD), UTF-8 ciphertext, GCM tag.
    // The version fixes the KDF cost; a file cannot request extra work or a downgrade.
    private static final byte[] MAGIC={'O','R','B','I','T','P','B',1};
    private static final int SALT=16, NONCE=12, TAG=16, ROUNDS=600_000;
    private static final int HEADER=MAGIC.length+SALT+NONCE, LIMIT=1024*1024;
    public static final int MAX_BYTES=LIMIT+HEADER+TAG;

    private static boolean validPassword(CharSequence text){
        if(text==null||text.length()>256||!Wire.validText(text))return false;
        int size=Character.codePointCount(text,0,text.length());
        return size>=12&&size<=128&&text.codePoints().anyMatch(
            c->!Character.isWhitespace(c)&&!Character.isSpaceChar(c)&&!Character.isISOControl(c));
    }

    private static boolean supported(byte[] data){
        if(data==null||data.length<=HEADER+TAG||data.length>MAX_BYTES)return false;
        for(int i=0;i<MAGIC.length;i++)if(data[i]!=MAGIC[i])return false;
        return true;
    }

    private static Cipher cipher(int mode,byte[] data,char[] password)throws GeneralSecurityException,IOException{
        if(password==null||!validPassword(CharBuffer.wrap(password)))throw new IOException();
        byte[] salt=Arrays.copyOfRange(data,MAGIC.length,MAGIC.length+SALT);
        PBEKeySpec spec=new PBEKeySpec(password,salt,ROUNDS,256);
        try{
            byte[] key=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            try{
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(mode,new SecretKeySpec(key,"AES"),
                    new GCMParameterSpec(TAG*8,data,HEADER-NONCE,NONCE));
                cipher.updateAAD(data,0,HEADER);
                return cipher;
            }finally{Arrays.fill(key,(byte)0);}
        }finally{spec.clearPassword();}
    }

    static byte[] encrypt(String json,char[] password)throws IOException,GeneralSecurityException{
        if(json==null||json.length()>LIMIT||!Wire.validText(json))throw new IOException();
        PhraseStore.validateJson(json);
        byte[] clear=json.getBytes(UTF_8);
        try{
            if(clear.length>LIMIT)throw new IOException();
            byte[] header=new byte[HEADER];
            new SecureRandom().nextBytes(header);
            System.arraycopy(MAGIC,0,header,0,MAGIC.length);
            byte[] data=Arrays.copyOf(header,HEADER+clear.length+TAG);
            Cipher cipher=cipher(Cipher.ENCRYPT_MODE,data,password);
            if(cipher.doFinal(clear,0,clear.length,data,HEADER)!=clear.length+TAG)throw new IOException();
            return data;
        }finally{Arrays.fill(clear,(byte)0);}
    }

    static String decrypt(byte[] data,char[] password)throws IOException,GeneralSecurityException{
        if(!supported(data))throw new IOException();
        Cipher cipher=cipher(Cipher.DECRYPT_MODE,data,password);
        byte[] clear=cipher.doFinal(data,HEADER,data.length-HEADER);
        try{
            String json=UTF_8.newDecoder().decode(ByteBuffer.wrap(clear)).toString();
            PhraseStore.validateJson(json);
            return json;
        }finally{Arrays.fill(clear,(byte)0);}
    }

    // Never queue passwords behind a cancelled derivation that's still running.
    private static final Executor WORKER=new ThreadPoolExecutor(0,1,10,TimeUnit.SECONDS,new SynchronousQueue<>());
    private static WeakReference<AlertDialog> current=new WeakReference<>(null);
    private interface Job<T> { T run(char[] password)throws GeneralSecurityException,IOException; }

    public static void export(Activity activity,String json,Consumer<byte[]> ready){
        activity.runOnUiThread(()->{
            if(closed(activity))return;
            if(json==null||json.isEmpty()||json.length()>LIMIT){
                Toast.makeText(activity,"請確認備份內容有效且不超過 1 MiB。",Toast.LENGTH_LONG).show();
                return;
            }
            prompt(activity,true,password->encrypt(json,password),ready);
        });
    }

    public static void restore(Activity activity,byte[] data,Consumer<String> ready){
        byte[] snapshot=supported(data)?data.clone():null;
        activity.runOnUiThread(()->{
            if(closed(activity))return;
            if(snapshot==null){
                Toast.makeText(activity,"請選擇有效的 Orbit 加密備份檔。",Toast.LENGTH_LONG).show();
                return;
            }
            prompt(activity,false,password->decrypt(snapshot,password),ready);
        });
    }

    private static boolean closed(Activity activity){
        return activity.isFinishing()||activity.isDestroyed();
    }

    public static void cancel(Activity activity){
        activity.runOnUiThread(()->{
            AlertDialog dialog=current.get();
            if(dialog!=null&&dialog.getOwnerActivity()==activity)dialog.dismiss();
        });
    }

    private static EditText field(Style ui,LinearLayout box,String label,int action){
        EditText input=ui.field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,action,false);
        TextView title=ui.line(label,BODY,WHITE);
        title.setLabelFor(input.getId());
        ui.add(box,title,MD);
        ui.add(box,input,XS);
        return input;
    }

    private static <T> void prompt(Activity activity,boolean writing,Job<T> job,Consumer<T> ready){
        AlertDialog previous=current.get();
        if(previous!=null&&previous.isShowing())previous.dismiss();
        Style ui=new Style(activity);
        ScrollView page=new ScrollView(activity);
        page.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        LinearLayout box=new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(XL),ui.dp(SM),ui.dp(XL),0);
        page.addView(box);
        TextView note=ui.line(writing?"請設定 12 至 128 個字元的密碼。忘記密碼就無法還原。":
            "請輸入建立這份備份時設定的密碼。",BODY,MUTED);
        note.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.add(box,note,0);
        EditText first=field(ui,box,"備份密碼",writing?EditorInfo.IME_ACTION_NEXT:EditorInfo.IME_ACTION_DONE);
        EditText confirm=writing?field(ui,box,"再次輸入密碼",EditorInfo.IME_ACTION_DONE):null;
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(writing?"建立加密備份":"還原加密備份")
            .setView(page).setNegativeButton("取消",null).setPositiveButton(writing?"加密":"解密",null).create();
        dialog.setOwnerActivity(activity);
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        Application.ActivityLifecycleCallbacks lifecycle=new Application.ActivityLifecycleCallbacks(){
            public void onActivityStopped(Activity a){if(a==activity)dialog.dismiss();}
            public void onActivityDestroyed(Activity a){if(a==activity)dialog.dismiss();}
            public void onActivityCreated(Activity a,Bundle b){}
            public void onActivityStarted(Activity a){}
            public void onActivityResumed(Activity a){}
            public void onActivityPaused(Activity a){}
            public void onActivitySaveInstanceState(Activity a,Bundle b){}
        };
        Runnable clear=()->{
            first.getText().clear();
            if(confirm!=null)confirm.getText().clear();
        };
        dialog.setOnDismissListener(d->{
            activity.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);
            clear.run();
        });
        try{dialog.show();}
        catch(WindowManager.BadTokenException unavailable){return;}
        activity.getApplication().registerActivityLifecycleCallbacks(lifecycle);
        current=new WeakReference<>(dialog);
        // The default button posts dismissal and could lose to an already queued result.
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->dialog.cancel());
        Button submit=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        submit.setOnClickListener(v->{
            if(!dialog.isShowing()||closed(activity)||!submit.isEnabled())return;
            if(!validPassword(first.getText())){
                first.requestFocus();
                first.setError("請輸入 12 至 128 個字元，不能只有空白。");
                return;
            }
            if(confirm!=null&&!TextUtils.equals(first.getText(),confirm.getText())){
                confirm.requestFocus();
                confirm.setError("兩次密碼不一致，請重新確認。");
                return;
            }
            char[] password=new char[first.length()];
            first.getText().getChars(0,password.length,password,0);
            clear.run();
            submit.setEnabled(false);
            first.setEnabled(false);
            if(confirm!=null)confirm.setEnabled(false);
            note.setTextColor(MUTED);
            note.setText(writing?"正在加密…":"正在解密…");
            Consumer<String> retry=message->{
                note.setTextColor(WARNING);
                note.setText(message);
                submit.setEnabled(true);
                first.setEnabled(true);
                if(confirm!=null)confirm.setEnabled(true);
                first.requestFocus();
            };
            try{
                WORKER.execute(()->{
                    T result;
                    try{result=job.run(password);}
                    catch(GeneralSecurityException|IOException|RuntimeException failure){result=null;}
                    finally{Arrays.fill(password,'\0');}
                    T value=result;
                    activity.runOnUiThread(()->{
                        if(!dialog.isShowing()||closed(activity)||current.get()!=dialog)return;
                        if(value==null){
                            retry.accept(writing?"無法加密，請確認內容不超過 1 MiB，或稍後再試。":
                                "無法還原，請確認密碼與備份檔是否正確。");
                            return;
                        }
                        dialog.dismiss();
                        ready.accept(value);
                    });
                });
            }catch(RejectedExecutionException busy){
                Arrays.fill(password,'\0');
                retry.accept("上一個工作尚未結束，請稍後再試。");
            }
        });
    }
}
