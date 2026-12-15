package dev.fullauto.mobile;

import android.content.*;
import android.os.*;
import android.view.ViewGroup;
import java.util.function.Consumer;

// Own the foreground service and private display for exactly one refresh.
final class StatsSession implements ServiceConnection {
    private final MainActivity activity;
    private final ViewGroup fallback;
    private final Runnable cancel;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Consumer<ViewGroup> ready;
    private RunDisplay display;
    private RunService service;
    private boolean bound,requested;

    StatsSession(MainActivity activity,ViewGroup root,Runnable cancel) {
        this.activity=activity;
        fallback=root;
        this.cancel=cancel;
    }
    void start(Consumer<ViewGroup> onReady) {
        ready=onReady;
        Intent intent=new Intent(activity,RunService.class);
        try {
            activity.startForegroundService(intent);
            requested=true;
            bound=activity.bindService(intent,this,Context.BIND_AUTO_CREATE);
            if (bound) handler.postDelayed(this::fallback,5000);
            else fallback();
        } catch (RuntimeException unsupported) { fallback(); }
    }
    @Override public void onServiceConnected(ComponentName name,IBinder binder) {
        if (ready==null) return;
        service=((RunService.Connection)binder).service();
        if (!service.attach(cancel)) { cancel.run(); return; }
        ViewGroup panel;
        try {
            service.loading();
            display=new RunDisplay();
            panel=display.open(activity,cancel);
        } catch (RuntimeException unsupported) { fallback(); return; }
        launch(panel);
    }
    @Override public void onServiceDisconnected(ComponentName name) { if (bound) cancel.run(); }
    private void launch(ViewGroup panel) {
        handler.removeCallbacksAndMessages(null);
        Consumer<ViewGroup> callback=ready;
        ready=null;
        if (callback!=null) callback.accept(panel);
    }
    private void fallback() {
        if (ready==null) return;
        fallback.setKeepScreenOn(true);
        activity.toast("잠금 실행을 준비하지 못해 화면을 켠 상태로 조회합니다.");
        launch(fallback);
    }
    void close() {
        ready=null;
        handler.removeCallbacksAndMessages(null);
        fallback.setKeepScreenOn(false);
        if (display!=null) { display.close(); display=null; }
        if (service!=null) { service.finishRun(); service=null; }
        if (bound) { bound=false; activity.unbindService(this); }
        if (requested) { requested=false; activity.stopService(new Intent(activity,RunService.class)); }
    }
}
