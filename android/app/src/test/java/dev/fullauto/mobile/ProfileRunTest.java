package dev.fullauto.mobile;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.webkit.WebView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class ProfileRunTest {
    @Test public void dispatchesOneTouchPairAtValidatedCoordinates() {
        List<Integer> events=new ArrayList<>();
        WebView target=new WebView(RuntimeEnvironment.getApplication()) {
            @Override public boolean isAttachedToWindow() { return true; }
            @Override public boolean isShown() { return true; }
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                assertEquals(InputDevice.SOURCE_TOUCHSCREEN,event.getSource());
                assertEquals(42,event.getX(),0.01);
                assertEquals(70,event.getY(),0.01);
                events.add(event.getActionMasked());
                return true;
            }
        };
        target.setRight(100);
        target.setBottom(100);
        assertEquals(100,target.getWidth());
        assertEquals(100,target.getHeight());
        assertFalse(Shop.dispatchTap(target,100,70));
        assertTrue(Shop.dispatchTap(target,42,70));
        assertEquals(List.of(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP),events);
    }

    @Test public void sessionChecksAreRandomizedPersistedAndIndependentFromDailyEntry() {
        Context context=RuntimeEnvironment.getApplication();
        Accounts accounts=new Accounts(context.getSharedPreferences("profiles",Context.MODE_PRIVATE));
        String id=accounts.add("test");
        accounts.ready(id,true);
        var scheduler=context.getSystemService(android.app.job.JobScheduler.class);
        SessionRefresh.ensure(context);
        var jobs=scheduler.getAllPendingJobs();
        assertEquals(1,jobs.size());
        var job=jobs.get(0);
        assertEquals(SessionRefresh.class.getName(),job.getService().getClassName());
        assertTrue(job.isPersisted());
        assertTrue(job.getMinLatencyMillis()>=90*60_000L);
        assertTrue(job.getMinLatencyMillis()<210*60_000L);
        assertEquals(android.app.job.JobInfo.NETWORK_TYPE_ANY,job.getNetworkType());
        SessionRefresh.ensure(context);
        assertEquals(1,scheduler.getAllPendingJobs().size());
        assertEquals(job.getMinLatencyMillis(),scheduler.getPendingJob(job.getId()).getMinLatencyMillis());
        SessionRefresh.configure(context,false);
        assertTrue(scheduler.getAllPendingJobs().isEmpty());
        assertTrue(accounts.logs(id).length()==0);
        assertTrue(accounts.ready(id));
    }

    @Test public void sessionRecoveryReloadsOnceBeforeActionsAndNeverReplaysAnActiveJob() {
        Shop.SessionCheck session=new Shop.SessionCheck();
        for (int i=0;i<9;i++) {
            assertEquals(Shop.SessionCheck.Decision.CONTINUE,session.observe("\"login\"",false));
        }
        assertEquals(Shop.SessionCheck.Decision.RELOAD,session.observe("\"login\"",false));
        for (int i=0;i<10;i++) {
            assertEquals(Shop.SessionCheck.Decision.CONTINUE,session.observe("\"unknown\"",false));
        }
        assertEquals(Shop.SessionCheck.Decision.CONTINUE,session.observe("\"login\"",false));
        assertEquals(Shop.SessionCheck.Decision.CONTINUE,session.observe("{\"member\":\"101\",\"balance\":123}",false));
        Shop.SessionCheck finalBalance=new Shop.SessionCheck();
        for (int i=0;i<9;i++) {
            assertEquals(Shop.SessionCheck.Decision.CONTINUE,finalBalance.observe("\"login\"",true));
        }
        assertEquals(Shop.SessionCheck.Decision.SIGN_IN,finalBalance.observe("\"login\"",true));
    }

    @Test public void scheduledPrizesFollowTheMemberAcrossRestartsAndQueueChanges() {
        SharedPreferences prefs=RuntimeEnvironment.getApplication()
            .getSharedPreferences("scheduled-prizes",Context.MODE_PRIVATE);
        Accounts accounts=new Accounts(prefs);
        assertNull(DailyRun.scheduledQueue(accounts));
        for (int i=1;i<=4;i++) {
            String id=accounts.add("계정 "+i);
            assertEquals("",accounts.bind(id,MemberKey.digest(String.valueOf(i)),true));
            accounts.ready(id,true);
        }
        List<String> ids=accounts.connected();
        String first=ids.get(0), last=ids.get(3);
        assertTrue(accounts.prizeAccounts(ids).isEmpty());
        accounts.enable(last,false);
        accounts.savePrizeAccounts(ids,java.util.Set.of(first,last));
        accounts.savePrizeAccounts(List.of(first),java.util.Set.of());
        accounts=new Accounts(prefs);
        assertEquals("",accounts.bind(last,MemberKey.digest("4"),true));
        RunQueue run=DailyRun.scheduledQueue(accounts);
        assertFalse(run.prize(first));
        assertFalse(run.active().contains(last));
        assertTrue(run.advance(first));
        assertTrue(run.active().contains(last));
        assertTrue(run.prize(last));
        accounts.savePrizeAccounts(ids,java.util.Set.of());
        assertTrue(run.prize(last));
        assertFalse(DailyRun.scheduledQueue(accounts).prize(last));
        accounts.savePrizeAccounts(ids,java.util.Set.of(first,last));
        assertEquals("",accounts.bind(last,MemberKey.digest("5"),true));
        assertFalse(DailyRun.scheduledQueue(accounts).prize(last));
        accounts.delete(first);
        assertFalse(prefs.contains("prize."+first));
    }

    @Test public void flakeBalancePersistsAndBelongsToTheBoundAccount() {
        SharedPreferences prefs=RuntimeEnvironment.getApplication()
            .getSharedPreferences("flake-balances",Context.MODE_PRIVATE);
        Accounts records=new Accounts(prefs);
        String first=records.add("A"), second=records.add("B");
        String firstMember=MemberKey.digest("1001"), secondMember=MemberKey.digest("2002");
        assertEquals("",records.bind(first,firstMember,true));
        assertEquals("",records.bind(second,secondMember,true));
        assertTrue(records.saveFlakeBalance(first,firstMember,0,2000));
        assertFalse(records.saveFlakeBalance(first,firstMember,100,1000));
        assertFalse(records.saveFlakeBalance(first,secondMember,500,3000));
        assertTrue(records.saveFlakeBalance(second,secondMember,500,3000));

        records=new Accounts(prefs);
        assertEquals(new Accounts.FlakeBalance(0,2000),records.flakeBalance(first));
        assertEquals(new Accounts.FlakeBalance(500,3000),records.flakeBalance(second));
        assertEquals("",records.bind(first,MemberKey.digest("3003"),true));
        assertNull(records.flakeBalance(first));
        assertFalse(records.saveFlakeBalance(first,firstMember,100,4000));
        records.delete(second);
        assertNull(records.flakeBalance(second));
    }

    @Test public void webLoginParticipatesInAutofillWhileAutomationDoesNot() {
        var activity=Robolectric.buildActivity(android.app.Activity.class).setup();
        var view=new android.webkit.WebView(activity.get());
        try {
            Shop.configureAutofill(view,false);
            assertEquals(android.view.View.IMPORTANT_FOR_AUTOFILL_YES,view.getImportantForAutofill());
            Shop.configureAutofill(view,true);
            assertEquals(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS,view.getImportantForAutofill());
        } finally {
            view.destroy();
            activity.pause().stop().destroy();
        }
    }

    @Test public void duplicateLoginBetweenDifferentProfilesIsBlockedAcrossRestarts() {
        SharedPreferences prefs=RuntimeEnvironment.getApplication().getSharedPreferences("test",Context.MODE_PRIVATE);
        Accounts records=new Accounts(prefs);
        String a=records.add("A"), b=records.add("B"), c=records.add("C"), d=records.add("D");
        String first=MemberKey.digest("1234567"), second=MemberKey.digest("2234567");
        assertEquals("",records.bind(a,first,true));
        assertTrue(records.bind(b,first,true).contains("A"));
        assertEquals("",records.bind(b,second,true));
        for (String id:records.order) records.ready(id,true);
        records=new Accounts(prefs);
        assertFalse(records.bind(a,second,false).isEmpty());
        assertFalse(records.bind(a,MemberKey.digest("3234567"),false).isEmpty());
        RunQueue q=new RunQueue(records.selected(),java.util.Set.of(a));
        int accepted=0;
        for (String n:List.of("1234567","2234567","1234567","4234567")) {
            String id=q.current();
            String digest=MemberKey.digest(n);
            if (records.bind(id,digest,false).isEmpty() && q.claim(id,digest)) accepted++;
            assertTrue(q.advance(id));
            assertFalse(q.advance(id));
        }
        assertEquals(3,accepted);
        assertNull(q.current());
        assertEquals(List.of(a,b,c,d),q.ids());
        assertFalse(prefs.getAll().toString().contains("1234567"));
    }

    @Test public void interruptedParallelAccountsKeepSeparateLogs() {
        SharedPreferences prefs=RuntimeEnvironment.getApplication().getSharedPreferences("parallel-log",Context.MODE_PRIVATE);
        Accounts records=new Accounts(prefs);
        String a=records.add("첫 계정"), b=records.add("둘째 계정"), c=records.add("셋째 계정");
        records.start(a);
        records.start(b);
        records.start(c);
        records.record(b,"완료","서버 확인");
        Accounts reopened=new Accounts(prefs);
        assertTrue(reopened.logs(a).optString(0).contains("중단됨"));
        assertTrue(reopened.logs(c).optString(0).contains("중단됨"));
        assertTrue(reopened.logs(b).optString(0).contains("완료"));
        assertEquals(1,reopened.logs(b).length());
        Accounts again=new Accounts(prefs);
        assertEquals(1,again.logs(a).length());
        assertEquals(1,again.logs(c).length());
    }
    @Test public void accountLoadSurvivesStoppedActivityAndAllowsScreenshots() throws Exception {
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        assertEquals(0,a.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE);
        RunService service=Robolectric.buildService(RunService.class).create().get();
        var root=new android.widget.LinearLayout(a);
        var panel=new java.util.concurrent.atomic.AtomicReference<android.view.ViewGroup>();
        StatsSession session=new StatsSession(a,root,()->fail("unexpected cancellation"));
        session.start(panel::set);
        session.onServiceConnected(null,service.onBind(new Intent()));
        assertNotNull(panel.get());
        assertNotSame(root,panel.get());
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue("Panel not attached after setup",panel.get().isAttachedToWindow());
        PowerManager.WakeLock lock=org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock();
        controller.pause().stop();
        assertTrue(lock.isHeld());
        assertTrue(panel.get().isAttachedToWindow());
        controller.restart().start().resume();
        session.close();
        assertFalse(lock.isHeld());
        service.onDestroy();
        controller.pause().stop().destroy();
    }

    @Test public void wakeLockReleasedOnCompletionAndCancellation() {
        RunService service=Robolectric.buildService(RunService.class).create().get();
        AtomicInteger cancelled=new AtomicInteger();
        assertTrue(service.attach(cancelled::incrementAndGet));
        service.account("1 / 2");
        PowerManager.WakeLock lock=org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock();
        assertTrue(lock.isHeld());
        service.account("2 / 2");
        service.onStartCommand(new Intent("dev.fullauto.mobile.STOP"),0,2);
        assertEquals(1,cancelled.get());
        service.finishRun();
        assertFalse(lock.isHeld());
        service.onDestroy();
        assertEquals(1,cancelled.get());
    }

    @Test public void virtualScreenKeepsTheSameQueueThroughStopAndRestart() throws Exception {
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity=controller.get();
        RunDisplay display=new RunDisplay();
        var panel=display.open(activity,()->fail("unexpected display closure"));
        var field=MainActivity.class.getDeclaredField("backgroundPanel");
        field.setAccessible(true);
        field.set(activity,panel);
        var current=MainActivity.class.getDeclaredField("queue");
        current.setAccessible(true);
        RunQueue run=new RunQueue(List.of("first","second"),java.util.Set.of());
        assertTrue(run.claim("first","member"));
        current.set(activity,run);
        try {
            controller.pause().stop();
            assertSame(run,current.get(activity));
            assertEquals("first",run.current());
            assertFalse(run.claim("first","member"));
            assertTrue(run.advance("first"));
            controller.restart().start().resume();
            assertSame(run,current.get(activity));
            assertEquals("second",run.current());
            assertFalse(run.claim("second","member"));
            assertTrue(run.claim("second","other"));
        } finally {
            current.set(activity,null);
            display.close();
            controller.pause().stop().destroy();
        }
    }

    @Test public void activityKeepsScreenOnOnlyWhileRunning() throws Exception {
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity=controller.get();
        var method=MainActivity.class.getDeclaredMethod("keepAwake",boolean.class);
        method.setAccessible(true);
        int flag=WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        method.invoke(activity,true);
        assertEquals(flag,activity.getWindow().getAttributes().flags & flag);
        method.invoke(activity,false);
        assertEquals(0,activity.getWindow().getAttributes().flags & flag);
        controller.pause().stop().destroy();
    }
}
