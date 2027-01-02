package dev.fullauto.mobile;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;
import androidx.webkit.WebViewFeature;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.stream.Collectors;

final class DailyRun {
    private static WeakReference<DailyRun> active=new WeakReference<>(null);
    private final DailyRunService service;
    private final DailySchedule schedule;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final RunDisplay display=new RunDisplay();
    private final Map<String,Job> jobs=new LinkedHashMap<>();
    private final Map<String,DailySchedule.Work> work=new LinkedHashMap<>();
    private Accounts accounts;
    private RunQueue queue;
    private FrameLayout host;
    private int completed;
    private int needsReview;
    private boolean ended;
    private String progress="예약 계정 확인 중";

    private static final class Job {
        final FrameLayout panel;
        final String title;
        Shop shop;
        String stage="로그인 상태 확인";
        String summary="";
        Job(FrameLayout panel,String title) {
            this.panel=panel;
            this.title=title;
        }
    }

    DailyRun(DailyRunService service,DailySchedule schedule) {
        this(service,schedule,Collections.emptyList());
    }

    DailyRun(DailyRunService service,DailySchedule schedule,List<DailySchedule.Work> due) {
        this.service=service;
        this.schedule=schedule;
        for (DailySchedule.Work item:due) work.put(item.id(),item);
    }

    static RunQueue scheduledQueue(Accounts accounts) {
        return scheduledQueue(accounts,accounts.connected());
    }

    private static RunQueue scheduledQueue(Accounts accounts,List<String> ids) {
        if (ids.isEmpty()) return null;
        return new RunQueue(ids,accounts.prizeAccounts(ids),RunQueue.PARALLEL_LIMIT);
    }

    static boolean active() { return active.get()!=null; }
    static String progress() {
        DailyRun current=active.get();
        return current == null ? "" : current.progress;
    }
    static void cancelActive() {
        DailyRun current=active.get();
        if (current!=null) current.stop();
    }

    static void clockChanged() {
        DailyRun current=active.get();
        if (current!=null) current.unavailable("기기의 시각 설정이 변경됨");
    }

    void start() {
        active=new WeakReference<>(this);
        try {
            if (!service.attach(() -> {
                if (service.cancelRequested()) stop();
                else unavailable("예약 서비스가 종료됨");
            }) || !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                unavailable("WebView 실행 환경을 확인할 수 없음");
                return;
            }
            accounts=new Accounts(service.getSharedPreferences("profiles",Context.MODE_PRIVATE));
            queue=scheduledQueue(accounts,accounts.connected().stream().filter(work::containsKey).collect(Collectors.toList()));
            if (queue==null) {
                finish("연결된 계정 없음");
                return;
            }
            service.account("예약 실행 준비 중");
            host=display.open(service,()->unavailable("예약 화면 연결이 끊김"));
            schedule.result(queue.ids().size()+"개 계정 실행 중");
            MainActivity.dailyChanged();
            next();
        } catch (RuntimeException unavailable) {
            unavailable("잠금 실행을 준비할 수 없음");
        }
    }

    private void next() {
        if (ended) return;
        if (queue.active().isEmpty()) {
            finish("회차 완료 "+completed+"건 · 확인 필요 "+needsReview+"건");
            return;
        }
        try {
            service.account("종료 "+queue.completed()+" / "+queue.ids().size()+"개");
            for (String id:queue.active()) if (!jobs.containsKey(id)) open(id);
            publishProgress();
        } catch (RuntimeException unavailable) {
            unavailable("예약 실행 환경이 종료됨");
        }
    }

    private void open(String id) {
        DailySchedule.Work item=work.get(id);
        FrameLayout panel=new FrameLayout(host.getContext());
        host.addView(panel,new FrameLayout.LayoutParams(-1,-1));
        Job job=new Job(panel,accounts.name(id)+" · "+item.visit());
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
                if (!current()) return;
                if (!stage.isEmpty()) job.stage=stage;
                if (!summary.isEmpty()) job.summary=summary;
                publishProgress();
            }
            public void result(String status,String details) {
                result(status,details,List.of());
            }
            public void result(String status,String details,List<String> omissions) {
                if (!current() || !queue.advance(id)) return;
                boolean success=status.equals("complete");
                if (success) completed++;
                else needsReview++;
                boolean retry=schedule.completed(item,success);
                String title="예약 "+item.visit()+(success ? " 완료" : retry ? " · 다시 예약됨" : " · 확인 필요");
                close(id,title,details,omissions);
                handler.post(DailyRun.this::next);
            }
        };
        try {
            job.shop=new Shop(panel,id,Shop.Mode.AUTOMATIC,item.prize() && queue.prize(id),listener,item.batch());
        } catch (IOException | RuntimeException invalid) {
            listener.result("error","이 계정의 웹 프로필을 열지 못했습니다.");
        }
    }

    private void publishProgress() {
        StringJoiner rows=new StringJoiner("\n\n");
        for (Job job:jobs.values()) {
            rows.add(job.title+"\n"+job.stage+(job.summary.isEmpty() ? "" : "\n"+job.summary));
        }
        String text=jobs.isEmpty() ? "회차 결과 정리 중" : rows.toString();
        if (text.equals(progress)) return;
        progress=text;
        MainActivity.dailyProgressChanged(text);
        service.progress(text);
    }

    private void close(String id,String title,String details,List<String> omissions) {
        Job job=jobs.remove(id);
        Accounts.FlakeBalance balance=accounts.flakeBalance(id);
        String line=balance==null ? "" : String.format(Locale.KOREA,"마지막 확인 플레이크 %,d\n",balance.amount());
        accounts.record(id,title,job.stage+"\n"+job.summary+"\n"+line+details,omissions);
        if (job.shop!=null) job.shop.dispose();
        host.removeView(job.panel);
    }

    private void stop() {
        schedule.stopToday();
        finish("오늘 예약 실행 중지 · 처리 종료 "+(completed+needsReview)+"개");
    }

    private void unavailable(String message) {
        finish(message+" · 예약을 미룸",true);
    }

    private void finish(String message) {
        finish(message,false);
    }

    private void finish(String message,boolean defer) {
        if (ended) return;
        ended=true;
        handler.removeCallbacksAndMessages(null);
        if (queue!=null) queue.stop();
        for (String id:new ArrayList<>(jobs.keySet())) close(id,"예약 중지","이미 보낸 요청은 반영될 수 있습니다.",List.of());
        display.close();
        if (defer) schedule.defer(message);
        else {
            schedule.result(message);
            schedule.release();
        }
        if (active.get()==this) active.clear();
        service.finishRun();
        MainActivity.dailyChanged();
    }
}
