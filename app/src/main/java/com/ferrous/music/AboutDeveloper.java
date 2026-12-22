package com.ferrous.music;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import java.io.InputStream;

/** Self-contained About surface. Shared by the source build and the verified 1.30 binary update. */
public final class AboutDeveloper {
    private static final String PORTFOLIO = "https://portfolio.sujalwagholikar25.workers.dev/";
    private static final String RAZOR = "https://razorpay.me/@sujalwagholikar";
    private static final String COFFEE = "https://buymeacoffee.com/sujalwaghov";
    private static final int INK = 0xfff6f0e8, MUTED = 0xffbcb4ac, PANEL = 0xff18171a, LAVENDER = 0xffc9aff4;
    private final Activity activity;
    private AboutDeveloper(Activity a) { activity = a; }

    public static boolean intercept(Activity a, LinearLayout parent, String page) {
        if (!"About Ferrous".equals(page) && !"About developer".equalsIgnoreCase(page) && !"About the developer".equalsIgnoreCase(page)) return false;
        new AboutDeveloper(a).render(parent);
        return true;
    }
    private int dp(float n) { return Math.round(n * activity.getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private TextView text(String s, float size, int color, boolean strong) {
        TextView t = new TextView(activity); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif", strong ? Typeface.BOLD : Typeface.NORMAL));
        t.setIncludeFontPadding(false); t.setLineSpacing(dp(3),1); return t;
    }
    private void gap(LinearLayout p, int n) { p.addView(new View(activity),new LinearLayout.LayoutParams(1,dp(n))); }
    private LinearLayout column() { LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.VERTICAL);return l; }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout c=column();c.setBackground(shape(PANEL,22));c.setPadding(dp(16),dp(17),dp(16),dp(17));
        parent.addView(c,new LinearLayout.LayoutParams(-1,-2));gap(parent,12);return c;
    }
    private void heading(LinearLayout p,String s) { gap(p,9);p.addView(text(s,23,INK,true));gap(p,12); }
    private ImageView image(String file,int size) {
        ImageView v=new ImageView(activity);v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        try(InputStream in=activity.getAssets().open("developer/"+file)){v.setImageBitmap(BitmapFactory.decodeStream(in));}catch(Exception ignored){}
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(size),dp(size)));return v;
    }
    private void open(String url) {
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))); }
        catch(Exception e){ Toast.makeText(activity,"No browser available",Toast.LENGTH_SHORT).show(); }
    }
    private void link(LinearLayout p,String title,String url,String img,int color,int fg) {
        LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(15),dp(15),dp(15),dp(15)); row.setBackground(shape(color,16));
        if(img!=null){ImageView v=image(img,24);if(color==0xff204bdd)v.setColorFilter(Color.WHITE);row.addView(v);View g=new View(activity);row.addView(g,new LinearLayout.LayoutParams(dp(11),1));}
        row.addView(text(title,16,fg,true),new LinearLayout.LayoutParams(0,-2,1));
        row.addView(text("↗",22,fg,true));row.setContentDescription(title+" · opens in browser");row.setMinimumHeight(dp(52));row.setOnClickListener(v->open(url));
        p.addView(row,new LinearLayout.LayoutParams(-1,-2));gap(p,9);
    }
    private void credit(LinearLayout p,String name,String description,String icon,String url) {
        LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(10),0,dp(10));
        row.addView(image(icon,27));row.addView(new View(activity),new LinearLayout.LayoutParams(dp(14),1));
        LinearLayout copy=column();copy.addView(text(name,15,INK,true));gap(copy,4);copy.addView(text(description,12,MUTED,false));
        row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));row.addView(text("↗",18,LAVENDER,false));row.setOnClickListener(v->open(url));p.addView(row);
    }
    private void render(LinearLayout parent) {
        LinearLayout root=column();root.setBackground(shape(0xff080709,24));root.setPadding(dp(14),dp(17),dp(14),dp(12));parent.addView(root,new LinearLayout.LayoutParams(-1,-2));
        root.addView(text("About Ferrous",32,INK,true));gap(root,8);
        String version="";try{version=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;}catch(Exception ignored){}
        root.addView(text("ANDROID  ·  VERSION "+version,12,LAVENDER,true));gap(root,19);
        LinearLayout profile=card(root);LinearLayout top=new LinearLayout(activity);top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView avatar=image("profile.webp",70);avatar.setBackground(shape(0xff302936,35));avatar.setClipToOutline(true);top.addView(avatar);top.addView(new View(activity),new LinearLayout.LayoutParams(dp(14),1));
        LinearLayout copy=column();copy.addView(text("Sujal Wagholikar",21,INK,true));gap(copy,5);copy.addView(text("Developer · AI researcher & enthusiast",13,MUTED,false));top.addView(copy,new LinearLayout.LayoutParams(0,-2,1));profile.addView(top);gap(profile,15);
        profile.addView(text("Building independent Android experiences, developer tools and AI experiments. Ferrous brings music discovery, offline listening and personal recommendations together.",14,MUTED,false));gap(profile,16);
        link(profile,"Visit portfolio",PORTFOLIO,null,LAVENDER,0xff23192e);
        link(profile,"GitHub","https://github.com/sujalwagholikar","github.png",0xff29272c,INK);
        link(profile,"Instagram","https://www.instagram.com/sujalwagholikar/",null,0xff29272c,INK);
        heading(root,"Support my work");
        LinearLayout support=card(root);support.addView(text("Help keep Ferrous and PaperPilot running and support more open-source tools.",14,MUTED,false));gap(support,15);
        WebView web=new WebView(activity) {
            @Override protected void onDetachedFromWindow(){super.onDetachedFromWindow();stopLoading();destroy();}
        };
        web.setBackgroundColor(0xfffaf8ff);web.getSettings().setJavaScriptEnabled(true);web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);web.getSettings().setBlockNetworkLoads(true);web.setVerticalScrollBarEnabled(false);web.setHorizontalScrollBarEnabled(false);
        web.setWebViewClient(new WebViewClient(){@Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}});
        web.setBackground(shape(0xfffaf8ff,16));web.setClipToOutline(true);support.addView(web,new LinearLayout.LayoutParams(-1,dp(200)));
        try(InputStream in=activity.getAssets().open("developer/support.html")){
            java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1)data.write(buffer,0,n);
            web.loadDataWithBaseURL("https://local.invalid/",data.toString("UTF-8"),"text/html","UTF-8",null);
        }catch(Exception e){web.setVisibility(View.GONE);}
        gap(support,15);link(support,"Pay with Razorpay",RAZOR,"razorpay.png",0xff204bdd,Color.WHITE);
        link(support,"Buy Me a Coffee",COFFEE,"buymeacoffee.png",0xffffdc00,0xff15110a);
        support.addView(text("Optional support · payment opens securely in your browser.",12,MUTED,false));
        heading(root,"Developers & contributors");
        LinearLayout team=card(root);team.addView(text("Sujal Wagholikar",17,INK,true));gap(team,4);team.addView(text("Developer",12,LAVENDER,false));gap(team,16);
        team.addView(text("Vivaan Sakhlesh",17,INK,true));gap(team,4);team.addView(text("Contributor",12,MUTED,false));gap(team,16);
        team.addView(text("Prasad Panday",17,INK,true));gap(team,4);team.addView(text("Contributor",12,MUTED,false));
        heading(root,"Built with");
        LinearLayout credits=card(root);
        credit(credits,"Kotlin","Native Android development","kotlin.png","https://kotlinlang.org/");
        credit(credits,"Python","Wave engine and catalog processing","python.png","https://www.python.org/");
        credit(credits,"Java / OpenJDK","JVM runtime and Android build tools","openjdk.png","https://openjdk.org/");
        credit(credits,"Android & Media3","Playback and media sessions","android.png","https://developer.android.com/media/media3");
        credit(credits,"Gradle","Build automation","gradle.png","https://gradle.org/");
        credit(credits,"GitHub","Source and release distribution","github.png","https://github.com/be-four/ferrous");
        credit(credits,"Razorpay","Payment provider","razorpay.png","https://razorpay.com/");
        credit(credits,"Buy Me a Coffee","Creator support","buymeacoffee.png","https://buymeacoffee.com/");
        gap(credits,12);credits.addView(text("Chaquopy · yt-dlp · ytmusicapi · SpotifyScraper · SQLite\nFonts: Geist, Manrope, Fraunces and Instrument Serif. Artwork and metadata belong to their respective owners. Starter photography: Unsplash contributors.",12,MUTED,false));
        gap(root,4);root.addView(text("Made for the love of music.",14,LAVENDER,true));gap(root,16);
    }
}
