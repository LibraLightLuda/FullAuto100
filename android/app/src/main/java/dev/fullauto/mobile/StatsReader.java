package dev.fullauto.mobile;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.os.*;
import android.view.ViewGroup;
import android.webkit.*;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class StatsReader extends WebViewClient {
    interface Listener {
        void progress(String value);
        void finish(AccountStats result,String error);
    }
    private static final String SITE="https://lostark.game.onstove.com/Main";
    private static final String LOGIN="연결한 계정을 확인하지 못했습니다. 로그인 관리에서 다시 연결해 주세요.";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Accounts accounts;
    private final String id;
    private final Listener listener;
    private WebView view;
    private String identity,script,member;
    private boolean reading,started,closed;
    private AccountStats pending;

    StatsReader(Accounts accounts,String id,Listener listener) {
        this.accounts=accounts;
        this.id=id;
        this.listener=listener;
    }
    @SuppressLint("SetJavaScriptEnabled")
    void start(ViewGroup parent) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                view=new WebView(parent.getContext());
                WebViewCompat.setProfile(view,id);
                if (!WebViewCompat.getProfile(view).getName().equals(id)) throw new IllegalStateException();
            } else throw new IllegalStateException();
            Shop.configureAutofill(view,true);
            view.setAlpha(0);
            view.setFocusable(false);
            view.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            parent.addView(view,1,1);
            identity="(() => { const n=("+asset("identity.js")+")(); return n?'ready.'+n:''; })()";
            script=asset("stats.js");
            WebSettings settings=view.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            view.setWebViewClient(this);
            verify();
        } catch (IOException | RuntimeException e) { fail("계정 정보 조회를 시작할 수 없습니다."); }
    }
    private String asset(String name) throws IOException {
        try (InputStream input=view.getContext().getAssets().open(name);
             ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buf=new byte[8192];
            for (int n;(n=input.read(buf))!=-1;) out.write(buf,0,n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
    private void verify() {
        reading=false;
        started=false;
        handler.removeCallbacksAndMessages(null);
        listener.progress("연결 계정 확인 중");
        handler.postDelayed(()->fail(LOGIN),30000);
        view.loadUrl(Shop.HOME);
    }
    private boolean allowed(Uri uri) {
        return "https".equals(uri.getScheme()) && uri.getUserInfo()==null && (uri.getPort()==-1 || uri.getPort()==443)
            && (reading ? "lostark.game.onstove.com".equals(uri.getHost()) && "/Main".equalsIgnoreCase(uri.getPath())
            : "reward.onstove.com".equals(uri.getHost()) && ("/ko".equals(uri.getPath()) || "/ko/".equals(uri.getPath())));
    }
    @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req) {
        if (req.isForMainFrame() && !allowed(req.getUrl())) {
            handler.post(()->fail(LOGIN));
            return true;
        }
        return false;
    }
    @Override public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError error) {
        if (req.isForMainFrame()) handler.post(()->fail("사이트에 연결할 수 없습니다. 네트워크를 확인해 주세요."));
    }
    @Override public void onPageFinished(WebView v,String url) {
        if (view==null || started || url==null || !url.equals(v.getUrl())) return;
        if (!allowed(Uri.parse(url))) { fail(LOGIN); return; }
        started=true;
        if (!reading) { check(); return; }
        view.evaluateJavascript(script,value->{
            if (view==null) return;
            if (!"true".equals(value)) fail("로스트아크 페이지를 확인하지 못했습니다.");
            else poll();
        });
    }
    private void check() {
        view.evaluateJavascript(identity,result->{
            if (view==null) return;
            String number=MemberKey.fromProbe(result);
            if (number.isEmpty()) { handler.postDelayed(this::check,500); return; }
            String digest=MemberKey.digest(number);
            if (!accounts.matches(id,digest)) { fail(LOGIN); return; }
            if (pending!=null) {
                if (!digest.equals(member) || !accounts.saveStats(id,member,pending)) { fail(LOGIN); return; }
                close();
                listener.finish(pending,"");
                return;
            }
            member=digest;
            reading=true;
            started=false;
            handler.removeCallbacksAndMessages(null);
            handler.postDelayed(()->fail("조회 시간이 초과되었습니다. 다시 시도해 주세요."),300000);
            listener.progress("로스트아크 접속 중");
            view.getSettings().setUserAgentString("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");
            view.loadUrl(SITE);
        });
    }
    private void poll() {
        view.evaluateJavascript("location.origin==='https://lostark.game.onstove.com' && window.__faReadStats?.()",raw->{
            if (view==null) return;
            try {
                JSONObject data=new JSONObject(raw==null?"":raw);
                if (data.has("error")) { fail(data.getString("error")); return; }
                if (data.has("progress")) {
                    listener.progress(data.getString("progress"));
                    handler.postDelayed(this::poll,350);
                    return;
                }
                pending=new AccountStats(raw);
                verify();
            } catch (JSONException | RuntimeException invalid) { fail("조회 결과가 불완전합니다. 다시 시도해 주세요."); }
        });
    }
    private void fail(String message) {
        if (closed) return;
        close();
        listener.finish(null,message);
    }
    void close() {
        closed=true;
        handler.removeCallbacksAndMessages(null);
        if (view==null) return;
        WebView old=view;
        view=null;
        if (old.getParent() instanceof ViewGroup parent) parent.removeView(old);
        old.stopLoading();
        old.destroy();
    }
}
