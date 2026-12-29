package io.james.runtime;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import java.lang.ref.WeakReference;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipFile;

/** App-local checks. These are integrity signals, not a trusted execution environment. */
public final class JamesIntegrity implements Application.ActivityLifecycleCallbacks {
    private static final CountDownLatch initial=new CountDownLatch(1);
    private static volatile int state; // 0 pending, 1 verified, -1 failure (latched)
    private static volatile PackageIndex verifiedIndex;
    private static JamesIntegrity instance;
    private final Application app;
    private final Handler ui=new Handler(Looper.getMainLooper()), worker;
    private volatile int started;
    private WeakReference<Activity> visible=new WeakReference<>(null);
    private boolean showing;
    private int nextFile;
    private long nextCheck;
    private final Runnable check=new Runnable(){
        @Override public void run(){scan();}
    };

    static synchronized void start(Context context){
        if(instance!=null)return;
        instance=new JamesIntegrity((Application)context.getApplicationContext());
    }
    private JamesIntegrity(Application application){
        app=application;
        app.registerActivityLifecycleCallbacks(this);
        HandlerThread thread=new HandlerThread("James package verification",android.os.Process.THREAD_PRIORITY_BACKGROUND);
        thread.start();
        worker=new Handler(thread.getLooper());
        worker.post(check);
    }
    public static boolean isVerified(){return state==1;}
    static synchronized Context context()throws IOException{
        if(instance==null)throw new IOException("James is not initialized. Open descriptors after Application.onCreate.");
        return instance.app;
    }
    public static boolean hasFailed(){return state<0;}
    static void requireModule(String entry,byte[] data){
        requireVerified();
        PackageIndex index=verifiedIndex;
        if(index==null || !index.matches(entry,data))throw new SecurityException("JMS module does not match the signed index.");
    }
    public static void requireVerified(){
        if(state!=1)throw new SecurityException(state==0?"Package verification pending":"Package verification failed");
    }
    public static boolean awaitVerified(long timeoutMillis)throws InterruptedException{
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("Use a worker thread to wait for verification");
        return initial.await(timeoutMillis,TimeUnit.MILLISECONDS) && isVerified();
    }
    static void checkUsable(){
        if(hasFailed())throw new SecurityException("Package verification failed");
    }
    @SuppressWarnings("deprecation")
    private String signingCertificate()throws Exception{
        PackageManager pm=app.getPackageManager();
        String id=app.getPackageName();
        android.content.pm.Signature[] signatures;
        if(Build.VERSION.SDK_INT>=28){
            SigningInfo info=pm.getPackageInfo(id,PackageManager.GET_SIGNING_CERTIFICATES).signingInfo;
            if(info==null)throw new SecurityException("Missing signer");
            signatures=info.getApkContentsSigners();
        }else signatures=pm.getPackageInfo(id,PackageManager.GET_SIGNATURES).signatures;
        if(signatures==null||signatures.length!=1)throw new SecurityException("A single signer is required");
        return PqVerifier.hex(MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray()));
    }
    private void scan(){
        if(state<0 || (state==1 && started<=0))return;
        long now=SystemClock.elapsedRealtime();
        if(state==1 && now<nextCheck){schedule(nextCheck-now);return;}
        try{
            if((app.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE)!=0)throw new SecurityException("Debuggable release");
            String signer=signingCertificate();
            try(ZipFile zip=new ZipFile(app.getApplicationInfo().sourceDir)){
                PackageIndex index=PackageIndex.load(zip,BuildSeal.SIGNER,signer);
                nextFile=index.verify(zip,nextFile,state==0?Long.MAX_VALUE:8L*1024L*1024L);
                verifiedIndex=index;
            }
            state=1;
            nextCheck=SystemClock.elapsedRealtime()+BuildSeal.INTERVAL*1000L;
        }catch(Exception failure){
            fail();
        }finally{initial.countDown();}
        if(started>0 && state==1)schedule(BuildSeal.INTERVAL*1000L);
    }
    private void schedule(long delay){
        worker.removeCallbacks(check);
        worker.postDelayed(check,Math.max(0,delay));
    }
    private void fail(){
        state=-1;
        ui.post(new Runnable(){@Override public void run(){showFailure();}});
    }
    private void showFailure(){
        final Activity activity=visible.get();
        if(activity==null||activity.isFinishing()||activity.isDestroyed()||showing)return;
        showing=true;
        AlertDialog dialog=new AlertDialog.Builder(activity)
            .setTitle("App verification failed")
            .setMessage("This copy could not be verified. Install a trusted release from the developer.")
            .setCancelable(false)
            .setPositiveButton("Close",new DialogInterface.OnClickListener(){
                @Override public void onClick(DialogInterface d,int which){activity.finishAffinity();}
            }).create();
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener(){
            @Override public void onDismiss(DialogInterface d){showing=false;}
        });
        dialog.show();
    }
    @Override public void onActivityStarted(Activity a){if(++started==1 && state==1)schedule(0);}
    @Override public void onActivityStopped(Activity a){started=Math.max(0,started-1);}
    @Override public void onActivityResumed(Activity a){visible=new WeakReference<>(a);if(hasFailed())showFailure();}
    @Override public void onActivityPaused(Activity a){if(visible.get()==a)visible.clear();}
    @Override public void onActivityCreated(Activity a,Bundle saved){}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle saved){}
    @Override public void onActivityDestroyed(Activity a){}
}
