package dev.fullauto.mobile;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongUnaryOperator;

final class DailySchedule {
    static final String ALARM = "dev.fullauto.mobile.DAILY_ALARM";
    static final String START = "dev.fullauto.mobile.START_DAILY";
    static final String TICKET = "dailyTicket";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MM.dd HH:mm",Locale.KOREA);

    record Plan(long day, long at, long expires) {}

    private final Context context;
    private final SharedPreferences prefs;
    private final AlarmManager alarms;

    DailySchedule(Context context) {
        this.context = context.getApplicationContext();
        prefs = context.getSharedPreferences("daily-schedule",Context.MODE_PRIVATE);
        alarms = context.getSystemService(AlarmManager.class);
    }

    boolean enabled() { return prefs.getBoolean("enabled",true); }
    int start() { return prefs.getInt("start",0); }
    int end() { return prefs.getInt("end",60); }
    String lastResult() { return prefs.getString("result",""); }
    boolean permitted() { return Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms(); }

    void configure(boolean enabled,int start,int end) {
        boolean changed = enabled != enabled() || start != start() || end != end();
        prefs.edit().putBoolean("enabled",enabled).putInt("start",start).putInt("end",end).apply();
        if (changed) invalidate();
        ensure();
    }

    void invalidate() {
        alarms.cancel(alarm());
        prefs.edit().remove("at").remove("expires").remove("day").remove("zone").remove("ticket").apply();
    }

    void ensure() {
        if (!enabled() || !permitted()) return;
        ZoneId zone = ZoneId.systemDefault();
        long now = System.currentTimeMillis();
        Plan plan = storedPlan();
        if (plan != null && zone.getId().equals(prefs.getString("zone","")) && plan.expires() > now) {
            if (plan.at() <= now) return; // The delivered alarm owns this window until it expires.
        } else {
            plan = nextPlan(Instant.ofEpochMilli(now),zone,start(),end(),lastDay(),
                bound -> ThreadLocalRandom.current().nextLong(bound));
            prefs.edit().putLong("at",plan.at()).putLong("expires",plan.expires())
                .putLong("day",plan.day()).putString("zone",zone.getId()).apply();
        }
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,plan.at(),alarm());
        } catch (SecurityException revoked) {
            invalidate();
        }
    }

    long consume() {
        Plan plan = storedPlan();
        long now = System.currentTimeMillis();
        if (!enabled() || !permitted() || plan == null || now < plan.at()) return 0;
        if (plan.day() <= lastDay() || now >= plan.expires()) {
            if (plan.day()>lastDay()) result("예약 시간대가 지나 건너뜀");
            invalidate();
            ensure();
            return 0;
        }
        if (!prefs.edit().putLong("lastDay",plan.day()).putLong("ticket",plan.at())
            .remove("at").remove("expires").remove("day").commit()) return 0;
        ensure();
        return plan.at();
    }

    boolean claim(long ticket) {
        return enabled() && ticket > 0 && ticket == prefs.getLong("ticket",0)
            && prefs.edit().remove("ticket").commit();
    }

    void result(String message) {
        prefs.edit().putString("result",DATE.format(ZonedDateTime.now())+" · "+message).apply();
    }

    String status() {
        if (!enabled()) return "꺼짐";
        if (!permitted()) return "알람 및 리마인더 권한 필요";
        Plan plan = storedPlan();
        return plan == null ? "예약 준비 중"
            : "다음 실행 "+DATE.format(Instant.ofEpochMilli(plan.at()).atZone(ZoneId.systemDefault()));
    }

    private long lastDay() { return prefs.getLong("lastDay",Long.MIN_VALUE); }
    private Plan storedPlan() {
        long at = prefs.getLong("at",0);
        return at == 0 ? null : new Plan(prefs.getLong("day",0),at,prefs.getLong("expires",0));
    }
    private PendingIntent alarm() {
        return PendingIntent.getBroadcast(context,2,new Intent(context,DailyAlarmReceiver.class).setAction(ALARM),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static Plan nextPlan(Instant now, ZoneId zone, int start, int end, long lastDay,
                         LongUnaryOperator random) {
        LocalDate date = now.atZone(zone).toLocalDate();
        if (end < start) date = date.minusDays(1);
        for (; ; date = date.plusDays(1)) {
            long day = date.toEpochDay();
            if (day <= lastDay) continue;
            long first = atMinute(date,start,zone);
            long stop = atMinute(end < start ? date.plusDays(1) : date,end,zone);
            if (start == end) {
                if (first > now.toEpochMilli()) return new Plan(day,first,first+15*60_000L);
                continue;
            }
            long earliest = Math.max(first,now.toEpochMilli()+1000);
            if (stop > earliest) return new Plan(day,earliest+random.applyAsLong(stop-earliest),stop);
        }
    }

    private static long atMinute(LocalDate day, int minute, ZoneId zone) {
        return day.atTime(minute/60,minute%60).atZone(zone).toInstant().toEpochMilli();
    }
}
