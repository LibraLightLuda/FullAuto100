package dev.fullauto.mobile;

import android.app.*;
import android.content.Intent;
import android.os.*;

public class RunService extends Service {
    private static final String CHANNEL = "active-run";
    private static final String STOP = "dev.fullauto.mobile.STOP";
    private static final int NOTIFICATION = 101;
    private PowerManager.WakeLock lock;
    private Runnable cancel;
    private boolean available;
    private boolean cancelled;
    private boolean loadingStats;

    final class Connection extends Binder {
        RunService service() { return RunService.this; }
    }

    @Override public IBinder onBind(Intent intent) { return new Connection(); }

    @Override public void onCreate() {
        super.onCreate();
        try {
            getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL,"병렬 실행",NotificationManager.IMPORTANCE_LOW));
            startForeground(NOTIFICATION,notification("계정 확인 중"));
            lock = getSystemService(PowerManager.class).newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,"FullAuto100:sequence");
            lock.setReferenceCounted(false);
            available = true;
        } catch (RuntimeException unsupported) {
            stopSelf();
        }
    }

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            cancelled = true;
            if (cancel != null) cancel.run();
            stopSelf();
        } else if (!available) stopSelf();
        return START_NOT_STICKY;
    }

    private Notification notification(String progress) {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),flags);
        Intent stop = new Intent(this,getClass()).setAction(STOP);
        Notification.Builder builder=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(loadingStats?"FullAuto100 계정 정보 조회 중":runTitle())
            .setContentText(progress)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .addAction(new Notification.Action.Builder(null,"전체 중지",
                PendingIntent.getService(this,1,stop,flags)).build());
        if (progress.contains("\n")) builder.setStyle(new Notification.BigTextStyle().bigText(progress));
        return builder.build();
    }

    String runTitle() { return "FullAuto100 병렬 실행 중"; }
    boolean cancelRequested() { return cancelled; }

    boolean attach(Runnable onStop) {
        if (!available || cancelled) return false;
        cancel = onStop;
        return true;
    }

    void loading() {
        loadingStats=true;
        lock.acquire(12*60_000L);
        startForeground(NOTIFICATION,notification("플레이 기록 · 결제 · 원정대"));
    }

    void account(String progress) {
        // Watchdogs limit each account to 45 seconds of setup and 20 minutes of work.
        lock.acquire(22 * 60_000L);
        startForeground(NOTIFICATION,notification(progress));
    }

    void progress(String text) {
        NotificationManager notifications=getSystemService(NotificationManager.class);
        if (available && notifications.areNotificationsEnabled()) notifications.notify(NOTIFICATION,notification(text));
    }

    void finishRun() {
        cancel = null;
        available = false;
        if (lock != null && lock.isHeld()) lock.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        Runnable interrupted = cancel;
        finishRun();
        if (interrupted != null) interrupted.run();
        super.onDestroy();
    }
}
