package dev.james.example.jms;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import io.james.runtime.JamesIntegrity;

public final class MainActivity extends Activity {
    private static final int BG=0xff0e1519,PANEL=0xff1b282e,LIGHT=0xfff2f7f6,GREEN=0xff7de6b8,
        LIME=0xff103b30,MUTED=0xffafc2c9,RAISED=0xff30434c,GOLD=0xffffcf71;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Test game;
    private TextView value,status,details,feedback;
    private Button claim,buy,levelOne,levelFive;
    private int level=1;
    private volatile boolean destroyed;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable bg=new GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(radius));return bg;
    }
    private LinearLayout box(boolean vertical){
        LinearLayout p=new LinearLayout(this);p.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);return p;
    }
    private TextView text(LinearLayout p,String content,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(content);t.setTextColor(color);t.setTextSize(size);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));p.addView(t);return t;
    }
    private void gap(LinearLayout p,int size){p.addView(new Space(this),new LinearLayout.LayoutParams(1,dp(size)));}
    private Button button(LinearLayout p,String label,boolean highlight,int h){
        Button b=new Button(this);b.setText(label);b.setTextSize(15);b.setAllCaps(false);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setPadding(0,0,0,0);
        style(b,highlight);p.addView(b,new LinearLayout.LayoutParams(0,dp(h),1));return b;
    }
    private void style(Button b,boolean active){
        b.setTextColor(active?BG:LIGHT);b.setBackground(shape(active?GREEN:RAISED,12));
    }
    private void rowGap(LinearLayout p){p.addView(new Space(this),new LinearLayout.LayoutParams(dp(10),1));}
    private void enable(boolean on){
        for(Button b:new Button[]{claim,buy,levelOne,levelFive}){b.setEnabled(on);b.setAlpha(on?1f:.48f);}
    }
    private void setLevel(int n){
        level=n;style(levelOne,n==1);style(levelFive,n==5);
        feedback.setText("Level "+level+" selected");
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(BG);scroll.setFitsSystemWindows(true);
        scroll.setOnApplyWindowInsetsListener((v,ins)->{
            v.setPadding(ins.getSystemWindowInsetLeft(),ins.getSystemWindowInsetTop(),
                    ins.getSystemWindowInsetRight(),ins.getSystemWindowInsetBottom());return ins;
        });
        LinearLayout page=box(true);scroll.addView(page);page.setPadding(dp(22),dp(27),dp(22),dp(24));
        TextView brand=text(page,"JAMES   /   GAME VM",12,GREEN,true);brand.setLetterSpacing(.16f);
        gap(page,8);text(page,"Game wallet",33,LIGHT,true);gap(page,7);
        status=text(page,"Checking signed module…",15,MUTED,false);
        gap(page,22);
        LinearLayout card=box(true);card.setBackground(shape(PANEL,20));card.setPadding(dp(18),dp(19),dp(18),dp(20));
        page.addView(card,new LinearLayout.LayoutParams(-1,-2));
        TextView caption=text(card,"COIN BALANCE",12,MUTED,true);caption.setLetterSpacing(.11f);
        gap(card,4);
        LinearLayout amount=box(false);amount.setGravity(Gravity.CENTER_VERTICAL);card.addView(amount);
        View coin=new View(this){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas){
                float m=getWidth()/2f;p.setColor(0xffd99035);canvas.drawCircle(m,m,m,p);
                p.setColor(GOLD);canvas.drawCircle(m,m*.93f,m*.92f,p);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(0xffc18434);canvas.drawCircle(m,m*.94f,m*.67f,p);
                p.setStyle(Paint.Style.FILL);Path d=new Path();d.moveTo(m,m*.47f);d.lineTo(m*1.33f,m*.94f);
                d.lineTo(m,m*1.41f);d.lineTo(m*.67f,m*.94f);d.close();canvas.drawPath(d,p);
            }
        };
        amount.addView(coin,new LinearLayout.LayoutParams(dp(40),dp(40)));rowGap(amount);
        value=text(amount,"—",48,LIGHT,true);gap(card,5);
        feedback=text(card,"Waiting for verification",15,MUTED,false);gap(card,18);
        LinearLayout actions=box(false);card.addView(actions);
        claim=button(actions,"Claim reward",true,50);rowGap(actions);buy=button(actions,"Buy item",false,50);
        gap(page,22);text(page,"Player level",16,LIGHT,true);gap(page,10);
        LinearLayout levels=box(false);page.addView(levels);levelOne=button(levels,"Level 1",true,43);
        rowGap(levels);levelFive=button(levels,"Level 5",false,43);
        gap(page,22);text(page,"Test.jms",18,LIGHT,true);gap(page,6);
        details=text(page,"Opening the signed game rules…",14,MUTED,false);
        gap(page,14);text(page,"Demo balance resets when this screen restarts.",13,MUTED,false);
        levelOne.setOnClickListener(v->setLevel(1));levelFive.setOnClickListener(v->setLevel(5));
        claim.setOnClickListener(v->update(true));buy.setOnClickListener(v->update(false));
        enable(false);setContentView(scroll);
        worker.execute(()->{
            try{
                if(!JamesIntegrity.awaitVerified(60000))throw new SecurityException("Release check failed");
                game=new Test();
                long initial=game.balance();
                runOnUiThread(()->{
                    if(destroyed)return;
                    status.setText("Release verified");status.setTextColor(GREEN);
                    value.setText(Long.toString(initial));feedback.setText("Ready to play");
                    details.setText("Signed rules loaded. The balance is encrypted between actions using Android Keystore.");
                    enable(true);
                });
            }catch(Exception ex){fail(ex);}
        });
    }
    private void update(boolean reward){
        int atLevel=level;enable(false);
        worker.execute(()->{
            try{
                long before=game.balance(),after=reward?game.reward(atLevel):game.buy();
                long diff=after-before;
                String message=diff==0?(reward?"Balance limit reached":"Not enough coins"):
                    (diff>0?"+":"")+diff+" coins  ·  "+(reward?"Reward":"Purchase");
                runOnUiThread(()->{
                    if(destroyed)return;
                    value.setText(Long.toString(after));feedback.setText(message);enable(true);
                });
            }catch(Exception ex){fail(ex);}
        });
    }
    private void fail(Exception ex){
        android.util.Log.e("JamesVM","Game action unavailable",ex);
        runOnUiThread(()->{
            if(destroyed)return;
            enable(false);value.setText("—");status.setText("Verification failed");status.setTextColor(0xffff9c82);
            feedback.setText("Actions are locked");details.setText("Unable to verify the module or protected balance.");
        });
    }
    @Override protected void onDestroy(){
        destroyed=true;worker.execute(()->{if(game!=null)game.close();});worker.shutdown();super.onDestroy();
    }
}
