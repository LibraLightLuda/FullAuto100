package dev.fullauto.mobile;

import android.content.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.*;
import android.widget.*;
import java.io.FileOutputStream;
import java.util.ArrayList;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=28, qualifiers="ko-w390dp-h800dp-mdpi")
public class AccountStatsTest {
    private static AccountStats sample() throws Exception {
        JSONArray rows=new JSONArray();
        for (int i=1;i<=24;i++) {
            String date=String.format(java.util.Locale.ROOT,"%04d.%02d.18",2023+i/7,1+i%7);
            rows.put(new JSONArray().put(date).put(i%3==0?"카카오페이":i%3==1?"신용카드":"토스페이 + 포인트").put(1000*(i%7+1)));
        }
        rows.put(new JSONArray().put("2026.12.07").put("신용카드").put(89000));
        return new AccountStats(new JSONObject().put("year",2026).put("at",1797334200000L)
            .put("minutes",508539).put("rows",rows).toString());
    }
    @Test public void isolatedSnapshotsSurviveReloadAndResetOnRebindOrDelete() throws Exception {
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        try {
            var prefs=controller.get().getSharedPreferences("stats-test",Context.MODE_PRIVATE);
            Accounts accounts=new Accounts(prefs);
            String first=accounts.add("개인 별명"), other=accounts.add("다른 계정");
            accounts.bind(first,"A",true);
            accounts.bind(other,"B",true);
            accounts.ready(first,true);
            accounts.ready(other,true);
            AccountStats stats=sample();
            assertTrue(accounts.saveStats(first,"A",stats));
            assertFalse(accounts.saveStats(other,"A",stats));
            assertNull(accounts.stats(other));
            accounts=new Accounts(prefs);
            assertEquals(stats.report(),accounts.stats(first).report());
            assertEquals("",accounts.bind(first,"A",true));
            assertNotNull(accounts.stats(first));
            assertFalse(accounts.bind(first,"B",true).isEmpty());
            assertNotNull(accounts.stats(first));
            accounts.bind(first,"C",true);
            assertNull(accounts.stats(first));
            assertFalse(accounts.saveStats(first,"A",stats));
            assertTrue(accounts.saveStats(first,"C",stats));
            accounts.delete(first);
            assertFalse(prefs.contains("stats."+first));
        } finally { controller.pause().stop().destroy(); }
    }
    @Test public void reportIncludesAllTransactionsMonthsAndMethods() throws Exception {
        AccountStats s=sample();
        assertEquals(25,s.charges.size());
        assertEquals(5,s.topMonths().size());
        assertEquals(25,s.months.size());
        assertEquals(89000,s.largest.amount);
        assertEquals(182000,s.total);
        assertEquals(7280,s.average());
        assertEquals("8,475시간 39분",s.hours());
        assertEquals("2026.12.07",s.recent());
        assertEquals("2023.02.18",s.first());
        String text=s.report();
        for (var g:s.months) assertTrue(text.contains(g.key+"  ·  "+AccountStats.won(g.amount)));
        for (var c:s.charges) assertTrue(text.contains(c.date+"  ·  "+c.method+"  ·  "+AccountStats.won(c.amount)));
        var empty=new AccountStats("{\"minutes\":0,\"rows\":[],\"at\":1,\"year\":2026}");
        assertTrue(empty.report().contains("결제 내역 없음"));
        assertThrows(JSONException.class,()->new AccountStats(s.json().replace("2026.12.07","2026.13.07")));
    }
    private static TextView text(View root,String title) {
        ArrayList<View> found=new ArrayList<>();
        root.findViewsWithText(found,title,View.FIND_VIEWS_WITH_TEXT);
        return (TextView)found.stream().filter(v->v instanceof TextView t && title.contentEquals(t.getText()))
            .findFirst().orElseThrow(()->new AssertionError(title));
    }
    private static void layout(LinearLayout root,int width,int height,String name) throws Exception {
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);
        String dir=System.getenv("FULLAUTO_STATS_PREVIEW");
        if (dir!=null && name!=null) {
            Bitmap bmp=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(bmp));
            try (FileOutputStream file=new FileOutputStream(dir+"/"+name+".png")) {
                bmp.compress(Bitmap.CompressFormat.PNG,100,file);
            } finally { bmp.recycle(); }
        }
    }
    @Test public void rendersCachedAccountAndCopiesCompleteText() throws Exception {
        var controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        var metrics=a.getResources().getDisplayMetrics();
        float original=metrics.scaledDensity;
        try {
            Accounts accounts=new Accounts(a.getSharedPreferences("render",Context.MODE_PRIVATE));
            String id=accounts.add("아만 · 본계정");
            accounts.bind(id,"A",true);
            accounts.ready(id,true);
            AccountStats stats=sample();
            accounts.saveStats(id,"A",stats);
            LinearLayout root=a.column(0);
            a.setContentView(root);
            root.setBackgroundColor(MainActivity.BG);
            StatsScreen screen=new StatsScreen(a,root,accounts,id,()->{},()->{});
            screen.open();
            layout(root,390,800,"stats130");
            layout(root,390,1200,"stats-overview");
            text(root,"전체 복사").performClick();
            String copy=a.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString();
            assertEquals(stats.report(),copy);
            assertFalse(copy.contains(accounts.name(id)));
            Intent file=ReportFile.share(a,copy);
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION,file.getFlags());
            var uri=file.getClipData().getItemAt(0).getUri();
            try (var stream=a.getContentResolver().openInputStream(uri)) {
                assertEquals(copy,new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
            }
            ReportFile.purge(a,true);
            text(root,"월별").performClick();
            text(root,"전체 25개월 보기").performClick();
            assertNotNull(text(root,"2023.02  "));
            text(root,"수단").performClick();
            layout(root,390,1120,"stats-methods");
            text(root,"내역").performClick();
            text(root,"다음").performClick();
            assertNotNull(text(root,"최근순  ·  21–25 / 25건"));
            screen.finish(null,"실패");
            assertNotNull(text(root,"실패\n기존 기록을 유지했습니다."));
            metrics.scaledDensity=metrics.density*1.3f;
            screen.open();
            layout(root,320,640,"stats-small");
            for (String key:new String[]{stats.hours(),AccountStats.won(stats.total),"새로고침","전체 복사","공유하기"}) {
                TextView v=text(root,key);
                assertEquals(key,1,v.getLineCount());
                assertTrue(key,v.getLayout().getLineWidth(0)<=v.getWidth()+1);
            }
        } finally {
            metrics.scaledDensity=original;
            controller.pause().stop().destroy();
        }
    }
}
