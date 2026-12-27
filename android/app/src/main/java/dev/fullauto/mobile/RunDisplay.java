package dev.fullauto.mobile;

import android.app.Presentation;
import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;

/** Private app content only. The WebView stays attached to one window for the entire run. */
final class RunDisplay implements AutoCloseable {
    private ImageReader sink;
    private VirtualDisplay display;
    private Presentation window;
    private FrameLayout panel;

    FrameLayout open(Context owner, Runnable lost) {
        int dpi = Math.min(320,owner.getResources().getDisplayMetrics().densityDpi);
        int width = 400 * dpi / 160;
        int height = 720 * dpi / 160;
        sink = ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,2);
        sink.setOnImageAvailableListener(reader -> {
            if (reader != sink) return;
            Image frame = reader.acquireLatestImage();
            if (frame != null) frame.close();
        },new Handler(Looper.getMainLooper()));
        int flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                  | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION;
        display = owner.getSystemService(DisplayManager.class).createVirtualDisplay(
            "FullAuto100",width,height,dpi,sink.getSurface(),flags);
        if (display == null) throw new IllegalStateException("가상 화면을 만들 수 없습니다.");
        window = new Presentation(owner,display.getDisplay());
        window.setCancelable(false);
        panel = new FrameLayout(window.getContext());
        window.setContentView(panel);
        window.setOnDismissListener(dialog -> { if (window != null) lost.run(); });
        window.show();
        return panel;
    }

    @Override public void close() {
        if (window != null) {
            Presentation old = window;
            window = null;
            old.dismiss();
        }
        if (display != null) { display.release(); display = null; }
        if (sink != null) { sink.close(); sink = null; }
        panel = null;
    }
}
