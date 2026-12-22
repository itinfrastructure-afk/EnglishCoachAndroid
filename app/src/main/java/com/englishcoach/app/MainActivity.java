package com.englishcoach.app;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.webkit.*;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int SPEECH = 201, FILE_SAVE = 202, FILE_PICK = 203, NOTIFICATIONS = 204;
    private WebView web;
    private TextToSpeech tts;
    private boolean ttsReady=false;
    private String speechTarget="chatInput", fileText="";
    private ValueCallback<Uri[]> chooser;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.rgb(13,35,67));
        getWindow().setNavigationBarColor(Color.rgb(13,35,67));
        web=new WebView(this);
        web.setBackgroundColor(Color.rgb(239,244,248));
        setContentView(web);
        // Respect edge-to-edge and the keyboard/system navigation bars on newer Android versions.
        if (Build.VERSION.SDK_INT >= 23) {
            web.setOnApplyWindowInsetsListener((v,insets)->{
                if(Build.VERSION.SDK_INT>=30){
                    android.graphics.Insets sys=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                    v.setPadding(sys.left,sys.top,sys.right,sys.bottom);
                }
                return insets;
            });
        }
        WebSettings ws=web.getSettings();
        ws.setJavaScriptEnabled(true); ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true); ws.setAllowContentAccess(false);
        ws.setAllowFileAccessFromFileURLs(false); ws.setAllowUniversalAccessFromFileURLs(false);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        ws.setBuiltInZoomControls(false); ws.setSupportZoom(false);
        web.addJavascriptInterface(new Bridge(),"AndroidNative");
        web.setWebViewClient(new WebViewClient(){
            private boolean route(String url) {
                // Only the bundled local application receives the JavaScript bridge.
                if(url.startsWith("file:///android_asset/")) return false;
                try { Uri u=Uri.parse(url); if("https".equals(u.getScheme())) startActivity(new Intent(Intent.ACTION_VIEW,u)); }catch(Exception e){toast("تعذر فتح الرابط");}
                return true;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r){return route(r.getUrl().toString());}
            @Override public boolean shouldOverrideUrlLoading(WebView v,String url){return route(url);}
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams params){
                if(chooser!=null) chooser.onReceiveValue(null); chooser=cb;
                try{ startActivityForResult(params.createIntent(),FILE_PICK); return true; }catch(ActivityNotFoundException e){ chooser.onReceiveValue(null);chooser=null;return false;}
            }
        });
        tts=new TextToSpeech(this,status->{
            if(status==TextToSpeech.SUCCESS&&tts!=null){int lang=tts.setLanguage(Locale.UK);ttsReady=lang!=TextToSpeech.LANG_MISSING_DATA&&lang!=TextToSpeech.LANG_NOT_SUPPORTED;}
        });
        ReminderReceiver.channel(this);
        web.loadUrl("file:///android_asset/index.html");
    }
    private void toast(String s){runOnUiThread(()->Toast.makeText(this,s,Toast.LENGTH_SHORT).show());}
    private void js(String code){runOnUiThread(()->{if(web!=null)web.evaluateJavascript(code,null);});}
    private final class Bridge {
        @JavascriptInterface public boolean isNative(){return true;}
        @JavascriptInterface public void speak(String text, float rate){
            runOnUiThread(()->{
                if(!ttsReady){toast("فعّل محرك تحويل النص إلى كلام والصوت الإنجليزي من إعدادات أندرويد.");return;}
                tts.setSpeechRate(Math.max(.5f,Math.min(1.2f,rate)));tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"coach-"+System.currentTimeMillis());
            });
        }
        @JavascriptInterface public void listen(String target){
            if(!"chatInput".equals(target)&&!"voiceInput".equals(target))return;
            runOnUiThread(()->{
                speechTarget=target;if(tts!=null)tts.stop();
                Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"en-GB");
                i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
                i.putExtra(RecognizerIntent.EXTRA_PROMPT,"Speak English");
                try{startActivityForResult(i,SPEECH);}catch(ActivityNotFoundException e){
                    js("nativeSpeechCancelled()");toast("لا توجد خدمة تعرف على الكلام. استخدم الكتابة أو فعّل محرك Google الصوتي.");
                }
            });
        }
        @JavascriptInterface public void copyText(String text){
            runOnUiThread(()->{
                android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                c.setPrimaryClip(ClipData.newPlainText("English Coach",text));toast("تم النسخ");
            });
        }
        @JavascriptInterface public void scheduleReminder(String time){
            if(time==null||!time.matches("([01][0-9]|2[0-3]):[0-5][0-9]")) return;
            runOnUiThread(()->{
                String[] p=time.split(":");ReminderReceiver.configure(MainActivity.this,Integer.parseInt(p[0]),Integer.parseInt(p[1]),true);
                if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},NOTIFICATIONS);
                }else toast("تم جدولة تذكير يومي؛ قد يتأخر قليلًا حسب إعدادات البطارية.");
            });
        }
        @JavascriptInterface public void disableReminder(){
            runOnUiThread(()->{ReminderReceiver.configure(MainActivity.this,20,0,false);toast("تم إيقاف التذكير");});
        }
        @JavascriptInterface public void saveFile(String text,String name,String mime){
            runOnUiThread(()->{
                fileText=text;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE,name);
                try{startActivityForResult(i,FILE_SAVE);}catch(Exception e){fileText="";toast("تعذر إنشاء الملف");}
            });
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==NOTIFICATIONS){
            if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)toast("تم تفعيل التذكير اليومي.");
            else {ReminderReceiver.configure(this,20,0,false);js("nativeReminderDenied()");toast("لم يتم السماح بالإشعارات.");}
        }
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(req==SPEECH){
            if(result==RESULT_OK&&data!=null){ArrayList<String> results=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);if(results!=null&&!results.isEmpty()){js("nativeSpeechResult("+JSONObject.quote(speechTarget)+","+JSONObject.quote(results.get(0))+")");return;}}
            js("nativeSpeechCancelled()");
        }else if(req==FILE_PICK){
            if(chooser!=null){chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result,data));chooser=null;}
        }else if(req==FILE_SAVE){
            if(result==RESULT_OK&&data!=null&&data.getData()!=null){
                try(OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out!=null){out.write(fileText.getBytes(StandardCharsets.UTF_8));toast("تم حفظ النسخة الاحتياطية");}}
                catch(Exception e){toast("تعذر حفظ الملف");}
            }
            fileText="";
        }
    }
    @Override public void onBackPressed(){js("nativeBack()");}
    @Override protected void onDestroy(){if(tts!=null){tts.stop();tts.shutdown();}if(web!=null){web.removeJavascriptInterface("AndroidNative");web.destroy();web=null;}super.onDestroy();}
}
