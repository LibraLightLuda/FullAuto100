package dev.fullauto.mobile;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.concurrent.ThreadLocalRandom;

/** One read-only shop visit per connected profile, with user actions taking priority. */
public final class SessionRefresh extends JobService {
    private static final int JOB_ID=1801;
    private static WeakReference<SessionRefresh> running=new WeakReference<>(null);
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> remaining=new ArrayDeque<>();
    private final RunDisplay display=new RunDisplay();
    private JobParameters parameters;
    private Accounts accounts;
    private FrameLayout panel;
    private Shop shop;

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("session-maintenance",MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return settings(context).getBoolean("enabled",true);
    }

    static void configure(Context context,boolean enabled) {
        settings(context).edit().putBoolean("enabled",enabled).apply();
        ensure(context);
    }

    static void ensure(Context context) {
        JobScheduler scheduler=context.getSystemService(JobScheduler.class);
        if (!enabled(context) || context.getSharedPreferences("profiles",MODE_PRIVATE)
            .getString("order","").isEmpty()) {
            interrupt();
            scheduler.cancel(JOB_ID);
            return;
        }
        if (running.get()==null && scheduler.getPendingJob(JOB_ID)==null) scheduleNext(context);
    }

    private static void scheduleNext(Context context) {
        long delay=ThreadLocalRandom.current().nextLong(90*60_000L,210*60_000L);
        JobInfo job=new JobInfo.Builder(JOB_ID,new ComponentName(context,SessionRefresh.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(delay)
            .setPersisted(true)
            .build();
        try {
            context.getSystemService(JobScheduler.class).schedule(job);
        } catch (IllegalStateException unavailable) {
            // The app will attempt to schedule again on its next launch.
        }
    }

    static void interrupt() {
        SessionRefresh current=running.get();
        if (current!=null) current.finish();
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (!enabled(this)) return false;
        parameters=params;
        running=new WeakReference<>(this);
        handler.post(this::begin);
        return true;
    }

    private void begin() {
        if (parameters==null) return;
        if (MainActivity.usingAccount() || DailyRun.active()) { finish(); return; }
        accounts=new Accounts(getSharedPreferences("profiles",MODE_PRIVATE),false);
        remaining.addAll(accounts.connected());
        if (remaining.isEmpty()) { finish(); return; }
        try {
            panel=display.open(this,this::finish);
            next();
        } catch (RuntimeException unavailable) { finish(); }
    }

    private void next() {
        if (parameters==null) return;
        if (shop!=null) { shop.dispose(); shop=null; }
        if (remaining.isEmpty() || MainActivity.usingAccount() || DailyRun.active()) {
            finish();
            return;
        }
        String id=remaining.removeFirst();
        Shop.Listener listener=new Shop.Listener() {
            public String authorize(String member) {
                return accounts.ready(id) && accounts.matches(id,member) ? "" : "연결된 계정 확인 필요";
            }
            public void balance(String member,long amount) {
                accounts.saveFlakeBalance(id,member,amount,System.currentTimeMillis());
            }
            public void show(String stage,String summary) {}
            public void result(String status,String details) {
                handler.post(SessionRefresh.this::next);
            }
        };
        try {
            shop=new Shop(panel,id,Shop.Mode.BALANCE,false,listener);
        } catch (IOException | RuntimeException unavailable) {
            panel.removeAllViews();
            handler.post(this::next);
        }
    }

    private void finish() {
        if (parameters==null) return;
        JobParameters finished=parameters;
        release();
        jobFinished(finished,false);
        if (enabled(this) && !getSharedPreferences("profiles",MODE_PRIVATE).getString("order","").isEmpty()) {
            scheduleNext(this);
        }
    }

    private void release() {
        parameters=null;
        handler.removeCallbacksAndMessages(null);
        if (running.get()==this) running.clear();
        if (shop!=null) { shop.dispose(); shop=null; }
        remaining.clear();
        display.close();
        panel=null;
    }

    @Override public boolean onStopJob(JobParameters params) {
        release();
        return enabled(this);
    }

    @Override public void onDestroy() {
        release();
        super.onDestroy();
    }
}
