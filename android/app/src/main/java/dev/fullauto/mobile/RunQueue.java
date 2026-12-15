package dev.fullauto.mobile;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class RunQueue {
    private final List<String> ids;
    private final Set<String> members = new HashSet<>();
    final boolean prize;
    private int index;
    private boolean stopped, started;

    RunQueue(List<String> selected, boolean prize) {
        ids = new ArrayList<>(new LinkedHashSet<>(selected));
        if (ids.isEmpty()) throw new IllegalArgumentException();
        this.prize = prize;
    }

    String current() { return stopped || index >= ids.size() ? null : ids.get(index); }

    boolean claim(String id, String member) {
        if (id == null || !id.equals(current()) || started || member.isEmpty()) return false;
        started = members.add(member);
        return started;
    }

    boolean advance(String id) {
        if (id == null || !id.equals(current())) return false;
        index++;
        started = false;
        return true;
    }

    List<String> ids() { return java.util.Collections.unmodifiableList(ids); }
    boolean finished(String id) { return ids.subList(0,index).contains(id); }

    void stop() { stopped = true; }
    String progress() { return (index+1) + " / " + ids.size(); }
}
