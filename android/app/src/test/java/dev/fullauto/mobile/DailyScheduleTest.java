package dev.fullauto.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class DailyScheduleTest {
    private static final ZoneId SEOUL=ZoneId.of("Asia/Seoul");
    private static final long DAY=LocalDate.parse("2026-12-24").toEpochDay();

    @Test public void samplesAcrossTheDefaultWindowOnTheNextDay() {
        Instant now=Instant.parse("2026-12-24T10:00:00Z");
        var first=DailySchedule.nextPlan(now,SEOUL,0,60,Long.MIN_VALUE,bound->0);
        var last=DailySchedule.nextPlan(now,SEOUL,0,60,Long.MIN_VALUE,bound->bound-1);
        assertEquals(DAY+1,first.day());
        assertEquals(Instant.parse("2026-12-24T15:00:00Z").toEpochMilli(),first.at());
        assertEquals(60*60_000L-1,last.at()-first.at());
        assertEquals(last.at()+1,last.expires());
    }

    @Test public void handlesMidnightCrossingAndFixedTimes() {
        Instant now=Instant.parse("2026-12-23T15:10:00Z");
        var overnight=DailySchedule.nextPlan(now,SEOUL,23*60,60,Long.MIN_VALUE,bound->0);
        assertEquals(DAY-1,overnight.day());
        assertTrue(overnight.at()>now.toEpochMilli());
        assertEquals(Instant.parse("2026-12-23T16:00:00Z").toEpochMilli(),overnight.expires());
        var next=DailySchedule.nextPlan(now,SEOUL,23*60,60,DAY-1,bound->0);
        assertEquals(DAY,next.day());
        assertEquals(Instant.parse("2026-12-24T14:00:00Z").toEpochMilli(),next.at());
        var fixed=DailySchedule.nextPlan(now,SEOUL,30,30,Long.MIN_VALUE,bound->0);
        assertEquals(Instant.parse("2026-12-23T15:30:00Z").toEpochMilli(),fixed.at());
    }

    @Test public void deliveredAlarmCanBeClaimedOnceAndTurnedOff() {
        Context context=RuntimeEnvironment.getApplication();
        SharedPreferences prefs=context.getSharedPreferences("daily-schedule",Context.MODE_PRIVATE);
        DailySchedule schedule=new DailySchedule(context);
        long now=System.currentTimeMillis();
        long day=Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay();
        assertTrue(schedule.enabled());
        assertEquals(0,schedule.start());
        assertEquals(60,schedule.end());
        prefs.edit().putLong("day",day).putLong("at",now-1000).putLong("expires",now+60_000).commit();
        long ticket=schedule.consume();
        assertEquals(now-1000,ticket);
        assertTrue(schedule.claim(ticket));
        assertFalse(schedule.claim(ticket));
        assertEquals(0,schedule.consume());
        assertTrue(prefs.getLong("day",0)>day);
        schedule.configure(false,120,180);
        assertEquals("꺼짐",schedule.status());
        assertEquals(0,schedule.consume());
        assertFalse(prefs.contains("at"));
    }
}
