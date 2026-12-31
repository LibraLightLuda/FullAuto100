package dev.fullauto.mobile;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import androidx.viewpager.widget.*;
import org.json.*;
import static dev.fullauto.mobile.MainActivity.*;

final class RosterPanel {
    private static final int DARK=0xff131b23, LIGHT=0xffd6e7eb, GOLD=0xfff6d597;
    private final MainActivity a;
    private final Roster roster;
    private final Runnable refresh;
    private final ViewPager pages;

    RosterPanel(MainActivity activity,Roster roster,Runnable refresh) {
        a=activity;
        this.roster=roster;
        this.refresh=refresh;
        pages=new ViewPager(a);
    }

    LinearLayout create() {
        LinearLayout card=a.column(0);
        card.setBackground(a.fill(DARK,16));
        card.setClipToOutline(true);
        if (roster==null) {
            LinearLayout intro=a.column(16);
            intro.addView(a.label("원정대 캐릭터",16,WHITE,true));
            a.gap(intro,6);
            intro.addView(a.label("로그인한 계정에서 전투력이 가장 높은 캐릭터를 먼저 보여줍니다.",14,LIGHT,false));
            a.gap(intro,12);
            intro.addView(a.button("원정대 조회",PALE,TEAL,refresh));
            card.addView(intro);
            return card;
        }
        int count=roster.records.size();
        pages.setAdapter(new PagerAdapter() {
            @Override public int getCount() { return count; }
            @Override public boolean isViewFromObject(View v,Object o) { return v==o; }
            @Override public Object instantiateItem(ViewGroup parent,int position) {
                View v=portrait(roster.records.get(position),position,false);
                parent.addView(v);
                return v;
            }
            @Override public void destroyItem(ViewGroup parent,int position,Object item) {
                parent.removeView((View)item);
            }
        });
        float scale=a.getResources().getConfiguration().fontScale;
        card.addView(pages,-1,a.dp(192+Math.round(120*Math.max(0,scale-1))));
        LinearLayout nav=a.row();
        nav.setPadding(a.dp(4),0,a.dp(6),a.dp(4));
        int surface=0xff24343e;
        Button index=a.button("1 / "+count,DARK,LIGHT,this::select);
        index.setContentDescription("원정대 캐릭터 목록");
        index.setPadding(0,0,0,0);
        for (int direction:new int[]{-1,1}) {
            Button button=a.button(direction<0?"‹":"›",DARK,WHITE,()->pages.setCurrentItem(
                (pages.getCurrentItem()+direction+count)%count,true));
            button.setContentDescription(direction<0?"이전 캐릭터":"다음 캐릭터");
            button.setTextSize(22);
            button.setPadding(0,0,0,0);
            button.setEnabled(count>1);
            button.setAlpha(count>1?1f:0.35f);
            nav.addView(button,a.dp(48),a.dp(48));
            if (direction<0) a.flex(nav,index);
        }
        pages.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener(){
            @Override public void onPageSelected(int pos) {
                index.setText(java.lang.String.format(java.util.Locale.KOREA,"%d / %d",pos+1,count));
            }
        });
        Button more=a.button("자세히 보기",surface,WHITE,()->details(pages.getCurrentItem()));
        more.setPadding(a.dp(9),0,a.dp(9),0);
        if (!a.compact()) nav.addView(more);
        card.addView(nav);
        if (a.compact()) card.addView(more);
        return card;
    }

    private View portrait(JSONObject c,int position,boolean full) {
        FrameLayout frame=new FrameLayout(a);
        frame.setBackgroundColor(DARK);
        ImageView art=new ImageView(a);
        art.setScaleType(full?ImageView.ScaleType.FIT_CENTER:ImageView.ScaleType.CENTER_CROP);
        art.setAdjustViewBounds(true);
        FrameLayout.LayoutParams layout=new FrameLayout.LayoutParams(-1,-1,Gravity.END);
        if (!full) {
            layout.leftMargin=a.dp(95);
            layout.bottomMargin=-a.dp(82);
        }
        frame.addView(art,layout);
        Roster.display(art,c);
        if (full) return frame;
        LinearLayout words=a.column(16);
        words.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{DARK,0xf5131b23,0x9e131b23,0x04131b23,0x01131b23}));
        String rank=Roster.power(c)<0?"전투력 미제공":position==0?"최고 전투력":"전투력 순위  "+(position+1);
        words.addView(a.label(rank,13,GOLD,true));
        a.gap(words,3);
        TextView name=a.label(c.optString("name"),20,WHITE,true);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(name);
        words.addView(a.label(c.optString("server")+" · "+c.optString("job")+" · Lv."+c.optString("level"),13,LIGHT,false));
        words.addView(new Space(a),new LinearLayout.LayoutParams(-1,0,1));
        if (c.optBoolean("missing")) words.addView(a.label("상세 정보 없음",14,GOLD,true));
        else {
            words.addView(a.label("아이템 레벨  "+c.optString("gear","—"),14,WHITE,true));
            words.addView(a.label("전투력  "+(c.optString("power").isEmpty()?"—":c.optString("power")),14,WHITE,true));
        }
        frame.addView(words,-1,-1);
        return frame;
    }
    private void select() {
        String[] names=new String[roster.records.size()];
        for (int i=0;i<names.length;i++) {
            JSONObject c=roster.records.get(i);
            names[i]=c.optString("name")+"  ·  "+c.optString("job")+"  ·  전투력 "+(Roster.power(c)<0?"—":c.optString("power"));
        }
        LinearLayout list=a.column(16);
        AlertDialog dialog=a.sheet("원정대 캐릭터",list).setNegativeButton("닫기",null).create();
        for (int i=0;i<names.length;i++) {
            int index=i;
            Button entry=a.button(names[i],index==pages.getCurrentItem()?PALE:WHITE,TEAL,()->{
                pages.setCurrentItem(index,false);
                dialog.dismiss();
            });
            entry.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            list.addView(entry);
        }
        a.present(dialog);
    }
    private void details(int position) {
        JSONObject c=roster.records.get(position);
        String name=c.optString("name");
        LinearLayout panel=a.column(14);
        panel.setBackgroundColor(WHITE);
        if (!c.optString("portrait").isEmpty()) panel.addView(portrait(c,position,true),-1,a.dp(284));
        a.gap(panel,10);
        panel.addView(a.label(c.optString("server")+" · "+c.optString("job")+" · Lv."+c.optString("level"),14,TEAL,true));
        row(panel,"아이템 레벨",c.optString("gear"));
        row(panel,"전투력",c.optString("power"));
        JSONArray rows=c.optJSONArray("rows");
        if (rows!=null) for (int i=0;i<rows.length();i++) {
            JSONArray line=rows.optJSONArray(i);
            if (line!=null) row(panel,line.optString(0),line.optString(1));
        }
        if (c.optBoolean("missing")) panel.addView(a.label("상세 정보를 불러오지 못했습니다. 전투정보실에서 확인하세요.",14,RED,false));
        a.present(a.sheet(name,panel).setPositiveButton("닫기",null)
            .setNeutralButton("전투정보실",(dialog,i)->{
                try { a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://lostark.game.onstove.com/Profile/Character/"+Uri.encode(name)))); }
                catch (ActivityNotFoundException e) { a.toast("브라우저가 필요합니다."); }
            }));
    }
    private void row(LinearLayout panel,String key,String value) {
        if (value.isEmpty()) return;
        a.gap(panel,9);
        if (a.compact() || key.length()>10) {
            panel.addView(a.label(key,CAPTION_SP,SUB,false));
            panel.addView(a.label(value,BODY_SP,INK,true));
            return;
        }
        LinearLayout line=a.row();
        line.addView(a.label(key+"  ",13,SUB,false));
        TextView v=a.label(value,14,INK,true);
        v.setGravity(Gravity.END);
        a.flex(line,v);
        panel.addView(line);
    }
}
