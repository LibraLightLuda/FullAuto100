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
            management.dismiss();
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

    @Test public void prizeChoicesPersistOnSaveOrRunAndCancelDiscardsChanges() throws Exception {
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

            confirm.invoke(activity,List.of(a,b));
            AlertDialog first=ShadowAlertDialog.getLatestAlertDialog();
            List<CheckBox> choices=new ArrayList<>();
            collectChecks(first.getWindow().getDecorView(),choices);
            assertEquals(3,choices.size());
            assertEquals("첫 번째 계정 STOVE 포인트 경품 응모",choices.get(0).getContentDescription());
            assertEquals("두 번째 계정 STOVE 포인트 경품 응모",choices.get(1).getContentDescription());
            assertFalse(choices.get(0).isChecked());
            assertFalse(choices.get(1).isChecked());
            choices.get(0).performClick();
            assertTrue(choices.get(0).isChecked());
            assertFalse(choices.get(1).isChecked());
            first.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();

            confirm.invoke(activity,List.of(a,b));
            AlertDialog second=ShadowAlertDialog.getLatestAlertDialog();
            choices.clear();
            collectChecks(second.getWindow().getDecorView(),choices);
            assertFalse(choices.get(0).isChecked());
            assertFalse(choices.get(1).isChecked());
            choices.get(1).performClick();
            second.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNull(field("queue").get(activity));
            assertEquals(java.util.Set.of(b),accounts.prizeAccounts(List.of(a,b)));

            var schedule=MainActivity.class.getDeclaredMethod("scheduleSettings");
            schedule.setAccessible(true);
            schedule.invoke(activity);
            AlertDialog reservation=ShadowAlertDialog.getLatestAlertDialog();
            choices.clear();
            collectChecks(reservation.getWindow().getDecorView(),choices);
            assertEquals(3,choices.size());
            assertFalse(choices.get(1).isChecked());
            assertTrue(choices.get(2).isChecked());
            choices.get(1).performClick();
            reservation.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertTrue(DailyRun.scheduledQueue(accounts).prize(a));
            assertTrue(DailyRun.scheduledQueue(accounts).prize(b));

            confirm.invoke(activity,List.of(a,b));
            AlertDialog third=ShadowAlertDialog.getLatestAlertDialog();
            choices.clear();
            collectChecks(third.getWindow().getDecorView(),choices);
            assertTrue(choices.get(0).isChecked());
            assertTrue(choices.get(1).isChecked());
            choices.get(0).performClick();
            choices.get(2).setChecked(false);
            field("visible").set(activity,false);
            third.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            RunQueue run=(RunQueue)field("queue").get(activity);
            assertNotNull(run);
            assertFalse(run.prize(a));
            assertTrue(run.prize(b));
            assertEquals(java.util.Set.of(b),accounts.prizeAccounts(List.of(a,b)));
        } finally {
            field("queue").set(activity,null);
            controller.pause().stop().destroy();
        }
    }

    private static void renderPreview(View root,int width,int height,String preview) throws Exception {
        if (preview==null) return;
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bitmap));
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
