package tw.local.orbitphone;

import java.io.*;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class VoiceApi {
    static final int RATE=16000, LIMIT=65536;
    private static final int MAX_REPLY=2*1024*1024;
    private static final java.util.concurrent.Executor disconnects=
            java.util.concurrent.Executors.newSingleThreadExecutor(r->new Thread(r,"OrbitVoiceClose"));
    private HttpsURLConnection connection;
    private volatile boolean cancelled;

    synchronized void cancel(){
        if(cancelled)return;
        cancelled=true;
        HttpsURLConnection pending=connection;
        if(pending!=null)disconnects.execute(pending::disconnect);
    }
    private synchronized void setConnection(HttpsURLConnection next)throws IOException {
        if(cancelled&&next!=null)throw new InterruptedIOException();
        connection=next;
    }
    private interface Request {void write(OutputStream out)throws IOException;}
    private interface Response<T> {T read(InputStream in)throws IOException,JSONException;}
    private <T> T post(URI endpoint,String key,String type,int length,Request payload,Response<T> reply)
            throws IOException,JSONException {
        HttpsURLConnection conn=(HttpsURLConnection)endpoint.toURL().openConnection();
        try{
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);conn.setReadTimeout(30000);
            conn.setRequestMethod("POST");conn.setDoOutput(true);
            conn.setRequestProperty("Authorization","Bearer "+key);
            conn.setRequestProperty("Content-Type",type);
            conn.setFixedLengthStreamingMode(length);
            setConnection(conn);
            try(OutputStream out=conn.getOutputStream()){
                checkCancelled();
                payload.write(out);
            }
            checkCancelled();
            int code=conn.getResponseCode();
            if(code<200||code>=300)throw new HttpError(code);
            try(InputStream in=conn.getInputStream()){return reply.read(bounded(in));}
        }finally{conn.disconnect();setConnection(null);}
    }
    String recognize(VoiceProfile.Access access,SpeechInput.Pcm pcm)throws IOException,JSONException {
        VoiceProfile profile=access.profile;
        String boundary="orbit-"+UUID.randomUUID();
        byte[][] parts=multipart(profile,boundary,pcm.size());
        return post(profile.stt,access.sttKey,"multipart/form-data; boundary="+boundary,
            parts[0].length+parts[1].length+pcm.size()+parts[2].length,
            out->writeAudio(out,parts,pcm),VoiceApi::readTranscript);
    }
    void checkCancelled()throws InterruptedIOException {
        if(cancelled)throw new InterruptedIOException();
    }
    void writeAudio(OutputStream out,byte[][] parts,SpeechInput.Pcm pcm)throws IOException {
        out.write(parts[0]);out.write(parts[1]);
        pcm.writeTo(out,this);
        checkCancelled();
        out.write(parts[2]);
    }
    private static JSONObject replyObject(String source)throws IOException,JSONException {
        JSONTokener input=new JSONTokener(source);
        JSONObject result=new JSONObject(input);
        while(input.more())if(" \t\r\n".indexOf(input.next())<0)throw new IOException("Trailing model data");
        if(!result.isNull("error"))throw new IOException("Model error response");
        return result;
    }
    static String readTranscript(InputStream in)throws IOException,JSONException {
        return checkedText(replyObject(readText(in)).get("text"));
    }
    String polish(VoiceProfile.Access access,String raw)throws IOException,JSONException {
        byte[] payload=chat(access.profile,raw).toString().getBytes(UTF_8);
        return post(access.profile.llm,access.llmKey,"application/json",payload.length,
            out->out.write(payload),VoiceApi::readPolish);
    }
    static JSONObject chat(VoiceProfile profile,String text)throws JSONException {
        return new JSONObject().put("model",profile.llmModel).put("max_tokens",4096).put("temperature",0.3)
            .put("stream",true).put("messages",new JSONArray()
                .put(new JSONObject().put("role","system").put("content",profile.prompt))
                .put(new JSONObject().put("role","user").put("content","<transcription>\n"+text+"\n</transcription>")));
    }
    static byte[][] multipart(VoiceProfile profile,String boundary,int pcmBytes){
        String prefix="--"+boundary+"\r\nContent-Disposition: form-data; name=\"";
        String head=prefix+"model\"\r\n\r\n"+profile.sttModel+"\r\n"+
            (profile.language.isEmpty()?"":prefix+"language\"\r\n\r\n"+profile.language+"\r\n")+
            prefix+"file\"; filename=\"audio.wav\"\r\nContent-Type: audio/wav\r\n\r\n";
        return new byte[][]{head.getBytes(UTF_8),wavHeader(pcmBytes),("\r\n--"+boundary+"--\r\n").getBytes(UTF_8)};
    }
    static byte[] wavHeader(int size){
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put(new byte[]{'R','I','F','F'}).putInt(36+size).put(new byte[]{'W','A','V','E','f','m','t',' '})
            .putInt(16).putShort((short)1).putShort((short)1).putInt(RATE).putInt(RATE*2)
            .putShort((short)2).putShort((short)16).put(new byte[]{'d','a','t','a'}).putInt(size).array();
    }
    static String readPolish(InputStream in)throws IOException,JSONException {
        BufferedReader lines=new BufferedReader(new InputStreamReader(in,UTF_8.newDecoder()));
        StringBuilder text=new StringBuilder(),data=new StringBuilder();
        String replyId=null;
        boolean first=true;
        for(String line;(line=lines.readLine())!=null;){
            if(first&&line.startsWith("\ufeff"))line=line.substring(1);
            first=false;
            if(line.startsWith("event:")&&line.substring(6).trim().equals("error"))
                throw new IOException("LLM error event");
            if(line.startsWith("data:")){
                if(data.length()>0)data.append('\n');
                String value=line.substring(5);data.append(value.startsWith(" ")?value.substring(1):value);
            }else if(line.isEmpty()&&data.length()>0){
                String event=data.toString();data.setLength(0);
                if(event.equals("[DONE]"))return polishedText(text);
                JSONObject parsed=replyObject(event);
                JSONArray choices=parsed.optJSONArray("choices");
                if(choices==null)throw new IOException("Invalid LLM choices");
                if(choices.length()==0)continue;
                JSONObject choice=null;
                for(int i=0;i<choices.length();i++){
                    JSONObject item=choices.optJSONObject(i);
                    if(item==null)throw new IOException("Invalid LLM choice");
                    Object index=item.opt("index");
                    if(index==null)index=i;
                    if(!(index instanceof Integer)||(Integer)index<0)
                        throw new IOException("Invalid LLM choice index");
                    if((Integer)index!=0)continue;
                    if(choice!=null)throw new IOException("Duplicate LLM choice");
                    choice=item;
                }
                if(choice==null)continue;
                if(!parsed.isNull("id")){
                    String id=parsed.getString("id");
                    if(replyId!=null&&!replyId.equals(id))throw new IOException("Mixed LLM replies");
                    replyId=id;
                }
                if(!choice.isNull("message"))throw new IOException("Unexpected full message in LLM stream");
                JSONObject delta=choice.optJSONObject("delta");
                if(delta==null&&(!choice.isNull("delta")||choice.isNull("finish_reason")))
                    throw new IOException("Invalid LLM delta");
                if(delta!=null&&!delta.isNull("role")&&!"assistant".equals(delta.opt("role")))
                    throw new IOException("Unexpected LLM role");
                if(delta!=null&&!delta.isNull("refusal")&&!"".equals(delta.opt("refusal")))
                    throw new IOException("LLM refused polish");
                if(delta!=null&&!delta.isNull("function_call"))throw new IOException("Unexpected function call");
                if(delta!=null&&!delta.isNull("tool_calls")){
                    JSONArray calls=delta.optJSONArray("tool_calls");
                    if(calls==null||calls.length()!=0)throw new IOException("Unexpected tool calls");
                }
                if(delta!=null&&!delta.isNull("content")){
                    Object content=delta.opt("content");
                    if(!(content instanceof String))throw new IOException("Invalid LLM content");
                    text.append((String)content);
                }
                if(text.length()>LIMIT)throw new IOException("LLM reply too long");
                if(!choice.isNull("finish_reason")){
                    if(choice.getString("finish_reason").equals("stop"))return polishedText(text);
                    throw new IOException("LLM did not finish normally");
                }
            }
        }
        throw new IOException("LLM stream ended before completion");
    }
    private static String polishedText(StringBuilder out)throws IOException {
        String text=checkedText(out.toString());
        if(text.isEmpty())throw new IOException("LLM returned no text");
        return text;
    }
    private static String checkedText(Object value)throws IOException {
        if(!(value instanceof String)||((String)value).length()>LIMIT)throw new IOException("Invalid model text");
        String text=(String)value;
        if(!Wire.validText(text))throw new IOException("Invalid Unicode in model text");
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);
            if(Character.isISOControl(c)&&c!=0&&c!='\t'&&c!='\r'&&c!='\n')
                throw new IOException("Unexpected control in model text");
        }
        text=text.replace("\0","").trim();
        return hasContent(text)?text:"";
    }
    static boolean hasContent(String text){
        for(int i=0;i<text.length();){
            int c=text.codePointAt(i);
            if(!Character.isSpaceChar(c)&&!Character.isISOControl(c)&&Character.getType(c)!=Character.FORMAT)
                return true;
            i+=Character.charCount(c);
        }
        return false;
    }
    static String readText(InputStream in)throws IOException {
        Reader reader=new InputStreamReader(in,UTF_8.newDecoder());
        StringBuilder out=new StringBuilder();
        char[] buffer=new char[4096];
        for(int n;(n=reader.read(buffer))!=-1;)out.append(buffer,0,n);
        return out.toString();
    }
    static InputStream bounded(InputStream stream){return bounded(stream,MAX_REPLY);}
    static InputStream bounded(InputStream stream,int limit){
        return new FilterInputStream(stream){
            int remaining=limit;
            @Override public int read()throws IOException {
                int value=super.read();if(value!=-1&&--remaining<0)throw new IOException("Response too large");return value;
            }
            @Override public int read(byte[] b,int off,int len)throws IOException {
                int n=super.read(b,off,Math.min(len,remaining+1));
                if(n>0&&(remaining-=n)<0)throw new IOException("Response too large");return n;
            }
        };
    }
    static final class HttpError extends IOException {
        final int code;
        HttpError(int code){super("HTTP "+code);this.code=code;}
    }
}
