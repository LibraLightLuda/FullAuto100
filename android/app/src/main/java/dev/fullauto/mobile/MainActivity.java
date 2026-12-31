package dev.fullauto.mobile;

import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import androidx.webkit.WebViewFeature;
import org.json.JSONArray;
import java.io.IOException;
import java.util.*;

public final class MainActivity extends Activity {
    private static java.lang.ref.WeakReference<MainActivity> currentActivity=new java.lang.ref.WeakReference<>(null);
    static final int BG=0xfff2f6f5, WHITE=0xffffffff, INK=0xff152c2b,
            SUB=0xff485e5b, MUTED=0xff526966, LINE=0xffdbe6e3, PALE=0xffe5f3ef,
            TEAL=0xff096457, RED=0xffa0392f, WARN=0xffffeee9;
    static final int CAPTION_SP=13, BODY_SP=14, SECTION_SP=16, TITLE_SP=18;
    private static final Typeface REGULAR=Typeface.create("sans-serif",Typeface.NORMAL);
    private static final Typeface STRONG=Typeface.create(REGULAR,600,false);
    private Accounts accounts;
    private Shop shop;
    private StatsScreen stats;
    private RunQueue queue;
    private LinearLayout root;
    private String editing;
    private final Map<String,AccountJob> jobs=new LinkedHashMap<>();
    private final Map<String,TextView> stages=new LinkedHashMap<>(), summaries=new LinkedHashMap<>(),
            runBalances=new LinkedHashMap<>();
    private FrameLayout foregroundHost;
    private TextView batchProgress;
    private record RunResult(String name,String status,String summary,List<String> omissions) {}
    private final List<RunResult> results=new ArrayList<>();
    private boolean supported, visible, waiting, finishing, preparing;
    private RunDisplay runDisplay;
    private FrameLayout backgroundPanel;
    private RunService service;
    private ServiceConnection connection;
    private String pendingReport;
    private HeaderArt headerArt;
    private UpdateFlow updates;
    private DailySchedule daily;
    private FirstRunDemo demo;
    private SharedPreferences onboarding;
    private boolean guiding;

    static boolean usingAccount() {
        MainActivity activity=currentActivity.get();
        return activity!=null && (activity.queue!=null || activity.stats!=null || activity.editing!=null);
    }
    static void dailyChanged() {
        MainActivity activity=currentActivity.get();
        if (activity!=null && !usingAccount() && !activity.isFinishing() && !activity.isDestroyed()) activity.dashboard();
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ReportFile.purge(this,false);
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::back);
        }
        root=column(0);
        root.setBackgroundColor(BG);
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        try { supported=WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE); }
        catch (RuntimeException e) { supported=false; }
        daily=new DailySchedule(this);
        currentActivity=new java.lang.ref.WeakReference<>(this);
        onboarding=getSharedPreferences("onboarding",MODE_PRIVATE);
        SharedPreferences profiles=getSharedPreferences("profiles",MODE_PRIVATE);
        boolean existing=!profiles.getString("order","").isEmpty();
        boolean first=!onboarding.getBoolean("seen",false);
        if (existing && first) onboarding.edit().putBoolean("seen",true).apply();
        guiding=onboarding.getBoolean("guide",false);
        if (state!=null && state.getBoolean("replay")) startDemo(true,state.getInt("demoStep"));
        else if (first && !existing) startDemo(false,state==null?0:state.getInt("demoStep"));
        else openHome();
    }

    private void openHome() {
        if (updates==null) updates=new UpdateFlow(this,()->visible && demo==null && !usingAccount() && !DailyRun.active());
        if (supported && accounts==null) accounts=new Accounts(getSharedPreferences("profiles",MODE_PRIVATE),!DailyRun.active());
        daily.ensure();
        if (supported) SessionRefresh.ensure(this);
        dashboard();
    }

    private void startDemo(boolean replay,int index) {
        demo=new FirstRunDemo(this,root,replay,index,()->endDemo(false),()->endDemo(true));
    }

    private void endDemo(boolean completed) {
        if (demo==null) return;
        boolean first=!demo.replay;
        demo=null;
        if (first) {
            guiding=true;
            onboarding.edit().putBoolean("seen",true).putBoolean("guide",true).apply();
        }
        if (updates==null) openHome(); else dashboard();
        if (first && completed && supported && accounts.order.isEmpty()) editName(null);
        if (first && visible) updates.onAppOpen();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (demo!=null) {
            state.putBoolean("replay",demo.replay);
            state.putInt("demoStep",demo.index());
        }
    }

    int dp(int units) {return Math.round(units*getResources().getDisplayMetrics().density);}
    boolean compact() {
        var config=getResources().getConfiguration();
        return config.screenWidthDp<360 || config.fontScale>1.15f;
    }
    LinearLayout column(int pad) {
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(pad),dp(pad),dp(pad),dp(pad));
        return box;
    }
    LinearLayout row() {
        LinearLayout box=column(0);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }
    GradientDrawable fill(int color,int radius) {
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    LinearLayout surface(int padding) {
        LinearLayout box=column(padding);
        GradientDrawable paper=fill(WHITE,16);
        paper.setStroke(dp(1),LINE);
        box.setBackground(paper);
        return box;
    }

    TextView label(String text,int size,int color,boolean strong) {
        TextView view=new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTextLocale(Locale.KOREAN);
        view.setTypeface(strong ? STRONG : REGULAR);
        view.setLineSpacing(dp(2),1.12f);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            view.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY);
        }
        view.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        view.setFontFeatureSettings("tnum");
        return view;
    }

    private android.graphics.drawable.Drawable feedback(int color) {
        var ripple=android.content.res.ColorStateList.valueOf(color==TEAL ? 0x29ffffff : 0x20096457);
        return new android.graphics.drawable.RippleDrawable(ripple,fill(color,12),null);
    }

    Button button(String title,int color,int fg,Runnable action) {
        Button button=new Button(this);
        button.setAllCaps(false);
        button.setText(title);
        button.setTextSize(BODY_SP);
        button.setTextLocale(Locale.KOREAN);
        button.setTextColor(fg);
        button.setTypeface(STRONG);
        button.setBackground(feedback(color));
        button.setMinWidth(dp(48));
        button.setMinimumWidth(dp(48));
        button.setMinimumHeight(dp(48));
        button.setSingleLine(false);
        button.setPadding(dp(10),dp(8),dp(10),dp(8));
        button.setStateListAnimator(null);
        button.setOnClickListener(view->action.run());
        return button;
    }

    private CheckBox choice(String title) {
        CheckBox check=new CheckBox(this);
        check.setText(title);
        check.setTextSize(BODY_SP);
        check.setTextLocale(Locale.KOREAN);
        check.setTextColor(INK);
        check.setTypeface(REGULAR);
        check.setMinHeight(dp(48));
        return check;
    }

    void divider(LinearLayout parent) {
        parent.addView(newSeparator());
    }

    private TextView title(String text,int size) {
        TextView view=label(text,size,INK,true);
        view.setAccessibilityHeading(true);
        return view;
    }

    private TextView position(int number) {
        TextView marker=label(Integer.toString(number),CAPTION_SP,TEAL,true);
        marker.setGravity(Gravity.CENTER);
        marker.setMinWidth(dp(28));
        marker.setMinHeight(dp(28));
        marker.setPadding(dp(4),dp(4),dp(4),dp(4));
        marker.setBackground(fill(PALE,8));
        marker.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return marker;
    }

    void flex(LinearLayout parent,View v) {
        boolean vertical=parent.getOrientation()==LinearLayout.VERTICAL;
        parent.addView(v,new LinearLayout.LayoutParams(vertical?-1:0,vertical?0:-2,1));
    }
    void gap(LinearLayout parent,int height) { parent.addView(new Space(this),-1,dp(height)); }
    void toast(String text) { Toast.makeText(this,text,Toast.LENGTH_LONG).show(); }
    // Long account names and the content scroll together. The actions stay in view.
    AlertDialog.Builder sheet(String heading,LinearLayout body) {
        ScrollView scroll=new ScrollView(this);
        LinearLayout paper=column(0);
        TextView caption=title(heading,TITLE_SP);
        caption.setPadding(dp(16),dp(16),dp(16),0);
        paper.addView(caption);
        paper.addView(body);
        scroll.addView(paper);
        return new AlertDialog.Builder(this).setView(scroll);
    }

    AlertDialog present(AlertDialog.Builder builder) {
        return present(builder.create());
    }

    AlertDialog present(AlertDialog dialog) {
        dialog.show();
        for (int which:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_POSITIVE}) {
            Button b=dialog.getButton(which);
            if (b==null || b.getVisibility()!=View.VISIBLE) continue;
            boolean primary=which==AlertDialog.BUTTON_POSITIVE;
            b.setBackground(feedback(primary?TEAL:WHITE));
            b.setTextColor(primary?WHITE:TEAL);
            b.setTextSize(BODY_SP);
            b.setTypeface(STRONG);
            b.setMinimumHeight(dp(48));
            b.setMinimumWidth(dp(48));
            b.setAllCaps(false);
            b.setSingleLine(false);
            b.setPadding(dp(14),dp(8),dp(14),dp(8));
        }
        return dialog;
    }

    private void info(String title,String message) {
        LinearLayout box=column(16);
        box.addView(label(message,BODY_SP,SUB,false));
        present(sheet(title,box).setPositiveButton("닫기",null));
    }
    private void dismissGuide() {
        guiding=false;
        onboarding.edit().putBoolean("guide",false).apply();
    }

    private LinearLayout hint(String message,java.util.function.Consumer<LinearLayout> close) {
        LinearLayout row=row();
        row.setBackground(fill(PALE,12));
        row.setPadding(dp(10),0,0,0);
        TextView label=label(message,CAPTION_SP,TEAL,true);
        label.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        flex(row,label);
        row.addView(button("안내 닫기",PALE,TEAL,()->{dismissGuide();close.accept(row);}));
        return row;
    }

    private void guideHome(LinearLayout content) {
        LinearLayout box=surface(12);
        boolean connected=!accounts.connected().isEmpty();
        String next=connected?(accounts.selected().isEmpty()?"계정을 체크하세요.":"실행 비용을 확인하세요.")
            :accounts.order.isEmpty()?"계정 추가로 시작하세요.":"로그인을 이어서 연결하세요.";
        box.addView(hint(next,ignored->dashboard()));
        if (connected) {
            gap(box,8);
            box.addView(label("첫 연결 완료",SECTION_SP,TEAL,true));
            if (daily.enabled()) {
                box.addView(label("매일 "+clock(daily.start())+" ~ "+clock(daily.end()),BODY_SP,INK,true));
                box.addView(label(daily.status(),CAPTION_SP,SUB,false));
                box.addView(button("매일 예약 끄기",PALE,TEAL,()->{
                    daily.configure(false,daily.start(),daily.end());
                    dashboard();
                }));
            } else box.addView(label("매일 예약 꺼짐",BODY_SP,SUB,false));
        } else if (!accounts.order.isEmpty()) {
            String id=accounts.order.get(accounts.order.size()-1);
            gap(box,8);
            box.addView(button(accounts.name(id)+" 로그인 계속",TEAL,WHITE,()->login(id)));
        }
        content.addView(box);
        gap(content,8);
    }

    private void dashboard() {
        if (demo!=null) return;
        if (updates!=null) root.post(updates::onFocus);
        root.removeAllViews();
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content=column(16);
        content.setPadding(dp(16),dp(4),dp(16),dp(16));
        scroll.addView(content);
        flex(root,scroll);
        LinearLayout header=row();
        flex(header,title("FullAuto100",TITLE_SP));
        header.addView(button("더보기",BG,TEAL,this::more));
        content.addView(header);
        gap(content,4);
        if (!supported) {
            content.addView(title("WebView 업데이트 필요",TITLE_SP));
            gap(content,8);
            content.addView(label("Android 시스템 WebView를 업데이트한 뒤 다시 여세요. 계정별 프로필을 지원하는 WebView가 필요합니다.",BODY_SP,SUB,false));
            return;
        }

        boolean running=DailyRun.active();
        if (guiding && !running) guideHome(content);
        else content.addView(processOverview());
        gap(content,8);
        LinearLayout plan=surface(0);
        String planStatus=running?"예약 실행 중":daily.status();
        LinearLayout schedule=row();
        schedule.setMinimumHeight(dp(52));
        schedule.setPadding(dp(12),dp(6),dp(12),dp(6));
        schedule.addView(label("예약·응모",BODY_SP,INK,true));
        TextView status=label(planStatus,CAPTION_SP,TEAL,true);
        status.setGravity(Gravity.END);
        status.setPadding(dp(6),0,dp(8),0);
        flex(schedule,status);
        schedule.addView(label("›",TITLE_SP,TEAL,true));
        schedule.setBackground(feedback(WHITE));
        schedule.setContentDescription("예약·응모 설정, "+planStatus);
        schedule.setOnClickListener(v->scheduleSettings());
        plan.addView(schedule);
        if (running) plan.addView(button("예약 실행 중지",WHITE,RED,DailyRun::cancelActive));
        if (!daily.lastResult().isEmpty()) {
            TextView last=label("최근 예약  "+daily.lastResult(),CAPTION_SP,SUB,false);
            last.setPadding(dp(12),0,dp(12),dp(8));
            plan.addView(last);
        }
        content.addView(plan);
        gap(content,8);

        int count=accounts.selected().size();
        LinearLayout actions=row();
        flex(actions,title("내 계정 "+accounts.order.size(),SECTION_SP));
        boolean adding=guiding && accounts.order.isEmpty();
        if (!running) actions.addView(button("계정 추가",adding?TEAL:BG,adding?WHITE:TEAL,()->editName(null)));
        content.addView(actions);
        if (accounts.order.isEmpty()) {
            if (guiding) return;
            LinearLayout empty=surface(16);
            empty.addView(title("첫 STOVE 계정 연결",SECTION_SP));
            gap(empty,6);
            empty.addView(label("계정 추가에서 별명을 정하고 로그인하세요. 플레이크샵으로 돌아와 연결 확인을 누르면 됩니다.",BODY_SP,SUB,false));
            content.addView(empty);
            return;
        }
        for (int i=0;i<accounts.order.size();i++) {
            if (i>0) gap(content,10);
            content.addView(accountRow(accounts.order.get(i),i+1,scroll,running));
        }
        if (running) return;
        LinearLayout footer=column(12);
        footer.setBackgroundColor(WHITE);
        divider(root);
        boolean selectable=!accounts.connected().isEmpty();
        String prompt=selectable?"실행할 계정 선택":"관리에서 로그인하세요";
        Button start=button(count>0?count+"개 계정 실행":prompt,count>0?TEAL:PALE,count>0?WHITE:SUB,
            ()->confirm(accounts.selected()));
        start.setEnabled(count>0);
        start.setTextSize(SECTION_SP);
        start.setMinimumHeight(dp(52));
        footer.addView(start);
        root.addView(footer);
    }

    private void more() {
        LinearLayout body=column(16);
        AlertDialog dialog=sheet("더보기",body).setNegativeButton("닫기",null).create();
        if (supported) menuButton(body,dialog,"기록 저장",this::exportLogs);
        menuButton(body,dialog,"업데이트 확인",()->updates.check(true));
        menuButton(body,dialog,"도움말",this::help);
        present(dialog);
    }

    private void scheduleSettings() {
        LinearLayout box=column(16);
        if (DailyRun.active()) box.addView(label("예약 실행 중입니다. 변경 사항은 다음 실행부터 적용됩니다.",CAPTION_SP,TEAL,true));
        CheckBox enabled=choice("매일 자동 실행");
        enabled.setChecked(daily.enabled());
        box.addView(enabled);
        int[] times={daily.start(),daily.end()};
        LinearLayout timeRow=row();
        Button from=button("시작 "+clock(times[0]),PALE,TEAL,()->{});
        Button to=button("종료 "+clock(times[1]),PALE,TEAL,()->{});
        from.setOnClickListener(v->chooseTime(times,0,"시작",from));
        to.setOnClickListener(v->chooseTime(times,1,"종료",to));
        flex(timeRow,from);
        timeRow.addView(new Space(this),dp(8),1);
        flex(timeRow,to);
        box.addView(timeRow);
        gap(box,8);
        box.addView(label("매일 이 시간대에 한 번 실행합니다. 두 시각이 같으면 그때 실행합니다.",CAPTION_SP,SUB,false));
        gap(box,8);
        box.addView(label("전체 연결 계정 · 최대 "+RunQueue.PARALLEL_LIMIT+"개씩",BODY_SP,INK,true));
        box.addView(label("미션과 슬롯 후 뽑기에 계정당 최대 3,000 플레이크를 사용합니다.",CAPTION_SP,SUB,false));
        if (!daily.permitted()) {
            gap(box,8);
            box.addView(label("예약을 켜려면 저장 후 알람 및 리마인더 권한을 허용하세요.",CAPTION_SP,RED,true));
        }
        gap(box,12);
        divider(box);
        CheckBox refresh=choice("로그인 상태 주기적으로 확인");
        refresh.setChecked(SessionRefresh.enabled(this));
        box.addView(refresh);
        box.addView(label("예약과 별도로 90~210분마다 로그인 상태와 잔액을 확인합니다. 절전 중에는 늦어질 수 있습니다.",CAPTION_SP,SUB,false));
        gap(box,12);
        divider(box);
        gap(box,12);
        box.addView(title("계정별 경품 응모",SECTION_SP));
        List<String> ids=accounts.connected();
        Set<String> prizes=accounts.prizeAccounts(ids);
        if (ids.isEmpty()) {
            box.addView(label("홈에서 계정을 연결한 뒤 응모할 계정을 선택하세요.",BODY_SP,SUB,false));
        } else {
            gap(box,6);
            box.addView(label("매일 예약에 적용 · 기본값은 미응모",CAPTION_SP,SUB,false));
            gap(box,6);
            box.addView(label("계정당 최대 1회 응모합니다. 플레이크샵에 표시된 비용이 추가로 듭니다.",CAPTION_SP,RED,true));
            gap(box,12);
            addPrizeOptions(box,ids,prizes);
        }
        present(sheet("예약·응모",box)
            .setNegativeButton("취소",null)
            .setPositiveButton("저장",(dialog,which)->{
                accounts.savePrizeAccounts(ids,prizes);
                SessionRefresh.configure(this,refresh.isChecked());
                daily.configure(enabled.isChecked(),times[0],times[1]);
                dashboard();
                if (enabled.isChecked() && !daily.permitted()) {
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            android.net.Uri.parse("package:"+getPackageName())));
                    } catch (ActivityNotFoundException unavailable) {
                        toast("시스템 설정의 알람 및 리마인더에서 권한을 허용하세요.");
                    }
                }
            }));
    }

    private static String clock(int minute) { return String.format(Locale.KOREA,"%02d:%02d",minute/60,minute%60); }

    private void chooseTime(int[] times,int index,String title,Button button) {
        int minute=times[index];
        new TimePickerDialog(this,(picker,hour,minutes)->{
            times[index]=hour*60+minutes;
            button.setText(String.format(Locale.KOREA,"%s %s",title,clock(times[index])));
        },minute/60,minute%60,true).show();
    }

    private boolean dailyBusy() {
        if (!DailyRun.active()) return false;
        toast("예약 실행이 진행 중입니다.");
        return true;
    }

    private View newSeparator() {
        View line=new View(this);
        line.setBackgroundColor(LINE);
        line.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(1)));
        return line;
    }

    private LinearLayout processOverview() {
        LinearLayout card=surface(0);
        card.setClipToOutline(true);
        FrameLayout hero=new FrameLayout(this);
        hero.setMinimumHeight(dp(compact()?72:88));
        if (headerArt==null) headerArt=new HeaderArt(getResources());
        hero.setBackground(headerArt);

        LinearLayout copyRow=row();
        copyRow.setPadding(dp(14),dp(8),dp(8),dp(8));
        LinearLayout copy=column(0);
        copy.setGravity(Gravity.CENTER_VERTICAL);
        copy.addView(label("STOVE 플레이크샵",CAPTION_SP,0xff295259,true));
        gap(copy,4);
        TextView heading=label("계정 자동 처리",TITLE_SP,0xff133239,true);
        heading.setAccessibilityHeading(true);
        copy.addView(heading);
        copyRow.addView(copy,new LinearLayout.LayoutParams(0,-2,3));
        copyRow.addView(new Space(this),new LinearLayout.LayoutParams(0,1,2));
        hero.addView(copyRow,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_VERTICAL));
        card.addView(hero,-1,-2);

        LinearLayout steps=row();
        steps.setPadding(dp(8),dp(8),dp(8),dp(8));
        String[] names={"미션","슬롯","100 뽑기"};
        StageGlyph.Kind[] glyphs=StageGlyph.Kind.values();
        for (int index=0; index<names.length; index++) {
            if (index>0) {
                TextView arrow=label("›",SECTION_SP,MUTED,false);
                arrow.setGravity(Gravity.CENTER);
                arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                steps.addView(arrow,dp(12),-2);
            }
            LinearLayout step=row();
            step.setGravity(Gravity.CENTER);
            step.addView(new StageGlyph(this,glyphs[index],TEAL),dp(16),dp(16));
            TextView name=label(names[index],CAPTION_SP,INK,true);
            name.setPadding(dp(3),0,0,0);
            name.setGravity(Gravity.CENTER);
            step.addView(name,-2,-2);
            steps.addView(step,new LinearLayout.LayoutParams(0,-2,index==2?1.4f:1f));
        }
        card.addView(steps);
        return card;
    }

    private LinearLayout accountRow(String id,int number,ScrollView scroll,boolean running) {
        boolean ready=accounts.ready(id);
        LinearLayout card=surface(12);
        card.setPadding(dp(12),dp(4),dp(12),dp(10));
        LinearLayout top=row();
        CheckBox check=choice("");
        check.setMinimumWidth(dp(48));
        check.setChecked(accounts.enabled(id));
        check.setEnabled(ready && !running);
        check.setContentDescription(accounts.name(id)+" 실행 선택");
        check.setOnCheckedChangeListener((view,checked)->{
            int offset=scroll.getScrollY();
            accounts.enable(id,checked);
            dashboard();
            ScrollView next=(ScrollView)root.getChildAt(0);
            next.post(()->next.scrollTo(0,offset));
        });
        top.addView(check);
        TextView name=title(number+". "+accounts.name(id),SECTION_SP);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(0,0,dp(6),0);
        flex(top,name);
        TextView connection=label(ready?"연결됨":"연결 전",CAPTION_SP,ready?TEAL:RED,true);
        connection.setPadding(dp(8),dp(3),dp(8),dp(3));
        connection.setBackground(fill(ready?PALE:WARN,8));
        top.addView(connection);
        card.addView(top);
        if (ready || accounts.flakeBalance(id)!=null) {
            String[] balance=flakeText(id).split("\\n",2);
            card.addView(label(balance[0],SECTION_SP,TEAL,true));
            if (balance.length>1) card.addView(label(balance[1],CAPTION_SP,SUB,false));
            else if (!running) card.addView(label("관리 → 플레이크 새로고침",CAPTION_SP,SUB,false));
        }
        if (!ready) card.addView(label(running?"예약 종료 후 관리에서 로그인하세요.":"관리에서 로그인 후 연결을 확인하세요.",CAPTION_SP,RED,false));
        String latest=accounts.logs(id).optString(0,"");
        String result=latest.isEmpty()?"실행 기록 없음":"최근  "+latest.split("\n",2)[0].replace("    "," · ");
        card.addView(label(result,CAPTION_SP,result.contains("확인 필요")?RED:SUB,false));
        List<String> omissions=accounts.latestOmissions(id);
        if (!omissions.isEmpty()) {
            gap(card,6);
            Button missing=button("마지막 실행 누락 "+omissions.size()+"개",WARN,RED,
                ()->info(accounts.name(id)+" · 마지막 실행 누락",String.join("\n",omissions)));
            card.addView(missing);
        }
        if (!running) {
            gap(card,8);
            LinearLayout actions=row();
            Button details=button("계정 정보",PALE,TEAL,()->showStats(id));
            details.setContentDescription(accounts.name(id)+" 계정 정보");
            flex(actions,details);
            actions.addView(new Space(this),dp(8),1);
            Button manage=button("관리",PALE,TEAL,()->menu(id));
            manage.setContentDescription(accounts.name(id)+" 관리");
            flex(actions,manage);
            card.addView(actions);
        }
        return card;
    }

    private void help() {
        LinearLayout body=column(16);
        AlertDialog dialog=sheet("도움말",body).setPositiveButton("닫기",null).create();
        body.addView(button("체험 다시 보기",TEAL,WHITE,()->{
            dialog.dismiss();
            startDemo(true,0);
        }));
        gap(body,12);
        tip(body,"계정 연결","계정 추가에서 별명을 정하고 STOVE에 로그인하세요. 샵으로 돌아와 연결 확인을 누릅니다. 같은 회원은 중복으로 연결하거나 실행할 수 없습니다.");
        tip(body,"선택과 실행","체크한 계정을 목록 순서로 최대 3개씩 진행합니다. 오류가 나도 다음 계정을 처리합니다. 관리에서 개별 실행과 순서 변경이 가능합니다.");
        tip(body,"예약과 경품 응모","예약은 연결된 모든 계정에 적용됩니다. 응모는 수동 실행 확인창 또는 예약·응모에서 계정별로 선택하며 추가 비용이 듭니다.");
        tip(body,"잠금과 중지","잠금 실행 중 표시가 나오면 화면을 꺼도 됩니다. 화면 유지 모드에서는 앱을 열어 두세요. 이미 보낸 요청은 취소되지 않습니다. 다시 실행하기 전에 관리에서 최근 기록을 확인하세요.");
        tip(body,"로그인과 기록","이 기기에 계정별 웹 데이터와 최근 5회 기록을 저장합니다. STOVE 세션이 만료되면 관리 → 로그인 관리에서 다시 연결하세요.");
        body.addView(label("FullAuto100 "+BuildConfig.VERSION_NAME+" · 비공식 앱",CAPTION_SP,MUTED,false));
        present(dialog);
    }

    private void tip(LinearLayout body,String heading,String detail) {
        body.addView(label(heading,SECTION_SP,TEAL,true));
        gap(body,4);
        body.addView(label(detail,BODY_SP,SUB,false));
        gap(body,16);
    }

    private void exportLogs() {
        if (accounts==null || accounts.order.isEmpty()) {toast("홈에서 계정을 추가한 뒤 기록을 저장하세요.");return;}
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json").putExtra(Intent.EXTRA_TITLE,"FullAuto100-recent.json");
        try {startActivityForResult(intent,8);}
        catch(ActivityNotFoundException e) {toast("저장 위치를 선택할 수 없습니다.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (updates!=null) updates.activityResult(request);
        if (request!=8 || result!=RESULT_OK || data==null || data.getData()==null || accounts==null) return;
        try (java.io.OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")) {
            org.json.JSONObject records=new org.json.JSONObject();
            for(String id:accounts.order) records.put(accounts.name(id),accounts.logs(id));
            out.write(records.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            toast("최근 기록을 저장했습니다.");
        } catch(Exception e) {toast("기록을 저장하지 못했습니다. 다른 저장 위치를 선택하세요.");}
    }
    private void editName(String id) {
        EditText input=new EditText(this);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setHint("예) 주 계정");
        input.setSingleLine();
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        if (id!=null) input.setText(accounts.name(id));
        LinearLayout body=column(16);
        input.setMinHeight(dp(48));
        input.setTextSize(SECTION_SP);
        body.addView(input);
        if (guiding && id==null) {
            body.addView(hint("별명을 입력하세요.",body::removeView));
        } else body.addView(label("비밀번호 대신 별명만 입력하세요.",CAPTION_SP,SUB,false));
        if (id==null && daily.enabled()) {
            gap(body,10);
            body.addView(label(guiding?"매일 예약 켜짐 · 최대 3,000 플레이크":"연결 후 매일 뽑기에 최대 3,000 플레이크가 사용됩니다. 홈의 예약·응모에서 끌 수 있습니다.",CAPTION_SP,TEAL,true));
        }
        AlertDialog dialog=present(sheet("계정 별명",body)
            .setNegativeButton("취소",null).setPositiveButton(id==null?"로그인":"저장",null));
        dialog.getButton(-1).setOnClickListener(v->{
            if (dailyBusy()) { dialog.dismiss(); return; }
            String name=input.getText().toString().trim();
            if (name.isEmpty()) { input.setError("별명을 입력하세요."); return; }
            for (String other:accounts.order) if (!other.equals(id) && name.equalsIgnoreCase(accounts.name(other))) {
                input.setError("이미 사용 중인 별명입니다."); return;
            }
            dialog.dismiss();
            if (id==null) login(accounts.add(name));
            else { accounts.rename(id,name); dashboard(); }
        });
    }
    private void showStats(String id) {
        if (dailyBusy()) return;
        SessionRefresh.interrupt();
        int offset=root.getChildAt(0).getScrollY();
        stats=new StatsScreen(this,root,accounts,id,()->{
            stats=null;
            dashboard();
            View list=root.getChildAt(0);
            list.post(()->list.scrollTo(0,offset));
        },()->{ stats=null; login(id); });
        stats.open();
    }

    private String flakeText(String id) {
        Accounts.FlakeBalance balance=accounts.flakeBalance(id);
        if (balance==null) return "보유 플레이크 · 확인 전";
        String checked=new java.text.SimpleDateFormat("yyyy.MM.dd HH:mm",Locale.KOREA)
            .format(new Date(balance.checkedAt()));
        return String.format(Locale.KOREA,"보유 플레이크 %,d\n%s 확인",balance.amount(),checked);
    }

    private void menu(String id) {
        if (dailyBusy()) return;
        LinearLayout box=column(16);
        AlertDialog dialog=sheet(accounts.name(id),box).setNegativeButton("닫기",null).create();
        if (accounts.ready(id)) {
            box.addView(button("이 계정만 실행",TEAL,WHITE,()->{
                dialog.dismiss();
                confirm(Collections.singletonList(id));
            }));
            gap(box,12);
            box.addView(label("조회",CAPTION_SP,SUB,true));
            gap(box,6);
            action(box,dialog,"플레이크 새로고침",()->refreshFlakes(id));
        }
        action(box,dialog,"최근 5회 기록",()->history(id));
        gap(box,8);
        divider(box);
        gap(box,10);
        box.addView(label("계정 편집",CAPTION_SP,SUB,true));
        gap(box,6);
        action(box,dialog,"로그인 관리",()->login(id));
        action(box,dialog,"별명 변경",()->editName(id));
        int index=accounts.order.indexOf(id);
        if (index>0) action(box,dialog,"위로 이동",()->{accounts.move(id,-1);dashboard();});
        if (index<accounts.order.size()-1) action(box,dialog,"아래로 이동",()->{accounts.move(id,1);dashboard();});
        gap(box,8);
        box.addView(button("계정 삭제",WARN,RED,()->{dialog.dismiss();removeAccount(id);}));
        present(dialog);
    }

    private void action(LinearLayout section,AlertDialog dialog,String name,Runnable task) {
        menuButton(section,dialog,name,()->{ if (!dailyBusy()) task.run(); });
    }

    private void menuButton(LinearLayout section,AlertDialog dialog,String name,Runnable task) {
        Button item=button(name,PALE,TEAL,()->{
            dialog.dismiss();
            task.run();
        });
        item.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        section.addView(item);
        gap(section,4);
    }

    private void removeAccount(String id) {
        LinearLayout body=column(16);
        body.addView(label("이 기기에서 연결과 기록을 지웁니다. 사용 중인 웹 프로필은 앱을 다시 시작할 때 삭제됩니다. STOVE 회원 자격은 유지됩니다.",BODY_SP,SUB,false));
        AlertDialog dialog=present(sheet(accounts.name(id)+" 삭제",body)
            .setNegativeButton("취소",null).setPositiveButton("삭제",(a,b)->{
                if (dailyBusy()) return;
                SessionRefresh.interrupt();
                accounts.delete(id);
                SessionRefresh.ensure(this);
                ReportFile.purge(this,true);
                dashboard();
            }));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setBackground(feedback(RED));
    }

    private void refreshFlakes(String id) {
        SessionRefresh.interrupt();
        editing=id;
        root.removeAllViews();
        LinearLayout header=column(16);
        LinearLayout bar=row();
        flex(bar,title(accounts.name(id),TITLE_SP));
        bar.addView(button("닫기",BG,SUB,this::leaveLogin));
        header.addView(bar);
        TextView status=label("플레이크샵에서 최신 잔액 확인 중",BODY_SP,TEAL,true);
        header.addView(status);
        root.addView(header);
        FrameLayout panel=new FrameLayout(this);
        flex(root,panel);
        try {
            shop=new Shop(panel,id,Shop.Mode.BALANCE,false,new Shop.Listener() {
                public String authorize(String member) {
                    return accounts.matches(id,member) ? "" : "연결된 계정을 로그인 관리에서 다시 확인하세요.";
                }
                public void balance(String member,long amount) {
                    accounts.saveFlakeBalance(id,member,amount,System.currentTimeMillis());
                }
                public void show(String stage,String ignored) { status.setText(stage); }
                public void result(String result,String message) {
                    if (!id.equals(editing)) return;
                    leaveLogin();
                    toast(result.equals("ready")?"플레이크 잔액을 갱신했습니다.":message);
                }
            });
        } catch (IOException | RuntimeException e) {
            leaveLogin();
            toast("웹 프로필을 열지 못했습니다. 관리에서 로그인을 확인하세요.");
        }
    }
    private void history(String id) {
        JSONArray logs=accounts.logs(id);
        List<String> lines=new ArrayList<>();
        for (int i=0;i<logs.length();i++) lines.add(logs.optString(i));
        info(accounts.name(id)+"  ·  최근 기록",lines.isEmpty()?"아직 기록이 없습니다. 홈에서 계정을 선택하고 실행하세요.":String.join("\n\n",lines));
    }
    private void login(String id) {
        if (dailyBusy()) return;
        SessionRefresh.interrupt();
        try {
            loginScreen(id,()->shop.home(),()->shop.verify(),
                (panel,listener)->shop=new Shop(panel,id,Shop.Mode.LOGIN,false,listener));
        } catch (IOException|RuntimeException e) {leaveLogin();toast("웹 프로필을 열지 못했습니다.");}
    }

    interface LoginPanel {
        void open(FrameLayout frame,Shop.Listener listener) throws IOException;
    }

    void loginScreen(String id,Runnable home,Runnable verify,LoginPanel loginPanel) throws IOException {
        editing=id;
        root.removeAllViews();
        LinearLayout header=column(12);
        LinearLayout bar=row();
        LinearLayout titles=column(0);
        TextView account=title(accounts.name(id),SECTION_SP);
        account.setSingleLine();
        account.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titles.addView(account);
        flex(bar,titles);
        bar.addView(button("닫기",BG,SUB,this::leaveLogin));
        header.addView(bar);
        TextView host=label("reward.onstove.com",CAPTION_SP,SUB,false);
        titles.addView(host);
        LoginSteps steps=new LoginSteps(this,home,verify,this::dismissGuide);
        steps.attach(header,guiding);
        ScrollView controls=new ScrollView(this) {
            @Override protected void onMeasure(int width,int height) {
                // Keep the web content usable with a keyboard or a short landscape window.
                super.onMeasure(width,MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(height)*3/5,MeasureSpec.AT_MOST));
            }
        };
        controls.addView(header);
        root.addView(controls,-1,-2);
        divider(root);
        FrameLayout panel=new FrameLayout(this);
        flex(root,panel);
        loginPanel.open(panel,new Shop.Listener() {
                public String authorize(String member) {
                    String result=accounts.bind(id,member,true);
                    if (result.isEmpty() && !accounts.hasStats(id)) ReportFile.purge(MainActivity.this,true);
                    return result;
                }
                public void balance(String member,long amount) {
                    accounts.saveFlakeBalance(id,member,amount,System.currentTimeMillis());
                }
                public void show(String stage,String ignored) {
                    host.setText(stage);
                    if (stage!=null && (stage.contains(" ") || stage.startsWith("이미"))) steps.retry();
                    if (stage!=null && stage.startsWith("이미 ‘")) toast(stage);
                }
                public void loginDetected() { steps.signedIn(); }
                public void result(String status,String message) {
                    if (!id.equals(editing)) return;
                    if (status.equals("ready")) {
                        accounts.ready(id,true);
                        SessionRefresh.ensure(MainActivity.this);
                    }
                    leaveLogin();
                    toast(status.equals("ready")?"플레이크샵 연결을 확인했습니다.":message);
                }
        });
    }
    private void leaveLogin() { editing=null; dispose(); dashboard(); }
    private void dispose() {
        if (shop!=null) {shop.dispose();shop=null;}
    }

    private void addPrizeOptions(LinearLayout box,List<String> ids,Set<String> prizeAccounts) {
        for (int index=0; index<ids.size(); index++) {
            String id=ids.get(index);
            LinearLayout line=row();
            line.addView(position(index+1));
            line.addView(new Space(this),dp(8),1);
            LinearLayout account=column(0);
            account.addView(label(accounts.name(id),BODY_SP,INK,true));
            CheckBox prize=choice("STOVE 포인트 경품 응모");
            prize.setChecked(prizeAccounts.contains(id));
            prize.setContentDescription(accounts.name(id)+" STOVE 포인트 경품 응모");
            prize.setOnCheckedChangeListener((view,checked)->{
                if (checked) prizeAccounts.add(id);
                else prizeAccounts.remove(id);
            });
            account.addView(prize);
            flex(line,account);
            box.addView(line);
            if (index+1<ids.size()) divider(box);
        }
    }
    private void confirm(List<String> ids) {
        if (ids.isEmpty() || queue!=null || dailyBusy()) return;
        Set<String> prizes=new HashSet<>();
        LinearLayout box=column(16);
        LinearLayout cost=column(12);
        cost.setBackground(fill(PALE,12));
        cost.addView(label("뽑기 비용 · 계정당 최대",CAPTION_SP,SUB,true));
        cost.addView(label("3,000 플레이크",TITLE_SP,TEAL,true));
        cost.addView(label("1회 100 플레이크 · 최대 30회",CAPTION_SP,SUB,false));
        box.addView(cost);
        gap(box,12);
        gap(box,10);
        CheckBox background=choice("화면 잠금 중에도 실행");
        background.setChecked(true);
        box.addView(background);
        divider(box);
        gap(box,12);
        box.addView(label("이번 실행의 경품 응모",SECTION_SP,INK,true));
        box.addView(label("체크한 계정만 최대 1회 응모하며, 플레이크가 추가로 사용됩니다.",CAPTION_SP,RED,false));
        box.addView(label("실행 순서 · 최대 "+RunQueue.PARALLEL_LIMIT+"개씩 동시 실행",CAPTION_SP,SUB,true));
        addPrizeOptions(box,ids,prizes);
        present(sheet(ids.size()+"개 계정 실행 확인",box)
            .setNegativeButton("취소",null).setPositiveButton("실행 시작",(d,i)->{
                if (dailyBusy() || queue!=null) return;
                SessionRefresh.interrupt();
                if (guiding) dismissGuide();
                results.clear();
                queue=new RunQueue(ids,prizes,RunQueue.PARALLEL_LIMIT);
                keepAwake(true);
                if (background.isChecked()) prepareBackground();
                else next();
            }));
    }

    private void keepAwake(boolean active) {
        root.setKeepScreenOn(active);
        if (active) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void prepareBackground() {
        RunQueue run=queue;
        preparing=true;
        root.removeAllViews();
        LinearLayout box=column(20);
        box.addView(title("잠금 실행 준비 중",TITLE_SP));
        gap(box,8);
        box.addView(label("잠금 실행 중 표시가 나타날 때까지 앱을 열어 두세요.",BODY_SP,SUB,false));
        gap(box,12);
        box.addView(button("전체 중지",WHITE,RED,this::stop));
        root.addView(box);
        Intent intent=new Intent(this,RunService.class);
        ServiceConnection pending=new ServiceConnection() {
            public void onServiceConnected(ComponentName name,android.os.IBinder binder) {
                if (queue!=run || connection!=this || !preparing) return;
                service=((RunService.Connection)binder).service();
                if (!service.attach(()->{ if (queue==run) stop(); })) {
                    fallback();
                    return;
                }
                try {
                    runDisplay=new RunDisplay();
                    backgroundPanel=runDisplay.open(MainActivity.this,()->{if (queue==run) stop();});
                } catch (RuntimeException unsupported) {
                    fallback();
                    return;
                }
                preparing=false;
                next();
            }
            public void onServiceDisconnected(ComponentName name) {
                if (queue==run && connection==this) stop();
            }
        };
        try {
            startForegroundService(intent);
            if (!bindService(intent,pending,BIND_AUTO_CREATE)) {
                fallback();
                return;
            }
            connection=pending;
            root.postDelayed(()->{ if (queue==run && preparing) fallback(); },5000);
        } catch (RuntimeException unavailable) {
            fallback();
        }
    }

    private void closeBackground() {
        preparing=false;
        backgroundPanel=null;
        if (runDisplay!=null) { runDisplay.close(); runDisplay=null; }
        if (service!=null) { service.finishRun(); service=null; }
        if (connection!=null) {
            unbindService(connection);
            connection=null;
        }
        stopService(new Intent(this,RunService.class));
    }

    private void fallback() {
        closeBackground();
        toast("잠금 실행을 준비할 수 없어 화면 유지 모드로 전환합니다.");
        next();
    }

    private final class AccountJob {
        final FrameLayout panel;
        Shop worker;
        String summary="";
        AccountJob(FrameLayout panel) { this.panel=panel; }
        void close() {
            if (worker!=null) worker.dispose();
            if (panel.getParent() instanceof ViewGroup owner) owner.removeView(panel);
        }
    }
    private void showRun(RunQueue run) {
        root.removeAllViews();
        foregroundHost=new FrameLayout(this);
        LinearLayout overlay=column(0);
        overlay.setBackgroundColor(BG);
        LinearLayout header=row();
        header.setPadding(dp(16),dp(12),dp(16),dp(12));
        LinearLayout titleBox=column(0);
        titleBox.addView(title("실행 중",TITLE_SP));
        batchProgress=label("",CAPTION_SP,TEAL,true);
        titleBox.addView(batchProgress);
        flex(header,titleBox);
        header.addView(button("전체 중지",WHITE,RED,this::stop));
        overlay.addView(header);
        TextView modeLabel=label(backgroundPanel!=null?"잠금 실행 중 · 화면을 꺼도 됩니다.":"화면 유지 모드 · 앱을 열어 두세요.",CAPTION_SP,SUB,true);
        modeLabel.setPadding(dp(16),dp(10),dp(16),dp(10));
        modeLabel.setBackgroundColor(PALE);
        overlay.addView(modeLabel);
        ScrollView scroll=new ScrollView(this);
        LinearLayout list=column(16);
        for (String id:run.ids()) {
            LinearLayout card=surface(12);
            card.addView(title(accounts.name(id),SECTION_SP));
            gap(card,6);
            TextView stage=label("대기",BODY_SP,TEAL,true);
            TextView details=label("",CAPTION_SP,SUB,false);
            TextView balance=label(flakeText(id),CAPTION_SP,TEAL,true);
            card.addView(stage);
            card.addView(details);
            card.addView(balance);
            stages.put(id,stage);
            summaries.put(id,details);
            runBalances.put(id,balance);
            list.addView(card);
            gap(list,8);
        }
        scroll.addView(list);
        flex(overlay,scroll);
        foregroundHost.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
        flex(root,foregroundHost);
        updateProgress(run);
    }
    private void updateProgress(RunQueue run) {
        if (batchProgress!=null) batchProgress.setText(String.format(Locale.KOREA,"진행 %d개 · 종료 %d / %d",jobs.size(),run.completed(),run.ids().size()));
    }

    private void next() {
        RunQueue run=queue;
        if (run==null || preparing) return;
        if (run.active().isEmpty()) {finishQueue("병렬 실행 결과");return;}
        if (!visible && backgroundPanel==null) {waiting=true;return;}
        waiting=false;
        if (foregroundHost==null) showRun(run);
        for (String id:run.active()) {
            if (jobs.containsKey(id)) continue;
            if (service!=null) {
                try { service.account(run.completed()+" / "+run.ids().size()+" 처리 종료"); }
                catch (RuntimeException unavailable) { stop();return; }
            }
            openAccount(run,id);
        }
        if (run==queue) updateProgress(run);
    }
    private void openAccount(RunQueue run,String id) {
        boolean virtual=backgroundPanel!=null;
        FrameLayout host=virtual?backgroundPanel:foregroundHost;
        FrameLayout panel=new FrameLayout(host.getContext());
        // Each WebView has a full viewport. The status overlay stays in front in foreground mode.
        host.addView(panel,virtual?host.getChildCount():0,new FrameLayout.LayoutParams(-1,-1));
        AccountJob job=new AccountJob(panel);
        jobs.put(id,job);
        accounts.start(id);
        stages.get(id).setText("플레이크샵 연결 중");
        Shop.Listener listener=new Shop.Listener() {
            private boolean current() { return run==queue && jobs.get(id)==job; }
            public String authorize(String member) {
                if (!current()) return "실행이 종료되었습니다.";
                String reason=accounts.bind(id,member,false);
                if (!reason.isEmpty()) { accounts.ready(id,false);return reason; }
                return run.claim(id,member)?"":"이번 실행에서 이미 처리한 계정입니다.";
            }
            public void show(String text,String progress) {
                if (!current()) return;
                stages.get(id).setText(text);
                if (!progress.isEmpty()) {
                    job.summary=progress;
                    summaries.get(id).setText(progress);
                }
            }
            public void balance(String member,long amount) {
                if (current() && accounts.saveFlakeBalance(id,member,amount,System.currentTimeMillis())) {
                    runBalances.get(id).setText(flakeText(id));
                }
            }
            public void result(String status,String details) {
                result(status,details,List.of());
            }
            public void result(String status,String details,List<String> omissions) {
                if (!current() || !run.advance(id)) return;
                String title=switch(status) {
                    case "complete" -> "완료";
                    case "partial" -> "일부 미완료";
                    case "stopped" -> "중지";
                    default -> "확인 필요";
                };
                finishAccount(id,job,title,details,omissions);
                updateProgress(run);
                root.post(()->{if (run==queue) next();});
            }
        };
        try { job.worker=new Shop(panel,id,Shop.Mode.AUTOMATIC,run.prize(id),listener); }
        catch (IOException|RuntimeException e) { listener.result("error","이 계정의 웹 프로필을 열지 못했습니다."); }
    }
    private void finishAccount(String id,AccountJob job,String title,String details) {
        finishAccount(id,job,title,details,List.of());
    }
    private void finishAccount(String id,AccountJob job,String title,String details,List<String> omissions) {
        jobs.remove(id);
        String balance=flakeText(id);
        accounts.record(id,title,job.summary+"\n"+balance+"\n"+details,omissions);
        String summary=(job.summary.isBlank()?"":job.summary+"\n")
            +(details.isBlank()?"":details+"\n")+balance;
        results.add(new RunResult(accounts.name(id),title,summary,omissions));
        if (stages.containsKey(id)) {
            stages.get(id).setText(title);
            if (!"완료".equals(title)) stages.get(id).setTextColor(RED);
        }
        if (summaries.containsKey(id) && job.summary.isEmpty()) summaries.get(id).setText(details);
        job.close();
    }
    private void stop() {
        if (queue==null) return;
        queue.stop();
        for (String id:new ArrayList<>(jobs.keySet())) {
            finishAccount(id,jobs.get(id),"중지","이미 요청한 작업은 반영될 수 있습니다.");
        }
        finishQueue("전체 실행 중지");
    }
    private void finishQueue(String title) {
        queue=null;
        dispose();
        closeBackground();
        foregroundHost=null;
        stages.clear();
        summaries.clear();
        runBalances.clear();
        batchProgress=null;
        waiting=false;
        keepAwake(false);
        if (finishing || isFinishing() || isDestroyed()) return;
        dashboard();
        if (visible) showResults(title);
        else pendingReport=title;
    }

    private void showResults(String heading) {
        LinearLayout body=column(16);
        if (results.isEmpty()) body.addView(label("실행 시작 전에 중지했습니다. 홈에서 다시 실행할 수 있습니다.",BODY_SP,SUB,false));
        else {
            body.addView(label("다시 실행하기 전에 관리 → 최근 5회 기록에서 처리 내역을 확인하세요.",CAPTION_SP,SUB,false));
            for (RunResult result:results) {
                gap(body,12);
                LinearLayout item=column(12);
                boolean complete="완료".equals(result.status());
                item.setBackground(fill(complete?PALE:WARN,12));
                item.addView(label(result.name()+" · "+result.status(),BODY_SP,complete?TEAL:RED,true));
                gap(item,4);
                item.addView(label(result.summary(),CAPTION_SP,INK,false));
                if (!result.omissions().isEmpty()) {
                    gap(item,8);
                    item.addView(label("이번 실행에서 누락",CAPTION_SP,RED,true));
                    for (String name:result.omissions()) item.addView(label("• "+name,CAPTION_SP,INK,false));
                }
                body.addView(item);
            }
        }
        present(sheet(heading,body).setPositiveButton("홈으로",null));
    }
    // API 33+ uses the dispatcher registered in onCreate.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() { back(); }
    private void back() {
        if (demo!=null) demo.back();
        else if (stats!=null) stats.back();
        else if (queue!=null) stop();
        else if (editing!=null) { if (shop==null || !shop.back()) leaveLogin(); }
        else finish();
    }
    @Override protected void onStart() {
        super.onStart();
        visible=true;
        if (demo!=null) return;
        updates.onAppOpen();
        if (queue!=null) {
            keepAwake(true);
            if (waiting) next();
        }
        if (pendingReport!=null) {
            showResults(pendingReport);
            pendingReport=null;
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (demo!=null) return;
        daily.ensure();
        if (!usingAccount()) dashboard();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && queue!=null) keepAwake(true);
        if (focused && updates!=null) updates.onFocus();
    }

    @Override protected void onStop() {
        visible=false;
        if (shop!=null) shop.saveSession();
        if (queue!=null && backgroundPanel==null && !preparing) {
            for (String id:new ArrayList<>(jobs.keySet())) {
                if (queue.advance(id)) finishAccount(id,jobs.get(id),"중단됨","앱이 비활성화되어 중단했습니다. 마지막 결과를 확인하세요.");
            }
            waiting=true;
        }
        super.onStop();
    }

    @Override protected void onDestroy() {
        finishing=true;
        if (updates!=null) updates.close();
        if (stats!=null) stats.stop();
        if (queue!=null) stop();
        dispose();
        if (currentActivity.get()==this) currentActivity.clear();
        super.onDestroy();
    }
}
