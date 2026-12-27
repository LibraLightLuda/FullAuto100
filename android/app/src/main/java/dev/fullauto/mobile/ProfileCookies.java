package dev.fullauto.mobile;

import android.webkit.CookieManager;
import android.webkit.WebView;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** Keep each profile's WebView-managed cookies in its own store. */
final class ProfileCookies {
    private static final Executor WRITER=Executors.newSingleThreadExecutor();

    static CookieManager attach(WebView view,String id) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            WebViewCompat.setProfile(view,id);
            var profile=WebViewCompat.getProfile(view);
            if (!id.equals(profile.getName())) throw new IllegalStateException("계정 프로필 불일치");
            CookieManager cookies=profile.getCookieManager();
            cookies.setAcceptThirdPartyCookies(view,true);
            return cookies;
        }
        throw new IllegalStateException("WebView 계정 분리를 지원하지 않습니다.");
    }

    static void flush(CookieManager cookies) {
        if (cookies==null) return;
        WRITER.execute(()->{
            try { cookies.flush(); }
            catch (IllegalStateException closed) {
                // Profile deletion may finish before this queued write runs.
            }
        });
    }
}
