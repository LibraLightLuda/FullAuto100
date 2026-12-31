package dev.fullauto.mobile;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class DailyAlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        DailySchedule schedule = new DailySchedule(context);
        switch (String.valueOf(intent.getAction())) {
            case DailySchedule.ALARM -> {
                long ticket = schedule.consume();
                if (ticket == 0) return;
                if (MainActivity.usingAccount() || DailyRun.active()) {
                    schedule.result("다른 계정 작업이 진행 중이어서 건너뜀");
                    return;
                }
                try {
                    context.startForegroundService(new Intent(context,DailyRunService.class)
                        .setAction(DailySchedule.START).putExtra(DailySchedule.TICKET,ticket));
                } catch (RuntimeException unavailable) {
                    schedule.result("Android가 자동 실행 시작을 제한함");
                }
            }
            case Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                 Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                 AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                schedule.invalidate();
                schedule.ensure();
                SessionRefresh.ensure(context);
            }
        }
    }
}
