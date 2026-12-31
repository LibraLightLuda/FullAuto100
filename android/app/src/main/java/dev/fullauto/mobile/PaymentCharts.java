package dev.fullauto.mobile;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static dev.fullauto.mobile.MainActivity.*;
import static dev.fullauto.mobile.AccountStats.*;

final class PaymentCharts {
    private static final int[] COLORS={0xff246553,0xff3b709c,0xffbd7941,0xff736198,0xff80a998};
    private final MainActivity a;
    private final AccountStats data;

    PaymentCharts(MainActivity activity,AccountStats data) {
        a=activity;
        this.data=data;
    }
    LinearLayout create() {
        LinearLayout card=a.column(0);
        card.setPadding(0,a.dp(14),0,a.dp(14));
        card.addView(a.label("연도별 결제 추이",16,INK,true));
        Group peak=Collections.max(data.years,Comparator.comparingLong(g->g.amount));
        card.addView(a.label("최다 결제  ·  "+peak.key+"년  "+won(peak.amount),13,TEAL,true));
        int start=Integer.parseInt(data.years.get(data.years.size()-1).key);
        long[] amounts=new long[data.year-start+1];
        for (Group group:data.years) amounts[Integer.parseInt(group.key)-start]=group.amount;
        View bars=new View(a) {
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float w=getWidth(),h=getHeight();
                float slot=w/amounts.length;
                float baseline=h-a.dp(24);
                float height=baseline-a.dp(21);
                p.setColor(LINE);
                p.setStrokeWidth(a.dp(1));
                for (int n=0;n<=2;n++) c.drawLine(0,baseline-n*height/2,w,baseline-n*height/2,p);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(Math.min(a.dp(12),slot*0.49f));
                for (int i=0;i<amounts.length;i++) {
                    float mid=slot*(i+0.5f);
                    float half=Math.min(slot*0.31f,a.dp(24));
                    float size=height*((float)amounts[i]/peak.amount);
                    boolean highest=amounts[i]==peak.amount;
                    p.setColor(highest?TEAL:0xff90b9ad);
                    if (size>0) c.drawRoundRect(mid-half,baseline-size,mid+half,baseline,a.dp(3),a.dp(3),p);
                    p.setColor(highest?TEAL:SUB);
                    p.setFakeBoldText(highest);
                    if (slot>=a.dp(46) && amounts[i]>0) {
                        String label=amounts[i]>=10000?String.format(Locale.KOREA,"%.1f만",amounts[i]/10000d):num(amounts[i]);
                        if (p.measureText(label)<slot-a.dp(2)) c.drawText(label,mid,baseline-size-a.dp(5),p);
                    }
                    c.drawText(String.valueOf(start+i).substring(slot<a.dp(40)?2:0),mid,h-a.dp(6),p);
                }
            }
        };
        bars.setContentDescription("연도별 금액은 결제 분석의 연도 탭에서 확인할 수 있습니다.");
        card.addView(bars,-1,a.dp(130));
        a.gap(card,12);
        a.divider(card);
        a.gap(card,14);
        card.addView(a.label("결제 수단별 비중",16,INK,true));
        a.gap(card,12);
        List<Group> legend=new ArrayList<>(data.methods);
        if (legend.size()>COLORS.length) {
            Group tail=new Group("그 외");
            while (legend.size()>=COLORS.length) tail.add(legend.remove(legend.size()-1).amount);
            legend.add(tail);
        }
        LinearLayout row=a.compact()?a.column(0):a.row();
        row.setGravity(Gravity.CENTER);
        View donut=new View(a) {
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                float x=getWidth()/2f,y=getHeight()/2f;
                float r=Math.min(x,y)-a.dp(9);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(a.dp(15));
                float start=-90;
                for (int i=0;i<legend.size();i++) {
                    float angle=360f*legend.get(i).amount/data.total;
                    p.setColor(COLORS[i]);
                    canvas.drawArc(x-r,y-r,x+r,y+r,start,angle,false,p);
                    start+=angle;
                }
                p.setStyle(Paint.Style.FILL);
                p.setTextAlign(Paint.Align.CENTER);
                p.setColor(INK);
                p.setFakeBoldText(true);
                p.setTextSize(a.dp(15));
                canvas.drawText(data.percent(legend.get(0)),x,y+a.dp(5),p);
            }
        };
        donut.setContentDescription(legend.get(0).key+" "+data.percent(legend.get(0)));
        row.addView(donut,a.dp(98),a.dp(98));
        if (a.compact()) a.gap(row,10); else row.addView(new Space(a),a.dp(10),1);
        LinearLayout list=a.column(0);
        for (int i=0;i<legend.size();i++) {
            if (i>0) a.gap(list,7);
            Group g=legend.get(i);
            LinearLayout item=a.row();
            View dot=new View(a);
            dot.setBackground(a.fill(COLORS[i],5));
            item.addView(dot,a.dp(9),a.dp(9));
            item.addView(new Space(a),a.dp(6),1);
            a.flex(item,a.label(g.key,13,INK,false));
            item.addView(a.label(" "+data.percent(g),13,INK,true));
            list.addView(item);
        }
        if (a.compact()) row.addView(list); else a.flex(row,list);
        card.addView(row);
        return card;
    }
}
