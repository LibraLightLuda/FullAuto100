package dev.fullauto.mobile;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.*;

// Keep one source of truth for the UI, clipboard and Android shares.
final class AccountStats {
    static final class Charge {
        final String date,method;
        final long amount;
        Charge(JSONArray row,int year) throws JSONException {
            date=row.getString(0);
            method=row.getString(1);
            amount=row.getLong(2);
            if (!date.matches("\\d{4}\\.\\d{2}\\.\\d{2}(?: \\d{2}:\\d{2}(?::\\d{2})?)?")
                || !method.matches("[가-힣a-zA-Z +]{1,100}") || amount<=0 || amount>1_000_000_000_000L)
                throw new JSONException("Payment data");
            try {
                int y=LocalDate.parse(date.substring(0,10).replace('.','-')).getYear();
                if (y<2017 || y>year) throw new JSONException("Payment year");
                if (date.length()>10) LocalTime.parse(date.substring(11));
            } catch (DateTimeException e) { throw new JSONException("Payment date"); }
        }
    }
    static final class Group {
        final String key;
        long amount;
        int count;
        Group(String key) { this.key=key; }
        void add(long value) { amount+=value; count++; }
    }
    final List<Charge> charges=new ArrayList<>();
    final List<Group> years,months,methods;
    final String updated;
    final int minutes,year;
    private final long at;
    long total;
    Charge largest;

    AccountStats(String raw) throws JSONException {
        JSONObject data=new JSONObject(raw);
        at=data.getLong("at");
        minutes=data.getInt("minutes");
        year=data.getInt("year");
        if (at<=0 || minutes<0 || year<2017 || year>2200) throw new JSONException("Stats");
        updated=Instant.ofEpochMilli(at).atZone(ZoneId.of("Asia/Seoul"))
            .format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm",Locale.KOREA));
        JSONArray rows=data.getJSONArray("rows");
        Map<String,Group> annual=new TreeMap<>(Collections.reverseOrder());
        Map<String,Group> monthly=new TreeMap<>(Collections.reverseOrder());
        Map<String,Group> ways=new TreeMap<>();
        for (int i=0;i<rows.length();i++) {
            Charge c=new Charge(rows.getJSONArray(i),year);
            charges.add(c);
            total+=c.amount;
            if (largest==null || c.amount>largest.amount) largest=c;
            annual.computeIfAbsent(c.date.substring(0,4),Group::new).add(c.amount);
            monthly.computeIfAbsent(c.date.substring(0,7),Group::new).add(c.amount);
            ways.computeIfAbsent(c.method,Group::new).add(c.amount);
        }
        charges.sort(Comparator.comparing((Charge c)->c.date).reversed());
        years=new ArrayList<>(annual.values());
        months=new ArrayList<>(monthly.values());
        methods=new ArrayList<>(ways.values());
        methods.sort(Comparator.comparingLong((Group g)->g.amount).reversed());
    }
    String json() {
        try {
            JSONArray rows=new JSONArray();
            for (Charge c:charges) rows.put(new JSONArray().put(c.date).put(c.method).put(c.amount));
            return new JSONObject().put("minutes",minutes).put("at",at).put("year",year).put("rows",rows).toString();
        } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
    }
    static String num(long value) { return String.format(Locale.KOREA,"%,d",value); }
    static String won(long value) { return num(value)+"원"; }
    String hours() { return num(minutes/60)+"시간 "+minutes%60+"분"; }
    String duration() {
        int days=minutes/1440;
        return (days>=360?days/360+"년 ":"")+(days>=30?days/30%12+"개월 ":"")
            +days%30+"일 "+minutes/60%24+"시간 "+minutes%60+"분";
    }
    String first() { return charges.get(charges.size()-1).date; }
    String recent() { return charges.get(0).date; }
    long average() { return charges.isEmpty()?0:Math.round((double)total/charges.size()); }
    String percent(Group g) { return String.format(Locale.KOREA,"%.1f%%",100.0*g.amount/total); }
    List<Group> topMonths() {
        List<Group> top=new ArrayList<>(months);
        top.sort(Comparator.comparingLong((Group g)->g.amount).reversed());
        return top.subList(0,Math.min(top.size(),5));
    }
    private void section(StringBuilder out,String heading,List<Group> groups) {
        out.append("\n\n").append(heading);
        for (Group g:groups) out.append("\n").append(g.key).append("  ·  ").append(won(g.amount))
            .append("  /  ").append(num(g.count)).append("건  /  ").append(percent(g));
    }
    String annualReport() {
        StringBuilder out=new StringBuilder("로스트아크  ·  누적 플레이 ").append(hours())
            .append("\nSTOVE 전체 결제  ·  2017~").append(year)
            .append("\n합계 ").append(won(total)).append("  /  ").append(num(charges.size())).append("건");
        if (largest!=null) {
            out.append("\n건당 평균 ").append(won(average()));
            section(out,"연도별 결제",years);
        }
        return out.toString();
    }
    String report() {
        StringBuilder out=new StringBuilder("로스트아크  ·  플레이 기록\n").append(hours())
            .append("\n").append(num(minutes)).append("분  ·  ").append(num(minutes/1440)).append("일 (24시간 기준)")
            .append("\n").append(duration()).append("  (월 30일 환산)")
            .append("\n\nSTOVE 전체 결제  ·  2017~").append(year)
            .append("\n합계 ").append(won(total)).append("  /  ").append(num(charges.size())).append("건");
        if (largest!=null) {
            out.append("\n건당 평균 ").append(won(average())).append("\n첫 결제 ").append(first())
                .append("\n최근 결제 ").append(recent()).append("\n최대 결제 ").append(won(largest.amount))
                .append("  ·  ").append(largest.date).append("  ·  ").append(largest.method);
            section(out,"연도별 결제",years);
            section(out,"월별 결제 TOP 5",topMonths());
            section(out,"월별 전체",months);
            section(out,"결제 수단별",methods);
            out.append("\n\n전체 결제 내역");
            for (Charge c:charges) out.append("\n").append(c.date).append("  ·  ").append(c.method).append("  ·  ").append(won(c.amount));
        } else out.append("\n결제 내역 없음");
        return out.append("\n\n조회 ").append(updated).append(" KST").toString();
    }
}
