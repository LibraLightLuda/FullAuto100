package dev.fullauto.mobile;

import android.content.*;
import android.graphics.*;
import android.os.PersistableBundle;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.List;
import static dev.fullauto.mobile.MainActivity.*;
import static dev.fullauto.mobile.AccountStats.*;

final class StatsScreen implements StatsReader.Listener {
    private final MainActivity a;
    private final LinearLayout root;
    private final Accounts accounts;
    private final String id;
    private final Runnable exit,login;
    private AccountStats data;
    private StatsReader reader;
    private StatsSession session;
    private Roster roster;
    private boolean charactersOnly;
    private TextView status;
    private int tab;
    private boolean allMonths;
    private int page;
    private static final int PAGE_SIZE=20;
    private static final int NIGHT=0xff123f39, MINT=0xffbaf4d3, BLUE=0xff3d7199;
    StatsScreen(MainActivity activity,LinearLayout root,Accounts accounts,String id,Runnable exit,Runnable login) {
        a=activity;
        this.root=root;
        this.accounts=accounts;
        this.id=id;
        this.exit=exit;
        this.login=login;
    }
    void open() {
        data=accounts.stats(id);
        roster=accounts.roster(id);
        if (data!=null && roster==null && accounts.ready(id)) refreshRoster();
        else render("");
    }
    void stop() {
        if (reader!=null) reader.close();
        reader=null;
        if (session!=null) session.close();
        session=null;
    }
    void back() { stop(); exit.run(); }
    private void request() { request(false); }
    private void refreshRoster() { request(true); }
    private void request(boolean onlyRoster) {
        if (reader!=null) return;
        if (!accounts.ready(id)) { login.run(); return; }
        charactersOnly=onlyRoster;
        reader=new StatsReader(accounts,id,this);
        render("");
        session=new StatsSession(a,root,()->{stop();render("조회를 중지했습니다.");});
        session.start(parent->reader.start(parent,onlyRoster));
    }
    @Override public void progress(String value) { status.setText(value); }
    @Override public void finish(AccountStats result,String error) {
        stop();
        roster=accounts.roster(id);
        if (result!=null) { data=result; page=0; }
        render(error+(result==null && data!=null && !error.isEmpty()?"\n기존 기록을 유지했습니다.":""));
        if (error.isEmpty()) a.toast(charactersOnly?"원정대 정보를 갱신했습니다.":"계정 정보를 갱신했습니다.");
    }
    private void render(String error) {
        root.removeAllViews();
        LinearLayout bar=a.row();
        bar.setPadding(a.dp(8),a.dp(6),a.dp(12),a.dp(6));
        Button back=a.button("‹",BG,TEAL,this::back);
        back.setTextSize(23);
        back.setPadding(0,0,0,0);
        back.setContentDescription("계정 목록으로");
        bar.addView(back,a.dp(48),a.dp(48));
        LinearLayout heading=a.column(0);
        heading.addView(a.label("계정 정보",16,INK,true));
        TextView name=a.label(accounts.name(id),13,SUB,false);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        heading.addView(name);
        a.flex(bar,heading);
        boolean busy=reader!=null;
        if (busy) bar.addView(a.button("취소",PALE,TEAL,()->{stop();render("");}));
        else if (data!=null) bar.addView(a.button(accounts.ready(id)?"새로고침":"로그인",PALE,TEAL,this::request));
        root.addView(bar);
        ScrollView scroll=new ScrollView(a);
        LinearLayout body=a.column(16);
        body.setPadding(a.dp(16),a.dp(6),a.dp(16),a.dp(18));
        scroll.addView(body);
        a.flex(root,scroll);
        if (busy) {
            status=a.label("계정 확인 중",14,TEAL,true);
            body.addView(status);
            ProgressBar progress=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
            progress.setIndeterminate(true);
            body.addView(progress,-1,a.dp(12));
            a.gap(body,10);
        }
        if (!error.isEmpty()) {
            LinearLayout warning=a.column(12);
            warning.setBackground(a.fill(WARN,12));
            warning.addView(a.label(error,BODY_SP,RED,true));
            warning.addView(a.label(accounts.ready(id)?"다시 시도해도 같은 문제가 생기면 관리에서 로그인을 확인하세요.":"다시 로그인한 뒤 조회하세요.",CAPTION_SP,SUB,false));
            body.addView(warning);
            a.gap(body,12);
        }
        if (data==null) {
            if (busy) return;
            if (roster!=null) addRoster(body);
            LinearLayout intro=a.column(20);
            intro.setBackground(new Sky());
            intro.addView(a.label("LOST ARK",13,MINT,true));
            a.gap(intro,12);
            intro.addView(a.label("나의 플레이 기록",18,WHITE,true));
            a.gap(intro,6);
            intro.addView(a.label("누적 플레이 시간과 STOVE 전체 결제 내역을 확인하세요.",BODY_SP,WHITE,false));
            body.addView(intro);
            a.gap(body,16);
            body.addView(a.label(accounts.ready(id)?"새로고침 전까지 이 기기에 저장한 결과를 보여줍니다.":"관리에서 계정을 연결하면 플레이 기록을 조회할 수 있습니다.",BODY_SP,SUB,false));
            a.gap(body,14);
            body.addView(a.button(accounts.ready(id)?"계정 정보 조회":"로그인 관리",TEAL,WHITE,this::request));
            if (roster==null && accounts.ready(id)) { a.gap(body,10); addRoster(body); }
            return;
        }
        if (!busy) addRoster(body);
        if (roster==null || !roster.updated.equals(data.updated)) {
            body.addView(a.label("계정 통계  ·  "+data.updated,13,SUB,false));
            a.gap(body,8);
        }
        body.addView(hero());
        a.gap(body,12);
        LinearLayout summary=summary();
        body.addView(summary);
        if (data.largest!=null) {
            summary.addView(new PaymentCharts(a,data).create());
            transactions(summary);
            a.gap(body,12);
            LinearLayout panel=a.surface(14);
            body.addView(panel);
            breakdown(panel,scroll);
        }
        LinearLayout foot=a.column(12);
        foot.setBackgroundColor(WHITE);
        TextView note=a.label("전체 공유 시 개별 결제 내역 포함",CAPTION_SP,SUB,false);
        note.setGravity(Gravity.CENTER);
        foot.addView(note);
        a.gap(foot,6);
        LinearLayout actions=a.row();
        a.flex(actions,a.button("요약 복사",TEAL,WHITE,()->export(false)));
        actions.addView(new Space(a),a.dp(8),1);
        Button share=a.button("전체 공유",PALE,TEAL,()->export(true));
        share.setOnLongClickListener(v->{
            try { a.startActivity(Intent.createChooser(ReportFile.share(a,data.report()),"전체 기록 공유")); }
            catch (java.io.IOException | RuntimeException e) { a.toast("파일을 공유하지 못했습니다."); }
            return true;
        });
        a.flex(actions,share);
        foot.addView(actions);
        a.divider(root);
        root.addView(foot);
    }
    private TextView number(String value,int size,int color) {
        TextView t=a.label(value,size,color,true);
        t.setLetterSpacing(-0.02f);
        t.setMaxLines(1);
        t.setAutoSizeTextTypeUniformWithConfiguration(12,size,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        return t;
    }
    private void addRoster(LinearLayout body) {
        a.gap(body,6);
        if (roster==null && !accounts.ready(id)) return;
        body.addView(new RosterPanel(a,roster,this::refreshRoster).create());
        if (roster!=null) {
            LinearLayout row=a.row();
            String stamp=roster.updated+" · 조회";
            a.flex(row,a.label(stamp,13,SUB,false));
            if (accounts.ready(id)) row.addView(a.button("원정대 갱신",BG,TEAL,this::refreshRoster));
            body.addView(row);
            if (roster.unranked>0) body.addView(a.label("전투력 미제공 "+roster.unranked+"명은 순위에서 제외했습니다.",13,SUB,false));
        } else a.gap(body,10);
    }
    private LinearLayout hero() {
        if (roster!=null) {
            LinearLayout play=a.surface(14);
            LinearLayout top=a.compact()?a.column(0):a.row();
            top.addView(a.label("누적 플레이   ",14,TEAL,true));
            TextView duration=number(data.hours(),20,INK);
            duration.setGravity(a.compact()?Gravity.START:Gravity.END);
            if (a.compact()) top.addView(duration); else a.flex(top,duration);
            play.addView(top);
            play.addView(a.label(num(data.minutes)+"분  ·  "+num(data.minutes/1440)+"일",13,SUB,false));
            play.addView(a.label(data.duration()+"  (월 30일)",13,SUB,false));
            return play;
        }
        LinearLayout panel=a.column(18);
        panel.setBackground(new Sky());
        panel.addView(a.label("LOST ARK   /   누적 플레이",13,MINT,true));
        a.gap(panel,8);
        TextView time=number(data.hours(),26,WHITE);
        time.setPadding(0,0,a.compact()?0:a.dp(54),0);
        panel.addView(time);
        panel.addView(a.label(num(data.minutes)+"분  ·  "+num(data.minutes/1440)+"일",14,0xffd1e9dd,false));
        a.gap(panel,14);
        panel.addView(a.label(data.duration(),14,WHITE,true));
        panel.addView(a.label("한 달을 30일로 환산",13,0xffbcdbd1,false));
        return panel;
    }
    private LinearLayout summary() {
        LinearLayout panel=a.surface(16);
        LinearLayout title=a.compact()?a.column(0):a.row();
        TextView caption=a.label("STOVE 전체 결제",SECTION_SP,INK,true);
        if (a.compact()) title.addView(caption); else a.flex(title,caption);
        title.addView(a.label("2017 – "+data.year,13,SUB,false));
        panel.addView(title);
        a.gap(panel,8);
        panel.addView(number(won(data.total),24,TEAL));
        a.gap(panel,10);
        LinearLayout counts=a.row();
        LinearLayout count=metric("결제 건수",num(data.charges.size())+"건");
        LinearLayout average=metric("건당 평균",won(data.average()));
        counts.addView(count,new LinearLayout.LayoutParams(0,-2,2));
        counts.addView(average,new LinearLayout.LayoutParams(0,-2,3));
        panel.addView(counts);
        a.gap(panel,14);
        a.divider(panel);
        if (data.largest==null) {
            a.gap(panel,12);
            panel.addView(a.label("결제 내역이 없습니다.",14,SUB,false));
            return panel;
        }
        return panel;
    }
    private void transactions(LinearLayout panel) {
        a.divider(panel);
        pair(panel,"첫 결제",data.first());
        pair(panel,"최근 결제",data.recent());
        pair(panel,"최대 결제",won(data.largest.amount));
        TextView detail=a.label(data.largest.date+"  ·  "+data.largest.method,13,SUB,false);
        detail.setGravity(Gravity.END);
        panel.addView(detail);
    }
    private LinearLayout metric(String key,String value) {
        LinearLayout col=a.column(0);
        col.addView(a.label(key,13,SUB,false));
        col.addView(number(value,16,INK));
        return col;
    }
    private void pair(LinearLayout panel,String key,String value) {
        a.gap(panel,9);
        if (a.compact() && (key.length()>6 || value.length()>11)) {
            panel.addView(a.label(key,CAPTION_SP,SUB,false));
            panel.addView(a.label(value,BODY_SP,INK,true));
            return;
        }
        LinearLayout row=a.row();
        TextView title=a.label(key+"  ",14,SUB,false);
        title.setMaxWidth((int)(a.getResources().getDisplayMetrics().widthPixels*0.42));
        row.addView(title);
        TextView t=a.label(value,14,INK,true);
        t.setGravity(Gravity.END);
        a.flex(row,t);
        panel.addView(row);
    }

    private void breakdown(LinearLayout panel,ScrollView scroll) {
        panel.removeAllViews();
        panel.addView(a.label("결제 분석",16,INK,true));
        a.gap(panel,10);
        LinearLayout tabs=a.row();
        tabs.setBackground(a.fill(PALE,12));
        String[] labels={"연도","월별","수단","내역"};
        for (int i=0;i<labels.length;i++) {
            int index=i;
            Button t=a.button(labels[i],i==tab?TEAL:PALE,i==tab?WHITE:TEAL,()->{
                tab=index;
                breakdown(panel,scroll);
            });
            t.setSelected(i==tab);
            t.setPadding(0,0,0,0);
            a.flex(tabs,t);
        }
        panel.addView(tabs);
        if (tab==3) {
            int from=page*PAGE_SIZE, end=Math.min(from+PAGE_SIZE,data.charges.size());
            a.gap(panel,10);
            panel.addView(a.label("최근순  ·  "+(from+1)+"–"+end+" / "+num(data.charges.size())+"건",13,SUB,false));
            for (Charge c:data.charges.subList(from,end)) {
                pair(panel,c.date.substring(0,10),won(c.amount));
                panel.addView(a.label(c.date.substring(10).trim()+"  "+c.method,13,SUB,false));
                a.gap(panel,8);
                a.divider(panel);
            }
            LinearLayout nav=a.row();
            for (int dir:new int[]{-1,1}) {
                if (dir<0?from==0:end==data.charges.size()) continue;
                a.flex(nav,a.button(dir<0?"이전":"다음",PALE,TEAL,()->{
                    page+=dir;
                    breakdown(panel,scroll);
                    scroll.post(()->scroll.scrollTo(0,panel.getTop()));
                }));
            }
            panel.addView(nav);
            return;
        }
        List<Group> groups=tab==0?data.years:tab==2?data.methods:allMonths?data.months:data.topMonths();
        a.gap(panel,12);
        panel.addView(a.label((tab==1 && !allMonths?"금액 TOP 5":"전체 "+groups.size()+"개")+"  ·  총액 대비 비중",13,SUB,false));
        for (Group g:groups) {
            pair(panel,g.key+(tab==0?"년":""),won(g.amount));
            a.gap(panel,4);
            LinearLayout track=a.row();
            track.setBackground(a.fill(PALE,4));
            View bar=new View(a);
            bar.setBackground(a.fill(tab==2?BLUE:TEAL,4));
            track.setWeightSum(1);
            track.addView(bar,new LinearLayout.LayoutParams(0,-1,(float)g.amount/data.total));
            track.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            panel.addView(track,-1,a.dp(6));
            a.gap(panel,4);
            panel.addView(a.label(num(g.count)+"건  ·  "+data.percent(g),13,SUB,false));
        }
        if (tab==1) {
            a.gap(panel,10);
            panel.addView(a.button(allMonths?"상위 5개월 보기":"전체 "+data.months.size()+"개월 보기",PALE,TEAL,()->{
                allMonths=!allMonths;
                breakdown(panel,scroll);
                scroll.post(()->scroll.scrollTo(0,panel.getTop()));
            }));
        }
    }
    private void export(boolean send) {
        String report=send?data.report():data.annualReport();
        try {
            if (report.length()>150000) {
                a.toast("긴 기록은 전체 내용을 담은 TXT 파일로 공유합니다.");
                a.startActivity(Intent.createChooser(ReportFile.share(a,report),"전체 기록 공유"));
            } else if (send) {
                Intent intent=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,report);
                a.startActivity(Intent.createChooser(intent,"계정 정보 공유"));
            } else {
                ClipData clip=ClipData.newPlainText("계정 정보",report);
                PersistableBundle flags=new PersistableBundle();
                flags.putBoolean("android.content.extra.IS_SENSITIVE",true);
                clip.getDescription().setExtras(flags);
                a.getSystemService(ClipboardManager.class).setPrimaryClip(clip);
                a.toast("연도별 요약을 복사했습니다.");
            }
        } catch (java.io.IOException | RuntimeException unavailable) { a.toast("전체 기록을 전달하지 못했습니다."); }
    }
    // Compass and orbital lines are decorative, independent of the amount of play.
    private final class Sky extends android.graphics.drawable.Drawable {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas canvas) {
            RectF bounds=new RectF(getBounds());
            float w=bounds.width(),h=bounds.height();
            Path clip=new Path();
            clip.addRoundRect(bounds,a.dp(18),a.dp(18),Path.Direction.CW);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0,0,w,h,NIGHT,0xff21625b,Shader.TileMode.CLAMP));
            canvas.drawPath(clip,paint);
            paint.setShader(null);
            canvas.save();
            canvas.clipPath(clip);
            canvas.translate(w-a.dp(43),h*0.43f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(a.dp(1));
            paint.setColor(0x38c4ffdd);
            for (int r:new int[]{26,41,74,100}) canvas.drawCircle(0,0,a.dp(r),paint);
            canvas.rotate(-26);
            canvas.drawOval(-a.dp(105),-a.dp(19),a.dp(105),a.dp(19),paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xfff6dc96);
            canvas.drawCircle(a.dp(59),-a.dp(16),a.dp(3),paint);
            canvas.drawCircle(-a.dp(37),a.dp(18),a.dp(2),paint);
            canvas.rotate(38);
            for (int i=0;i<4;i++) {
                Path point=new Path();
                point.moveTo(0,-a.dp(i%2==0?21:13));
                point.lineTo(a.dp(5),0);
                point.lineTo(0,a.dp(5));
                point.lineTo(-a.dp(5),0);
                point.close();
                paint.setColor(i%2==0?0xfff9e3a7:MINT);
                canvas.drawPath(point,paint);
                canvas.rotate(90);
            }
            canvas.restore();
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
