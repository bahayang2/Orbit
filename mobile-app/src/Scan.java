package tw.local.orbitphone;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;

import static tw.local.orbitphone.Style.*;

public final class Scan extends Activity {
    private static final int CAMERA_REQUEST=1;
    private static final String DENIED="未取得相機權限。請在設定中允許使用相機後重新掃描。";
    private static final String UNAVAILABLE="無法使用相機。請關閉其他使用相機的應用程式後再試。";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable timeout=()->fail("掃描逾時。請靠近電視後重新掃描。");
    private FrameLayout finder;
    private boolean resumed,requesting;
    private Capture active;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Style ui=new Style(this);
        FrameLayout page=new FrameLayout(this);
        LinearLayout box=new LinearLayout(this){
            @Override protected void onMeasure(int w,int h){
                int width=Math.min(MeasureSpec.getSize(w),ui.dp(MAX_WIDTH));
                super.onMeasure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),h);
            }
        };
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(LG),ui.dp(LG),ui.dp(LG),ui.dp(LG));
        page.addView(box,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER_HORIZONTAL));
        ui.add(box,ui.line("掃描配對碼",TITLE,WHITE),0);
        ui.add(box,ui.line("請將電視上的 QR 碼完整對準畫面中央。",BODY,MUTED),SM);
        finder=new FrameLayout(this);
        LinearLayout.LayoutParams space=new LinearLayout.LayoutParams(-1,0,1);
        space.topMargin=ui.dp(LG);
        box.addView(finder,space);
        ui.add(box,ui.button("取消掃描",false,v->finish()),LG);
        setContentView(page);
        requesting=state!=null&&state.getBoolean("requesting");
    }

    @Override protected void onSaveInstanceState(Bundle state){
        state.putBoolean("requesting",requesting);
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume(){
        super.onResume();
        resumed=true;
        if(requesting||isFinishing())return;
        if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)start();
        else{
            requesting=true;
            requestPermissions(new String[]{Manifest.permission.CAMERA},CAMERA_REQUEST);
        }
    }

    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code!=CAMERA_REQUEST)return;
        requesting=false;
        if(results.length==0||results[0]!=PackageManager.PERMISSION_GRANTED)fail(DENIED);
        else if(resumed&&!isFinishing())start();
    }

    @Override protected void onPause(){
        resumed=false;
        main.removeCallbacks(timeout);
        stopCapture();
        finder.removeAllViews();
        super.onPause();
    }

    private void fail(String message){
        if(isFinishing())return;
        setResult(RESULT_CANCELED,new Intent().putExtra("error",message));
        finish();
    }

    private void start(){
        main.postDelayed(timeout,60000);
        CameraManager manager=getSystemService(CameraManager.class);
        try{
            String choice=null;
            Size size=null;
            CameraCharacteristics selected=null;
            boolean lostCamera=false;
            for(String id:manager.getCameraIdList()){
                CameraCharacteristics info;
                try{info=manager.getCameraCharacteristics(id);}
                catch(CameraAccessException|IllegalArgumentException unavailable){
                    lostCamera=true;
                    continue;
                }
                if(info.get(CameraCharacteristics.SENSOR_ORIENTATION)==null)continue;
                Size candidate=commonSize(info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP));
                if(candidate==null)continue;
                boolean back=Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK)
                        .equals(info.get(CameraCharacteristics.LENS_FACING));
                if(choice==null||back){choice=id;size=candidate;selected=info;}
                if(back)break;
            }
            if(choice==null){fail(lostCamera?UNAVAILABLE:"找不到可用的相機。請使用配備相機的裝置掃描。");return;}
            preview(manager,choice,selected,size);
        }catch(CameraAccessException|RuntimeException e){fail(UNAVAILABLE);}
    }

    private static Size commonSize(StreamConfigurationMap map){
        if(map==null)return null;
        Size[] display=map.getOutputSizes(SurfaceHolder.class);
        Size[] frames=map.getOutputSizes(ImageFormat.YUV_420_888);
        if(display==null||frames==null)return null;
        Size best=null;
        int bestDistance=Integer.MAX_VALUE,bestShortDistance=Integer.MAX_VALUE;
        java.util.List<Size> previews=Arrays.asList(display);
        for(Size size:frames){
            int longest=Math.max(size.getWidth(),size.getHeight());
            int shortest=Math.min(size.getWidth(),size.getHeight());
            if(longest>1920||shortest>1080||!previews.contains(size))continue;
            int distance=Math.abs(longest-1280),shortDistance=Math.abs(shortest-720);
            if(distance<bestDistance||(distance==bestDistance&&shortDistance<bestShortDistance)){
                best=size;bestDistance=distance;bestShortDistance=shortDistance;
            }
        }
        return best;
    }

    private void preview(CameraManager manager,String id,CameraCharacteristics info,Size size){
        int width=size.getWidth(),height=size.getHeight();
        int sensor=info.get(CameraCharacteristics.SENSOR_ORIENTATION);
        // SurfaceView rotates the preview; fit its rotated bounds without cropping the code.
        SurfaceView view=new SurfaceView(this){
            @Override protected void onMeasure(int w,int h){
                int rotation=getDisplay().getRotation()*90;
                boolean swap=(sensor-rotation)%180!=0;
                int x=swap?height:width,y=swap?width:height;
                float scale=Math.min((float)MeasureSpec.getSize(w)/x,(float)MeasureSpec.getSize(h)/y);
                setMeasuredDimension(Math.round(x*scale),Math.round(y*scale));
            }
        };
        view.setSecure(true);
        view.getHolder().setFixedSize(width,height);
        view.getHolder().addCallback(new SurfaceHolder.Callback(){
            private Capture owned;
            public void surfaceCreated(SurfaceHolder holder){}
            public void surfaceChanged(SurfaceHolder holder,int format,int w,int h){
                if(!resumed||isFinishing()||view.getParent()!=finder||active!=null||w!=width||h!=height)return;
                owned=active=new Capture(holder.getSurface(),size,info);
                main.postDelayed(owned.firstFrameTimeout,10000);
                try{manager.openCamera(id,active,main);}
                catch(CameraAccessException|RuntimeException e){fail(UNAVAILABLE);}
            }
            public void surfaceDestroyed(SurfaceHolder holder){
                if(active==owned)stopCapture();
                owned=null;
            }
        });
        finder.addView(view,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
    }

    private void stopCapture(){
        Capture old=active;
        active=null;
        if(old==null)return;
        main.removeCallbacks(old.firstFrameTimeout);
        if(old.session!=null)old.session.close();
        if(old.device!=null)old.device.close();
        if(old.frames!=null){
            old.frames.setOnImageAvailableListener(null,null);
            // Do not invalidate a plane while the decoder is reading it.
            old.worker.post(old.frames::close);
        }
        old.thread.quitSafely();
    }

    private final class Capture extends CameraDevice.StateCallback {
        final Surface display;
        final Size size;
        final CameraCharacteristics info;
        final HandlerThread thread=new HandlerThread("OrbitQR");
        final Handler worker;
        CameraDevice device;
        CameraCaptureSession session;
        ImageReader frames;
        byte[] luminance;
        volatile long nextFrame;
        final Runnable firstFrameTimeout=()->{
            if(active==this&&nextFrame==0)fail("相機啟動後 10 秒未收到畫面，請重新開啟掃描。");
        };

        Capture(Surface display,Size size,CameraCharacteristics info){
            this.display=display;this.size=size;this.info=info;
            thread.start();
            worker=new Handler(thread.getLooper());
        }

        @Override public void onDisconnected(CameraDevice camera){
            camera.close();
            if(active==this)fail(UNAVAILABLE);
        }

        @Override public void onError(CameraDevice camera,int error){onDisconnected(camera);}

        @Override public void onOpened(CameraDevice camera){
            if(active!=this||isFinishing()){camera.close();return;}
            device=camera;
            try{
                frames=ImageReader.newInstance(size.getWidth(),size.getHeight(),ImageFormat.YUV_420_888,2);
                frames.setOnImageAvailableListener(this::decode,worker);
                Surface target=frames.getSurface();
                CaptureRequest.Builder request=camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                request.addTarget(display);
                request.addTarget(target);
                int[] modes=info.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
                if(modes!=null)for(int mode:modes){
                    if(mode==CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE){
                        request.set(CaptureRequest.CONTROL_AF_MODE,mode);
                        break;
                    }
                }
                camera.createCaptureSession(Arrays.asList(display,target),new CameraCaptureSession.StateCallback(){
                    @Override public void onConfigured(CameraCaptureSession created){
                        if(active!=Capture.this||isFinishing()){created.close();return;}
                        session=created;
                        try{session.setRepeatingRequest(request.build(),null,main);}
                        catch(CameraAccessException|RuntimeException e){fail(UNAVAILABLE);}
                    }
                    @Override public void onConfigureFailed(CameraCaptureSession created){
                        if(active==Capture.this)fail(UNAVAILABLE);
                    }
                },main);
            }catch(CameraAccessException|RuntimeException e){fail(UNAVAILABLE);}
        }

        private void decode(ImageReader reader){
            try(Image image=reader.acquireLatestImage()){
                long now=SystemClock.elapsedRealtime();
                if(image==null||now<nextFrame)return;
                nextFrame=now+125;
                int w=image.getWidth(),h=image.getHeight();
                if(luminance==null)luminance=new byte[w*h];
                Image.Plane y=image.getPlanes()[0];
                String text=readQR(y.getBuffer(),y.getRowStride(),w,h,luminance);
                if(text==null)return;
                main.post(()->{
                    if(active!=this||isFinishing())return;
                    setResult(RESULT_OK,new Intent().putExtra("qr",text));
                    finish();
                });
            }catch(ReaderException noCode){
                // The next frame may be sharper or contain the entire code.
            }catch(RuntimeException e){
                main.post(()->{if(active==this)fail(UNAVAILABLE);});
            }
        }
    }

    private static String readQR(ByteBuffer y,int stride,int width,int height,byte[] pixels) throws ReaderException{
        // YUV_420_888 has one byte per Y sample, but rows can include padding.
        if(stride==width)y.get(pixels,0,width*height);
        else{
            int offset=y.position();
            for(int row=0;row<height;row++){
                y.position(offset+row*stride);
                y.get(pixels,row*width,width);
            }
        }
        PlanarYUVLuminanceSource source=new PlanarYUVLuminanceSource(pixels,width,height,0,0,width,height,false);
        BinaryBitmap bitmap=new BinaryBitmap(new HybridBinarizer(source));
        QRCodeReader reader=new QRCodeReader();
        String text;
        try{
            text=decodeQR(reader,bitmap);
        }catch(ReaderException normalFailed){
            // TV color inversion: reuse the frame's binary matrix, not a second camera buffer.
            bitmap.getBlackMatrix().flip();
            text=decodeQR(reader,bitmap);
        }
        return text.startsWith(Invite.SCHEME)?text:null;
    }

    private static String decodeQR(QRCodeReader reader,BinaryBitmap bitmap) throws ReaderException{
        try{
            return reader.decode(bitmap,Collections.singletonMap(DecodeHintType.TRY_HARDER,true)).getText();
        }catch(ReaderException detectionFailed){
            // A clean, axis-aligned TV code can still confuse finder-pattern detection.
            return reader.decode(bitmap,Collections.singletonMap(DecodeHintType.PURE_BARCODE,true)).getText();
        }
    }
}
