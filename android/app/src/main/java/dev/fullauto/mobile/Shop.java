package dev.fullauto.mobile;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.autofill.AutofillManager;
import android.webkit.*;
import android.widget.FrameLayout;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Shop {
    static final String HOME = "https://reward.onstove.com/ko";
    interface Listener {
        String authorize(String member);
        void show(String stage, String summary);
        void result(String status, String details);
    }

    private final String id;
    private final Listener listener;
    private final FrameLayout frame;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<WebView> children = new ArrayList<>();
    private final boolean automatic, prize;
    private final WebView root;
    private boolean disposed, injected, ending, loginVerified;
    private int ack, generation, hiddenChecks, loginChecks;
    private final String probe, identity;

    Shop(FrameLayout frame, String id, boolean automatic, boolean prize, Listener listener) throws IOException {

        this.id = id;
        this.frame = frame;
        this.listener = listener;
        this.automatic = automatic;
        this.prize = prize;
        identity = asset("identity.js");
        probe = "(" + asset("probe.js") + ")(" + identity + ")";
        root = create(true);
        frame.addView(root);
        if (automatic) {
            // Prevent manual taps from racing a submitted action.
            View shield = new View(frame.getContext());
            shield.setClickable(true);
            frame.addView(shield);
            handler.postDelayed(() -> fail("로그인 상태와 미션 화면을 확인하지 못했습니다."), 45000);
        }
        root.loadUrl(HOME);
    }

    private String asset(String name) throws IOException {
        try (InputStream input = frame.getContext().getAssets().open(name);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int n; (n = input.read(buffer)) != -1;) output.write(buffer,0,n);
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }
    private static boolean shop(Uri uri) {
        return "https".equals(uri.getScheme()) && "reward.onstove.com".equals(uri.getHost())
            && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443)
            && ("/ko".equals(uri.getPath()) || "/ko/".equals(uri.getPath()) || "/ko/event".equals(uri.getPath()));
    }
    private void fail(String message) {
        if (disposed || ending) return;
        ending = true;
        handler.post(() -> { if (!disposed) listener.result("error",message); });
    }

    static void configureAutofill(WebView view,boolean automatic) {
        view.setImportantForAutofill(automatic ? View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            : View.IMPORTANT_FOR_AUTOFILL_YES);
    }

    private void finishAutofill(boolean verified) {
        if (automatic) return;
        AutofillManager autofill=frame.getContext().getSystemService(AutofillManager.class);
        if (autofill==null || !autofill.isEnabled()) return;
        if (verified) autofill.commit();
        else autofill.cancel();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView create(boolean main) {
        WebView view;
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            view = new WebView(frame.getContext());
            WebViewCompat.setProfile(view,id);
            var profile = WebViewCompat.getProfile(view);
            if (!id.equals(profile.getName())) {
                view.destroy();
                throw new IllegalStateException("계정 프로필 불일치");
            }
            profile.getCookieManager().setAcceptThirdPartyCookies(view,true);
        } else {
            throw new IllegalStateException("WebView 계정 분리를 지원하지 않습니다.");
        }
        configureAutofill(view,automatic);
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportMultipleWindows(main);
        settings.setJavaScriptCanOpenWindowsAutomatically(automatic && main);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                if (disposed || ending) return true;
                Uri url = request.getUrl();
                if (request.isForMainFrame() && main && automatic && !shop(url)) {
                    fail("플레이크샵을 벗어났습니다. 계정 로그인을 확인하세요.");
                    return true;
                }
                return !"https".equals(url.getScheme()) && !"about:blank".equals(url.toString());
            }
            @Override public void onPageStarted(WebView v,String url,Bitmap icon) {
                if (disposed || ending) return;
                if (!automatic) {
                    if (top() == v) listener.show(Uri.parse(url).getHost(),"");
                    return;
                }
                if (!main) return;
                generation++;
                if (injected || !shop(Uri.parse(url))) fail("페이지가 바뀌어 중지했습니다. 로그인 상태를 확인하세요.");
            }
            @Override public void onPageFinished(WebView v,String url) {
                if (!disposed && !ending && main && automatic && !injected && shop(Uri.parse(url))) {
                    int current = ++generation;
                    handler.postDelayed(() -> prepare(current),500);
                }
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest request,WebResourceError error) {
                if (automatic && main && request.isForMainFrame()) fail("네트워크 오류로 페이지를 열지 못했습니다.");
            }
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail) {
                fail("WebView 연결이 끊겼습니다. 다시 열어 확인하세요.");
                return true;
            }
        });
        view.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onCreateWindow(WebView parent,boolean dialog,boolean gesture,Message msg) {
                if (disposed || ending || !main || children.size() >= 6 || (!automatic && !gesture)) return false;
                try {
                    WebView child = create(false);
                    children.add(child);
                    frame.addView(child,automatic ? 0 : -1);
                    ((WebView.WebViewTransport)msg.obj).setWebView(child);
                    msg.sendToTarget();
                    return true;
                } catch (RuntimeException e) {
                    fail("같은 계정으로 새 창을 열지 못했습니다.");
                    return false;
                }
            }
            @Override public void onCloseWindow(WebView child) {
                handler.post(() -> remove(child));
            }
            @Override public boolean onJsConfirm(WebView v,String url,String message,JsResult result) {
                if (!automatic) return false;
                result.cancel();
                fail("별도 확인이 필요한 창이 열렸습니다.");
                return true;
            }
            @Override public boolean onJsAlert(WebView v,String url,String message,JsResult result) {
                if (!automatic) return false;
                result.confirm();
                fail("사이트 알림을 확인하세요.");
                return true;
            }
        });
        return view;
    }

    private WebView top() { return children.isEmpty() ? root : children.get(children.size()-1); }
    private void remove(WebView child) {
        if (children.remove(child)) {
            frame.removeView(child);
            child.destroy();
            if (!automatic && !disposed && top().getUrl()!=null) listener.show(Uri.parse(top().getUrl()).getHost(),"");
        }
    }
    private void closeChildren() { while (!children.isEmpty()) remove(top()); }
    void home() { closeChildren(); root.loadUrl(HOME); }
    boolean back() {
        if (top().canGoBack()) top().goBack();
        else if (!children.isEmpty()) remove(top());
        else return false;
        return true;
    }
    void verify() {
        if (!children.isEmpty()) { listener.show("로그인 창을 닫고 샵으로 돌아오세요",""); return; }
        root.evaluateJavascript(probe, value -> {
            if (disposed || ending) return;
            String number = MemberKey.fromProbe(value);
            if (!number.isEmpty()) {
                String denied = listener.authorize(MemberKey.digest(number));
                if (!denied.isEmpty()) { listener.show(denied,""); return; }
                ending = true;
                if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                    WebViewCompat.getProfile(root).getCookieManager().flush();
                }
                loginVerified=true;
                finishAutofill(true);
                listener.result("ready","");
            }
            else listener.show("샵에서 로그인 후 회원번호와 잔액을 확인할 수 있어야 합니다.","");
        });
    }
    private void prepare(int current) {
        if (disposed || ending || injected || current != generation) return;
        root.evaluateJavascript(probe,value -> {
            if (disposed || ending || injected || current != generation) return;
            loginChecks = "\"login\"".equals(value) ? loginChecks + 1 : 0;
            if (loginChecks >= 10) {
                fail("로그인이 필요합니다. 로그인 관리에서 다시 연결하세요.");
                return;
            }
            hiddenChecks = "\"hidden\"".equals(value) ? hiddenChecks + 1 : 0;
            if (hiddenChecks >= 4) {
                ending = true;
                listener.result("hidden","WebView 화면이 비활성화되었습니다.");
                return;
            }
            String number = MemberKey.fromProbe(value);
            if (!number.isEmpty()) {
                String denied = listener.authorize(MemberKey.digest(number));
                if (!denied.isEmpty()) { fail(denied); return; }
                start(number);
            }
            else {
                String stage = loginChecks > 0 ? "로그인 확인 중" : "미션 화면 대기 중";
                if ("\"unknown\"".equals(value)) stage = "STOVE 계정 확인 중";
                listener.show(stage,"");
                handler.postDelayed(() -> prepare(current),750);
            }
        });
    }
    private void start(String number) {
        injected = true;
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> fail("계정 처리 제한 시간 20분을 넘겼습니다."),1200000);
        try {
            String code = "(() => { if (!(" + asset("mobile.js") + ")(" + prize + "," + identity + ","
                + JSONObject.quote(number) + ")) return false;\n"
                + asset("stove-100.js") + "\nreturn !!window.stove100; })()";
            root.evaluateJavascript(code,value -> {
                if (disposed || ending) return;
                if ("true".equals(value)) poll();
                else fail("자동 처리 엔진을 시작하지 못했습니다.");
            });
        } catch (IOException e) { fail("내장 엔진을 읽을 수 없습니다."); }
    }
    private void poll() {
        if (disposed || ending) return;
        root.evaluateJavascript("window.__stove100Background?.snapshot("+ack+")",json -> {
            if (disposed || ending) return;
            try {
                JSONObject data = new JSONObject(json);
                int ticket = data.getInt("request");
                if (ticket > ack) { closeChildren(); ack = ticket; }
                listener.show(data.getString("stage"),data.getString("summary"));
                String status = data.getString("status");
                if (!status.equals("running")) {
                    ending = true;
                    listener.result(status,data.getString("details"));
                } else handler.postDelayed(this::poll,200);
            } catch (Exception e) { fail("실행 상태를 읽지 못했습니다. 다시 실행하기 전에 결과를 확인하세요."); }
        });
    }
    void dispose() {
        if (disposed) return;
        disposed = true;
        if (!loginVerified) finishAutofill(false);
        handler.removeCallbacksAndMessages(null);
        closeChildren();
        frame.removeAllViews();
        root.destroy();
    }
}
