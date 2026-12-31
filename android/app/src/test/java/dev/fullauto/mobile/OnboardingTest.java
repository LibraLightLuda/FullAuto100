package dev.fullauto.mobile;

import android.view.*;
import android.widget.*;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=28, qualifiers="ko-w320dp-h640dp-mdpi")
public class OnboardingTest {
    private static final String[] ACTIONS={"계정 추가","가상 로그인","샵으로","연결 확인","1개 계정 실행",
        "실행 시작","미션 보상 받기","슬롯 당기기","100 뽑기","내 계정 추가"};

    private static View find(View v,String text) {
        if ((v.isClickable() || text.startsWith("최대")) && v instanceof TextView t && text.contentEquals(t.getText())) return t;
        if (v instanceof ViewGroup g) for(int i=0;i<g.getChildCount();i++) {
            View child=find(g.getChildAt(i),text);
            if (child!=null) return child;
        }
        return null;
    }

    private static void tap(View root,String text) {
        View v=find(root,text);
        assertNotNull(text,v);
        assertTrue(text,v.performClick());
    }

    private static Object field(Object owner,String name) throws Exception {
        var f=owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }

    @Test public void skipEveryStepAndReplayFromHelp() throws Exception {
        for(int step=0;step<ACTIONS.length;step++) {
            org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("onboarding",0).edit().clear().commit();
            var controller=Robolectric.buildActivity(MainActivity.class).setup();
            var root=(View)field(controller.get(),"root");
            for(int j=0;j<step;j++) tap(root,ACTIONS[j]);
            tap(root,"건너뛰기");
            assertNotNull(find(root,"더보기"));
            controller.pause().stop().destroy();
        }
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        var root=(View)field(controller.get(),"root");
        tap(root,"더보기");
        tap(dialog(),"도움말");
        tap(dialog(),"체험 다시 보기");
        assertNotNull(find(root,"건너뛰기"));
        controller.get().onBackPressed();
        assertNotNull(find(root,"더보기"));
        controller.pause().stop().destroy();
    }

    private static View dialog() {
        return org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView();
    }

    @Test public void existingAccountsBypassTutorial() throws Exception {
        var prefs=org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("profiles",0);
        Accounts accounts=new Accounts(prefs,false);
        String id=accounts.add("기존 계정");
        accounts.ready(id,true);
        accounts.record(id,"완료","저장된 결과");
        accounts.savePrizeAccounts(java.util.List.of(id),java.util.Set.of(id));
        var before=prefs.getAll();
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        assertNull(field(controller.get(),"demo"));
        assertEquals(before,prefs.getAll());
        controller.pause().stop().destroy();
    }

    private static void support(MainActivity a) throws Exception {
        var flag=MainActivity.class.getDeclaredField("supported");
        flag.setAccessible(true);
        flag.setBoolean(a,true);
        var accounts=MainActivity.class.getDeclaredField("accounts");
        accounts.setAccessible(true);
        accounts.set(a,new Accounts(a.getSharedPreferences("profiles",0),false));
    }

    private static void shot(View root,String name,int width,int height) throws Exception {
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
        var folder=new java.io.File("build/onboarding");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        var bitmap=android.graphics.Bitmap.createBitmap(width,height,android.graphics.Bitmap.Config.ARGB_8888);
        root.draw(new android.graphics.Canvas(bitmap));
        try(var stream=new java.io.FileOutputStream(new java.io.File(folder,name+".png"))) {
            assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,stream));
        } finally {bitmap.recycle();}
        verifyButtons(root,name);
    }

    private static void verifyButtons(View v,String name) {
        if (v.getVisibility()!=View.VISIBLE) return;
        if (v instanceof Button b) {
            String label=name+" "+b.getText();
            assertTrue(label,b.getWidth()>=48 && b.getHeight()>=48);
            assertTrue(label,b.getLayout().getHeight()<=b.getHeight()-b.getCompoundPaddingTop()-b.getCompoundPaddingBottom()+1);
            for(int i=0;i<b.getLineCount();i++) assertEquals(label,0,b.getLayout().getEllipsisCount(i));
        }
        if(v instanceof ViewGroup g) for(int i=0;i<g.getChildCount();i++) verifyButtons(g.getChildAt(i),name);
    }

    @Test public void firstRunIsolationAndConnection() throws Exception {
        var app=org.robolectric.RuntimeEnvironment.getApplication();
        var profiles=app.getSharedPreferences("profiles",0);
        var schedule=app.getSharedPreferences("daily-schedule",0);
        var before=schedule.getAll();
        var config=new android.content.res.Configuration(app.getResources().getConfiguration());
        config.fontScale=1.3f;
        app.getResources().updateConfiguration(config,app.getResources().getDisplayMetrics());
        var scale=android.animation.ValueAnimator.class.getDeclaredMethod("setDurationScale",float.class);
        scale.setAccessible(true);
        scale.invoke(null,0f);
        assertFalse(android.animation.ValueAnimator.areAnimatorsEnabled());
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        var root=(View)field(a,"root");
        assertEquals(18.2,a.label("가",14,0,false).getTextSize(),0.1);
        for(int i=0;i<ACTIONS.length;i++) {
            shot(root,"demo"+i,320,640);
            assertNotNull(find(root,"건너뛰기"));
            assertNotNull(find(root,ACTIONS[i]).getContentDescription());
            assertTrue(profiles.getAll().isEmpty());
            assertEquals(before,schedule.getAll());
            assertNull(field(a,"shop"));
            assertNull(field(a,"queue"));
            assertNull(field(a,"accounts"));
            assertNull(field(a,"updates"));
            assertNull(field(a,"stats"));
            assertNull(field(a,"service"));
            assertNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());
            if(i==3) {
                var landscape=new android.content.res.Configuration(config);
                landscape.orientation=android.content.res.Configuration.ORIENTATION_LANDSCAPE;
                landscape.screenWidthDp=640;
                landscape.screenHeightDp=320;
                controller.configurationChange(landscape);
                shot(root,"landscape",640,320);
                controller.configurationChange(config);
                a.onBackPressed();
                tap(root,ACTIONS[2]);
            }
            if(i==9) support(a);
            tap(root,ACTIONS[i]);
        }
        assertNull(field(a,"demo"));
        assertNotNull(find(dialog(),"로그인"));
        tap(dialog(),"취소");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        shot(root,"home",320,640);
        tap(root,"계정 추가");
        var alias=dialog();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        shot(alias,"alias",320,640);
        tap(alias,"취소");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        String id=((Accounts)field(a,"accounts")).add("테스트 계정");
        a.loginScreen(id,()->{},()->{},(frame,listener)->{});
        tap(root,"닫기");
        assertNotNull(find(root,"테스트 계정 로그인 계속"));
        controller.pause().stop().destroy();
        controller=Robolectric.buildActivity(MainActivity.class).setup();
        a=controller.get();
        support(a);
        controller.pause().resume();
        root=(View)field(a,"root");
        assertNull(field(a,"demo"));
        assertNotNull(find(root,"테스트 계정 로그인 계속"));
        Shop.Listener[] events=new Shop.Listener[1];
        int[] clicks={0,0};
        a.loginScreen(id,()->clicks[0]++,()->clicks[1]++,(frame,listener)->events[0]=listener);
        shot(root,"login",320,640);
        shot(root,"login-wide",640,320);
        assertTrue(((ViewGroup)root).getChildAt(2).getHeight()>=120);
        var controls=(ViewGroup)((ViewGroup)root).getChildAt(0);
        for (String text:java.util.List.of("샵으로","연결 확인","안내 닫기")) {
            var rect=new android.graphics.Rect();
            var button=find(root,text);
            button.getDrawingRect(rect);
            controls.offsetDescendantRectToMyCoords(button,rect);
            assertTrue(text,rect.height()>=48 && rect.top>=0 && rect.bottom<=controls.getHeight()
                && rect.left>=0 && rect.right<=controls.getWidth());
        }
        events[0].loginDetected();
        shot(root,"signed",320,640);
        tap(root,"샵으로");
        shot(root,"verify",320,640);
        assertFalse(((Accounts)field(a,"accounts")).ready(id));
        tap(root,"연결 확인");
        assertArrayEquals(new int[]{1,1},clicks);
        events[0].show("샵에서 로그인 후 회원번호와 잔액을 확인할 수 있어야 합니다.","");
        shot(root,"retry",320,640);
        tap(root,"샵으로");
        tap(root,"연결 확인");
        events[0].result("ready","");
        shot(root,"connected",320,640);
        assertNotNull(find(root,"1개 계정 실행"));
        assertTrue(((DailySchedule)field(a,"daily")).enabled());
        tap(root,"매일 예약 끄기");
        assertFalse(((DailySchedule)field(a,"daily")).enabled());
        tap(root,"안내 닫기");
        assertNull(find(root,"안내 닫기"));
        tap(root,"1개 계정 실행");
        assertNotNull(find(dialog(),"실행 시작"));
        assertNull(field(a,"queue"));
        tap(dialog(),"취소");
        controller.pause().stop().destroy();
        controller=Robolectric.buildActivity(MainActivity.class).setup();
        assertNull(field(controller.get(),"demo"));
        assertFalse((boolean)field(controller.get(),"guiding"));
        controller.pause().stop().destroy();
    }

    @Test public void interactiveDemo() {
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        var a=controller.get();
        var root=a.column(0);
        int[] completed={0};
        var demo=new FirstRunDemo(a,root,false,0,()->fail(),()->completed[0]++);
        for(int i=0;i<ACTIONS.length;i++) {
            assertEquals(i,demo.index());
            assertNotNull(find(root,"건너뛰기"));
            if (i==5) assertNotNull(find(root,"최대 3,000 플레이크"));
            tap(root,ACTIONS[i]);
        }
        assertEquals(1,completed[0]);
        controller.pause().stop().destroy();
    }
}
