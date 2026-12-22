package dev.fullauto.mobile;

import java.util.*;

final class RunQueue {
    static final int PARALLEL_LIMIT=3;
    private final List<String> ids;
    private final Set<String> members=new HashSet<>();
    private final Set<String> authorized=new HashSet<>();
    private final Set<String> completed=new HashSet<>();
    private final Set<String> prizeAccounts;
    private final int limit;
    private boolean stopped;

    RunQueue(List<String> selected,Set<String> prizeAccounts,int limit) {
        ids=Collections.unmodifiableList(new ArrayList<>(new LinkedHashSet<>(selected)));
        if (ids.isEmpty() || limit<1 || limit>PARALLEL_LIMIT) throw new IllegalArgumentException();
        this.prizeAccounts=new HashSet<>(prizeAccounts);
        this.prizeAccounts.retainAll(ids);
        this.limit=limit;
    }
    RunQueue(List<String> selected,Set<String> prizeAccounts) { this(selected,prizeAccounts,1); }
    boolean prize(String id) { return prizeAccounts.contains(id); }

    List<String> active() {
        List<String> batch=new ArrayList<>();
        if (stopped) return batch;
        for (String id:ids) {
            if (completed.contains(id)) continue;
            batch.add(id);
            if (batch.size()==limit) break;
        }
        return batch;
    }

    String current() { return active().isEmpty()?null:active().get(0); }
    boolean claim(String id,String member) {
        if (!active().contains(id) || authorized.contains(id) || member.isEmpty() || !members.add(member)) return false;
        authorized.add(id);
        return true;
    }
    boolean advance(String id) { return active().contains(id) && completed.add(id); }
    List<String> ids() { return ids; }
    boolean finished(String id) { return completed.contains(id); }
    int completed() { return completed.size(); }
    void stop() { stopped=true; }
    String progress() { return Math.min(completed.size()+1,ids.size())+" / "+ids.size(); }
}
