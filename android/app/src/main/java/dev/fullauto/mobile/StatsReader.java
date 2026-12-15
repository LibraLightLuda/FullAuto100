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
    private Roster roster;
    private String rosterScript,statsError="";
    private boolean onlyRoster;
    private java.util.concurrent.Future<?> photos;

    StatsReader(Accounts accounts,String id,Listener listener) {
        this.accounts=accounts;
        this.id=id;
        this.listener=listener;
    }
    @SuppressLint("SetJavaScriptEnabled")
    void start(ViewGroup parent,boolean onlyRoster) {
        this.onlyRoster=onlyRoster;
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                view=new WebView(parent.getContext());
                WebViewCompat.setProfile(view,id);
                if (!WebViewCompat.getProfile(view).getName().equals(id)) throw new IllegalStateException();
            } else throw new IllegalStateException();
            Shop.configureAutofill(view,true);
            if (!(parent instanceof android.widget.FrameLayout)) view.setAlpha(0);
            view.setFocusable(false);
            view.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            int size=parent instanceof android.widget.FrameLayout?-1:1;
            parent.addView(view,size,size);
            identity="(() => { const n=("+asset("identity.js")+")(); return n?'ready.'+n:''; })()";
            script=asset("stats.js");
            rosterScript=asset("roster.js");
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
        if (onlyRoster) { loadRoster(); return; }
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
            if (member!=null) {
                if (!digest.equals(member) || !accounts.ready(id)) { fail(LOGIN); return; }
                complete();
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
                if (data.has("error")) { statsError=data.getString("error"); loadRoster(); return; }
                if (data.has("progress")) {
                    listener.progress(data.getString("progress"));
                    handler.postDelayed(this::poll,350);
                    return;
                }
                pending=new AccountStats(raw);
                loadRoster();
            } catch (JSONException | RuntimeException invalid) { fail("조회 결과가 불완전합니다. 다시 시도해 주세요."); }
        });
    }
    private void loadRoster() {
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(()->rosterFailed("timeout"),180000);
        listener.progress("계정 캐릭터 목록 확인 중");
        view.evaluateJavascript(rosterScript,answer->{
            if (view==null || !reading) return;
            if ("true".equals(answer)) pollRoster();
            else rosterFailed("incomplete");
        });
    }
    private void pollRoster() {
        view.evaluateJavascript("location.origin==='https://lostark.game.onstove.com' && window.__faRoster?.()",raw->{
            if (view==null || !reading) return;
            try {
                JSONObject result=new JSONObject(raw==null?"":raw);
                if (result.has("progress")) {
                    listener.progress(result.getString("progress"));
                    handler.postDelayed(this::pollRoster,300);
                    return;
                }
                if (result.has("error")) {
                    rosterFailed(result.getString("error"));
                    return;
                }
                roster=new Roster(raw);
                verify();
            } catch (JSONException | RuntimeException bad) { rosterFailed("incomplete"); }
        });
    }
    private void rosterFailed(String code) {
        if (view==null || !reading) return;
        String message=switch (code) {
            case "login" -> "로스트아크 로그인이 만료되었습니다. 로그인 관리에서 다시 연결하세요.";
            case "empty" -> "계정의 캐릭터 목록을 찾지 못했습니다. 로스트아크 로그인 상태를 확인하세요.";
            case "unavailable" -> "전투정보실에서 아직 상세 정보를 제공하지 않습니다.";
            case "timeout" -> "원정대 조회 시간이 초과되었습니다. 다시 시도하세요.";
            case "connection" -> "로스트아크 캐릭터 목록에 연결할 수 없습니다. 잠시 후 다시 시도하세요.";
            default -> "원정대 정보를 모두 확인할 수 없습니다. 잠시 후 다시 시도하세요.";
        };
        statsError=statsError.isEmpty()?message:statsError+"\n"+message;
        verify();
    }
    private void complete() {
        handler.removeCallbacksAndMessages(null);
        if (roster==null) { finishRead(); return; }
        var context=view.getContext().getApplicationContext();
        listener.progress("캐릭터 외형 저장 중");
        var worker=java.util.concurrent.Executors.newSingleThreadExecutor();
        photos=worker.submit(()->{
            for (JSONObject record:roster.records) {
                if (Thread.currentThread().isInterrupted()) return;
                Roster.portrait(context,record.optString("portrait"));
            }
            handler.post(this::finishRead);
        });
        worker.shutdown();
        handler.postDelayed(this::finishRead,30000);
    }
    private void finishRead() {
        if (closed) return;
        if (pending!=null && !accounts.saveStats(id,member,pending)) { fail(LOGIN); return; }
        if (roster!=null && !accounts.saveRoster(id,member,roster)) { fail(LOGIN); return; }
        close();
        listener.finish(pending,statsError);
    }
    private void fail(String message) {
        if (closed) return;
        close();
        listener.finish(null,message);
    }
    void close() {
        closed=true;
        if (photos!=null) photos.cancel(true);
        handler.removeCallbacksAndMessages(null);
        if (view==null) return;
        WebView old=view;
        view=null;
        if (old.getParent() instanceof ViewGroup parent) parent.removeView(old);
        old.stopLoading();
        old.destroy();
    }
}
