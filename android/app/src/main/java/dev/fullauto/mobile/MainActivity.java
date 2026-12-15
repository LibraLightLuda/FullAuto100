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
    private static final int BG=0xfff0f4f6, INK=0xff10283c, SUB=0xff536778,
            TEAL=0xff006b59, MINT=0xff49e5b9, WHITE=0xffffffff, PALE=0xffe0f5ef, RED=0xffad3434;
    private Accounts accounts;
    private Shop shop;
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

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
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
    private int dp(int units) {return Math.round(units*getResources().getDisplayMetrics().density);}
    private LinearLayout column(int pad) {
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(pad),dp(pad),dp(pad),dp(pad));
        return box;
    }
    private LinearLayout row() {
        LinearLayout box=column(0);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }
    private GradientDrawable fill(int color,int radius) {
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }
    private TextView label(String text,int size,int color,boolean bold) {
        TextView v=new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        v.setPadding(0,dp(3),0,dp(3));
        return v;
    }
    private Button button(String title,int color,int fg,Runnable action) {
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setText(title);
        b.setTextSize(14);
        b.setTextColor(fg);
        b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        b.setBackground(fill(color,14));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(46));
        b.setPadding(dp(12),dp(8),dp(12),dp(8));
        b.setStateListAnimator(null);
        b.setOnClickListener(v->action.run());
        return b;
    }
    private void flex(LinearLayout parent,View v) {
        boolean vertical=parent.getOrientation()==LinearLayout.VERTICAL;
        parent.addView(v,new LinearLayout.LayoutParams(vertical?-1:0,vertical?0:-2,1));
    }
    private void gap(LinearLayout parent,int height) { parent.addView(new Space(this),-1,dp(height)); }
    private void toast(String text) { Toast.makeText(this,text,Toast.LENGTH_LONG).show(); }
    private void info(String title,String message) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("닫기",null).show();
    }
    private void dashboard() {
        root.removeAllViews();
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=column(18);
        scroll.addView(content);
        flex(root,scroll);
        LinearLayout head=row();
        flex(head,label("FullAuto100",24,INK,true));
        head.addView(button("도움말",BG,TEAL,this::help));
        content.addView(head);
        gap(content,12);
        LinearLayout hero=column(20);
        hero.setBackground(fill(INK,22));
        content.addView(hero);
        hero.addView(label("STOVE    /    플레이크샵",13,MINT,true));
        if (!supported) {
            hero.addView(label("계정 분리 기능이 필요합니다",20,WHITE,true));
            hero.addView(label("Android 시스템 WebView를 업데이트한 뒤 앱을 다시 여세요. 이 기기에서 계정 분리를 지원하지 않으면 실행할 수 없습니다.",15,WHITE,false));
            return;
        }
        int count=accounts.selected().size();
        hero.addView(label(count==0?"실행할 계정을 선택하세요":count+"개 계정 실행 준비",22,WHITE,true));
        gap(hero,6);
        hero.addView(label("미션 수령   →   슬롯   →   100 뽑기",14,0xffc4d7e2,false));
        gap(content,17);
        LinearLayout tools=row();
        flex(tools,label("계정 순서  "+accounts.order.size(),17,INK,true));
        tools.addView(button("＋ 계정 추가",PALE,TEAL,()->editName(null)));
        content.addView(tools);
        if (accounts.order.isEmpty()) {
            gap(content,14);
            LinearLayout empty=column(18);
            empty.setBackground(fill(WHITE,18));
            empty.addView(label("첫 계정 연결하기",17,INK,true));
            empty.addView(label("별명을 정하고 STOVE에서 직접 로그인하세요. 플레이크샵에서 잔액이 보이면 ‘연결 확인’을 누르세요.",15,SUB,false));
            gap(empty,14);
            empty.addView(button("계정 추가하고 로그인",INK,WHITE,()->editName(null)));
            content.addView(empty);
            content.addView(label("계정별로 로그인 상태를 분리합니다. 별명에는 이메일 대신 구분하기 쉬운 이름을 사용하세요.",13,SUB,false));
        }
        for (String id:accounts.order) {
            gap(content,10);
            LinearLayout card=column(12);
            card.setBackground(fill(WHITE,18));
            LinearLayout top=row();
            CheckBox check=new CheckBox(this);
            check.setChecked(accounts.enabled(id));
            check.setEnabled(accounts.ready(id));
            check.setContentDescription(accounts.name(id)+" 실행 선택");
            check.setButtonTintList(android.content.res.ColorStateList.valueOf(TEAL));
            check.setOnCheckedChangeListener((v,checked)->{
                int offset=scroll.getScrollY();
                accounts.enable(id,checked);
                dashboard();
                ScrollView next=(ScrollView)root.getChildAt(0);
                next.post(()->next.scrollTo(0,offset));
            });
            top.addView(check);
            flex(top,label(accounts.name(id),17,INK,true));
            top.addView(button(accounts.ready(id)?"관리":"로그인",PALE,TEAL,()->{
                if (accounts.ready(id)) menu(id); else login(id);
            }));
            if (!accounts.ready(id)) top.addView(button("⋯",WHITE,SUB,()->menu(id)));
            card.addView(top);
            String last=accounts.logs(id).optString(0,"");
            String line=accounts.ready(id)?"연결 확인됨  ·  아직 실행 기록이 없습니다":"로그인 후 연결 확인이 필요합니다.";
            if (!last.isEmpty()) {
                String[] parts=last.split("\n");
                line=parts[0]+(parts.length>1?"\n"+parts[1]:"");
            }
            TextView note=label(line,13,SUB,false);
            note.setMaxLines(2);
            note.setPadding(dp(8),dp(5),dp(8),dp(6));
            card.addView(note);
            card.setOnClickListener(v->menu(id));
            content.addView(card);
        }
        if (!accounts.order.isEmpty()) {
            gap(content,12);
            content.addView(label("계정을 눌러 순서, 로그인, 최근 5회 기록을 관리하세요.",13,SUB,false));
            LinearLayout footer=column(16);
            footer.setBackground(fill(WHITE,20));
            Button start=button(count>0?count+"개 계정 순차 실행":"계정을 선택하세요",count>0?TEAL:BG,count>0?WHITE:SUB,
                ()->confirm(accounts.selected()));
            start.setEnabled(count>0);
            footer.addView(start);
            root.addView(footer);
        }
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
    private void menu(String id) {
        List<String> items=new ArrayList<>();
        if (accounts.ready(id)) items.add("이 계정만 실행");
        items.add("로그인 관리");
        items.add("최근 5회 기록");
        items.add("별명 변경");
        if (accounts.order.indexOf(id)>0) items.add("위로 이동");
        if (accounts.order.indexOf(id)<accounts.order.size()-1) items.add("아래로 이동");
        items.add("계정 삭제");
        new AlertDialog.Builder(this).setTitle(accounts.name(id)).setItems(items.toArray(new String[0]),(d,index)->{
            switch (items.get(index)) {
                case "이 계정만 실행" -> confirm(Collections.singletonList(id));
                case "로그인 관리" -> login(id);
                case "최근 5회 기록" -> history(id);
                case "별명 변경" -> editName(id);
                case "위로 이동" -> {accounts.move(id,-1);dashboard();}
                case "아래로 이동" -> {accounts.move(id,1);dashboard();}
                case "계정 삭제" -> new AlertDialog.Builder(this).setTitle(accounts.name(id)+" 삭제")
                    .setMessage("앱에서 이 계정의 연결과 기록을 지웁니다. 사용 중인 웹 프로필은 앱 프로세스가 다시 시작될 때 삭제됩니다. STOVE 회원 자격은 유지됩니다.")
                    .setNegativeButton("취소",null).setPositiveButton("삭제",(a,b)->{accounts.delete(id);dashboard();}).show();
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
        LinearLayout header=column(10), bar=row();
        bar.addView(button("닫기",BG,SUB,this::leaveLogin));
        flex(bar,label(accounts.name(id),16,INK,true));
        bar.addView(button("샵으로",WHITE,TEAL,()->shop.home()));
        bar.addView(button("연결 확인",TEAL,WHITE,()->shop.verify()));
        header.addView(bar);
        TextView host=label("reward.onstove.com",13,SUB,false);
        header.addView(host);
        root.addView(header);
        FrameLayout panel=new FrameLayout(this);
        flex(root,panel);
        try {
            shop=new Shop(panel,id,false,false,new Shop.Listener() {
                public String authorize(String member) {
                    return accounts.bind(id,member,true);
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
        CheckBox prize=new CheckBox(this);
        prize.setText("계정별 STOVE 포인트 경품 1회 응모\n사이트에 표시된 플레이크 비용 추가 사용");
        prize.setTextSize(14);
        prize.setTextColor(INK);
        LinearLayout box=column(20);
        box.addView(label(String.join("  →  ",names),16,TEAL,true));
        box.addView(label("미션과 설문 참여, 보상 수령, 슬롯 최대 5회, 남은 100 플레이크 뽑기를 처리합니다. 뽑기에는 계정당 최대 3,000 플레이크가 사용됩니다.",15,INK,false));
        gap(box,12);
        box.addView(prize);
        gap(box,12);
        CheckBox background=new CheckBox(this);
        background.setText("화면 잠금 중에도 실행");
        background.setChecked(true);
        background.setTextColor(INK);
        box.addView(background);
        box.addView(label("잠금 실행 준비가 끝나면 전원 버튼으로 화면을 끌 수 있습니다. 화면 유지 모드에서는 앱을 열어 두세요.",13,SUB,false));
        ScrollView scroll=new ScrollView(this);scroll.addView(box);
        new AlertDialog.Builder(this).setTitle("실행 순서와 사용량 확인").setView(scroll)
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
        box.addView(label("잠금 실행 준비 중",18,INK,true));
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
        LinearLayout header=column(14), top=row();
        flex(top,label(run.progress()+"    "+accounts.name(id),18,INK,true));
        top.addView(button("전체 중지",WHITE,RED,this::stop));
        header.addView(top);
        TextView stage=label("플레이크샵 연결 중",15,TEAL,true);
        TextView stats=label("미션 화면을 기다리고 있습니다.",14,SUB,false);
        header.addView(stage);
        header.addView(stats);
        root.addView(header);
        FrameLayout panel;
        boolean virtual=backgroundPanel!=null;
        TextView mode=label(virtual?"잠금 실행 확인 중":"화면 유지 모드 · 앱을 열어 두세요.",14,TEAL,true);
        header.addView(mode);
        if (virtual) {
            panel=backgroundPanel;
            LinearLayout status=column(18);
            status.setBackground(fill(INK,20));
            status.addView(label("계정 처리 순서",16,MINT,true));
            for (String selected:run.ids()) {
                String prefix=selected.equals(id)?"진행 중    ":run.finished(selected)?"처리 종료    ":"대기    ";
                status.addView(label(prefix+accounts.name(selected),15,WHITE,false));
            }
            ScrollView scroll=new ScrollView(this);
            scroll.addView(status);
            flex(root,scroll);
        } else {
            panel=new FrameLayout(this);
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
        if (queue!=null) stop();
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
        if (queue!=null) stop();
        dispose();
        super.onDestroy();
    }
}
