package dev.fullauto.mobile;

import android.view.View;
import android.widget.*;
import static dev.fullauto.mobile.MainActivity.*;

// Only local view state. No account, shop, scheduler or execution objects.
final class FirstRunDemo {
    private enum Step {
        ADD("계정 연결","가상 계정을 추가해 보세요.","계정 추가"),
        LOGIN("STOVE 로그인","STOVE에서 로그인해 보세요.","가상 로그인"),
        SHOP("로그인 완료","샵으로 돌아가 연결을 마치세요.","샵으로"),
        VERIFY("플레이크샵","잔액을 확인하고 연결을 마치세요.","연결 확인"),
        SELECT("실행 준비","체크된 계정으로 실행해 보세요.","1개 계정 실행"),
        COST("실행 확인","뽑기에는 플레이크가 사용됩니다.","실행 시작"),
        MISSION("실행 중","미션 보상을 받고 슬롯으로 넘어가요.","미션 보상 받기"),
        SLOT("실행 중","슬롯 참여권 한 장을 사용해 보세요.","슬롯 당기기"),
        DRAW("실행 중","100 플레이크로 한 번 뽑아 보세요.","100 뽑기"),
        RESULT("실행 결과","이제 내 계정을 연결해 보세요.","내 계정 추가");
        final String heading,hint,action;
        Step(String heading,String hint,String action) {
            this.heading=heading;
            this.hint=hint;
            this.action=action;
        }
    }

    private final MainActivity a;
    private final LinearLayout root;
    private final Runnable skip,finish;
    final boolean replay;
    private Step step;

    FirstRunDemo(MainActivity activity,LinearLayout root,boolean replay,int index,Runnable skip,Runnable finish) {
        a=activity;
        this.root=root;
        this.replay=replay;
        this.skip=skip;
        this.finish=finish;
        step=Step.values()[index];
        render();
    }

    int index() { return step.ordinal(); }

    void back() {
        if (step==Step.ADD) skip.run();
        else {
            step=Step.values()[index()-1];
            render();
        }
    }

    private void render() {
        root.removeAllViews();
        LinearLayout bar=a.row();
        bar.setPadding(a.dp(16),0,a.dp(6),0);
        a.flex(bar,a.label("가상 체험   "+(index()+1)+" / "+Step.values().length,BODY_SP,TEAL,true));
        bar.addView(a.button("건너뛰기",BG,TEAL,skip));
        root.addView(bar);
        LinearLayout meter=a.row();
        for (Step s:Step.values()) {
            View mark=new View(a);
            mark.setBackgroundColor(s.ordinal()<=index()?TEAL:LINE);
            meter.addView(mark,new LinearLayout.LayoutParams(0,a.dp(4),1));
        }
        root.addView(meter);
        ScrollView scroll=new ScrollView(a);
        LinearLayout body=a.column(16);
        scroll.addView(body);
        a.flex(root,scroll);
        boolean returning=replay && step==Step.RESULT;
        TextView heading=a.label(step.heading,22,INK,true);
        heading.setAccessibilityHeading(true);
        body.addView(heading);
        a.gap(body,6);
        String instruction=returning?"홈에서 계정을 선택해 시작하세요.":step.hint;
        body.addView(a.label(instruction,BODY_SP,SUB,false));
        a.gap(body,16);
        LinearLayout card=a.surface(16);
        body.addView(card);
        if (step.ordinal()<=Step.VERIFY.ordinal()) connection(card);
        else if (step==Step.SELECT || step==Step.COST) selection(card);
        else progress(card);
        LinearLayout bottom=a.column(12);
        Step shown=step;
        Button action=a.button(returning?"홈으로":step.action,TEAL,WHITE,()->{
            if (shown!=step) return;
            if (step==Step.RESULT) finish.run();
            else {
                step=Step.values()[index()+1];
                render();
            }
        });
        action.setTextSize(SECTION_SP);
        action.setContentDescription("가상 체험, "+action.getText());
        bottom.addView(action);
        root.addView(bottom);
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            card.setTranslationY(a.dp(9));
            card.animate().translationY(0).setDuration(190).start();
        }
        heading.post(()->{
            if (heading.isAttachedToWindow()) heading.announceForAccessibility(shown.heading+" · "+instruction);
        });
    }

    private void connection(LinearLayout card) {
        View art=new View(a) {
            @Override protected void onMeasure(int width,int height) {
                int available=a.getResources().getConfiguration().screenHeightDp;
                super.onMeasure(width,MeasureSpec.makeMeasureSpec(available<420?0:a.dp(90),MeasureSpec.EXACTLY));
            }
        };
        art.setBackground(new HeaderArt(a.getResources()));
        card.addView(art,-1,-2);
        a.gap(card,12);
        card.addView(a.label("연습 계정",TITLE_SP,INK,true));
        if (step==Step.VERIFY) card.addView(a.label("보유 플레이크  5,000",BODY_SP,TEAL,true));
        a.gap(card,12);
        String[] labels={"STOVE 로그인","샵으로","연결 확인"};
        for (int i=0;i<labels.length;i++) line(card,labels[i],i+1,null);
    }

    private void selection(LinearLayout card) {
        card.addView(a.label("✓  연습 계정     연결됨",SECTION_SP,TEAL,true));
        card.addView(a.label("보유 플레이크  5,000",BODY_SP,SUB,false));
        if (step==Step.SELECT) {
            a.gap(card,12);
            line(card,"미션",Step.MISSION.ordinal(),StageGlyph.Kind.MISSION);
            line(card,"슬롯",Step.SLOT.ordinal(),StageGlyph.Kind.SLOT);
            line(card,"100 뽑기",Step.DRAW.ordinal(),StageGlyph.Kind.CAPSULE);
            return;
        }
        a.gap(card,14);
        a.divider(card);
        a.gap(card,14);
        card.addView(a.label("계정당 뽑기 비용",BODY_SP,SUB,false));
        card.addView(a.label("최대 3,000 플레이크",TITLE_SP,TEAL,true));
        card.addView(a.label("1회 100 × 하루 최대 30회",BODY_SP,SUB,false));
        a.gap(card,12);
        card.addView(a.label("경품 응모 안 함",BODY_SP,INK,true));
    }

    private void progress(LinearLayout card) {
        card.addView(a.label("연습 계정",SECTION_SP,INK,true));
        a.gap(card,12);
        line(card,"미션  +100",Step.MISSION.ordinal(),StageGlyph.Kind.MISSION);
        line(card,"슬롯  1회",Step.SLOT.ordinal(),StageGlyph.Kind.SLOT);
        line(card,"뽑기  −100",Step.DRAW.ordinal(),StageGlyph.Kind.CAPSULE);
        a.gap(card,12);
        a.divider(card);
        a.gap(card,12);
        card.addView(a.label("보유 플레이크",CAPTION_SP,SUB,false));
        card.addView(a.label(step==Step.SLOT || step==Step.DRAW?"5,100":"5,000",22,TEAL,true));
    }

    private void line(LinearLayout parent,String text,int position,StageGlyph.Kind kind) {
        LinearLayout row=a.row();
        boolean current=index()==position;
        int color=current?TEAL:SUB;
        row.setPadding(a.dp(8),a.dp(8),a.dp(8),a.dp(8));
        if (current) row.setBackground(a.fill(PALE,12));
        if (kind!=null) {
            row.addView(new StageGlyph(a,kind,color),a.dp(20),a.dp(20));
            row.addView(new Space(a),a.dp(8),1);
        }
        a.flex(row,a.label(text,BODY_SP,color,current));
        row.addView(a.label(index()>position?"완료":current?"현재":"대기",CAPTION_SP,color,true));
        parent.addView(row);
    }
}
