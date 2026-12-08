package io.github.pozii.uru.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class ErrorLog {

    public enum Kind { BUILD, ENABLE, RUNTIME }

    public record Entry(Kind kind, String summary, String location, String trace, int count) {

        public String describe() {
            return summary + (location.isEmpty() ? "" : " at " + location) + (count > 1 ? " x" + count : "");
        }
    }

    private final Map<String, Map<String, Entry>> projects = new ConcurrentHashMap<>();

    public Entry add(String project, Kind kind, String summary, String location, String trace) {
        return entries(project).merge(kind + "|" + summary + "|" + location, new Entry(kind, summary, location, trace, 1),
            (old, fresh) -> new Entry(kind, summary, location, old.trace(), old.count() + 1));
    }

    public void clear(String project, Kind... kinds) {
        Set<Kind> cleared = Set.of(kinds);
        Map<String, Entry> entries = entries(project);
        synchronized (entries) {
            entries.values().removeIf(entry -> cleared.contains(entry.kind()));
        }
    }

    public List<Entry> get(String project) {
        Map<String, Entry> entries = entries(project);
        synchronized (entries) {
            return List.copyOf(entries.values());
        }
    }

    public void forget(String project) {
        projects.remove(project);
    }

    private Map<String, Entry> entries(String project) {
        return projects.computeIfAbsent(project, key -> Collections.synchronizedMap(new LinkedHashMap<>()));
    }
}
