package dev.fullauto.mobile;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.FileOutputStream;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=28, qualifiers="ko-w320dp-h640dp-mdpi")
public class DashboardLayoutTest {
    @org.junit.Before public void existingUser() {
        org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("onboarding",Context.MODE_PRIVATE)
            .edit().putBoolean("seen",true).commit();
    }
    @Test public void narrowDashboardKeepsAccountSelectionAndRunOptionsReachable() throws Exception {
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity=controller.get();
        var metrics=activity.getResources().getDisplayMetrics();
        float originalScale=metrics.scaledDensity;
        metrics.scaledDensity=metrics.density*1.3f;
        try {
            Accounts accounts=new Accounts(activity.getSharedPreferences("layout-test",Context.MODE_PRIVATE));
            String connected=accounts.add("한국 서버에서 주로 사용하는 첫 번째 계정");
            String disconnected=accounts.add("부계정");
            accounts.ready(connected,true);
            field("supported").set(activity,true);
            field("accounts").set(activity,accounts);
            var dashboard=MainActivity.class.getDeclaredMethod("dashboard");
            dashboard.setAccessible(true);
            dashboard.invoke(activity);

            View root=(View)field("root").get(activity);
            root.measure(View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY));
            root.layout(0,0,320,640);
            TextView longName=(TextView)withText(root,"1. "+accounts.name(connected));
            assertEquals(1,longName.getLineCount());
            TextView heroHeading=(TextView)withText(root,"계정 자동 처리");
            assertTrue(heroHeading.getWidth()>0);
            View secondAccount=withText(root,"2. "+accounts.name(disconnected));
            assertTrue(secondAccount.getGlobalVisibleRect(new android.graphics.Rect()));
            assertTrue(heroHeading.getLineCount()<=2);
            for (String step : List.of("미션","슬롯","100 뽑기")) {
                assertEquals(1,((TextView)withText(root,step)).getLineCount());
            }
            assertTrue(longName.getLayout().getEllipsisCount(0)>0);
            ((Button)withText(root,"관리")).performClick();
            AlertDialog management=ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(withText(management.getWindow().getDecorView(),accounts.name(connected)));
            View menu=management.getWindow().getDecorView();
            for (String option:List.of("이 계정만 실행","플레이크 새로고침","최근 5회 기록",
                    "로그인 관리","별명 변경","아래로 이동","계정 삭제")) {
                assertTrue(withText(menu,option).isClickable());
            }
            assertEquals(0,countText(menu,"계정 정보"));
            assertEquals(2,countText(root,"계정 정보"));
            assertFalse(((View)longName.getParent().getParent()).isClickable());
            withText(menu,"계정 삭제").performClick();
            AlertDialog removal=ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(withText(removal.getWindow().getDecorView(),accounts.name(connected)+" 삭제"));
            removal.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(List.of(connected,disconnected),accounts.order);
            assertEquals(1,heroHeading.getLineCount());
            renderPreview(root,320,640,System.getenv("FULLAUTO_LAYOUT_PREVIEW"));
            Button start=(Button)withText(root,"1개 계정 실행");
            assertTrue(start.isEnabled());
            assertTrue(start.getHeight()>=48);
            assertTrue(start.getParent() instanceof View && ((View)start.getParent()).getBottom()<=640);
            Button add=(Button)withText(root,"계정 추가");
            assertTrue(add.getWidth()>0);
            assertTrue(add.getHeight()>=48);
            assertEquals(connected,accounts.selected().get(0));
            assertFalse(accounts.enabled(disconnected));

            start.performClick();
            AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();
            View dialog=confirm.getWindow().getDecorView();
            assertFalse(((CheckBox)withText(dialog,"STOVE 포인트 경품 응모")).isChecked());
            assertNotNull(withText(dialog,"3,000 플레이크"));
            assertNotNull(withText(dialog,accounts.name(connected)));
            assertTrue(((CheckBox)withText(dialog,"화면 잠금 중에도 실행")).isChecked());
            confirm.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            verifyCanDeselect(root,accounts,connected);
            String normalPreview=System.getenv("FULLAUTO_DEFAULT_PREVIEW");
            if (normalPreview!=null) {
                metrics.scaledDensity=metrics.density;
                accounts.enable(connected,true);
                dashboard.invoke(activity);
                root.measure(View.MeasureSpec.makeMeasureSpec(390,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));
                root.layout(0,0,390,720);
                assertEquals(1,((TextView)withText(root,"계정 자동 처리")).getLineCount());
                renderPreview(root,390,720,normalPreview);
            }
        } finally {
            metrics.scaledDensity=originalScale;
            controller.pause().stop().destroy();
        }
    }

    @Test public void manualPrizeSelectionsResetAndNeverChangeTheScheduledChoices() throws Exception {
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity=controller.get();
        try {
            Accounts accounts=new Accounts(activity.getSharedPreferences("prize-layout-test",Context.MODE_PRIVATE));
            String a=accounts.add("첫 번째 계정"), b=accounts.add("두 번째 계정");
            accounts.ready(a,true);
            accounts.ready(b,true);
            field("supported").set(activity,true);
            field("accounts").set(activity,accounts);
            var confirm=MainActivity.class.getDeclaredMethod("confirm",List.class);
            confirm.setAccessible(true);

            var schedule=MainActivity.class.getDeclaredMethod("scheduleSettings");
            schedule.setAccessible(true);
            var dashboard=MainActivity.class.getDeclaredMethod("dashboard");
            dashboard.setAccessible(true);
            dashboard.invoke(activity);
            View home=(View)field("root").get(activity);
            assertEquals(1,countText(home,"예약·응모"));
            ((View)withText(home,"예약·응모").getParent()).performClick();
            AlertDialog first=ShadowAlertDialog.getLatestAlertDialog();
            List<CheckBox> choices=new ArrayList<>();
            collectChecks(first.getWindow().getDecorView(),choices);
            assertNotNull(withText(first.getWindow().getDecorView(),
                "계정별 미션과 룰렛을 매일 같은 회차 수로 나눠 임의 시각에 실행합니다. 둘 다 기기 시각으로 오후 9시에 마감합니다."));
            assertEquals(4,choices.size());
            assertTrue(choices.get(0).isChecked());
            choices.subList(0,2).clear();
            assertEquals("첫 번째 계정 STOVE 포인트 경품 응모",choices.get(0).getContentDescription());
            assertEquals("두 번째 계정 STOVE 포인트 경품 응모",choices.get(1).getContentDescription());
            assertFalse(choices.get(0).isChecked());
            assertFalse(choices.get(1).isChecked());
            choices.get(0).performClick();
            assertTrue(choices.get(0).isChecked());
            assertFalse(choices.get(1).isChecked());
            first.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();

            schedule.invoke(activity);
            AlertDialog second=ShadowAlertDialog.getLatestAlertDialog();
            choices.clear();
            collectChecks(second.getWindow().getDecorView(),choices);
            choices.subList(0,2).clear();
            assertFalse(choices.get(0).isChecked());
            assertFalse(choices.get(1).isChecked());
            choices.get(1).performClick();
            second.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNull(field("queue").get(activity));
            assertEquals(java.util.Set.of(b),accounts.prizeAccounts(List.of(a,b)));

            schedule.invoke(activity);
            AlertDialog reservation=ShadowAlertDialog.getLatestAlertDialog();
            choices.clear();
            collectChecks(reservation.getWindow().getDecorView(),choices);
            assertEquals(4,choices.size());
            assertEquals("로그인 상태 주기적으로 확인",choices.get(1).getText().toString());
            assertTrue(choices.get(1).isChecked());
            assertFalse(choices.get(2).isChecked());
            assertTrue(choices.get(3).isChecked());
            choices.get(2).performClick();
            reservation.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertTrue(DailyRun.scheduledQueue(accounts).prize(a));
            assertTrue(DailyRun.scheduledQueue(accounts).prize(b));

            confirm.invoke(activity,List.of(a,b));
            AlertDialog third=ShadowAlertDialog.getLatestAlertDialog();
            choices.clear();
            collectChecks(third.getWindow().getDecorView(),choices);
            assertEquals(3,choices.size());
            assertTrue(choices.get(0).isChecked());
            assertFalse(choices.get(1).isChecked());
            assertFalse(choices.get(2).isChecked());
            choices.get(1).setChecked(true);
            third.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            schedule.invoke(activity);
            AlertDialog edit=ShadowAlertDialog.getLatestAlertDialog();
            choices.clear();
            collectChecks(edit.getWindow().getDecorView(),choices);
            assertTrue(choices.get(2).isChecked());
            assertTrue(choices.get(3).isChecked());
            choices.get(2).performClick();
            edit.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertFalse(DailyRun.scheduledQueue(accounts).prize(a));
            assertTrue(DailyRun.scheduledQueue(accounts).prize(b));

            View root=(View)field("root").get(activity);
            withText(root,"2개 계정 실행").performClick();
            AlertDialog last=ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(withText(last.getWindow().getDecorView(),"이번 실행의 경품 응모"));
            assertFalse(((CheckBox)withText(last.getWindow().getDecorView(),"STOVE 포인트 경품 응모")).isChecked());
            // Simulate an unavailable lock service. Pause before either mode opens a WebView.
            org.robolectric.Shadows.shadowOf(activity.getApplication()).declareComponentUnbindable(
                new android.content.ComponentName(activity,RunService.class));
            field("visible").set(activity,false);
            last.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNotNull(field("queue").get(activity));
            var stop=MainActivity.class.getDeclaredMethod("stop");
            stop.setAccessible(true);
            stop.invoke(activity);
            withText(root,"2개 계정 실행").performClick();
            AlertDialog foreground=ShadowAlertDialog.getLatestAlertDialog();
            choices.clear();
            collectChecks(foreground.getWindow().getDecorView(),choices);
            assertFalse(choices.get(1).isChecked());
            assertFalse(choices.get(2).isChecked());
            choices.get(1).setChecked(true);
            ((CheckBox)withText(foreground.getWindow().getDecorView(),"화면 잠금 중에도 실행")).setChecked(false);
            foreground.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            RunQueue run=(RunQueue)field("queue").get(activity);
            assertNotNull(run);
            assertTrue(run.prize(a));
            assertFalse(run.prize(b));
            assertEquals(java.util.Set.of(b),accounts.prizeAccounts(List.of(a,b)));
        } finally {
            field("queue").set(activity,null);
            controller.pause().stop().destroy();
        }
    }

    @Test public void activeDailyRunAllowsSettingsAndStopButPreventsCompetingAccountActions() throws Exception {
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity=controller.get();
        Field active=DailyRun.class.getDeclaredField("active");
        active.setAccessible(true);
        Object previous=active.get(null);
        try {
            Accounts accounts=new Accounts(activity.getSharedPreferences("daily-preview",Context.MODE_PRIVATE));
            String id=accounts.add("예약 중인 계정");
            accounts.ready(id,true);
            field("supported").set(activity,true);
            field("accounts").set(activity,accounts);
            var mock=new DailyRun(null,(DailySchedule)field("daily").get(activity));
            active.set(null,new java.lang.ref.WeakReference<>(mock));
            var dashboard=MainActivity.class.getDeclaredMethod("dashboard");
            dashboard.setAccessible(true);
            dashboard.invoke(activity);
            View home=(View)field("root").get(activity);
            capture(home,320,640,"scheduled-run",false);
            assertNotNull(withText(home,"예약 실행 중"));
            assertNotNull(withText(home,"예약 계정 확인 중"));
            String progress="예약 중인 계정 · 룰렛 2/5회차\n룰렛 결과 확인\n전체 12/30회 · 이번 2/5회 · 목표 10→15회";
            MainActivity.dailyProgressChanged(progress);
            assertNotNull(withText(home,progress));
            assertTrue(withText(home,"예약 실행 중지").isClickable());
            assertEquals(0,countText(home,"1개 계정 실행"));
            assertEquals(0,countText(home,"관리"));
            List<CheckBox> checks=new ArrayList<>();
            collectChecks(home,checks);
            assertFalse(checks.get(0).isEnabled());
            ((View)withText(home,"예약·응모").getParent()).performClick();
            AlertDialog editor=dialog(320,640,"scheduled-edit");
            assertNotNull(withText(editor.getWindow().getDecorView(),"계정별 경품 응모"));
            assertTrue(editor.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
            editor.dismiss();
            assertSame(mock,((java.lang.ref.WeakReference<?>)active.get(null)).get());
        } finally {
            active.set(null,previous);
            controller.pause().stop().destroy();
        }
    }

    @Test public void narrowScreensWithLargeText() throws Exception {
        inspectScreens(320,640,1.3f);
    }

    @Test @Config(qualifiers="ko-w390dp-h800dp-mdpi")
    public void regularScreens() throws Exception {
        inspectScreens(390,800,1f);
    }

    private void inspectScreens(int width,int height,float scale) throws Exception {
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity=controller.get();
        var resources=activity.getResources();
        var previous=new android.content.res.Configuration(resources.getConfiguration());
        var config=new android.content.res.Configuration(previous);
        config.fontScale=scale;
        resources.updateConfiguration(config,resources.getDisplayMetrics());
        try {
            assertEquals(scale*14,activity.label("가",14,MainActivity.INK,false).getTextSize(),0.1);
            Accounts accounts=new Accounts(activity.getSharedPreferences("preview",Context.MODE_PRIVATE));
            field("supported").set(activity,true);
            field("accounts").set(activity,accounts);
            View root=(View)field("root").get(activity);
            var dashboard=MainActivity.class.getDeclaredMethod("dashboard");
            dashboard.setAccessible(true);
            dashboard.invoke(activity);
            capture(root,width,height,"empty",false);
            withText(root,"계정 추가").performClick();
            dialog(width,height,"add").dismiss();

            String a=accounts.add("카제로스 본계정"), b=accounts.add("두 번째 계정"), c=accounts.add("연결 대기");
            String member=MemberKey.digest("101");
            assertEquals("",accounts.bind(a,member,true));
            assertEquals("",accounts.bind(b,MemberKey.digest("102"),true));
            accounts.ready(a,true);
            accounts.ready(b,true);
            accounts.savePrizeAccounts(List.of(a,b),java.util.Set.of(b));
            assertTrue(accounts.saveFlakeBalance(a,member,158230,1797334200000L));
            accounts.record(a,"완료","미션 보상 수령");
            accounts.record(b,"확인 필요","다시 로그인하세요.");
            dashboard.invoke(activity);
            assertNotNull(withText(root,"연결됨"));
            assertNotNull(withText(root,((DailySchedule)field("daily").get(activity)).status()));
            assertNotNull(withText(root,"최근  "+accounts.logs(a).getString(0).split("\n")[0].replace("    "," · ")));
            capture(root,width,height,"home",false);
            withText(root,"관리").performClick();
            AlertDialog menu=dialog(width,height,"manage");
            withText(menu.getWindow().getDecorView(),"최근 5회 기록").performClick();
            dialog(width,height,"history").dismiss();

            ((View)withText(root,"예약·응모").getParent()).performClick();
            AlertDialog schedule=dialog(width,height,"schedule");
            View prize=withText(schedule.getWindow().getDecorView(),"STOVE 포인트 경품 응모");
            android.view.ViewParent parent=prize.getParent();
            while (!(parent instanceof android.widget.ScrollView)) parent=parent.getParent();
            android.widget.ScrollView settings=(android.widget.ScrollView)parent;
            settings.scrollTo(0,settings.getChildAt(0).getHeight());
            View frame=schedule.getWindow().getDecorView();
            assertTrue(prize.getGlobalVisibleRect(new android.graphics.Rect()));
            if (width==320) assertTrue(settings.getScrollY()>0);
            renderPreview(frame,width,frame.getHeight(),"build/ux-previews/"+width+"/prize.png");
            schedule.dismiss();
            withText(root,"2개 계정 실행").performClick();
            AlertDialog confirm=dialog(width,height,"confirm");
            assertNotNull(withText(confirm.getWindow().getDecorView(),"3,000 플레이크"));
            assertNotNull(withText(confirm.getWindow().getDecorView(),"이번 실행의 경품 응모"));
            confirm.dismiss();

            withText(root,"더보기").performClick();
            AlertDialog more=dialog(width,height,"more");
            View options=more.getWindow().getDecorView();
            assertNotNull(withText(options,"기록 저장"));
            assertNotNull(withText(options,"업데이트 확인"));
            withText(options,"도움말").performClick();
            AlertDialog help=dialog(width,height,"help");
            assertEquals(0,countText(help.getWindow().getDecorView(),"업데이트 확인"));
            assertEquals(0,countText(help.getWindow().getDecorView(),"기록 저장"));
            help.dismiss();

            withText(root,"계정 정보").performClick();
            capture(root,width,height,"stats-empty",false);
            StatsScreen stats=(StatsScreen)field("stats").get(activity);
            stats.finish(null,"연결 상태를 확인하세요.");
            capture(root,width,height,"stats-error",false);
            stats.back();
            org.json.JSONArray rows=new org.json.JSONArray();
            for (int i=0;i<24;i++) rows.put(new org.json.JSONArray()
                .put(String.format(java.util.Locale.ROOT,"%04d.%02d.18",2023+i/7,1+i%7))
                .put(i%2==0?"신용카드":"간편결제 및 포인트").put(10000*(i%7+1)));
            var record=new AccountStats(new org.json.JSONObject().put("year",2026).put("at",1797334200000L)
                .put("minutes",508539).put("rows",rows).toString());
            assertTrue(accounts.saveStats(a,member,record));
            var heroes=new org.json.JSONArray();
            for (String name:List.of("모의캐릭터하나","모의캐릭터둘")) {
                heroes.put(new org.json.JSONObject().put("name",name).put("job","바드").put("level","70")
                    .put("server","카제로스").put("gear","1,720.00").put("power","3120")
                    .put("rows",new org.json.JSONArray().put(new org.json.JSONArray().put("치명").put("1,802"))));
            }
            assertTrue(accounts.saveRoster(a,member,new Roster(new org.json.JSONObject()
                .put("at",1797334200000L).put("records",heroes).toString())));
            withText(root,"계정 정보").performClick();
            capture(root,width,height,"stats",false);
            withText(root,"자세히 보기").performClick();
            dialog(width,height,"character").dismiss();
            withText(root,"1 / 2").performClick();
            dialog(width,height,"roster").dismiss();
            android.widget.ScrollView scroll=findScroll(root);
            View content=scroll.getChildAt(0);
            capture(content,width,content.getHeight(),"report",false);
            withText(root,"월별").performClick();
            assertEquals(1,countText(root,"전체 "+record.months.size()+"개월 보기"));
            withText(root,"전체 "+record.months.size()+"개월 보기").performClick();
            assertEquals(1,countText(root,"상위 5개월 보기"));
            withText(root,"수단").performClick();
            withText(root,"내역").performClick();
            withText(root,"다음").performClick();
            assertNotNull(withText(root,"이전"));
            ((StatsScreen)field("stats").get(activity)).back();

            // Render queue UI only. No call to next(), openAccount() or a remote shop.
            RunQueue run=new RunQueue(List.of(a,b),java.util.Set.of(b),3);
            field("queue").set(activity,run);
            var show=MainActivity.class.getDeclaredMethod("showRun",RunQueue.class);
            show.setAccessible(true);
            show.invoke(activity,run);
            capture(root,width,height,"progress",false);
            var job=Class.forName("dev.fullauto.mobile.MainActivity$AccountJob");
            var newJob=job.getDeclaredConstructor(MainActivity.class,android.widget.FrameLayout.class);
            newJob.setAccessible(true);
            var finish=MainActivity.class.getDeclaredMethod("finishAccount",String.class,job,String.class,String.class,List.class);
            finish.setAccessible(true);
            accounts.record(a,"일부 미완료","",List.of("이전 실행의 미션"));
            finish.invoke(activity,a,newJob.newInstance(activity,new android.widget.FrameLayout(activity)),"완료","미션 보상 수령",List.of());
            finish.invoke(activity,b,newJob.newInstance(activity,new android.widget.FrameLayout(activity)),"일부 미완료","",List.of("테스트 방문 미션","오늘의 슬롯 · 1회 남음"));
            var end=MainActivity.class.getDeclaredMethod("finishQueue",String.class);
            end.setAccessible(true);
            end.invoke(activity,"병렬 실행 결과");
            AlertDialog report=dialog(width,height,"result");
            assertNotNull(withText(report.getWindow().getDecorView(),accounts.name(b)+" · 일부 미완료"));
            assertNotNull(withText(report.getWindow().getDecorView(),"• 테스트 방문 미션"));
            assertNotNull(withText(report.getWindow().getDecorView(),"• 오늘의 슬롯 · 1회 남음"));
            assertTrue(accounts.latestOmissions(a).isEmpty());
            assertEquals(List.of("테스트 방문 미션","오늘의 슬롯 · 1회 남음"),accounts.latestOmissions(b));
            report.dismiss();
            View recent=withText(root,"마지막 실행 누락 2개");
            recent.performClick();
            AlertDialog missing=ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(withText(missing.getWindow().getDecorView(),"테스트 방문 미션\n오늘의 슬롯 · 1회 남음"));
            missing.dismiss();
            assertEquals(List.of(a,b,c),accounts.order);
        } finally {
            resources.updateConfiguration(previous,resources.getDisplayMetrics());
            field("queue").set(activity,null);
            controller.pause().stop().destroy();
        }
    }

    private static android.widget.ScrollView findScroll(View view) {
        if (view instanceof android.widget.ScrollView scroll) return scroll;
        if (view instanceof ViewGroup group) for (int i=0;i<group.getChildCount();i++) {
            var found=findScroll(group.getChildAt(i));
            if (found!=null) return found;
        }
        return null;
    }

    private static AlertDialog dialog(int w,int h,String name) throws Exception {
        AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(name,dialog.isShowing());
        capture(dialog.getWindow().getDecorView(),w,h,name,true);
        return dialog;
    }

    private static void capture(View v,int width,int height,String name,boolean dialog) throws Exception {
        v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height,dialog?View.MeasureSpec.AT_MOST:View.MeasureSpec.EXACTLY));
        v.layout(0,0,width,v.getMeasuredHeight());
        assertTrue(name,v.getHeight()>0 && v.getHeight()<=height);
        java.io.File folder=new java.io.File("build/ux-previews/"+width);
        assertTrue(folder.isDirectory() || folder.mkdirs());
        renderPreview(v,width,v.getHeight(),new java.io.File(folder,name+".png").getPath());
        verifyLayout(v,name);
    }

    private static void verifyLayout(View view,String screen) {
        if (view.getVisibility()!=View.VISIBLE) return;
        if (view instanceof Button b) {
            String label=screen+" "+b.getText()+" "+b.getWidth()+"x"+b.getHeight();
            assertTrue(label,b.getWidth()>=48 && b.getHeight()>=48);
            assertNotNull(label,b.getLayout());
            for (int i=0;i<b.getLineCount();i++) assertEquals(label,0,b.getLayout().getEllipsisCount(i));
        }
        if (view instanceof TextView t && t.getLayout()!=null) {
            assertTrue(screen+" "+t.getText(),t.getWidth()>0 &&
                t.getLayout().getHeight()<=t.getHeight()-t.getCompoundPaddingTop()-t.getCompoundPaddingBottom()+1);
        }
        if (view instanceof ViewGroup group) for (int i=0;i<group.getChildCount();i++) verifyLayout(group.getChildAt(i),screen);
    }

    private static void renderPreview(View root,int width,int height,String preview) throws Exception {
        if (preview==null) return;
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);
        canvas.drawColor(MainActivity.BG);
        root.draw(canvas);
        try (FileOutputStream output=new FileOutputStream(preview)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));
        } finally { bitmap.recycle(); }
    }

    private static void verifyCanDeselect(View root,Accounts accounts,String connected) {
        List<CheckBox> checks=new ArrayList<>();
        collectChecks(root,checks);
        assertEquals(2,checks.size());
        assertTrue(checks.get(0).isEnabled());
        assertFalse(checks.get(1).isEnabled());
        checks.get(0).performClick();
        assertFalse(accounts.enabled(connected));
        assertFalse(withText(root,"실행할 계정 선택").isEnabled());
    }

    private static void collectChecks(View view,List<CheckBox> result) {
        if (view instanceof CheckBox check) result.add(check);
        if (view instanceof ViewGroup group) {
            for (int i=0;i<group.getChildCount();i++) collectChecks(group.getChildAt(i),result);
        }
    }

    private static long countText(View root,String text) {
        ArrayList<View> found=new ArrayList<>();
        root.findViewsWithText(found,text,View.FIND_VIEWS_WITH_TEXT);
        return found.stream().filter(view->view instanceof TextView t && text.contentEquals(t.getText())).count();
    }

    private static View withText(View root,String text) {
        ArrayList<View> found=new ArrayList<>();
        root.findViewsWithText(found,text,View.FIND_VIEWS_WITH_TEXT);
        return found.stream().filter(view->view instanceof TextView label && text.contentEquals(label.getText()))
            .findFirst().orElseThrow(()->new AssertionError("Missing: "+text));
    }

    private static Field field(String name) throws Exception {
        Field field=MainActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
