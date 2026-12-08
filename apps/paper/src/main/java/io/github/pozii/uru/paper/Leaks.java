package io.github.pozii.uru.paper;

import io.github.pozii.uru.core.Diagnostics;
import java.lang.ref.WeakReference;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;

final class Leaks {

    private record Ghost(String plugin, String root, WeakReference<Plugin> instance, WeakReference<ClassLoader> loader, List<WeakReference<Thread>> threads) {}

    private final Map<String, List<Ghost>> ghosts = new ConcurrentHashMap<>();

    static List<Thread> threads(String root) {
        return Thread.getAllStackTraces().entrySet().stream()
            .filter(entry -> entry.getKey().isAlive() && runs(root, entry.getValue()))
            .map(Map.Entry::getKey).toList();
    }

    void retire(String project, Plugin plugin, String root, List<Thread> threads) {
        ghosts.computeIfAbsent(project, key -> new CopyOnWriteArrayList<>()).add(new Ghost(plugin.getName(), root, new WeakReference<>(plugin),
            new WeakReference<>(plugin.getClass().getClassLoader()), threads.stream().map(WeakReference::new).toList()));
    }

    void forget(String project) {
        ghosts.remove(project);
    }

    List<String> check(String project) {
        System.gc();
        List<Ghost> list = ghosts.getOrDefault(project, List.of());
        List<String> findings = new ArrayList<>();
        for (Ghost ghost : list) {
            List<String> found = new ArrayList<>();
            ghost.threads().stream().map(WeakReference::get)
                .filter(thread -> thread != null && thread.isAlive() && runs(ghost.root(), thread.getStackTrace()))
                .forEach(thread -> found.add("thread \"" + thread.getName() + "\" is still running"));
            Plugin plugin = ghost.instance().get();
            if (plugin != null) {
                long tasks = Bukkit.getScheduler().getPendingTasks().stream().filter(task -> task.getOwner() == plugin).count()
                    + Bukkit.getScheduler().getActiveWorkers().stream().filter(worker -> worker.getOwner() == plugin).count();
                if (tasks > 0) found.add(tasks + " scheduler task" + (tasks == 1 ? " was" : "s were") + " not cancelled");
                if (!HandlerList.getRegisteredListeners(plugin).isEmpty()) found.add("event listeners are still registered");
                if (!Bukkit.getServicesManager().getRegistrations(plugin).isEmpty()) found.add("services are still registered");
            }
            ClassLoader loader = ghost.loader().get();
            if (loader != null) DriverManager.drivers().filter(driver -> driver.getClass().getClassLoader() == loader)
                .forEach(driver -> found.add("JDBC driver " + driver.getClass().getName() + " is still registered"));
            if (loader == null && found.isEmpty()) list.remove(ghost);
            else if (found.isEmpty()) found.add("old classes are still in memory, something still references them");
            found.forEach(finding -> findings.add(ghost.plugin() + ": " + finding));
        }
        return findings;
    }

    private static boolean runs(String root, StackTraceElement[] frames) {
        return Arrays.stream(frames).anyMatch(frame -> Diagnostics.owns(root, frame.getClassName()));
    }
}
