package com.ferrous.control;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.webkit.*;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;

public final class MainActivity extends Activity {
 private static final String HOST="ferrous-backend-liard.vercel.app";
 private static final String URL="https://"+HOST+"/control";
 private static final int DEVICE_UNLOCK=42;
 private Vault vault;
 private WebView web;
 private EditText[] fields;
 private CheckBox save;
 private TextView status;
 private String[] pending;
 private boolean ready,loading;
 private LinearLayout root;
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);vault=new Vault(this);login();}
 private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 private TextView text(String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(Color.WHITE);return t;}
 private Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setOnClickListener(v->action.run());return b;}
 private void login(){
 destroyWeb();pending=null;loading=false;ready=false;
 ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
 root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(24),dp(36),dp(24),dp(24));root.setBackgroundColor(0xff181622);scroll.addView(root);setContentView(scroll);
 root.addView(text("FERROUS CONTROL",26));root.addView(text("Production administration • secure access",14));
 fields=new EditText[3];String[] labels={"Read key","Write key (optional)","Live key (optional)"};
 for(int i=0;i<3;i++){root.addView(text(labels[i],16));EditText e=new EditText(this);e.setSingleLine();e.setTextColor(Color.WHITE);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);e.setSaveEnabled(false);e.setHint("64 hexadecimal characters");fields[i]=e;root.addView(e);}
 CheckBox reveal=new CheckBox(this);reveal.setText("Show entered keys");root.addView(reveal);reveal.setOnCheckedChangeListener((v,on)->{for(EditText e:fields){e.setInputType(InputType.TYPE_CLASS_TEXT|(on?InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD:InputType.TYPE_TEXT_VARIATION_PASSWORD));e.setSelection(e.length());}});
 save=new CheckBox(this);save.setText("Remember keys on this device (encrypted)");root.addView(save);
 status=text("",14);root.addView(status);
 root.addView(button("Connect to Ferrous Cloud",()->connectFromForm()));
 if(vault.exists()){root.addView(button("Use saved keys",()->unlockSaved()));root.addView(button("Forget saved keys",()->{try{vault.clear();login();}catch(Exception e){status.setText("Could not clear saved keys.");}}));}
 root.addView(text("Keys are never included in the APK. Saved credentials require your device screen lock before reuse.",13));
 }
 private void connectFromForm(){
 String[] k=new String[3];for(int i=0;i<3;i++){k[i]=fields[i].getText().toString().trim();if(!KeyFormat.valid(k[i],i!=0)){status.setText("Invalid "+(i==0?"Read":i==1?"Write":"Live")+" key. Reveal the actual 64-character value in Vercel before copying.");return;}}
 if(save.isChecked()){KeyguardManager km=getSystemService(KeyguardManager.class);if(!km.isDeviceSecure()){status.setText("Set up a device PIN or screen lock before saving credentials.");return;}
 try{vault.save(new JSONArray(java.util.Arrays.asList(k)).toString());}catch(Exception e){status.setText("Encrypted storage unavailable. Uncheck Remember keys to continue.");return;}}
 open(k);
 }
 private void unlockSaved(){KeyguardManager km=getSystemService(KeyguardManager.class);if(!km.isDeviceSecure()){status.setText("Device screen lock required.");return;}Intent i=km.createConfirmDeviceCredentialIntent("Ferrous Control","Confirm your device screen lock");if(i!=null)startActivityForResult(i,DEVICE_UNLOCK);}
 @Override protected void onActivityResult(int r,int c,Intent data){super.onActivityResult(r,c,data);if(r==DEVICE_UNLOCK&&c==RESULT_OK){try{JSONArray a=new JSONArray(vault.load());String[] k={a.getString(0),a.getString(1),a.getString(2)};for(int j=0;j<3;j++)if(!KeyFormat.valid(k[j],j!=0))throw new IllegalStateException();open(k);}catch(Exception e){status.setText("Saved keys unavailable. Forget them and enter the current values.");}}}
 private boolean trusted(String u){try{Uri p=Uri.parse(u);return "https".equals(p.getScheme())&&HOST.equals(p.getHost())&&(p.getPort()==-1||p.getPort()==443)&&p.getUserInfo()==null;}catch(Exception e){return false;}}
 private void open(String[] k){
 pending=k;loading=true;ready=false;for(EditText e:fields)e.setText("");
 LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setBackgroundColor(0xff181622);
 panel.addView(button("Lock / return to keys",()->login()));
 web=new WebView(this);panel.addView(web,new LinearLayout.LayoutParams(-1,0,1));setContentView(panel);
 WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(false);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setCacheMode(WebSettings.LOAD_NO_CACHE);s.setSaveFormData(false);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);
 web.setWebViewClient(new WebViewClient(){
 @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return !trusted(req.getUrl().toString());}
 @Override public void onPageFinished(WebView v,String url){
 if(!loading||pending==null||!URL.equals(url)||!URL.equals(v.getUrl()))return;
 loading=false;ready=true;String[] values=pending;pending=null;
 String js="(()=>{if(location.origin!=="+JSONObject.quote("https://"+HOST)+"||location.pathname!='/control')return;const ids=['readKey','writeKey','liveKey'];const vals="+new JSONArray(java.util.Arrays.asList(values)).toString()+";const form=document.getElementById('authForm');if(!form||ids.some(id=>!document.getElementById(id)))return;ids.forEach((id,i)=>document.getElementById(id).value=vals[i]);form.requestSubmit();})()";
 v.evaluateJavascript(js,null);
 }
 });web.loadUrl(URL);
 }
 private void destroyWeb(){if(web!=null){web.stopLoading();web.destroy();web=null;}}
 @Override public void onBackPressed(){if(web!=null)login();else super.onBackPressed();}
 @Override protected void onDestroy(){pending=null;destroyWeb();super.onDestroy();}
}