package dev.fullauto.mobile;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.autofill.AutofillManager;
import android.webkit.*;
import android.widget.FrameLayout;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Shop {
    static final String HOME = "https://reward.onstove.com/ko";
    enum Mode { LOGIN, AUTOMATIC, BALANCE }
    record Batch(String kind, int slices, long deadline) {
        JSONObject options() {
            Map<String,Object> config=new HashMap<>();
            config.put("kind",kind);
            config.put("slices",slices);
            config.put("deadline",deadline);
            return new JSONObject(config);
        }
    }

    interface Listener {
        default void loginDetected() {}
        String authorize(String member);
        void balance(String member, long amount);
        void show(String stage, String summary);
        void result(String status, String details);
        default void result(String status,String details,List<String> omissions) {
            result(status,details);
        }
    }

    private final String id;
    private final Listener listener;
    private final FrameLayout frame;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<WebView> children = new ArrayList<>();
    private final Mode mode;
    private final boolean automatic, prize;
    private final Batch batch;
    private final WebView root;
    private CookieManager cookies;
    private final SessionCheck session=new SessionCheck();
    private boolean disposed, injected, ending, loginVerified;
    private int ack, generation, hiddenChecks;
    private int tapAck;
    private boolean tapAccepted;
    private final String probe, identity;
    private String verifiedMember, pendingStatus, pendingDetails;
    private List<String> pendingOmissions=List.of();
    private long lastBalance = -1;

    Shop(FrameLayout frame, String id, Mode mode, boolean prize, Listener listener) throws IOException {
        this(frame,id,mode,prize,listener,null);
    }

    Shop(FrameLayout frame, String id, Mode mode, boolean prize, Listener listener, Batch batch) throws IOException {
        this.id = id;
        this.frame = frame;
        this.listener = listener;
        this.mode = mode;
        this.automatic = mode == Mode.AUTOMATIC;
        this.prize = prize;
        this.batch = batch;
        identity = asset("identity.js");
        probe = "(" + asset("probe.js") + ")(" + identity + ",true)";
        root = create(true);
        frame.addView(root);
        if (mode != Mode.LOGIN) {
            // Prevent manual taps from racing a submitted action.
            View shield = new View(frame.getContext());
            shield.setClickable(true);
            frame.addView(shield);
            handler.postDelayed(() -> fail(automatic
                ? "로그인 상태와 미션 화면을 확인하지 못했습니다."
                : "플레이크 잔액을 확인하지 못했습니다. 로그인 상태를 확인하세요."),
                automatic ? 45000 : 30000);
        }
        if (mode != Mode.LOGIN) root.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
        if (batch != null) handler.postDelayed(() -> fail("오늘의 예약 마감 시각에 도달했습니다."),
            Math.max(0,batch.deadline()-System.currentTimeMillis()));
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
        if (pendingStatus != null) {
            finishBalanceRefresh(false);
            return;
        }
        ending = true;
        handler.post(() -> { if (!disposed) listener.result("error",message); });
    }

    static void configureAutofill(WebView view,boolean automatic) {
        view.setImportantForAutofill(automatic ? View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            : View.IMPORTANT_FOR_AUTOFILL_YES);
    }

    private void finishAutofill(boolean verified) {
        if (mode != Mode.LOGIN) return;
        AutofillManager autofill=frame.getContext().getSystemService(AutofillManager.class);
        if (autofill==null || !autofill.isEnabled()) return;
        if (verified) autofill.commit();
        else autofill.cancel();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView create(boolean main) {
        WebView view = new WebView(frame.getContext());
        try {
            CookieManager manager=ProfileCookies.attach(view,id);
            if (main) cookies=manager;
        } catch (RuntimeException failure) {
            view.destroy();
            throw failure;
        }
        configureAutofill(view,mode != Mode.LOGIN);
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
                if (request.isForMainFrame() && main && mode != Mode.LOGIN && !shop(url)) {
                    fail("플레이크샵을 벗어났습니다. 계정 로그인을 확인하세요.");
                    return true;
                }
                return !"https".equals(url.getScheme()) && !"about:blank".equals(url.toString());
            }
            @Override public void onPageStarted(WebView v,String url,Bitmap icon) {
                if (disposed || ending) return;
                if (main) generation++;
                if (mode == Mode.LOGIN) {
                    if (top() == v) listener.show(Uri.parse(url).getHost(),"");
                    return;
                }
                if (!main) return;
                if ((injected && pendingStatus == null) || !shop(Uri.parse(url))) {
                    fail("페이지가 바뀌어 중지했습니다. 로그인 상태를 확인하세요.");
                }
            }
            @Override public void onPageFinished(WebView v,String url) {
                if (mode==Mode.LOGIN && main && !disposed && !ending && shop(Uri.parse(url))) {
                    int page=generation;
                    v.evaluateJavascript(probe,value->{
                        if (!disposed && !ending && generation==page && top()==v && reading(value)!=null)
                            listener.loginDetected();
                    });
                }
                if (!disposed && !ending && main && mode != Mode.LOGIN
                    && (!injected || pendingStatus != null) && shop(Uri.parse(url))) {
                    int current = ++generation;
                    handler.postDelayed(() -> prepare(current),500);
                }
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest request,WebResourceError error) {
                if (mode != Mode.LOGIN && main && request.isForMainFrame()) fail("네트워크 오류로 페이지를 열지 못했습니다.");
            }
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail) {
                fail("WebView 연결이 끊겼습니다. 다시 열어 확인하세요.");
                return true;
            }
        });
        view.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onCreateWindow(WebView parent,boolean dialog,boolean gesture,Message msg) {
                if (disposed || ending || !main || mode == Mode.BALANCE || pendingStatus != null
                    || children.size() >= 6 || (!automatic && !gesture)) return false;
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
                if (mode==Mode.LOGIN) saveSession();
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
        int current = generation;
        root.evaluateJavascript(probe, value -> {
            if (disposed || ending || generation != current) return;
            Reading reading = reading(value);
            if (reading != null) {
                String denied = listener.authorize(reading.memberKey());
                if (!denied.isEmpty()) { listener.show(denied,""); return; }
                listener.balance(reading.memberKey(), reading.amount());
                ending = true;
                loginVerified=true;
                finishAutofill(true);
                listener.result("ready","");
            }
            else listener.show("샵에서 로그인 후 회원번호와 잔액을 확인할 수 있어야 합니다.","");
        });
    }
    private record Reading(String number, long amount) {
        String memberKey() { return MemberKey.digest(number); }
    }
    private static Reading reading(String value) {
        try {
            JSONObject data = new JSONObject(value);
            String number = data.getString("member");
            long amount = data.getLong("balance");
            return number.matches("[1-9][0-9]{0,19}") && amount >= 0 ? new Reading(number,amount) : null;
        } catch (org.json.JSONException | NullPointerException invalid) {
            return null;
        }
    }
    private boolean preparing(int current) {
        return !disposed && !ending && current == generation && (!injected || pendingStatus != null);
    }
    static final class SessionCheck {
        enum Decision { CONTINUE, RELOAD, SIGN_IN }
        private int unresolved, signedOut;
        private boolean reloaded;

        Decision observe(String value,boolean engineStarted) {
            boolean login="\"login\"".equals(value);
            signedOut=login ? signedOut+1 : 0;
            unresolved=login || "\"unknown\"".equals(value) ? unresolved+1 : 0;
            if (!engineStarted && !reloaded && unresolved>=10) {
                reloaded=true;
                signedOut=0;
                unresolved=0;
                return Decision.RELOAD;
            }
            return signedOut>=10 ? Decision.SIGN_IN : Decision.CONTINUE;
        }
    }
    private void prepare(int current) {
        if (!preparing(current)) return;
        root.evaluateJavascript(probe,value -> {
            if (!preparing(current)) return;
            SessionCheck.Decision decision=session.observe(value,injected);
            if (decision==SessionCheck.Decision.RELOAD) {
                generation++;
                listener.show("저장된 로그인 상태 다시 확인 중","");
                root.loadUrl(HOME);
                return;
            }
            if (decision==SessionCheck.Decision.SIGN_IN) {
                fail("STOVE 로그인이 필요합니다. 관리 → 로그인 관리에서 다시 연결하세요.");
                return;
            }
            hiddenChecks = "\"hidden\"".equals(value) ? hiddenChecks + 1 : 0;
            if (hiddenChecks >= 4) {
                fail("WebView 화면이 비활성화되었습니다.");
                return;
            }
            Reading reading = reading(value);
            if (reading != null) {
                String member = reading.memberKey();
                if (pendingStatus != null) {
                    boolean sameMember = verifiedMember.equals(member);
                    if (sameMember) listener.balance(member, reading.amount());
                    finishBalanceRefresh(sameMember);
                    return;
                }
                String denied = listener.authorize(member);
                if (!denied.isEmpty()) { fail(denied); return; }
                listener.balance(member, reading.amount());
                if (mode == Mode.BALANCE) {
                    ending = true;
                    handler.removeCallbacksAndMessages(null);
                    listener.result("ready","");
                } else {
                    verifiedMember = member;
                    lastBalance = reading.amount();
                    saveSession();
                    start(reading.number());
                }
            }
            else {
                String stage = mode == Mode.BALANCE || pendingStatus != null ? "플레이크 잔액 확인 중"
                    : "\"login\"".equals(value) ? "로그인 확인 중" : "미션 화면 대기 중";
                if ("\"unknown\"".equals(value)) stage = "STOVE 계정 확인 중";
                listener.show(stage,"");
                handler.postDelayed(() -> prepare(current),750);
            }
        });
    }
    private void refreshAfterRun(String status, String details,List<String> omissions) {
        pendingStatus = status;
        pendingDetails = details;
        pendingOmissions = omissions;
        generation++;
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> finishBalanceRefresh(false),12000);
        listener.show("최종 플레이크 확인 중","");
        root.loadUrl(HOME);
    }
    private void finishBalanceRefresh(boolean success) {
        if (disposed || ending || pendingStatus == null) return;
        ending = true;
        handler.removeCallbacksAndMessages(null);
        String details = pendingDetails;
        if (!success) details += (details.isEmpty() ? "" : "\n") + "최종 플레이크 잔액을 다시 확인하지 못했습니다.";
        listener.result(pendingStatus,details,pendingOmissions);
    }
    private void start(String number) {
        injected = true;
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> fail("계정 처리 제한 시간 20분을 넘겼습니다."),1200000);
        if (batch != null) handler.postDelayed(() -> fail("오늘의 예약 마감 시각에 도달했습니다."),
            Math.max(0,batch.deadline()-System.currentTimeMillis()));
        try {
            String code = "(() => { if (!(" + asset("mobile.js") + ")(" + prize + "," + identity + ","
                + JSONObject.quote(number) + "," + (batch == null ? "null" : batch.options()) + ")) return false;\n"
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
        int page=generation;
        root.evaluateJavascript("window.__stove100Background?.snapshot("+ack+","+tapAck+","+tapAccepted+")",json -> {
            if (disposed || ending) return;
            try {
                JSONObject data = new JSONObject(json);
                int ticket = data.getInt("request");
                if (ticket > ack) { closeChildren(); ack = ticket; }
                JSONObject tap = data.optJSONObject("tap");
                if (tap != null && tap.getInt("id") > tapAck) {
                    tapAck = tap.getInt("id");
                    long now = System.currentTimeMillis();
                    tapAccepted = page == generation && now >= tap.getLong("sampled")
                        && now - tap.getLong("sampled") < 750 && now < tap.getLong("expires")
                        && (batch == null || now < batch.deadline()) && root.getUrl() != null
                        && shop(Uri.parse(root.getUrl()))
                        && dispatchTap(root,(float)tap.getDouble("x"),(float)tap.getDouble("y"));
                }
                listener.show(data.getString("stage"),data.getString("summary"));
                long amount = data.optLong("balance",-1);
                if (amount >= 0 && amount != lastBalance) {
                    listener.balance(verifiedMember,amount);
                    lastBalance = amount;
                }
                String status = data.getString("status");
                if (!status.equals("running")) {
                    var items=data.optJSONArray("omissions");
                    Set<String> omissions=new LinkedHashSet<>();
                    if (items!=null) for (int i=0;i<items.length();i++) {
                        String name=items.optString(i,"").trim();
                        if (!name.isEmpty()) omissions.add(name);
                    }
                    refreshAfterRun(status,data.getString("details"),List.copyOf(omissions));
                } else handler.postDelayed(this::poll,200);
            } catch (Exception e) { fail("실행 상태를 읽지 못했습니다. 다시 실행하기 전에 결과를 확인하세요."); }
        });
    }

    static boolean dispatchTap(WebView view, float x, float y) {
        if (!view.isAttachedToWindow() || !view.isShown()
            || !(x >= 0 && x < view.getWidth() && y >= 0 && y < view.getHeight())) return false;
        long downAt = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(downAt,downAt,MotionEvent.ACTION_DOWN,x,y,0);
        try {
            down.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            if (!view.dispatchTouchEvent(down)) return false;
        } finally {
            down.recycle();
        }
        MotionEvent up = MotionEvent.obtain(downAt,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,x,y,0);
        try {
            up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            return view.dispatchTouchEvent(up);
        } finally {
            up.recycle();
        }
    }
    void saveSession() {
        if (!disposed) ProfileCookies.flush(cookies);
    }
    void dispose() {
        if (disposed) return;
        saveSession();
        disposed = true;
        if (!loginVerified) finishAutofill(false);
        handler.removeCallbacksAndMessages(null);
        closeChildren();
        frame.removeAllViews();
        root.destroy();
    }
}
