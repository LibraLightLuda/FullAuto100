package dev.fullauto.mobile;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

final class RunQueue {
    private final List<String> ids;
    final boolean prize;
    private int index;
    private boolean stopped;
    RunQueue(List<String> selected, boolean prize) {
        ids = new ArrayList<>(new LinkedHashSet<>(selected));
        if (ids.isEmpty()) throw new IllegalArgumentException();
        this.prize = prize;
    }
    String current() { return stopped || index >= ids.size() ? null : ids.get(index); }
    boolean advance(String id) {
        if (id == null || !id.equals(current())) return false;
        index++;
        return true;
    }
    void stop() { stopped = true; }
    String progress() { return (index+1) + " / " + ids.size(); }
}
