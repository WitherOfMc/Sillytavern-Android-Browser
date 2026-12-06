package com.example.sillytavern;

import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.webkit.*;
import android.widget.*;

public class MainActivity extends Activity {
    /** WebView that can ignore "window is hidden" notifications so JS, timers and streaming keep running in the background. */
    static class BgWebView extends WebView {
        boolean keepAlive;
        BgWebView(Context c){super(c);}
        @Override protected void onWindowVisibilityChanged(int visibility){
            super.onWindowVisibilityChanged(keepAlive ? View.VISIBLE : visibility);
        }
    }
    static final int NOTIF_PERMISSION = 47;
    final Handler handler = new Handler(Looper.getMainLooper());
    final Runnable stopBg = () -> stopService(new Intent(this, BackgroundService.class));
    BgWebView web;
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
    static final int PICK = 42, EXPORT = 43, IMPORT = 44, DOWNLOAD = 45, BLOB_DOWNLOAD = 46;
    static final int COUNT = 5;
    View errorPanel; String failedUrl; String downloadUrl, downloadAgent;
    boolean failed;
    byte[] pendingBlob;
    boolean blobPickerOpen;
    static final int MAX_BLOB = 32 * 1024 * 1024;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("servers", MODE_PRIVATE);
        // Migrate the old 3-level sensitivity (Low/Normal/High) to the 5-level scale.
        if(!prefs.contains("sens"))prefs.edit().putInt("sens",new int[]{2,3,4}[Math.max(0,Math.min(2,prefs.getInt("sensitivity",1)))]).apply();
        selected = Math.max(0, Math.min(COUNT-1,prefs.getInt("selected", 0)));
        web = new BgWebView(this);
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
            @Override public void onPageStarted(WebView v,String address,android.graphics.Bitmap icon){ failed=false; clearError(); }
            @Override public void onPageFinished(WebView v, String address) { applyScrollbarStyle(); if(!failed) { remember(address); if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER)) web.evaluateJavascript(BLOB_SCRIPT,null); } }
            @Override public void doUpdateVisitedHistory(WebView v,String address,boolean reload){ if(!failed && errorPanel==null) remember(address); }
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame()) showError(r.getUrl().toString(),e.getDescription().toString());}
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){if(r.isForMainFrame() && e.getStatusCode()>=400) showError(r.getUrl().toString(),"HTTP "+e.getStatusCode());}
            @Override public void onReceivedSslError(WebView v,SslErrorHandler h,android.net.http.SslError e){h.cancel(); if(e.getUrl().equals(v.getUrl()))showError(e.getUrl(),"Secure connection failed. Check the server certificate.");}
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String scheme = r.getUrl().getScheme();
                return !"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsAlert(WebView v,String u,String m,JsResult r){if(flag("jsDialogs",true))return super.onJsAlert(v,u,m,r);r.confirm();return true;}
            @Override public boolean onJsConfirm(WebView v,String u,String m,JsResult r){if(flag("jsDialogs",true))return super.onJsConfirm(v,u,m,r);r.cancel();return true;}
            @Override public boolean onJsPrompt(WebView v,String u,String m,String d,JsPromptResult r){if(flag("jsDialogs",true))return super.onJsPrompt(v,u,m,d,r);r.cancel();return true;}
            @Override public boolean onJsBeforeUnload(WebView v,String u,String m,JsResult r){if(flag("jsDialogs",true))return super.onJsBeforeUnload(v,u,m,r);r.confirm();return true;}
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (upload != null) upload.onReceiveValue(null);
                upload = cb;
                try { startActivityForResult(params.createIntent(), PICK); }
                catch (Exception e) { upload.onReceiveValue(null); upload = null; }
                return true;
            }
        });
        installBlobSupport();
        web.setDownloadListener((u,a,c,m,l)->{if(u!=null && u.startsWith("blob:")){web.evaluateJavascript("window.__sbSaveBlob && window.__sbSaveBlob("+org.json.JSONObject.quote(u)+","+org.json.JSONObject.quote(URLUtil.guessFileName(u,c,m))+")",null);}else startDownload(u,a,c,m);});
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
        clearError(); failed=false;
        String last=prefs.getString("last"+i,"");
        web.loadUrl(flag("restorePage",true)&&sameOrigin(last,url(i))?last:url(i));
    }
    void closeDrawer(){
        if(overlay!=null){root.removeView(overlay);overlay=null;}
        drawerOpen=false;
    }
    void menu(){openMenu(true);}
    void openMenu(boolean animate){
        if(drawerOpen)return;
        drawerOpen=true;
        if(flag("haptic",true))root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        overlay=new FrameLayout(this); overlay.setBackgroundColor(0x99000000);
        root.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
        overlay.setOnClickListener(v->closeDrawer());
        ScrollView scroll=new ScrollView(this); scroll.setBackgroundColor(0xff171b25); drawerScroll=scroll; scroll.setFillViewport(true); scroll.setVerticalScrollBarEnabled(false); scroll.setClickable(true);
        int width=Math.min(dp(360),(int)(root.getWidth()*0.88)); drawerWidth=width;
        overlay.addView(scroll,new FrameLayout.LayoutParams(width,-1,Gravity.LEFT));
        LinearLayout list=new LinearLayout(this);list.setOrientation(1);list.setPadding(dp(16),dp(12),dp(16),dp(24));list.setClickable(true);scroll.addView(list);
        LinearLayout brandRow=new LinearLayout(this); brandRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo=new ImageView(this); logo.setImageResource(R.drawable.ic_sillybrowse); brandRow.addView(logo,new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView brand=label("SillyBrowse",26,0xfff1f3fa); brand.setTypeface(null,1); brand.setPadding(dp(10),0,0,0); brandRow.addView(brand); list.addView(brandRow);
        TextView subtitle=label("YOUR PRIVATE WEB CLIENT  ·  1.7",11,0xffa5afc6); list.addView(subtitle);
        heading(list,"SERVER PROFILES");
        for(int i=0;i<COUNT;i++){final int index=i; boolean active=i==selected&&!url(i).isEmpty();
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
        choice(list,"Swipe sensitivity","sens",new String[]{"Very very low (10%)","Very low (20%)","Low (35%)","Normal (50%)","High (75%)"},3);
        toggle(list,"Two-finger swipe to open panel","twoFinger",true);
        toggle(list,"Carousel-style panel (follows finger)","carousel",true);
        toggle(list,"Smart pinch detection (keeps pinch-zoom working)","pinchGuard",true);
        toggle(list,"Two-finger swipe from left area only","edgeOnly",false);
        toggle(list,"Haptic feedback","haptic",true);
        heading(list,"Browser");
        toggle(list,"Desktop mode","desktop",false);
        toggle(list,"Hide scrollbars","hideScrollbars",true);
        toggle(list,"Block media autoplay","blockAutoplay",true);
        toggle(list,"Pull to refresh","pull",false);
        toggle(list,"Enable JavaScript dialogs","jsDialogs",true);
        toggle(list,"Restore last opened page","restorePage",true);
        heading(list,"Background");
        toggle(list,"Keep running in background","background",false);
        action(list,"Battery optimization settings",()->openBatterySettings());
        heading(list,"BACKUP");
        action(list,"Export settings",()->backupPicker(true));
        action(list,"Import settings",()->backupPicker(false));
        action(list,"Clear browser cache",()->new AlertDialog.Builder(this).setTitle("Clear cache?").setMessage("Login cookies and local storage are preserved.").setPositiveButton("Clear",(d,w)->{web.clearCache(true);Toast.makeText(this,"Cache cleared",Toast.LENGTH_SHORT).show();}).setNegativeButton("Cancel",null).show());
        heading(list,"APP");
        action(list,"Close panel",()->closeDrawer());
        action(list,"Close app",()->{closeDrawer();CookieManager.getInstance().flush();finishAndRemoveTask();});
        scroll.setTranslationX(-width);
        if(animate)scroll.animate().translationX(0).setDuration(180).start();
        else overlay.setBackgroundColor(0);
    }
    android.graphics.drawable.GradientDrawable shape(int color,int stroke){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dp(14));d.setStroke(dp(1),stroke);return d;}
    TextView label(String text,int size,int color){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);return v;}
    TextView heading(LinearLayout list,String text){TextView v=label(text,13,0xff9aabc7);v.setTypeface(null,1);v.setPadding(0,dp(22),0,dp(10));list.addView(v);return v;}
    void action(LinearLayout list,String text,Runnable run){TextView b=label(text,15,text.equals("Close app")?0xffffa7a7:0xffe6edf9);b.setGravity(Gravity.CENTER_VERTICAL);b.setPadding(dp(14),dp(12),dp(14),dp(12));b.setMinHeight(dp(48));b.setBackground(shape(0xff222936,0xff343e50));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(7);list.addView(b,lp);b.setClickable(true);b.setOnClickListener(v->run.run());}
    void toggle(LinearLayout list,String label,String key,boolean def){Switch sw=new Switch(this);sw.setText(label);sw.setTextColor(0xffe6edf9);sw.setTextSize(15);sw.setPadding(dp(8),0,dp(8),0);sw.setMinHeight(dp(52));sw.setChecked(flag(key,def));list.addView(sw);sw.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean(key,on).apply();applySettings();if(key.equals("background")&&on)askNotificationPermission();if(key.equals("desktop")||key.equals("blockAutoplay"))web.reload();});}
    void choice(LinearLayout list,String label,String key,String[] options,int def){action(list,label+": "+options[prefs.getInt(key,def)],()->new AlertDialog.Builder(this).setTitle(label).setSingleChoiceItems(options,prefs.getInt(key,def),(d,i)->{prefs.edit().putInt(key,i).apply();d.dismiss();applySettings();closeDrawer();root.post(()->menu());}).setNegativeButton("Cancel",null).show());}
    void applyScrollbarStyle(){
        boolean hide=flag("hideScrollbars",true);
        web.setVerticalScrollBarEnabled(!hide);
        web.setHorizontalScrollBarEnabled(!hide);
        String js="(function(){var old=document.getElementById('sillybrowse-scrollbars');if(old)old.remove();";
        if(hide)js+="var s=document.createElement('style');s.id='sillybrowse-scrollbars';s.textContent='*{scrollbar-width:none!important;} *::-webkit-scrollbar{display:none!important;width:0!important;height:0!important;background:transparent!important;} *::-webkit-scrollbar-thumb{display:none!important;background:transparent!important;}';(document.head||document.documentElement).appendChild(s);";
        web.evaluateJavascript(js+"})();",null);
    }
    void askNotificationPermission(){
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},NOTIF_PERMISSION);
    }
    void openBatterySettings(){
        try{startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));}
        catch(Exception e){
            try{startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}
            catch(Exception e2){toast("Settings unavailable");}
        }
    }
    void startBackgroundService(){
        handler.removeCallbacks(stopBg);
        try{
            Intent i=new Intent(this,BackgroundService.class);
            if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);
        }catch(Exception e){}
    }
    void applySettings(){
        web.keepAlive=flag("background",false);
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
        EditText[] names=new EditText[COUNT], urls=new EditText[COUNT];
        for(int i=0;i<COUNT;i++){
            names[i]=new EditText(this); names[i].setSingleLine(true); names[i].setHint("Server name"); names[i].setText(name(i)); heading(form,"SERVER "+(i+1)); form.addView(names[i]);
            urls[i]=new EditText(this); urls[i].setSingleLine(true); urls[i].setInputType(17); urls[i].setHint("http://192.168.1.10:8000"); urls[i].setText(url(i)); form.addView(urls[i]);
        }
        ScrollView scroll=new ScrollView(this); scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Configure servers").setView(scroll).setPositiveButton("Save",null).setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{
            String[] values=new String[COUNT]; int first=-1;
            for(int i=0;i<COUNT;i++){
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
            for(int i=0;i<COUNT;i++){
                String n=names[i].getText().toString().trim();
                if(!values[i].equals(url(i)))ed.remove("last"+i);
                ed.putString("name"+i,n.isEmpty()?"Server "+(i+1):n).putString("url"+i,values[i]);
            }
            ed.apply(); dialog.dismiss(); load(values[selected].isEmpty()?first:selected);
        }));
        dialog.show();
    }

    boolean validUrl(String u){try{java.net.URI a=new java.net.URI(u);return a.getHost()!=null && a.getUserInfo()==null && ("http".equalsIgnoreCase(a.getScheme())||"https".equalsIgnoreCase(a.getScheme()));}catch(Exception e){return false;}}
    int port(java.net.URI a){return a.getPort()!=-1?a.getPort():"https".equalsIgnoreCase(a.getScheme())?443:80;}
    boolean sameOrigin(String a,String b){try{if(!validUrl(a)||!validUrl(b))return false;java.net.URI x=new java.net.URI(a),y=new java.net.URI(b);return x.getScheme().equalsIgnoreCase(y.getScheme())&&x.getHost().equalsIgnoreCase(y.getHost())&&port(x)==port(y);}catch(Exception e){return false;}}
    void remember(String address){if(flag("restorePage",true)&&sameOrigin(address,url(selected)))prefs.edit().putString("last"+selected,address).apply();}
    void clearError(){if(errorPanel!=null){root.removeView(errorPanel);errorPanel=null;}}
    void showError(String address,String message){failed=true;failedUrl=address;clearError();LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setGravity(Gravity.CENTER);panel.setPadding(dp(24),dp(24),dp(24),dp(24));panel.setBackgroundColor(0xff171b25);panel.setClickable(true);errorPanel=panel;root.addView(panel,new FrameLayout.LayoutParams(-1,-1));if(overlay!=null)overlay.bringToFront();ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_sillybrowse);panel.addView(logo,new LinearLayout.LayoutParams(dp(72),dp(72)));heading(panel,"Unable to open page");TextView detail=label(message,15,0xffaab7cb);detail.setGravity(Gravity.CENTER);panel.addView(detail);heading(panel,name(selected));action(panel,"Retry",()->{clearError();web.loadUrl(failedUrl);});action(panel,"Switch server",()->menu());action(panel,"Open server home",()->{clearError();web.loadUrl(url(selected));});}
    void toast(String message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
    void backupPicker(boolean export){Intent i=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(export?"application/json":"*/*");if(export)i.putExtra(Intent.EXTRA_TITLE,"SillyBrowse-settings.json");try{startActivityForResult(i,export?EXPORT:IMPORT);}catch(Exception e){toast("File picker unavailable");}}
    String[] boolKeys={"awake","status","nav","haptic","desktop","hideScrollbars","blockAutoplay","pull","jsDialogs","restorePage","background","twoFinger","carousel","pinchGuard","edgeOnly"};
    boolean[] boolDefaults={false,true,true,true,false,true,true,false,true,true,false,true,true,true,false};
    String[] intKeys={"orientation","sens","scale","selected"};
    int[] intDefaults={0,3,100,0};
    void writeBackup(Uri dest){try{org.json.JSONObject j=new org.json.JSONObject();j.put("format",1);for(int i=0;i<COUNT;i++){j.put("name"+i,name(i));j.put("url"+i,url(i));}for(int i=0;i<boolKeys.length;i++)j.put(boolKeys[i],flag(boolKeys[i],boolDefaults[i]));for(int i=0;i<intKeys.length;i++)j.put(intKeys[i],prefs.getInt(intKeys[i],intDefaults[i]));try(java.io.OutputStream out=getContentResolver().openOutputStream(dest,"wt")){if(out==null)throw new java.io.IOException();out.write(j.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));}toast("Settings exported");}catch(Exception e){toast("Export failed");}}
    void readBackup(Uri source){try{java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();try(java.io.InputStream in=getContentResolver().openInputStream(source)){if(in==null)throw new java.io.IOException();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>262144)throw new java.io.IOException();bytes.write(b,0,n);}}org.json.JSONObject j=new org.json.JSONObject(bytes.toString("UTF-8"));if(j.getInt("format")!=1)throw new Exception();String[] urls=new String[COUNT],names=new String[COUNT];for(int i=0;i<COUNT;i++){urls[i]=j.optString("url"+i,"");names[i]=j.optString("name"+i,"Server "+(i+1));if(!urls[i].isEmpty()&&!validUrl(urls[i]))throw new Exception();}new AlertDialog.Builder(this).setTitle("Import settings?").setMessage("Replace server profiles and app preferences? Login cookies are not changed.").setNegativeButton("Cancel",null).setPositiveButton("Import",(d,w)->{SharedPreferences.Editor ed=prefs.edit();for(int i=0;i<COUNT;i++){ed.putString("url"+i,urls[i]).putString("name"+i,names[i]).remove("last"+i);}for(int i=0;i<boolKeys.length;i++)ed.putBoolean(boolKeys[i],j.optBoolean(boolKeys[i],boolDefaults[i]));ed.putInt("orientation",Math.max(0,Math.min(2,j.optInt("orientation",0))));ed.putInt("sens",Math.max(0,Math.min(4,j.has("sens")?j.optInt("sens",3):new int[]{2,3,4}[Math.max(0,Math.min(2,j.optInt("sensitivity",1)))])));ed.putInt("scale",Math.max(75,Math.min(150,j.optInt("scale",100))));selected=Math.max(0,Math.min(COUNT-1,j.optInt("selected",0)));if(urls[selected].isEmpty())for(int i=0;i<COUNT;i++)if(!urls[i].isEmpty()){selected=i;break;}ed.putInt("selected",selected).apply();closeDrawer();applySettings();if(url(selected).isEmpty()){web.stopLoading();web.loadUrl("about:blank");editServers();}else load(selected);toast("Settings imported");}).show();}catch(Exception e){toast("Invalid settings backup");}}
    void startDownload(String u,String agent,String disposition,String mime){if(!validUrl(u)){toast("This download type is not supported (HTTP/HTTPS files only)");return;}downloadUrl=u;downloadAgent=agent;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(mime==null||mime.isEmpty()?"application/octet-stream":mime);i.putExtra(Intent.EXTRA_TITLE,URLUtil.guessFileName(u,disposition,mime));try{startActivityForResult(i,DOWNLOAD);}catch(Exception e){toast("File picker unavailable");}}
    void saveDownload(Uri dest){final String address=downloadUrl,agent=downloadAgent;if(address==null){toast("Download expired; try again");return;}final String cookie=CookieManager.getInstance().getCookie(address);toast("Downloading file…");new Thread(()->{java.net.HttpURLConnection c=null;try{String current=address;for(int hop=0;hop<6;hop++){c=(java.net.HttpURLConnection)new java.net.URL(current).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(20000);c.setReadTimeout(30000);if(agent!=null)c.setRequestProperty("User-Agent",agent);if(cookie!=null&&sameOrigin(current,address))c.setRequestProperty("Cookie",cookie);int status=c.getResponseCode();if(status>=300&&status<400){String next=new java.net.URL(new java.net.URL(current),c.getHeaderField("Location")).toString();c.disconnect();c=null;if(!validUrl(next)||current.startsWith("https:")&&!next.startsWith("https:"))throw new java.io.IOException();current=next;continue;}if(status<200||status>=300)throw new java.io.IOException();try(java.io.InputStream in=c.getInputStream();java.io.OutputStream out=getContentResolver().openOutputStream(dest,"wt")){if(out==null)throw new java.io.IOException();byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}runOnUiThread(()->toast("Download saved"));return;}throw new java.io.IOException();}catch(Exception e){runOnUiThread(()->toast("Download failed; destination may contain a partial file"));}finally{if(c!=null)c.disconnect();}}).start();}


    void installBlobSupport(){
        if(!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER))return;
        java.util.Set<String> origins=new java.util.HashSet<>(); origins.add("http://*"); origins.add("https://*");
        // WebKit supports the universal rule; validate the actual sender in native code.
        origins.clear(); origins.add("*");
        androidx.webkit.WebViewCompat.addWebMessageListener(web,"SillyBlob",origins,(view,message,origin,mainFrame,reply)->{
            if(!mainFrame || !sameOrigin(origin.toString(),url(selected)) || !sameOrigin(web.getUrl(),url(selected)))return;
            if(blobPickerOpen)return;
            try{
                String raw=message.getData(); if(raw==null || raw.length()>MAX_BLOB*4L/3+8192)throw new Exception();
                org.json.JSONObject j=new org.json.JSONObject(raw);
                if(j.has("error")){toast(j.optString("error"));return;}
                byte[] bytes=android.util.Base64.decode(j.getString("data"),android.util.Base64.DEFAULT);
                if(bytes.length>MAX_BLOB)throw new Exception();
                String filename=j.optString("name","download").replace('/','_').replace((char)92,'_');
                if(filename.trim().isEmpty())filename="download";
                String mime=j.optString("mime","application/octet-stream");
                if(!mime.matches("[a-zA-Z0-9!#$&^_.+-]+/[a-zA-Z0-9!#$&^_.+-]+"))mime="application/octet-stream";
                Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(mime);i.putExtra(Intent.EXTRA_TITLE,filename);
                pendingBlob=bytes;blobPickerOpen=true;startActivityForResult(i,BLOB_DOWNLOAD);
            }catch(Exception e){pendingBlob=null;blobPickerOpen=false;toast("Blob download failed or exceeds 32 MiB");}
        });
        if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT))
            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(web,BLOB_SCRIPT,origins);
    }
    void saveBlob(Uri dest){
        final byte[] bytes=pendingBlob;pendingBlob=null;blobPickerOpen=false;
        if(bytes==null){toast("Download expired; try again");return;}
        new Thread(()->{try(java.io.OutputStream out=getContentResolver().openOutputStream(dest,"wt")){if(out==null)throw new java.io.IOException();out.write(bytes);runOnUiThread(()->toast("Download saved"));}catch(Exception e){runOnUiThread(()->toast("Download failed; destination may contain a partial file"));}}).start();
    }
    static final String BLOB_SCRIPT = "(()=>{if(window!==window.top||window.__sbSaveBlob)return;const limit=33554432;let busy=false;window.__sbSaveBlob=async function(url,name){if(busy)return;busy=true;try{const response=await fetch(url);const blob=await response.blob();if(blob.size>limit)throw Error('File exceeds 32 MiB limit');const reader=new FileReader();reader.onload=()=>{SillyBlob.postMessage(JSON.stringify({name:name||'download',mime:blob.type||'application/octet-stream',data:reader.result.split(',')[1]}));busy=false;};reader.onerror=()=>{busy=false;SillyBlob.postMessage(JSON.stringify({error:'Cannot read file'}));};reader.readAsDataURL(blob);}catch(e){busy=false;SillyBlob.postMessage(JSON.stringify({error:String(e.message||e)}));}};function handle(a){if(a&&a.href&&a.href.startsWith('blob:')&&a.hasAttribute('download')){window.__sbSaveBlob(a.href,a.download);return true;}return false;}document.addEventListener('click',e=>{const a=e.target.closest&&e.target.closest('a');if(handle(a))e.preventDefault();},true);const original=HTMLAnchorElement.prototype.click;HTMLAnchorElement.prototype.click=function(){if(handle(this))return;return original.apply(this,arguments);};})();";

    // Swipe sensitivity levels: very very low, very low, low, normal, high.
    static final float[] SENS_ZONE = {0.10f, 0.20f, 0.35f, 0.50f, 0.75f};   // share of screen width where a swipe may start
    static final int[] SENS_THRESHOLD = {110, 90, 70, 45, 30};              // dp of travel before the swipe triggers
    boolean pullStart, beganInDrawer, dragging, pinchLocked;
    float p0x, p0y, p1x, p1y, spanStart;
    float lastX, lastY, dragProgress;
    int dragSlop, drawerWidth;
    VelocityTracker vt;
    float centroidX(MotionEvent e,int skip){float sum=0;int n=0;for(int i=0;i<e.getPointerCount();i++){if(i==skip)continue;sum+=e.getX(i);n++;}return n==0?0:sum/n;}
    float centroidY(MotionEvent e,int skip){float sum=0;int n=0;for(int i=0;i<e.getPointerCount();i++){if(i==skip)continue;sum+=e.getY(i);n++;}return n==0?0:sum/n;}
    /** Finger travel minus the activation slop, so the panel starts moving from the edge without a jump. */
    float dragDelta(float dx){return dx>0?Math.max(0,dx-dragSlop):Math.min(0,dx+dragSlop);}
    /** Moves the panel with the finger (carousel mode). dx is the adjusted finger travel. */
    void dragDrawer(float dx){
        if(drawerScroll==null||overlay==null||drawerWidth<=0)return;
        float base=beganInDrawer?0:-drawerWidth;
        float t=Math.max(-drawerWidth,Math.min(0,base+dx));
        drawerScroll.setTranslationX(t);
        dragProgress=1f+t/drawerWidth;
        overlay.setBackgroundColor(((int)(0x99*dragProgress))<<24);
    }
    /** Animates the panel to fully open or closed after the finger is released. */
    void settleDrawer(boolean open){
        final ScrollView s=drawerScroll;
        if(s==null||overlay==null)return;
        if(open){
            s.animate().translationX(0).setDuration(160).start();
            overlay.setBackgroundColor(0x99000000);
        }else{
            s.animate().translationX(-drawerWidth).setDuration(160).withEndAction(()->{if(drawerScroll==s)closeDrawer();}).start();
        }
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        boolean twoFinger=flag("twoFinger",true), carousel=flag("carousel",true);
        int sensitivity=prefs.getInt("sens",3);
        boolean pinchGuard=flag("pinchGuard",true), edgeOnly=flag("edgeOnly",false);
        float zoneWidth=getWindow().getDecorView().getWidth()*SENS_ZONE[Math.max(0,Math.min(4,sensitivity))];
        if(action==MotionEvent.ACTION_DOWN){
            if(vt!=null)vt.recycle();
            vt=VelocityTracker.obtain();
            consumed=false;dragging=false;pinchLocked=false;beganInDrawer=drawerOpen;
            startX=lastX=e.getX();startY=lastY=e.getY();
            // Closed panel: two-finger mode waits for a second finger; single-finger mode uses the edge zone.
            tracking=drawerOpen || (!twoFinger && startX>=dp(18) && startX<=zoneWidth);
            pullStart=!drawerOpen && flag("pull",false) && !web.canScrollVertically(-1) && startX>dp(90);
        }
        if(vt!=null)vt.addMovement(e);
        if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_POINTER_UP){
            int skip=action==MotionEvent.ACTION_POINTER_UP?e.getActionIndex():-1;
            int count=e.getPointerCount()-(skip>=0?1:0);
            float nx=centroidX(e,skip),ny=centroidY(e,skip);
            if(dragging||beganInDrawer){startX+=nx-lastX;startY+=ny-lastY;} // keep the panel steady when fingers change
            else if(twoFinger&&!consumed){
                boolean inZone=!edgeOnly||nx<=zoneWidth;
                tracking=count==2&&inZone&&!pinchLocked;
                if(count==2){
                    startX=nx;startY=ny;
                    if(skip<0&&e.getPointerCount()==2){ // remember where each finger landed to tell swipe from pinch
                        p0x=e.getX(0);p0y=e.getY(0);p1x=e.getX(1);p1y=e.getY(1);
                        spanStart=(float)Math.hypot(p0x-p1x,p0y-p1y);
                    }
                }
            }
            else tracking=false;
            lastX=nx;lastY=ny;pullStart=false;
        }
        if(action==MotionEvent.ACTION_MOVE){
            float x=centroidX(e,-1),y=centroidY(e,-1);
            lastX=x;lastY=y;
            float dx=x-startX,dy=y-startY;
            if(dragging){dragDrawer(dragDelta(dx));return true;}
            if(!consumed&&pinchGuard&&tracking&&!beganInDrawer&&e.getPointerCount()==2){
                // Pinch: finger distance changes or fingers move in opposite directions. Swipe: fingers move together.
                float span=(float)Math.hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1));
                float d0=e.getX(0)-p0x,d1=e.getX(1)-p1x;
                boolean spanChanged=Math.abs(span-spanStart)>Math.max(dp(24),spanStart*0.10f);
                boolean opposing=d0*d1<0&&Math.min(Math.abs(d0),Math.abs(d1))>dp(12);
                if(spanChanged||opposing){pinchLocked=true;tracking=false;}
            }
            if(!consumed){
                int threshold=dp(SENS_THRESHOLD[Math.max(0,Math.min(4,sensitivity))]);
                boolean horizontal=tracking && Math.abs(dx)>threshold && Math.abs(dx)>Math.abs(dy)*1.5 && (beganInDrawer?dx<0:dx>0);
                boolean refresh=pullStart && e.getPointerCount()==1 && dy>dp(120) && Math.abs(dx)<dy/2 && !web.canScrollVertically(-1);
                if(horizontal||refresh){
                    MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                    consumed=true;tracking=false;pullStart=false;
                    if(refresh){web.reload();return true;}
                    if(carousel){
                        dragging=true;dragSlop=threshold;
                        if(!beganInDrawer)openMenu(false);
                        dragDrawer(dragDelta(dx));
                    }else if(beganInDrawer)closeDrawer();else menu();
                    return true;
                }
            }
        }
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            if(dragging){
                dragging=false;
                float vx=0;
                if(vt!=null&&action==MotionEvent.ACTION_UP){vt.computeCurrentVelocity(1000);vx=vt.getXVelocity();}
                boolean open=vx>dp(700)?true:vx<-dp(700)?false:dragProgress>0.4f;
                settleDrawer(open);
            }
            tracking=false;pullStart=false;
            if(vt!=null){vt.recycle();vt=null;}
        }
        if(consumed)return true;
        return super.dispatchTouchEvent(e);
    }
    @Override public void onBackPressed(){if(drawerOpen)closeDrawer();else if(web.canGoBack())web.goBack();else menu();}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==BLOB_DOWNLOAD){if(result==RESULT_OK && data!=null && data.getData()!=null)saveBlob(data.getData());else{pendingBlob=null;blobPickerOpen=false;}return;}
        if(result==RESULT_OK && data!=null && data.getData()!=null){
            if(request==EXPORT){writeBackup(data.getData());return;}
            if(request==IMPORT){readBackup(data.getData());return;}
            if(request==DOWNLOAD){saveDownload(data.getData());return;}
        }
        if(request==PICK && upload!=null){upload.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result,data));upload=null;}
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);web.saveState(out);}
    @Override protected void onPause(){
        CookieManager.getInstance().flush();
        if(flag("background",false))startBackgroundService();
        super.onPause();
    }
    @Override protected void onStop(){
        super.onStop();
        if(flag("background",false)){web.onResume();web.resumeTimers();}
    }
    @Override protected void onResume(){
        super.onResume();
        // Delay stop so a quick pause/resume (rotation, dialogs) never races the service's startForeground().
        handler.removeCallbacks(stopBg);
        handler.postDelayed(stopBg,1500);
    }
    @Override protected void onDestroy(){
        if(isFinishing()){handler.removeCallbacks(stopBg);stopService(new Intent(this,BackgroundService.class));}
        super.onDestroy();
    }
}
