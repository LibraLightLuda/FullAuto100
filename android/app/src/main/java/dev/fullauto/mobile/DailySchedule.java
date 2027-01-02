package dev.fullauto.mobile;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongUnaryOperator;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class DailySchedule {
    static final String ALARM = "dev.fullauto.mobile.DAILY_ALARM";
    static final String START = "dev.fullauto.mobile.START_DAILY";
    static final String TICKET = "dailyTicket";
    private static final long MINUTE = 60_000L;
    private static final long GAP = 15 * MINUTE;
    private static final long LEASE = 25 * MINUTE;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MM.dd HH:mm",Locale.KOREA);

    enum Kind {
        MISSIONS("missions","미션"), DRAWS("draws","룰렛");

        final String engine, label;
        Kind(String engine,String label) {
            this.engine=engine;
            this.label=label;
        }
    }

    record Work(String id,Kind kind,long at,long deadline,int slices,int total,boolean retry) {
        Shop.Batch batch() { return new Shop.Batch(kind.engine,slices,deadline); }
        boolean prize() { return kind == Kind.MISSIONS && slices == 1 && !retry; }
        String visit() { return kind.label+" "+(total-slices+1)+"/"+total+"회차"+(retry ? " · 재확인" : ""); }
    }

    private record Lane(String id,Kind kind,List<Long> times,int total,boolean retried) {
        long at() { return times.isEmpty() ? Long.MAX_VALUE : times.get(0); }
    }

    private record Day(LocalDate date,ZoneId zone,List<Lane> lanes) {
        String key() { return date+"@"+zone; }
        long deadline() { return DailySchedule.deadline(date,zone); }
    }

    static long deadline(LocalDate date,ZoneId zone) {
        return date.atTime(21,0).atZone(zone).toInstant().toEpochMilli();
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final AlarmManager alarms;
    private final Clock clock;

    DailySchedule(Context context) {
        this(context,Clock.systemUTC());
    }

    DailySchedule(Context context,Clock clock) {
        this.context = context.getApplicationContext();
        this.clock = clock;
        prefs = context.getSharedPreferences("daily-schedule",Context.MODE_PRIVATE);
        alarms = context.getSystemService(AlarmManager.class);
    }

    private List<String> accounts() {
        return new Accounts(context.getSharedPreferences("profiles",Context.MODE_PRIVATE),false).connected();
    }

    boolean enabled() { return prefs.getBoolean("enabled",true); }
    String lastResult() { return prefs.getString("result",""); }
    boolean permitted() { return Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms(); }

    void configure(boolean enabled) {
        prefs.edit().putBoolean("enabled",enabled).apply();
        ensure();
    }

    void reschedule() {
        alarms.cancel(alarm());
        prefs.edit().remove("nextSlice").apply();
        ensure();
    }

    void ensure() {
        List<String> ids=accounts();
        if (!enabled() || !permitted() || ids.isEmpty()) {
            alarms.cancel(alarm());
            prefs.edit().remove("nextSlice").apply();
            return;
        }
        long now=clock.millis();
        long lease=prefs.getLong("sliceLease",0);
        if (lease > now) {
            arm(lease);
            return;
        }
        Day day=load(now,ids);
        long due=tomorrow(day);
        if (!prefs.getString("pausedDay","").equals(day.key())) {
            for (Lane lane:day.lanes()) if (lane.at() < due) due=lane.at();
        }
        arm(Math.max(Math.max(now+1000,due),prefs.getLong("sliceDeferred",0)));
    }

    private void arm(long time) {
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,time,alarm());
            prefs.edit().putLong("nextSlice",time).apply();
        } catch (SecurityException revoked) {
            prefs.edit().remove("nextSlice").apply();
        }
    }

    long consume() {
        if (!enabled() || !permitted()) return 0;
        long now=clock.millis();
        if (prefs.getLong("sliceLease",0) > now) return 0;
        Day day=load(now,accounts());
        if (due(day,now).isEmpty()) {
            ensure();
            return 0;
        }
        long ticket=prefs.getLong("sliceSequence",0)+1;
        if (!prefs.edit().putLong("sliceTicket",ticket).putLong("sliceSequence",ticket)
            .putLong("sliceLease",now+LEASE).commit()) return 0;
        arm(now+LEASE);
        return ticket;
    }

    List<Work> claim(long ticket) {
        long now=clock.millis();
        if (!enabled() || !permitted() || ticket <= 0 || ticket != prefs.getLong("sliceTicket",0)
            || prefs.getLong("sliceLease",0) <= now || !prefs.edit().remove("sliceTicket").commit()) return Collections.emptyList();
        List<Work> work=due(load(now,accounts()),now);
        if (work.isEmpty()) release();
        return work;
    }

    void defer(String message) {
        if (prefs.getLong("sliceLease",0) == 0) return;
        result(message);
        prefs.edit().putLong("sliceDeferred",clock.millis()+GAP).apply();
        release();
    }

    void release() {
        prefs.edit().remove("sliceTicket").remove("sliceLease").apply();
        ensure();
    }

    void stopToday() {
        ZonedDateTime now=clock.instant().atZone(ZoneId.systemDefault());
        prefs.edit().putString("pausedDay",now.toLocalDate()+"@"+now.getZone()).apply();
    }

    boolean completed(Work work,boolean success) {
        long now=clock.millis();
        Day day=load(now,accounts());
        List<Lane> lanes=day.lanes();
        for (int i=0;i<lanes.size();i++) {
            Lane lane=lanes.get(i);
            if (!lane.id().equals(work.id()) || lane.kind() != work.kind() || lane.at() != work.at()) continue;
            List<Long> later=new ArrayList<>(lane.times().subList(1,lane.times().size()));
            boolean retry=!success && later.isEmpty() && !lane.retried() && now+2*GAP < work.deadline();
            if (retry) later.add(now+GAP);
            lanes.set(i,new Lane(lane.id(),lane.kind(),later,lane.total(),retry));
            spaceAccount(day,work.id(),now+GAP);
            save(day);
            return retry;
        }
        return false;
    }

    private static void spaceAccount(Day day,String id,long earliest) {
        long latest=day.deadline()-GAP;
        if (earliest > latest) return;
        List<Lane> lanes=day.lanes();
        for (int i=0;i<lanes.size();i++) {
            Lane lane=lanes.get(i);
            if (!lane.id().equals(id) || lane.at() >= earliest) continue;
            List<Long> times=new ArrayList<>(lane.times());
            // Keep the remaining visits separate when an alarm was delivered late.
            long next=earliest;
            for (int j=0;j<times.size() && times.get(j) < next;j++) {
                times.set(j,next);
                next=Math.min(next+GAP,latest);
            }
            lanes.set(i,new Lane(id,lane.kind(),times,lane.total(),lane.retried()));
        }
    }

    void result(String message) {
        prefs.edit().putString("result",DATE.format(clock.instant().atZone(ZoneId.systemDefault()))+" · "+message).apply();
    }

    String status() {
        if (!enabled()) return "꺼짐";
        if (!permitted()) return "알람 및 리마인더 권한 필요";
        long next=prefs.getLong("nextSlice",0);
        return next == 0 ? "연결된 계정 대기 중"
            : "다음 예약 "+DATE.format(Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()));
    }

    private List<Work> due(Day day,long now) {
        long deadline=day.deadline();
        if (now >= deadline || now < prefs.getLong("sliceDeferred",0)
            || prefs.getString("pausedDay","").equals(day.key()))
            return Collections.emptyList();
        List<Lane> pending=new ArrayList<>(day.lanes());
        pending.sort(Comparator.comparingLong(Lane::at));
        List<Work> ready=new ArrayList<>();
        Set<String> selected=new HashSet<>();
        for (Lane lane:pending) {
            if (lane.at() > now || !selected.add(lane.id())) continue;
            ready.add(new Work(lane.id(),lane.kind(),lane.at(),deadline,lane.times().size(),lane.total(),lane.retried()));
            if (ready.size() == RunQueue.PARALLEL_LIMIT) break;
        }
        return ready;
    }

    private Day load(long now,List<String> accounts) {
        ZonedDateTime local=Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault());
        Day day=new Day(local.toLocalDate(),local.getZone(),new ArrayList<>());
        String priorKey=prefs.getString("sliceDay","");
        boolean changed=!day.key().equals(priorKey);
        if (changed && !priorKey.isEmpty() && !priorKey.startsWith(day.date()+"@")
            && !priorKey.equals(prefs.getString("pausedDay",""))) {
            Set<Kind> missed=new LinkedHashSet<>();
            for (Lane lane:readLanes()) if (!lane.times().isEmpty()) missed.add(lane.kind());
            reportMissed(missed);
        }
        if (!changed) day.lanes().addAll(readLanes());
        changed |= day.lanes().removeIf(lane -> !accounts.contains(lane.id()));
        long deadline=day.deadline();
        Set<Kind> missed=new LinkedHashSet<>();
        for (int i=0;i<day.lanes().size();i++) {
            Lane lane=day.lanes().get(i);
            if (lane.times().isEmpty() || now < deadline) continue;
            if (!prefs.getString("pausedDay","").equals(day.key())) missed.add(lane.kind());
            day.lanes().set(i,new Lane(lane.id(),lane.kind(),Collections.emptyList(),lane.total(),false));
            changed=true;
        }
        for (String id:accounts) changed |= planAccount(day,id,now,deadline);
        reportMissed(missed);
        if (changed) save(day);
        return day;
    }

    private static boolean planAccount(Day day,String id,long now,long deadline) {
        Map<Kind,Lane> previous=new EnumMap<>(Kind.class);
        for (Lane lane:day.lanes()) if (lane.id().equals(id)) previous.put(lane.kind(),lane);
        Lane missions=previous.get(Kind.MISSIONS), draws=previous.get(Kind.DRAWS);
        if (missions != null && draws != null && missions.total() >= 0 && missions.total() == draws.total()) return false;
        var random=ThreadLocalRandom.current();
        int wanted=previous.isEmpty() ? random.nextInt(3,7)
            : Math.max(1,previous.values().stream().mapToInt(lane -> lane.times().size()).max().orElse(0));
        List<Long> missionTimes=planTimes(now,deadline,wanted,random::nextLong);
        int total=missionTimes.size();
        List<Long> drawTimes=planTimes(now,deadline,total,random::nextLong);
        day.lanes().removeIf(lane -> lane.id().equals(id));
        day.lanes().add(replan(id,Kind.MISSIONS,missions,missionTimes,total));
        day.lanes().add(replan(id,Kind.DRAWS,draws,drawTimes,total));
        return true;
    }

    private static Lane replan(String id,Kind kind,Lane previous,List<Long> times,int total) {
        // Older plans stored only remaining times. Preserve completed lanes and final retries.
        boolean retried=previous != null && previous.retried();
        if (previous != null && previous.times().isEmpty()) times=Collections.emptyList();
        else if (retried && !times.isEmpty()) times=times.subList(times.size()-1,times.size());
        return new Lane(id,kind,times,total,retried);
    }

    private void reportMissed(Set<Kind> missed) {
        if (missed.isEmpty()) return;
        List<String> labels=new ArrayList<>();
        for (Kind kind:missed) labels.add(kind.label);
        result("마감까지 실행하지 못한 예약 · "+String.join(", ",labels));
    }

    static List<Long> planTimes(long now,long deadline,int slices,LongUnaryOperator random) {
        long from=now+1000;
        if (from >= deadline) return Collections.emptyList();
        // Aim to start the last visit at least 45 minutes before the hard cutoff.
        long until=Math.max(from+1,deadline-45*MINUTE);
        int count=Math.max(1,Math.min(slices,(int)((until-from)/(2*GAP))));
        long width=(until-from)/count;
        List<Long> result=new ArrayList<>();
        for (int i=0;i<count;i++) {
            long inset=width/4;
            result.add(from+i*width+inset+random.applyAsLong(Math.max(1,width-2*inset)));
        }
        return result;
    }

    private long tomorrow(Day day) {
        return day.date().plusDays(1).atStartOfDay(day.zone()).toInstant().toEpochMilli();
    }

    private List<Lane> readLanes() {
        List<Lane> lanes=new ArrayList<>();
        try {
            JSONArray saved=new JSONArray(prefs.getString("sliceLanes","[]"));
            for (int i=0;i<saved.length();i++) {
                JSONObject row=saved.getJSONObject(i);
                JSONArray stored=row.getJSONArray("times");
                List<Long> times=new ArrayList<>();
                for (int j=0;j<stored.length();j++) times.add(stored.getLong(j));
                lanes.add(new Lane(row.getString("id"),Kind.valueOf(row.getString("kind")),times,
                    row.optInt("total",-1),row.optBoolean("retried")));
            }
        } catch (JSONException | IllegalArgumentException invalid) {
            lanes.clear();
        }
        return lanes;
    }

    private void save(Day day) {
        JSONArray saved=new JSONArray();
        for (Lane lane:day.lanes()) {
            Map<String,Object> row=new HashMap<>();
            row.put("id",lane.id());
            row.put("kind",lane.kind().name());
            row.put("times",new JSONArray(lane.times()));
            row.put("total",lane.total());
            row.put("retried",lane.retried());
            saved.put(new JSONObject(row));
        }
        prefs.edit().putString("sliceDay",day.key()).putString("sliceLanes",saved.toString()).apply();
    }

    private PendingIntent alarm() {
        return PendingIntent.getBroadcast(context,2,new Intent(context,DailyAlarmReceiver.class).setAction(ALARM),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
