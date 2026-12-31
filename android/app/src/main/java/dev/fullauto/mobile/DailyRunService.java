package dev.fullauto.mobile;

import android.content.Intent;

public final class DailyRunService extends RunService {
    private DailyRun run;

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        if (intent==null || !DailySchedule.START.equals(intent.getAction())) {
            return super.onStartCommand(intent,flags,startId);
        }
        if (run!=null) return START_NOT_STICKY;
        DailySchedule schedule=new DailySchedule(this);
        if (!schedule.claim(intent.getLongExtra(DailySchedule.TICKET,0))) {
            finishRun();
            return START_NOT_STICKY;
        }
        if (MainActivity.usingAccount()) {
            schedule.result("다른 계정 작업이 진행 중이어서 건너뜀");
            finishRun();
            return START_NOT_STICKY;
        }
        SessionRefresh.interrupt();
        run=new DailyRun(this,schedule);
        run.start();
        return START_NOT_STICKY;
    }

    @Override String runTitle() { return "FullAuto100 예약 실행 중"; }
}
