package io.github.pozii.uru.paper;

import io.github.pozii.uru.core.Diagnostics;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;
import net.kyori.adventure.text.format.NamedTextColor;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

final class LogTap extends AbstractAppender {

    record Target(String project, String plugin, Set<String> loggers, String root) {}

    private static final int KEPT = 200;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final Pattern FORMATTING = Pattern.compile("\u001B\\[[;\\d]*m|§.");

    private final Map<String, Target> targets = new ConcurrentHashMap<>();
    private final Map<String, Deque<String>> history = new ConcurrentHashMap<>();
    private final Reporter reporter;
    private final String own;
    private final BiConsumer<Target, LogEvent> errors;

    LogTap(Reporter reporter, String own, BiConsumer<Target, LogEvent> errors) {
        super("Uru", null, null, true, Property.EMPTY_ARRAY);
        this.reporter = reporter;
        this.own = own;
        this.errors = errors;
    }

    void watch(Target target) {
        targets.put(target.project(), target);
    }

    void forget(String project) {
        targets.remove(project);
        history.remove(project);
    }

    List<String> recent(String project, int count) {
        Deque<String> lines = history.getOrDefault(project, new ArrayDeque<>());
        synchronized (lines) {
            return lines.stream().skip(Math.max(0, lines.size() - count)).toList();
        }
    }

    void attach() {
        start();
        ((Logger) LogManager.getRootLogger()).addAppender(this);
    }

    void detach() {
        ((Logger) LogManager.getRootLogger()).removeAppender(this);
        stop();
    }

    static String plain(LogEvent event) {
        return FORMATTING.matcher(event.getMessage().getFormattedMessage()).replaceAll("").strip();
    }

    @Override
    public void append(LogEvent event) {
        if (own.equals(event.getLoggerName())) return;
        String text = plain(event);
        Target target = targets.values().stream().filter(candidate -> matches(candidate, event, text)).findFirst().orElse(null);
        if (target == null) return;
        Level level = event.getLevel();
        Deque<String> lines = history.computeIfAbsent(target.project(), key -> new ArrayDeque<>());
        synchronized (lines) {
            lines.addLast(TIME.format(Instant.ofEpochMilli(event.getTimeMillis())) + " " + level + " " + text);
            if (lines.size() > KEPT) lines.removeFirst();
        }
        if (level.isMoreSpecificThan(Level.ERROR)) {
            errors.accept(target, event);
            return;
        }
        NamedTextColor color = level.isMoreSpecificThan(Level.WARN) ? NamedTextColor.YELLOW : NamedTextColor.WHITE;
        reporter.players(text.startsWith("[" + target.plugin() + "]") ? text : "[" + target.plugin() + "] " + text, color, event.getThrown() == null ? null : Reporter.trace(event.getThrown()));
    }

    private static boolean matches(Target target, LogEvent event, String text) {
        String logger = event.getLoggerName();
        return target.loggers().contains(logger) || Diagnostics.owns(target.root(), logger) || text.startsWith("[" + target.plugin() + "]")
            || event.getThrown() != null && Diagnostics.locate(event.getThrown(), target.root()) != null;
    }
}
