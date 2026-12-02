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
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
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
    void menu() {
        String[] items = new String[5];
        for(int i=0;i<3;i++) items[i]=(i==selected?"✓  ":"")+name(i)+(url(i).isEmpty()?" (not configured)":"");
        items[3]="Edit servers"; items[4]="Reload page";
        new AlertDialog.Builder(this).setTitle("Switch server").setItems(items,(d,i)->{
            if(i<3) load(i); else if(i==3) editServers(); else web.reload();
        }).setNegativeButton("Close",null).show();
    }
    void editServers() {
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(1);
        int pad=(int)(20*getResources().getDisplayMetrics().density);
        form.setPadding(pad,0,pad,0);
        EditText[] names=new EditText[3], urls=new EditText[3];
        for(int i=0;i<3;i++){
            names[i]=new EditText(this); names[i].setSingleLine(true); names[i].setHint("Server name"); names[i].setText(name(i)); form.addView(names[i]);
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
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){tracking=false;consumed=false;}
        if(action==MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount()==2){
            startX=(e.getX(0)+e.getX(1))/2; startY=(e.getY(0)+e.getY(1))/2; tracking=true;
        }
        if(tracking && action==MotionEvent.ACTION_MOVE && e.getPointerCount()==2){
            float dx=(e.getX(0)+e.getX(1))/2-startX, dy=(e.getY(0)+e.getY(1))/2-startY;
            if(dy>100*getResources().getDisplayMetrics().density && Math.abs(dx)<dy/2){
                MotionEvent cancel=MotionEvent.obtain(e); cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel); cancel.recycle();
                tracking=false; consumed=true; menu(); return true;
            }
        }
        if(action==MotionEvent.ACTION_POINTER_UP || action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) tracking=false;
        if(consumed)return true;
        return super.dispatchTouchEvent(e);
    }
    @Override public void onBackPressed(){ if(web.canGoBack())web.goBack();else if(url(selected).isEmpty())editServers();else super.onBackPressed(); }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==PICK && upload!=null){upload.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result,data));upload=null;}
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);web.saveState(out);}
    @Override protected void onPause(){CookieManager.getInstance().flush();super.onPause();}
}
