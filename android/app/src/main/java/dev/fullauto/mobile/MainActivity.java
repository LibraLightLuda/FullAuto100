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
    static final int BG=0xfff3f3ec, WHITE=0xfffbfbf6, INK=0xff202c25,
            SUB=0xff505d54, MUTED=0xff647169, LINE=0xffd6ddd4, PALE=0xffe5ece3,
            TEAL=0xff285846, RED=0xff9a4036;
    private static final int CAPTION_SP=13, BODY_SP=14, SECTION_SP=16, TITLE_SP=18;
    private static final Typeface REGULAR=Typeface.create("sans-serif",Typeface.NORMAL);
    private static final Typeface STRONG=Typeface.create(REGULAR,600,false);
    private Accounts accounts;
    private Shop shop;
    private StatsScreen stats;
    private RunQueue queue;
    private LinearLayout root;
    private String editing, summary="";
    private final List<String> results=new ArrayList<>();
    private boolean supported, visible, waiting, finishing, preparing;
    private RunDisplay runDisplay;
    private FrameLayout backgroundPanel;
    private RunService service;
    private ServiceConnection connection;
    private String pendingReport;
    private HeaderArt headerArt;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ReportFile.purge(this,false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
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
        if (supported) accounts=new Accounts(getSharedPreferences("profiles",MODE_PRIVATE));
        dashboard();
        checkUpdates(false);
    }
    int dp(int units) {return Math.round(units*getResources().getDisplayMetrics().density);}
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

    Button button(String title,int color,int fg,Runnable action) {
        Button button=new Button(this);
        button.setAllCaps(false);
        button.setText(title);
        button.setTextSize(BODY_SP);
        button.setTextLocale(Locale.KOREAN);
        button.setTextColor(fg);
        button.setTypeface(STRONG);
        var feedback=android.content.res.ColorStateList.valueOf(color==TEAL ? 0x29ffffff : 0x20285846);
        button.setBackground(new android.graphics.drawable.RippleDrawable(feedback,fill(color,12),null));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(12),dp(8),dp(12),dp(8));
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
    private void info(String title,String message) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("닫기",null).show();
    }
    private void dashboard() {
        root.removeAllViews();
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content=column(20);
        scroll.addView(content);
        flex(root,scroll);

        LinearLayout header=row();
        flex(header,title("FullAuto100",TITLE_SP));
        header.addView(button("도움말",BG,TEAL,this::help));
        content.addView(header);
        gap(content,12);

        if (!supported) {
            content.addView(title("WebView 업데이트 필요",TITLE_SP));
            gap(content,8);
            content.addView(label("Android 시스템 WebView를 업데이트한 뒤 다시 여세요. 계정별 프로필을 지원하는 WebView가 필요합니다.",BODY_SP,SUB,false));
            return;
        }

        content.addView(processOverview());
        gap(content,20);

        int count=accounts.selected().size();
        LinearLayout actions=row();
        LinearLayout accountTitle=column(0);
        accountTitle.addView(title("계정 순서",SECTION_SP));
        accountTitle.addView(label(accounts.order.isEmpty()?"등록된 계정 없음":count+"개 선택 · 전체 "+accounts.order.size()+"개",CAPTION_SP,SUB,false));
        flex(actions,accountTitle);
        actions.addView(button("계정 추가",PALE,TEAL,()->editName(null)));
        content.addView(actions);
        gap(content,8);

        LinearLayout list=surface(0);
        if (accounts.order.isEmpty()) {
            LinearLayout empty=column(16);
            empty.addView(title("첫 STOVE 계정 연결",SECTION_SP));
            gap(empty,4);
            empty.addView(label("계정을 추가해 로그인한 뒤 플레이크샵에서 ‘연결 확인’을 누르세요.",BODY_SP,SUB,false));
            list.addView(empty);
        }
        for (int index=0; index<accounts.order.size(); index++) {
            if (index>0) divider(list);
            list.addView(accountRow(accounts.order.get(index),index+1,scroll));
        }
        content.addView(list);
        if (!accounts.order.isEmpty()) {
            gap(content,12);
            content.addView(label("계정 관리에서 실행 순서와 최근 5회 기록을 확인할 수 있습니다.",CAPTION_SP,MUTED,false));
            LinearLayout footer=column(16);
            footer.setBackgroundColor(WHITE);
            root.addView(newSeparator());
            Button start=button(count>0?count+"개 계정 순차 실행":"실행할 계정 선택",count>0?TEAL:PALE,count>0?WHITE:SUB,
                ()->confirm(accounts.selected()));
            start.setEnabled(count>0);
            footer.addView(start);
            root.addView(footer);
        }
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
        hero.setMinimumHeight(dp(120));
        if (headerArt==null) headerArt=new HeaderArt(getResources());
        hero.setBackground(headerArt);

        LinearLayout copyRow=row();
        copyRow.setPadding(dp(16),dp(16),dp(8),dp(16));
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
            LinearLayout step=column(0);
            step.setGravity(Gravity.CENTER);
            step.addView(new StageGlyph(this,glyphs[index],TEAL),dp(20),dp(20));
            gap(step,4);
            TextView name=label(names[index],BODY_SP,INK,true);
            name.setGravity(Gravity.CENTER);
            step.addView(name,-1,-2);
            flex(steps,step);
        }
        card.addView(steps);
        return card;
    }

    private LinearLayout accountRow(String id,int number,ScrollView scroll) {
        LinearLayout card=column(12);
        LinearLayout top=row();
        CheckBox check=choice("");
        check.setMinimumWidth(dp(48));
        check.setChecked(accounts.enabled(id));
        check.setEnabled(accounts.ready(id));
        check.setContentDescription(accounts.name(id)+" 실행 선택");
        check.setOnCheckedChangeListener((view,checked)->{
            int offset=scroll.getScrollY();
            accounts.enable(id,checked);
            dashboard();
            ScrollView next=(ScrollView)root.getChildAt(0);
            next.post(()->next.scrollTo(0,offset));
        });
        top.addView(check);
        LinearLayout text=column(0);
        text.setPadding(0,0,dp(8),0);
        TextView name=label(number+". "+accounts.name(id),SECTION_SP,INK,true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.addView(name);
        String latest=accounts.logs(id).optString(0,"");
        if (!accounts.ready(id)) {
            text.addView(label("연결 전",CAPTION_SP,SUB,false));
        } else if (latest.isEmpty()) {
            text.addView(label("연결됨",CAPTION_SP,TEAL,false));
        }
        if (!latest.isEmpty()) {
            String[] parts=latest.split("\n",3);
            TextView last=label(parts[0]+(parts.length>1?"\n"+parts[1]:""),CAPTION_SP,SUB,false);
            last.setMaxLines(3);
            last.setEllipsize(android.text.TextUtils.TruncateAt.END);
            text.addView(last);
        }
        flex(top,text);
        boolean ready=accounts.ready(id);
        top.addView(button(ready?"관리":"로그인",PALE,TEAL,()->{
            if (ready) menu(id); else login(id);
        }));
        if (!ready) {
            Button more=button("⋯",WHITE,SUB,()->menu(id));
            more.setMinimumWidth(dp(48));
            more.setContentDescription(accounts.name(id)+" 관리");
            top.addView(more);
        }
        card.addView(top);
        if (ready || accounts.hasStats(id)) {
            Button details=button("계정 정보",PALE,TEAL,()->showStats(id));
            details.setContentDescription(accounts.name(id)+" 계정 정보");
            LinearLayout detailRow=row();
            TextView caption=label(accounts.hasStats(id)?"저장된 기록":"플레이 시간 · 결제",CAPTION_SP,SUB,false);
            caption.setPadding(dp(8),0,dp(4),0);
            flex(detailRow,caption);
            detailRow.addView(details);
            gap(card,6);
            card.addView(detailRow);
        }
        card.setOnClickListener(view->menu(id));
        return card;
    }

    private void help() {
        new AlertDialog.Builder(this).setTitle("FullAuto100  "+BuildConfig.VERSION_NAME)
            .setMessage("계정마다 STOVE에서 직접 로그인하세요. 로그인 유지 여부는 STOVE 세션에 따릅니다. 회원번호를 확인해 중복 등록과 중복 실행을 막습니다.\n\n잠금 실행 모드에서는 실행 중 화면을 잠글 수 있습니다. 화면 유지 모드는 앱을 열어 두세요. 전송된 요청은 취소되지 않으므로 재실행 전 결과를 확인하세요. 계정 오류는 기록하고 다음 순서로 넘어갑니다.\n\n공식 STOVE 앱이 아닙니다. 기기에 계정별 웹 데이터와 최근 5회 기록을 저장합니다.")
            .setNeutralButton("업데이트 확인",(d,i)->checkUpdates(true))
            .setNegativeButton("기록 저장",(d,i)->exportLogs())
            .setPositiveButton("닫기",null).show();
    }
    private void checkUpdates(boolean force) {
        if (force) toast("Android 릴리즈를 확인합니다.");
        new Thread(()->{
            try {
                String version=Releases.latest(getSharedPreferences("release",MODE_PRIVATE),force);
                runOnUiThread(()->{
                    if (isFinishing() || isDestroyed() || queue!=null || editing!=null || !hasWindowFocus() && !force) return;
                    if (!version.isEmpty() && Releases.newer(version,BuildConfig.VERSION_NAME)) {
                        new AlertDialog.Builder(this).setTitle("새 Android 버전 "+version)
                            .setMessage("GitHub 릴리즈에서 Android용 APK를 확인하세요.")
                            .setPositiveButton("릴리즈 열기",(d,i)->{
                                try {startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(Releases.BASE)));}
                                catch (ActivityNotFoundException e) {toast("브라우저가 필요합니다.");}
                            }).setNegativeButton("닫기",null).show();
                    } else if (force) toast(version.isEmpty()?"최근 공개 릴리즈에 Android APK가 없습니다.":"새 Android 버전이 없습니다.");
                });
            } catch(Exception e) { if(force) runOnUiThread(()->toast("업데이트 확인 실패 · 네트워크를 확인하세요.")); }
        }).start();
    }
    private void exportLogs() {
        if (accounts==null || accounts.order.isEmpty()) {toast("등록한 계정이 없습니다.");return;}
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json").putExtra(Intent.EXTRA_TITLE,"FullAuto100-recent.json");
        try {startActivityForResult(intent,8);}
        catch(ActivityNotFoundException e) {toast("저장 위치를 선택할 수 없습니다.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request!=8 || result!=RESULT_OK || data==null || data.getData()==null || accounts==null) return;
        try (java.io.OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")) {
            org.json.JSONObject records=new org.json.JSONObject();
            for(String id:accounts.order) records.put(accounts.name(id),accounts.logs(id));
            out.write(records.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            toast("최근 기록을 저장했습니다.");
        } catch(Exception e) {toast("기록 저장에 실패했습니다.");}
    }
    private void editName(String id) {
        EditText input=new EditText(this);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setHint("예) 주 계정");
        input.setSingleLine();
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        if (id!=null) input.setText(accounts.name(id));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("계정 별명").setView(input)
            .setNegativeButton("취소",null).setPositiveButton(id==null?"로그인":"저장",null).show();
        dialog.getButton(-1).setOnClickListener(v->{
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
        int offset=root.getChildAt(0).getScrollY();
        stats=new StatsScreen(this,root,accounts,id,()->{
            stats=null;
            dashboard();
            View list=root.getChildAt(0);
            list.post(()->list.scrollTo(0,offset));
        },()->{ stats=null; login(id); });
        stats.open();
    }

    private void menu(String id) {
        List<String> items=new ArrayList<>();
        if (accounts.ready(id)) items.add("이 계정만 실행");
        items.add("계정 정보");
        items.add("로그인 관리");
        items.add("최근 5회 기록");
        items.add("별명 변경");
        if (accounts.order.indexOf(id)>0) items.add("위로 이동");
        if (accounts.order.indexOf(id)<accounts.order.size()-1) items.add("아래로 이동");
        items.add("계정 삭제");
        new AlertDialog.Builder(this).setTitle(accounts.name(id)).setItems(items.toArray(new String[0]),(d,index)->{
            switch (items.get(index)) {
                case "이 계정만 실행" -> confirm(Collections.singletonList(id));
                case "계정 정보" -> showStats(id);
                case "로그인 관리" -> login(id);
                case "최근 5회 기록" -> history(id);
                case "별명 변경" -> editName(id);
                case "위로 이동" -> {accounts.move(id,-1);dashboard();}
                case "아래로 이동" -> {accounts.move(id,1);dashboard();}
                case "계정 삭제" -> new AlertDialog.Builder(this).setTitle(accounts.name(id)+" 삭제")
                    .setMessage("앱에서 이 계정의 연결과 기록을 지웁니다. 사용 중인 웹 프로필은 앱 프로세스가 다시 시작될 때 삭제됩니다. STOVE 회원 자격은 유지됩니다.")
                    .setNegativeButton("취소",null).setPositiveButton("삭제",(a,b)->{accounts.delete(id);ReportFile.purge(this,true);dashboard();}).show();
            }
        }).show();
    }
    private void history(String id) {
        JSONArray logs=accounts.logs(id);
        List<String> lines=new ArrayList<>();
        for (int i=0;i<logs.length();i++) lines.add(logs.optString(i));
        info(accounts.name(id)+"  ·  최근 기록",lines.isEmpty()?"실행 기록이 없습니다.":String.join("\n\n",lines));
    }
    private void login(String id) {
        editing=id;
        accounts.ready(id,false);
        root.removeAllViews();
        LinearLayout header=column(16);
        LinearLayout bar=row();
        LinearLayout titles=column(0);
        titles.addView(label("STOVE 로그인",CAPTION_SP,SUB,true));
        titles.addView(title(accounts.name(id),TITLE_SP));
        flex(bar,titles);
        bar.addView(button("닫기",BG,SUB,this::leaveLogin));
        header.addView(bar);
        gap(header,8);
        TextView host=label("reward.onstove.com",CAPTION_SP,SUB,false);
        header.addView(host);
        var autofill=getSystemService(android.view.autofill.AutofillManager.class);
        if (autofill!=null && !autofill.isEnabled()) {
            header.addView(label("자동완성을 쓰려면 기기 설정에서 비밀번호 관리자를 선택하세요.",CAPTION_SP,SUB,false));
        }
        gap(header,8);
        LinearLayout actions=row();
        flex(actions,button("샵으로",PALE,TEAL,()->shop.home()));
        actions.addView(new Space(this),dp(8),1);
        flex(actions,button("연결 확인",TEAL,WHITE,()->shop.verify()));
        header.addView(actions);
        root.addView(header);
        divider(root);
        FrameLayout panel=new FrameLayout(this);
        flex(root,panel);
        try {
            shop=new Shop(panel,id,false,false,new Shop.Listener() {
                public String authorize(String member) {
                    String result=accounts.bind(id,member,true);
                    if (result.isEmpty() && !accounts.hasStats(id)) ReportFile.purge(MainActivity.this,true);
                    return result;
                }
                public void show(String stage,String ignored) {
                    host.setText(stage);
                    if (stage!=null && stage.startsWith("이미 ‘")) toast(stage);
                }
                public void result(String status,String message) {
                    if (!id.equals(editing)) return;
                    accounts.ready(id,status.equals("ready"));
                    leaveLogin();
                    toast(status.equals("ready")?"플레이크샵 연결을 확인했습니다.":message);
                }
            });
        } catch (IOException|RuntimeException e) {leaveLogin();toast("웹 프로필을 열지 못했습니다.");}
    }
    private void leaveLogin() { editing=null; dispose(); dashboard(); }
    private void dispose() {
        if (shop!=null) {shop.dispose();shop=null;}
    }

    private void confirm(List<String> ids) {
        if (ids.isEmpty() || queue!=null) return;
        List<String> names=new ArrayList<>();
        for (String id:ids) names.add(accounts.name(id));
        LinearLayout box=column(20);
        for (int index=0; index<names.size(); index++) {
            LinearLayout line=row();
            line.addView(position(index+1));
            line.addView(new Space(this),dp(8),1);
            flex(line,label(names.get(index),BODY_SP,INK,true));
            box.addView(line);
            gap(box,8);
        }
        box.addView(label("미션·설문 보상과 슬롯을 처리한 뒤 남은 100 플레이크 뽑기를 진행합니다. 뽑기에는 계정당 최대 3,000 플레이크가 사용됩니다.",BODY_SP,SUB,false));
        gap(box,16);
        divider(box);
        gap(box,8);
        CheckBox prize=choice("STOVE 포인트 경품 응모");
        box.addView(prize);
        box.addView(label("계정당 1회 응모하며, 사이트에 표시된 비용이 추가됩니다.",CAPTION_SP,SUB,false));
        gap(box,8);
        CheckBox background=choice("화면 잠금 중에도 실행");
        background.setChecked(true);
        box.addView(background);
        box.addView(label("‘잠금 실행 중’이 표시되면 화면을 끌 수 있습니다. 화면 유지 모드에서는 앱을 열어 두세요.",CAPTION_SP,SUB,false));
        ScrollView scroll=new ScrollView(this);scroll.addView(box);
        new AlertDialog.Builder(this).setTitle("순차 실행 확인").setView(scroll)
            .setNegativeButton("취소",null).setPositiveButton("실행 시작",(d,i)->{
                results.clear();
                queue=new RunQueue(ids,prize.isChecked());
                keepAwake(true);
                if (background.isChecked()) prepareBackground();
                else next();
            }).show();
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

    private void next() {
        RunQueue run=queue;
        if (run==null || preparing || shop!=null) return;
        String id=run.current();
        if (id==null) {finishQueue("순차 실행 결과");return;}
        if (!visible && backgroundPanel==null) { waiting=true; return; }
        waiting=false;
        if (service!=null) {
            try { service.account(run.progress()); }
            catch (RuntimeException unavailable) { fallback(); return; }
        }
        accounts.start(id);
        summary="";
        root.removeAllViews();
        LinearLayout header=column(16);
        LinearLayout top=row();
        LinearLayout heading=column(0);
        heading.setPadding(0,0,dp(8),0);
        heading.addView(label("순차 실행 · "+run.progress(),CAPTION_SP,SUB,true));
        heading.addView(title(accounts.name(id),TITLE_SP));
        flex(top,heading);
        top.addView(button("전체 중지",WHITE,RED,this::stop));
        header.addView(top);
        gap(header,12);

        LinearLayout report=surface(12);
        TextView stage=label("플레이크샵 연결 중",SECTION_SP,INK,true);
        TextView stats=label("미션 화면을 기다리고 있습니다.",BODY_SP,SUB,false);
        boolean virtual=backgroundPanel!=null;
        TextView mode=label(virtual?"잠금 실행 준비 중":"화면 유지 모드 · 앱을 열어 두세요.",CAPTION_SP,TEAL,true);
        report.addView(stage);
        gap(report,4);
        report.addView(stats);
        gap(report,8);
        divider(report);
        gap(report,8);
        report.addView(mode);
        header.addView(report);
        root.addView(header);

        FrameLayout panel;
        if (virtual) {
            panel=backgroundPanel;
            LinearLayout status=column(16);
            status.addView(title("계정 처리 순서",SECTION_SP));
            gap(status,8);
            LinearLayout list=surface(0);
            for (int index=0; index<run.ids().size(); index++) {
                if (index>0) divider(list);
                String selected=run.ids().get(index);
                boolean current=selected.equals(id);
                LinearLayout entry=row();
                entry.setPadding(dp(12),dp(12),dp(12),dp(12));
                if (current) entry.setBackground(fill(PALE,12));
                entry.addView(position(index+1));
                entry.addView(new Space(this),dp(8),1);
                LinearLayout copy=column(0);
                copy.addView(label(accounts.name(selected),SECTION_SP,INK,current));
                String state=current?"진행 중":run.finished(selected)?"처리 종료":"대기";
                copy.addView(label(state,CAPTION_SP,current?TEAL:SUB,current));
                flex(entry,copy);
                list.addView(entry);
            }
            status.addView(list);
            ScrollView scroll=new ScrollView(this);
            scroll.addView(status);
            flex(root,scroll);
        } else {
            panel=new FrameLayout(this);
            divider(root);
            flex(root,panel);
        }
        Shop.Listener listener=new Shop.Listener() {
            public String authorize(String member) {
                if (run!=queue || !id.equals(run.current())) return "실행이 종료되었습니다.";
                String reason=accounts.bind(id,member,false);
                if (!reason.isEmpty()) {
                    accounts.ready(id,false);
                    return reason;
                }
                if (!run.claim(id,member)) return "이번 실행에서 이미 처리한 계정입니다.";
                if (virtual) mode.setText("잠금 실행 중 · 전원 버튼으로 화면을 끌 수 있습니다.");
                return "";
            }
            public void show(String text,String progress) {
                stage.setText(text);
                if (!progress.isEmpty()) {summary=progress;stats.setText(progress);}
            }
            public void result(String status,String details) {
                if (run!=queue || !id.equals(run.current())) return;
                if (status.equals("hidden") && virtual) {
                    // This callback is emitted only before authorizing or dispatching any action.
                    dispose();
                    fallback();
                    return;
                }
                if (!run.advance(id)) return;
                String title=switch(status) {
                    case "complete" -> "완료";
                    case "partial" -> "일부 미완료";
                    case "stopped" -> "중지";
                    default -> "확인 필요";
                };
                accounts.record(id,title,summary+"\n"+details);
                results.add(accounts.name(id)+"    "+title+"\n"+(summary.isEmpty()?details:summary));
                dispose();
                root.post(()->{if (run==queue) next();});
            }
        };
        try { shop=new Shop(panel,id,true,run.prize,listener); }
        catch(IOException|RuntimeException e) {
            panel.removeAllViews();
            if (virtual) fallback();
            else listener.result("error","이 계정의 웹 프로필을 열지 못했습니다.");
        }
    }

    private void stop() {
        if (queue==null) return;
        String id=queue.current();
        if (id!=null && shop!=null) {
            accounts.record(id,"중지",summary+"\n이미 요청한 작업은 반영될 수 있습니다.");
            results.add(accounts.name(id)+"    중지\n"+summary);
        }
        queue.stop();
        finishQueue("전체 실행 중지");
    }
    private void finishQueue(String title) {
        queue=null;
        dispose();
        closeBackground();
        waiting=false;
        keepAwake(false);
        if (finishing || isFinishing() || isDestroyed()) return;
        dashboard();
        String report=results.isEmpty()?"실행을 시작하기 전에 중지했습니다.":String.join("\n\n",results);
        if (visible) info(title,report);
        else pendingReport=title+"\n\n"+report;
    }
    // API 33+ uses the dispatcher registered in onCreate.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() { back(); }
    private void back() {
        if (stats!=null) stats.back();
        else if (queue!=null) stop();
        else if (editing!=null) { if (!shop.back()) leaveLogin(); }
        else finish();
    }
    @Override protected void onStart() {
        super.onStart();
        visible=true;
        if (queue!=null) {
            keepAwake(true);
            if (waiting) next();
        }
        if (pendingReport!=null) {
            info("실행 기록",pendingReport);
            pendingReport=null;
        }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && queue!=null) keepAwake(true);
    }

    @Override protected void onStop() {
        visible=false;
        if (queue!=null && backgroundPanel==null && !preparing && shop!=null) {
            String id=queue.current();
            if (id!=null) {
                String reason="앱이 비활성화되어 중단했습니다. 실행 결과를 확인하세요.";
                accounts.record(id,"중단됨",summary+"\n"+reason);
                results.add(accounts.name(id)+"    중단됨\n"+reason);
                queue.advance(id);
            }
            dispose();
            waiting=true;
        }
        super.onStop();
    }

    @Override protected void onDestroy() {
        finishing=true;
        if (stats!=null) stats.stop();
        if (queue!=null) stop();
        dispose();
        super.onDestroy();
    }
}
