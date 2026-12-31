package dev.fullauto.mobile;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;
import androidx.webkit.WebViewFeature;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.*;

final class DailyRun {
    private static WeakReference<DailyRun> active=new WeakReference<>(null);
    private final DailyRunService service;
    private final DailySchedule schedule;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final RunDisplay display=new RunDisplay();
    private final Map<String,Job> jobs=new LinkedHashMap<>();
    private Accounts accounts;
    private RunQueue queue;
    private FrameLayout host;
    private int completed;
    private int needsReview;
    private boolean ended;

    private static final class Job {
        final FrameLayout panel;
        Shop shop;
        String summary="";
        Job(FrameLayout panel) { this.panel=panel; }
    }

    DailyRun(DailyRunService service,DailySchedule schedule) {
        this.service=service;
        this.schedule=schedule;
    }

    static RunQueue scheduledQueue(Accounts accounts) {
        List<String> ids=accounts.connected();
        if (ids.isEmpty()) return null;
        return new RunQueue(ids,accounts.prizeAccounts(ids),RunQueue.PARALLEL_LIMIT);
    }

    static boolean active() { return active.get()!=null; }
    static void cancelActive() {
        DailyRun current=active.get();
        if (current!=null) current.stop();
    }

    void start() {
        active=new WeakReference<>(this);
        try {
            if (!service.attach(this::stop) || !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                finish("WebView 실행 환경을 확인할 수 없음");
                return;
            }
            accounts=new Accounts(service.getSharedPreferences("profiles",Context.MODE_PRIVATE));
            queue=scheduledQueue(accounts);
            if (queue==null) {
                finish("연결된 계정 없음");
                return;
            }
            service.account("예약 실행 준비 중");
            host=display.open(service,this::stop);
            schedule.result(queue.ids().size()+"개 계정 실행 중");
            MainActivity.dailyChanged();
            next();
        } catch (RuntimeException unavailable) {
            finish("잠금 실행을 준비할 수 없음");
        }
    }

    private void next() {
        if (ended) return;
        if (queue.active().isEmpty()) {
            finish("완료 "+completed+"개 · 확인 필요 "+needsReview+"개");
            return;
        }
        try {
            service.account("종료 "+queue.completed()+" / "+queue.ids().size()+"개");
            for (String id:queue.active()) if (!jobs.containsKey(id)) open(id);
        } catch (RuntimeException unavailable) {
            finish("예약 실행 환경이 종료됨");
        }
    }

    private void open(String id) {
        FrameLayout panel=new FrameLayout(host.getContext());
        host.addView(panel,new FrameLayout.LayoutParams(-1,-1));
        Job job=new Job(panel);
        jobs.put(id,job);
        accounts.start(id);
        Shop.Listener listener=new Shop.Listener() {
            private boolean current() { return !ended && jobs.get(id)==job; }
            public String authorize(String member) {
                if (!current()) return "실행이 종료되었습니다.";
                String reason=accounts.bind(id,member,false);
                if (!reason.isEmpty()) { accounts.ready(id,false); return reason; }
                return queue.claim(id,member) ? "" : "이번 실행에서 이미 처리한 STOVE 계정입니다.";
            }
            public void balance(String member,long amount) {
                if (current()) accounts.saveFlakeBalance(id,member,amount,System.currentTimeMillis());
            }
            public void show(String stage,String summary) {
                if (current() && !summary.isEmpty()) job.summary=summary;
            }
            public void result(String status,String details) {
                result(status,details,List.of());
            }
            public void result(String status,String details,List<String> omissions) {
                if (!current() || !queue.advance(id)) return;
                boolean success=status.equals("complete");
                if (success) completed++;
                else needsReview++;
                String title=success ? "예약 완료" : status.equals("partial") ? "예약 일부 미완료" : "예약 확인 필요";
                close(id,title,details,omissions);
                handler.post(DailyRun.this::next);
            }
        };
        try {
            job.shop=new Shop(panel,id,Shop.Mode.AUTOMATIC,queue.prize(id),listener);
        } catch (IOException | RuntimeException invalid) {
            listener.result("error","이 계정의 웹 프로필을 열지 못했습니다.");
        }
    }

    private void close(String id,String title,String details,List<String> omissions) {
        Job job=jobs.remove(id);
        Accounts.FlakeBalance balance=accounts.flakeBalance(id);
        String line=balance==null ? "" : String.format(Locale.KOREA,"마지막 확인 플레이크 %,d\n",balance.amount());
        accounts.record(id,title,job.summary+"\n"+line+details,omissions);
        if (job.shop!=null) job.shop.dispose();
        host.removeView(job.panel);
    }

    private void stop() { finish("예약 실행 중지 · 처리 종료 "+(completed+needsReview)+"개"); }

    private void finish(String message) {
        if (ended) return;
        ended=true;
        handler.removeCallbacksAndMessages(null);
        if (queue!=null) queue.stop();
        for (String id:new ArrayList<>(jobs.keySet())) close(id,"예약 중지","이미 보낸 요청은 반영될 수 있습니다.",List.of());
        display.close();
        schedule.result(message);
        if (active.get()==this) active.clear();
        service.finishRun();
        MainActivity.dailyChanged();
    }
}
