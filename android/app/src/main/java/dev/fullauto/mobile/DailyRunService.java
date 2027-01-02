package dev.fullauto.mobile;

import android.content.Intent;
import java.util.List;

public final class DailyRunService extends RunService {
    private DailyRun run;

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        if (intent==null || !DailySchedule.START.equals(intent.getAction())) {
            return super.onStartCommand(intent,flags,startId);
        }
        if (run!=null) return START_NOT_STICKY;
        DailySchedule schedule=new DailySchedule(this);
        List<DailySchedule.Work> work=schedule.claim(intent.getLongExtra(DailySchedule.TICKET,0));
        if (work.isEmpty()) {
            finishRun();
            return START_NOT_STICKY;
        }
        if (MainActivity.usingAccount()) {
            schedule.defer("다른 계정 작업이 진행 중이어서 예약을 미룸");
            finishRun();
            return START_NOT_STICKY;
        }
        SessionRefresh.interrupt();
        run=new DailyRun(this,schedule,work);
        run.start();
        return START_NOT_STICKY;
    }

    @Override String runTitle() { return "FullAuto100 예약 실행 중"; }
}
