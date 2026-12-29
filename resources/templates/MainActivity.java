package @ID@;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import io.james.runtime.*;

public final class MainActivity extends Activity {
    @NATIVE@
    private static final int BACK=0xff10151c, PANEL=0xff1b242e, TEXT=0xfff1f6f8, MUTED=0xffb9c8d5, GREEN=0xff7fe8bb;
    private final GuardedLong balance=new GuardedLong(initialValue(),0,9999);
    private TextView status,readout,detail;
    private Button spend,credit;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable round(int color){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(14));return g;
    }
    private TextView label(LinearLayout parent,String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setPadding(0,dp(5),0,dp(5));
        parent.addView(t);return t;
    }
    private Button action(LinearLayout row,String title,int bg,int text,long change){
        Button button=new Button(this);button.setText(title);button.setTextColor(text);button.setAllCaps(false);
        button.setBackground(round(bg));button.setEnabled(false);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(50),1);lp.setMargins(0,0,dp(8),0);row.addView(button,lp);
        button.setOnClickListener(v->{
            try{
                JamesIntegrity.requireVerified();
                if(change<0)balance.trySpend(-change);else if(balance.get()<9999)balance.add(change);
                readout.setText(Long.toString(balance.get()));
            }catch(SecurityException failed){failure();}
        });
        return button;
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().setStatusBarColor(BACK);getWindow().setNavigationBarColor(BACK);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(BACK);scroll.setFitsSystemWindows(true);
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(26),dp(40),dp(26),dp(32));scroll.addView(page);
        TextView brand=label(page,"JAMES   /   ANDROID",13,GREEN,true);brand.setLetterSpacing(.15f);
        label(page,"@APP@",36,TEXT,true);
        status=label(page,"Verifying this release…",17,MUTED,false);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setBackground(round(PANEL));
        panel.setPadding(dp(20),dp(18),dp(14),dp(22));LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.setMargins(0,dp(22),0,dp(16));page.addView(panel,params);
        label(panel,"Guarded balance",16,MUTED,false);readout=label(panel,"—",46,TEXT,true);
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setPadding(0,dp(12),0,0);panel.addView(row);
        spend=action(row,"Spend 1",0xff314153,TEXT,-1);credit=action(row,"Add 1",GREEN,BACK,1);
        detail=label(page,"The controls unlock after verification.",16,MUTED,false);
        setContentView(scroll);
        new Thread(this::checkRelease,"Example verification").start();
    }
    private void checkRelease(){
        try{
            if(!JamesIntegrity.awaitVerified(60000))throw new SecurityException("Package check failed");
            String asset=new String(JamesAssets.read(this,"status.txt"),StandardCharsets.UTF_8).trim();
            if(asset.isEmpty())throw new SecurityException("Empty sample asset");
            byte[] data={4,2,9};
            byte[] save=JamesState.seal("sample",data);
            if(!Arrays.equals(data,JamesState.open("sample",save)))throw new SecurityException("State mismatch");
            save[save.length-1]^=1;
            try{JamesState.open("sample",save);throw new SecurityException("Invalid state accepted");}
            catch(java.security.GeneralSecurityException expected){/* Authentication failure is required. */}
            runOnUiThread(()->{
                status.setText("Release verified");status.setTextColor(GREEN);
                detail.setText("✓   APK and ML-DSA-65 verified\n\n✓   "+asset+"\n\n✓   Device save authenticated");
                readout.setText(Long.toString(balance.get()));spend.setEnabled(true);credit.setEnabled(true);
            });
        }catch(Exception ex){android.util.Log.e("JamesDemo","Check failed",ex);runOnUiThread(this::failure);}
    }
    private void failure(){
        status.setText("Verification failed");status.setTextColor(0xffff987f);spend.setEnabled(false);credit.setEnabled(false);
        detail.setText("Protected operations are unavailable.");
    }
}
