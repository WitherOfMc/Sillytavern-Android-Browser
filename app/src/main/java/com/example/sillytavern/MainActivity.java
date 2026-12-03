package com.example.sillytavern;

import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.webkit.*;
import android.widget.*;

public class MainActivity extends Activity {
    WebView web;
    FrameLayout root, overlay;
    ScrollView drawerScroll;
    String mobileAgent;
    boolean drawerOpen;
    int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}
    boolean flag(String key, boolean def){return prefs.getBoolean(key,def);}

    SharedPreferences prefs;
    int selected;
    float startX, startY;
    boolean tracking, consumed;
    ValueCallback<Uri[]> upload;
    static final int PICK = 42;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("servers", MODE_PRIVATE);
        selected = prefs.getInt("selected", 0);
        web = new WebView(this);
        web.setBackgroundColor(0xff171717);
        getWindow().setStatusBarColor(0xff171717);
        getWindow().setNavigationBarColor(0xff171717);
        getWindow().getDecorView().setSystemUiVisibility(0);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xff171717);
        root.addView(web, new android.widget.FrameLayout.LayoutParams(-1,-1));
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                v.setPadding(bars.left,bars.top,bars.right,Math.max(bars.bottom,ime.bottom));
                return WindowInsets.CONSUMED;
            });
            getWindow().setDecorFitsSystemWindows(false);
        }
        setContentView(root);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageCommitVisible(WebView v, String url) { applyScrollbarStyle(); }
            @Override public void onPageFinished(WebView v, String url) { applyScrollbarStyle(); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String scheme = r.getUrl().getScheme();
                return !"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (upload != null) upload.onReceiveValue(null);
                upload = cb;
                try { startActivityForResult(params.createIntent(), PICK); }
                catch (Exception e) { upload.onReceiveValue(null); upload = null; }
                return true;
            }
        });
        mobileAgent=s.getUserAgentString();
        applySettings();
        if (state != null && web.restoreState(state) != null) return;
        if (url(selected).isEmpty()) editServers(); else load(selected);
    }
    String url(int i) { return prefs.getString("url"+i,""); }
    String name(int i) { return prefs.getString("name"+i,"Server "+(i+1)); }
    void load(int i) {
        if (url(i).isEmpty()) { editServers(); return; }
        selected=i;
        prefs.edit().putInt("selected",i).apply();
        web.stopLoading();
        web.loadUrl(url(i));
    }
    void closeDrawer(){
        if(overlay!=null){root.removeView(overlay);overlay=null;}
        drawerOpen=false;
    }
    void menu(){
        if(drawerOpen)return;
        drawerOpen=true;
        if(flag("haptic",true))root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        overlay=new FrameLayout(this); overlay.setBackgroundColor(0x99000000);
        root.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
        overlay.setOnClickListener(v->closeDrawer());
        ScrollView scroll=new ScrollView(this); scroll.setBackgroundColor(0xff171b25); drawerScroll=scroll; scroll.setFillViewport(true); scroll.setVerticalScrollBarEnabled(false); scroll.setClickable(true);
        int width=Math.min(dp(360),(int)(root.getWidth()*0.88));
        overlay.addView(scroll,new FrameLayout.LayoutParams(width,-1,Gravity.LEFT));
        LinearLayout list=new LinearLayout(this);list.setOrientation(1);list.setPadding(dp(16),dp(12),dp(16),dp(24));list.setClickable(true);scroll.addView(list);
        LinearLayout brandRow=new LinearLayout(this); brandRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo=new ImageView(this); logo.setImageResource(R.drawable.ic_sillybrowse); brandRow.addView(logo,new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView brand=label("SillyBrowse",26,0xfff1f3fa); brand.setTypeface(null,1); brand.setPadding(dp(10),0,0,0); brandRow.addView(brand); list.addView(brandRow);
        TextView subtitle=label("YOUR PRIVATE WEB CLIENT  ·  1.4",11,0xffa5afc6); list.addView(subtitle);
        heading(list,"SERVER PROFILES");
        for(int i=0;i<3;i++){final int index=i; boolean active=i==selected&&!url(i).isEmpty();
            LinearLayout tile=new LinearLayout(this); tile.setOrientation(1); tile.setPadding(dp(16),dp(13),dp(16),dp(13));
            tile.setBackground(shape(active?0xff293a50:0xff222936,active?0xff8ab4f8:0xff343e50));
            TextView title=label((active?"●  ":"○  ")+name(i),17,active?0xffb7d4ff:0xffeef2fb); title.setTypeface(null,1); tile.addView(title);
            TextView detail=label(url(i).isEmpty()?"Not configured":url(i),12,0xffaab7cb); detail.setMaxLines(2); detail.setEllipsize(android.text.TextUtils.TruncateAt.END); tile.addView(detail);
            if(active)tile.addView(label("SELECTED SERVER",10,0xff8ab4f8));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);list.addView(tile,lp);
            tile.setClickable(true);tile.setOnClickListener(v->{closeDrawer();if(index!=selected||url(index).isEmpty())load(index);});
        }
        action(list,"Edit server URLs",()->{closeDrawer();editServers();});
        action(list,"Reload page",()->{closeDrawer();web.reload();});
        heading(list,"Display");
        toggle(list,"Keep screen awake","awake",false);
        choice(list,"Screen orientation","orientation",new String[]{"Automatic","Portrait","Landscape"},0);
        TextView scale=heading(list,"Text scaling: "+prefs.getInt("scale",100)+"%");
        SeekBar seek=new SeekBar(this);seek.setMax(15);seek.setProgress((prefs.getInt("scale",100)-75)/5);list.addView(seek);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar bar,int progress,boolean user){if(user){int n=75+progress*5;prefs.edit().putInt("scale",n).apply();scale.setText("Text scaling: "+n+"%");web.getSettings().setTextZoom(n);}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});
        toggle(list,"Show status bar","status",true);
        toggle(list,"Show navigation bar","nav",true);
        heading(list,"Gestures");
        choice(list,"Swipe sensitivity","sensitivity",new String[]{"Low","Normal","High"},1);
        toggle(list,"Haptic feedback","haptic",true);
        heading(list,"Browser");
        toggle(list,"Desktop mode","desktop",false);
        toggle(list,"Hide scrollbars","hideScrollbars",true);
        toggle(list,"Block media autoplay","blockAutoplay",true);
        toggle(list,"Pull to refresh","pull",false);
        action(list,"Clear browser cache",()->new AlertDialog.Builder(this).setTitle("Clear cache?").setMessage("Login cookies and local storage are preserved.").setPositiveButton("Clear",(d,w)->{web.clearCache(true);Toast.makeText(this,"Cache cleared",Toast.LENGTH_SHORT).show();}).setNegativeButton("Cancel",null).show());
        heading(list,"APP");
        action(list,"Close panel",()->closeDrawer());
        action(list,"Close app",()->{closeDrawer();CookieManager.getInstance().flush();finishAndRemoveTask();});
        scroll.setTranslationX(-width);scroll.animate().translationX(0).setDuration(180).start();
    }
    android.graphics.drawable.GradientDrawable shape(int color,int stroke){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dp(14));d.setStroke(dp(1),stroke);return d;}
    TextView label(String text,int size,int color){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);return v;}
    TextView heading(LinearLayout list,String text){TextView v=label(text,13,0xff9aabc7);v.setTypeface(null,1);v.setPadding(0,dp(22),0,dp(10));list.addView(v);return v;}
    void action(LinearLayout list,String text,Runnable run){TextView b=label(text,15,text.equals("Close app")?0xffffa7a7:0xffe6edf9);b.setGravity(Gravity.CENTER_VERTICAL);b.setPadding(dp(14),dp(12),dp(14),dp(12));b.setMinHeight(dp(48));b.setBackground(shape(0xff222936,0xff343e50));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(7);list.addView(b,lp);b.setClickable(true);b.setOnClickListener(v->run.run());}
    void toggle(LinearLayout list,String label,String key,boolean def){Switch sw=new Switch(this);sw.setText(label);sw.setTextColor(0xffe6edf9);sw.setTextSize(15);sw.setPadding(dp(8),0,dp(8),0);sw.setMinHeight(dp(52));sw.setChecked(flag(key,def));list.addView(sw);sw.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean(key,on).apply();applySettings();if(key.equals("desktop")||key.equals("blockAutoplay"))web.reload();});}
    void choice(LinearLayout list,String label,String key,String[] options,int def){action(list,label+": "+options[prefs.getInt(key,def)],()->new AlertDialog.Builder(this).setTitle(label).setSingleChoiceItems(options,prefs.getInt(key,def),(d,i)->{prefs.edit().putInt(key,i).apply();d.dismiss();applySettings();closeDrawer();root.post(()->menu());}).setNegativeButton("Cancel",null).show());}
    void applyScrollbarStyle(){
        boolean hide=flag("hideScrollbars",true);
        web.setVerticalScrollBarEnabled(!hide);
        web.setHorizontalScrollBarEnabled(!hide);
        String js="(function(){var old=document.getElementById('sillybrowse-scrollbars');if(old)old.remove();";
        if(hide)js+="var s=document.createElement('style');s.id='sillybrowse-scrollbars';s.textContent='*{scrollbar-width:none!important;} *::-webkit-scrollbar{display:none!important;width:0!important;height:0!important;background:transparent!important;} *::-webkit-scrollbar-thumb{display:none!important;background:transparent!important;}';(document.head||document.documentElement).appendChild(s);";
        web.evaluateJavascript(js+"})();",null);
    }
    void applySettings(){
        applyScrollbarStyle();
        web.getSettings().setMediaPlaybackRequiresUserGesture(flag("blockAutoplay",true));
        if(flag("awake",false))getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        int orientation=prefs.getInt("orientation",0);
        setRequestedOrientation(orientation==1?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT:orientation==2?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        int flags=View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        if(!flag("status",true))flags|=View.SYSTEM_UI_FLAG_FULLSCREEN;
        if(!flag("nav",true))flags|=View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
        getWindow().getDecorView().setSystemUiVisibility(flags);
        web.getSettings().setTextZoom(prefs.getInt("scale",100));
        boolean desktop=flag("desktop",false);
        web.getSettings().setUserAgentString(desktop?"Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36":mobileAgent);
        web.getSettings().setUseWideViewPort(desktop);web.getSettings().setLoadWithOverviewMode(desktop);
        root.requestApplyInsets();
    }
    void editServers() {
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(1);
        int pad=(int)(20*getResources().getDisplayMetrics().density);
        form.setPadding(pad,0,pad,0);
        EditText[] names=new EditText[3], urls=new EditText[3];
        for(int i=0;i<3;i++){
            names[i]=new EditText(this); names[i].setSingleLine(true); names[i].setHint("Server name"); names[i].setText(name(i)); heading(form,"SERVER "+(i+1)); form.addView(names[i]);
            urls[i]=new EditText(this); urls[i].setSingleLine(true); urls[i].setInputType(17); urls[i].setHint("http://192.168.1.10:8000"); urls[i].setText(url(i)); form.addView(urls[i]);
        }
        ScrollView scroll=new ScrollView(this); scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Configure servers").setView(scroll).setPositiveButton("Save",null).setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{
            String[] values=new String[3]; int first=-1;
            for(int i=0;i<3;i++){
                String u=urls[i].getText().toString().trim();
                if(!u.isEmpty()){
                    try {
                        java.net.URI parsed=new java.net.URI(u);
                        if(!("http".equalsIgnoreCase(parsed.getScheme())||"https".equalsIgnoreCase(parsed.getScheme()))||parsed.getHost()==null||parsed.getUserInfo()!=null) throw new Exception();
                    } catch(Exception e){urls[i].setError("Enter a valid HTTP or HTTPS URL"); return;}
                    if(first<0) first=i;
                }
                values[i]=u;
            }
            if(first<0){urls[0].setError("Configure at least one server");return;}
            SharedPreferences.Editor ed=prefs.edit();
            for(int i=0;i<3;i++){
                String n=names[i].getText().toString().trim();
                ed.putString("name"+i,n.isEmpty()?"Server "+(i+1):n).putString("url"+i,values[i]);
            }
            ed.apply(); dialog.dismiss(); load(values[selected].isEmpty()?first:selected);
        }));
        dialog.show();
    }
    boolean pullStart, beganInDrawer;
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            consumed=false;startX=e.getX();startY=e.getY();beganInDrawer=drawerOpen;
            int sensitivity=prefs.getInt("sensitivity",1);
            tracking=drawerOpen || (startX>=dp(18) && startX<=getWindow().getDecorView().getWidth()*(sensitivity==0?0.35f:sensitivity==2?0.75f:0.50f));
            pullStart=!drawerOpen && flag("pull",false) && !web.canScrollVertically(-1) && startX>dp(90);
        }
        if(action==MotionEvent.ACTION_POINTER_DOWN){tracking=false;pullStart=false;}
        if(!consumed && action==MotionEvent.ACTION_MOVE && e.getPointerCount()==1){
            float dx=e.getX()-startX,dy=e.getY()-startY;
            int threshold=dp(prefs.getInt("sensitivity",1)==0?70:prefs.getInt("sensitivity",1)==2?30:45);
            boolean horizontal=tracking && Math.abs(dx)>threshold && Math.abs(dx)>Math.abs(dy)*1.5 && (beganInDrawer?dx<0:dx>0);
            boolean refresh=pullStart && dy>dp(120) && Math.abs(dx)<dy/2 && !web.canScrollVertically(-1);
            if(horizontal||refresh){
                MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                consumed=true;tracking=false;pullStart=false;
                if(refresh)web.reload();else if(beganInDrawer)closeDrawer();else menu();return true;
            }
        }
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){tracking=false;pullStart=false;}
        if(consumed)return true;
        return super.dispatchTouchEvent(e);
    }
    @Override public void onBackPressed(){if(drawerOpen)closeDrawer();else if(web.canGoBack())web.goBack();else menu();}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==PICK && upload!=null){upload.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result,data));upload=null;}
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);web.saveState(out);}
    @Override protected void onPause(){CookieManager.getInstance().flush();super.onPause();}
}
