package dev.fullauto.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;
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
    private static final LocalDate DATE=LocalDate.of(2026,12,24);

    @Test public void samplesSeparatedVisitsAndKeepsTheLastBeforeTheDeadline() {
        long midnight=DATE.atStartOfDay(SEOUL).toInstant().toEpochMilli();
        long deadline=DailySchedule.deadline(DATE,SEOUL);
        assertEquals(Instant.parse("2026-12-24T12:00:00Z").toEpochMilli(),deadline);
        for (int count=3;count<=6;count++) {
            var early=DailySchedule.planTimes(midnight,deadline,count,bound->0);
            var late=DailySchedule.planTimes(midnight,deadline,count,bound->bound-1);
            assertEquals(count,early.size());
            for (int i=0;i<count;i++) {
                assertTrue(early.get(i)>midnight);
                assertTrue(late.get(i)>early.get(i));
                assertTrue(late.get(i)<deadline-45*60_000L);
                if (i!=0) assertTrue(early.get(i)-late.get(i-1)>=15*60_000L);
            }
        }
        assertTrue(DailySchedule.planTimes(deadline,deadline,6,bound->0).isEmpty());
    }

    @Test public void createsMatchingRoundCountsForBothTasksPerAccount() throws Exception {
        Clock clock=clockAt(0);
        Context context=RuntimeEnvironment.getApplication();
        SharedPreferences prefs=context.getSharedPreferences("daily-schedule",Context.MODE_PRIVATE);
        Accounts accounts=new Accounts(context.getSharedPreferences("profiles",Context.MODE_PRIVATE),false);
        for (int i=0;i<4;i++) accounts.ready(accounts.add("계정 "+i),true);
        DailySchedule schedule=new DailySchedule(context,clock);
        schedule.ensure();
        String saved=prefs.getString("sliceLanes","");
        JSONArray lanes=new JSONArray(saved);
        assertEquals(8,lanes.length());
        Map<String,Integer> rounds=new HashMap<>();
        for (int i=0;i<lanes.length();i++) {
            JSONObject lane=lanes.getJSONObject(i);
            int total=lane.getInt("total");
            assertTrue(total>=3 && total<=6);
            Integer paired=rounds.put(lane.getString("id"),total);
            if (paired!=null) assertEquals(total,paired.intValue());
            JSONArray times=lane.getJSONArray("times");
            assertEquals(total,times.length());
            for (int j=0;j<times.length();j++) {
                assertTrue(times.getLong(j)>clock.millis());
                assertTrue(times.getLong(j)<DailySchedule.deadline(DATE,ZoneId.systemDefault()));
            }
        }
        new DailySchedule(context,clock).ensure();
        assertEquals(saved,prefs.getString("sliceLanes",""));
    }

    @Test public void claimsOneBatchOfThreeDistinctAccountsAndPersistsRemainingVisits() {
        Clock clock=clockAt(11);
        long now=clock.millis();
        Context context=RuntimeEnvironment.getApplication();
        SharedPreferences prefs=context.getSharedPreferences("daily-schedule",Context.MODE_PRIVATE);
        Accounts accounts=new Accounts(context.getSharedPreferences("profiles",Context.MODE_PRIVATE),false);
        JSONArray lanes=new JSONArray();
        for (int i=0;i<4;i++) {
            String id=accounts.add("계정 "+i);
            accounts.ready(id,true);
            lanes.put(lane(id,"MISSIONS",now-3000,now+3*60*60_000L));
            lanes.put(lane(id,"DRAWS",now-2000,now+5*60*60_000L));
        }
        saveLanes(prefs,lanes);
        DailySchedule schedule=new DailySchedule(context,clock);
        long ticket=schedule.consume();
        assertTrue(ticket>0);
        List<DailySchedule.Work> work=schedule.claim(ticket);
        assertEquals(3,work.size());
        assertEquals(3,work.stream().map(DailySchedule.Work::id).distinct().count());
        for (DailySchedule.Work item:work) {
            assertEquals(DailySchedule.Kind.MISSIONS,item.kind());
            assertEquals(2,item.batch().slices());
            assertEquals("미션 1/2회차",item.visit());
            assertFalse(schedule.completed(item,true));
        }
        assertTrue(schedule.claim(ticket).isEmpty());
        assertEquals(0,schedule.consume());
        schedule.release();
        schedule=new DailySchedule(context,clock);
        long next=schedule.consume();
        assertTrue(next>0);
        assertNotEquals(ticket,next);
        var remaining=schedule.claim(next);
        assertEquals(1,remaining.size());
        assertEquals(accounts.order.get(3),remaining.get(0).id());
        schedule.configure(false);
        assertEquals("꺼짐",schedule.status());
        assertEquals(0,schedule.consume());
        assertFalse(prefs.contains("nextSlice"));
    }

    @Test public void expiresBothTasksAtNineInTheEvening() {
        Clock clock=clockAt(21);
        long now=clock.millis();
        Context context=RuntimeEnvironment.getApplication();
        SharedPreferences prefs=context.getSharedPreferences("daily-schedule",Context.MODE_PRIVATE);
        Accounts accounts=new Accounts(context.getSharedPreferences("profiles",Context.MODE_PRIVATE),false);
        String id=accounts.add("계정");
        accounts.ready(id,true);
        saveLanes(prefs,new JSONArray().put(lane(id,"MISSIONS",now-5000)).put(lane(id,"DRAWS",now-1000)));
        DailySchedule schedule=new DailySchedule(context,clock);
        assertEquals(0,schedule.consume());
        assertTrue(schedule.lastResult().contains("마감까지 실행하지 못한 예약 · 미션, 룰렛"));
    }

    private Clock clockAt(int hour) {
        ZoneId zone=ZoneId.systemDefault();
        return Clock.fixed(DATE.atTime(hour,0).atZone(zone).toInstant(),zone);
    }

    private JSONObject lane(String id,String kind,Long... times) {
        return new JSONObject(Map.of("id",id,"kind",kind,"times",new JSONArray(Arrays.asList(times)),"total",times.length));
    }

    private void saveLanes(SharedPreferences prefs,JSONArray lanes) {
        prefs.edit().putString("sliceDay",DATE+"@"+ZoneId.systemDefault()).putString("sliceLanes",lanes.toString()).apply();
    }
}
