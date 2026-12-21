package tw.local.orbitphone;

import android.content.Context;
import android.os.UserManager;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.UserNotAuthenticatedException;
import java.io.IOException;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.security.UnrecoverableKeyException;
import javax.crypto.AEADBadTagException;
import org.json.JSONException;
import org.json.JSONObject;

final class VoiceProfile {
    static final int MAX_BYTES=256*1024;
    private static final String STORE="orbit.voice.v1";
    final URI stt,llm;
    final String sttModel,llmModel,language,prompt;
    final int seconds;

    VoiceProfile(String source)throws JSONException {
        JSONObject obj=new JSONObject(source);
        if(obj.getInt("version")!=1||obj.length()!=8)throw new JSONException("不支援的語音設定格式");
        stt=endpoint(obj,"stt_url","/audio/transcriptions");
        llm=endpoint(obj,"llm_url","/chat/completions");
        sttModel=bounded(obj,"stt_model",256);
        llmModel=bounded(obj,"llm_model",256);
        if(!sttModel.matches("[A-Za-z0-9._:/@+-]+")||!llmModel.matches("[A-Za-z0-9._:/@+-]+")||
                llmModel.startsWith("glm-"))
            throw new JSONException("模型名稱格式不符");
        language=obj.getString("language");
        if(!language.isEmpty()&&!language.matches("[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})?"))throw new JSONException("語言格式不符");
        prompt=bounded(obj,"system_prompt",MAX_BYTES);
        seconds=obj.getInt("max_seconds");
        if(seconds<1||seconds>600)throw new JSONException("錄音秒數超出範圍");
    }
    private static String bounded(JSONObject obj,String key,int max)throws JSONException {
        Object value=obj.get(key);
        if(!(value instanceof String))throw new JSONException("設定格式不符");
        String text=(String)value;
        if(text.trim().isEmpty()||text.length()>max||text.indexOf('\0')>=0)throw new JSONException("設定欄位超出範圍");
        return text;
    }
    private static URI endpoint(JSONObject obj,String key,String suffix)throws JSONException {
        URI uri;
        try{uri=URI.create(bounded(obj,key,2048));}
        catch(IllegalArgumentException bad){throw new JSONException("模型端點不是有效網址");}
        String host=uri.getHost();
        if(!"https".equalsIgnoreCase(uri.getScheme())||host==null||uri.getRawUserInfo()!=null||
                uri.getRawQuery()!=null||uri.getRawFragment()!=null||uri.getPort()==0||uri.getPort()>65535||
                uri.getRawAuthority().endsWith(":")||host.contains("%")||
                ("llm_url".equals(key)&&("api.openai.com".equalsIgnoreCase(host)||"api.openai.com.".equalsIgnoreCase(host))))
            throw new JSONException("只接受有效的 HTTPS 模型端點");
        for(String label:host.split("\\."))
            if(!host.startsWith("[")&&label.length()>63)throw new JSONException("模型端點主機名稱過長");
        // Full chat URLs in v1 exports retain trailing slashes. Validate the
        // route without them, but send requests to the exact supplied URL.
        String path=uri.getRawPath();
        int end=path.length();
        while(end>0&&path.charAt(end-1)=='/')end--;
        if(!path.matches("[\\x21-\\x7e]+")||!path.substring(0,end).endsWith(suffix)||
                uri.getPath().contains("/../")||uri.getPath().contains("/./"))
            throw new JSONException("只接受有效的 HTTPS 模型端點");
        return uri;
    }
    private static String token(String key)throws JSONException {
        if(!key.matches("[\\x21-\\x7e]{1,2048}"))throw new JSONException("請輸入有效的模型存取憑證");
        return key;
    }
    static final class Access {
        final VoiceProfile profile;
        final String sttKey,llmKey;
        Access(JSONObject stored)throws JSONException {
            profile=new VoiceProfile(stored.getString("profile"));
            sttKey=token(stored.getString("stt_key"));llmKey=token(stored.getString("llm_key"));
        }
    }
    static Access load(Context context)throws JSONException,GeneralSecurityException,IOException {
        if(!context.getSystemService(UserManager.class).isUserUnlocked())
            throw new UserNotAuthenticatedException();
        String sealed=context.getSharedPreferences(STORE,0).getString("profile",null);
        return sealed==null?null:new Access(new JSONObject(PairStore.openVoice(sealed)));
    }
    static String readError(Exception failure){
        // Android providers sometimes wrap the actionable cause in a generic exception.
        Throwable cause=failure;
        for(int i=0;i<8&&cause!=null;i++,cause=cause.getCause()){
            if(cause instanceof UserNotAuthenticatedException)
                return "裝置尚未解鎖，請解鎖後再開啟語音設定。";
            if(cause instanceof KeyPermanentlyInvalidatedException)
                return "語音設定的金鑰已失效，請核對原設定檔再重新匯入。";
            if(cause instanceof AEADBadTagException)
                return "語音設定驗證失敗，資料或金鑰不符。請保留資料並檢查原設定檔。";
        }
        if(failure instanceof UnrecoverableKeyException)
            return "無法取得原語音金鑰，請先重啟再試，勿清除資料。";
        if(failure instanceof JSONException||failure instanceof IllegalArgumentException||failure instanceof ClassCastException)
            return "語音設定格式不相容或已損壞，請檢查原始設定檔。";
        if(failure instanceof GeneralSecurityException||failure instanceof java.security.ProviderException||failure instanceof IOException)
            return "語音設定仍在，金鑰服務無法解密。請重啟再試，勿清除資料。";
        return "無法讀取語音設定，請稍後重試，勿清除資料。";
    }
    static void save(Context context,String raw,String sttKey,String llmKey)throws JSONException,GeneralSecurityException,IOException {
        JSONObject value=new JSONObject().put("profile",raw).put("stt_key",token(sttKey)).put("llm_key",token(llmKey));
        new Access(value);
        if(!context.getSharedPreferences(STORE,0).edit().putString("profile",PairStore.sealVoice(value.toString())).commit())
            throw new IOException("profile save failed");
    }
}
