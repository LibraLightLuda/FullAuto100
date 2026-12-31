package dev.fullauto.mobile;

import android.content.SharedPreferences;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewFeature;
import org.json.JSONArray;
import org.json.JSONException;
import java.text.SimpleDateFormat;
import java.util.*;

final class Accounts {
    record FlakeBalance(long amount, long checkedAt) {}

    final List<String> order = new ArrayList<>();
    private final SharedPreferences prefs;
    Accounts(SharedPreferences prefs) {
        this(prefs,true);
    }
    Accounts(SharedPreferences prefs,boolean recoverInterrupted) {
        this.prefs = prefs;
        for (String id : prefs.getString("order","").split(",")) {
            if (!id.isEmpty()) order.add(id);
        }
        if (recoverInterrupted) {
            String interrupted = prefs.getString("active","");
            Set<String> interruptedIds=new HashSet<>(prefs.getStringSet("activeIds",Collections.emptySet()));
            if (order.contains(interrupted)) interruptedIds.add(interrupted);
            for (String id:interruptedIds) if (order.contains(id)) record(id,"중단됨","앱 종료 전 마지막 결과를 확인하세요.");
            clean();
        }
    }
    private void clean() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return;
        for (String key : prefs.getAll().keySet()) {
            if (!key.startsWith("delete.")) continue;
            try {
                ProfileStore.getInstance().deleteProfile(key.substring(7));
                prefs.edit().remove(key).apply();
            } catch (IllegalStateException inMemory) {
                // A loaded profile can be deleted only on the next cold start.
            }
        }
    }
    String name(String id) { return prefs.getString("name."+id,""); }
    boolean ready(String id) { return prefs.getBoolean("ready."+id,false); }
    boolean enabled(String id) { return ready(id) && prefs.getBoolean("enabled."+id,true); }
    Set<String> prizeAccounts(Collection<String> ids) {
        Set<String> selected=new HashSet<>();
        for (String id:ids) {
            if (ready(id) && prefs.getBoolean("prize."+id,false)) selected.add(id);
        }
        return selected;
    }
    void savePrizeAccounts(Collection<String> shown,Set<String> selected) {
        var edit=prefs.edit();
        for (String id:shown) {
            if (order.contains(id) && ready(id)) edit.putBoolean("prize."+id,selected.contains(id));
        }
        edit.apply();
    }
    List<String> connected() {
        List<String> ids=new ArrayList<>();
        for (String id:order) if (ready(id)) ids.add(id);
        return ids;
    }
    void enable(String id,boolean value) { prefs.edit().putBoolean("enabled."+id,value).apply(); }
    void ready(String id,boolean value) { prefs.edit().putBoolean("ready."+id,value).apply(); }
    void rename(String id,String name) { prefs.edit().putString("name."+id,name).apply(); }
    String bind(String id, String member, boolean manual) {
        if (member.isEmpty() || !order.contains(id)) return "계정을 확인할 수 없습니다.";
        String previous = prefs.getString("member."+id,"");
        if (!manual && !previous.isEmpty() && !previous.equals(member)) {
            return "연결된 계정이 바뀌었습니다. 로그인 관리에서 다시 확인하세요.";
        }
        for (String other : order) {
            if (!other.equals(id) && member.equals(prefs.getString("member."+other,""))) {
                return "이미 ‘"+name(other)+"’에 연결된 계정입니다.";
            }
        }
        var edit=prefs.edit().putString("member."+id,member);
        if (!previous.equals(member)) {
            edit.remove("stats."+id).remove("roster."+id).remove("prize."+id)
                .remove("omissions."+id)
                .remove("flakes."+id).remove("flakesAt."+id);
        }
        edit.apply();
        return "";
    }
    boolean matches(String id,String member) {
        return order.contains(id) && !member.isEmpty() && member.equals(prefs.getString("member."+id,""));
    }
    FlakeBalance flakeBalance(String id) {
        long checkedAt=prefs.getLong("flakesAt."+id,0);
        return checkedAt == 0 ? null : new FlakeBalance(prefs.getLong("flakes."+id,0),checkedAt);
    }
    boolean saveFlakeBalance(String id,String member,long amount,long checkedAt) {
        if (amount < 0 || checkedAt <= 0 || !matches(id,member)) return false;
        FlakeBalance previous=flakeBalance(id);
        if (previous!=null && previous.checkedAt()>checkedAt) return false;
        prefs.edit().putLong("flakes."+id,amount).putLong("flakesAt."+id,checkedAt).apply();
        return true;
    }
    boolean hasStats(String id) { return prefs.contains("stats."+id); }
    AccountStats stats(String id) {
        String data=prefs.getString("stats."+id,null);
        if (data==null) return null;
        try { return new AccountStats(data); }
        catch (JSONException | IllegalArgumentException invalid) { return null; }
    }
    Roster roster(String id) {
        try { return new Roster(prefs.getString("roster."+id,"{}")); }
        catch (JSONException invalid) { return null; }
    }
    boolean saveRoster(String id,String member,Roster roster) {
        if (!matches(id,member) || !ready(id)) return false;
        prefs.edit().putString("roster."+id,roster.json()).apply();
        return true;
    }
    boolean saveStats(String id,String member,AccountStats result) {
        if (!matches(id,member) || !ready(id)) return false;
        prefs.edit().putString("stats."+id,result.json()).apply();
        return true;
    }
    private Set<String> activeIds() { return new HashSet<>(prefs.getStringSet("activeIds",Collections.emptySet())); }
    void start(String id) {
        Set<String> active=activeIds();
        active.add(id);
        prefs.edit().putStringSet("activeIds",active).apply();
    }
    String add(String name) {
        String id = "fa" + UUID.randomUUID().toString().replace("-","");
        order.add(id);
        prefs.edit().putString("name."+id,name).putString("order",String.join(",",order)).apply();
        return id;
    }
    void move(String id,int delta) {
        int index = order.indexOf(id);
        Collections.swap(order,index,index+delta);
        prefs.edit().putString("order",String.join(",",order)).apply();
    }
    void delete(String id) {
        order.remove(id);
        prefs.edit().putString("order",String.join(",",order)).putBoolean("delete."+id,true)
            .remove("flakes."+id).remove("flakesAt."+id).remove("prize."+id).remove("omissions."+id)
            .remove("roster."+id).remove("stats."+id).remove("member."+id).remove("name."+id).remove("enabled."+id).remove("log."+id).remove("ready."+id).apply();
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return;
        try {
            if (ProfileStore.getInstance().deleteProfile(id)) prefs.edit().remove("delete."+id).apply();
        } catch (IllegalStateException loaded) {
            var profile = ProfileStore.getInstance().getProfile(id);
            if (profile != null) {
                profile.getCookieManager().removeAllCookies(null);
                profile.getWebStorage().deleteAllData();
            }
        }
    }
    List<String> selected() {
        List<String> ids = new ArrayList<>();
        for (String id : order) if (enabled(id)) ids.add(id);
        return ids;
    }
    JSONArray logs(String id) {
        try { return new JSONArray(prefs.getString("log."+id,"[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }
    void record(String id,String title,String details) {
        record(id,title,details,List.of());
    }
    List<String> latestOmissions(String id) {
        List<String> values=new ArrayList<>();
        try {
            JSONArray items=new JSONArray(prefs.getString("omissions."+id,"[]"));
            for (int i=0;i<items.length();i++) {
                String item=items.optString(i,"");
                if (!item.isBlank()) values.add(item);
            }
        } catch (JSONException invalid) {
            return List.of();
        }
        return values;
    }
    void record(String id,String title,String details,List<String> omissions) {
        String time = new SimpleDateFormat("MM.dd  HH:mm", Locale.KOREA).format(new Date());
        JSONArray recent = new JSONArray().put(time + "    " + title + "\n" + details.trim());
        JSONArray old = logs(id);
        for (int i=0; i<Math.min(old.length(),4); i++) recent.put(old.optString(i));
        Set<String> active=activeIds();
        active.remove(id);
        prefs.edit().putString("log."+id,recent.toString())
            .putString("omissions."+id,new JSONArray(omissions).toString())
            .remove("active").putStringSet("activeIds",active).apply();
    }
}
