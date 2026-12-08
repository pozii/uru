package io.github.pozii.uru.paper;

import io.github.pozii.uru.core.Builder;
import io.github.pozii.uru.core.Diagnostics;
import io.github.pozii.uru.core.ErrorLog;
import io.github.pozii.uru.core.ErrorLog.Kind;
import io.github.pozii.uru.core.LocalGuard;
import io.github.pozii.uru.core.Project;
import io.github.pozii.uru.core.ProjectRegistry;
import io.github.pozii.uru.core.Watcher;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.apache.logging.log4j.core.LogEvent;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.java.JavaPlugin;

public final class UruPaper extends JavaPlugin {

    private static final int TRACE_PAGE = 15;
    private static final long LEAK_DELAY = 100;

    private final Map<String, Watcher> watchers = new ConcurrentHashMap<>();
    private final Map<String, String> loaded = new ConcurrentHashMap<>();
    private final Map<String, String> roots = new ConcurrentHashMap<>();
    private final Map<String, String> results = new ConcurrentHashMap<>();
    private final Map<String, Boolean> queued = new ConcurrentHashMap<>();
    private final Set<String> paused = ConcurrentHashMap.newKeySet();
    private final Set<String> dirty = ConcurrentHashMap.newKeySet();
    private final ErrorLog errors = new ErrorLog();
    private final Leaks leaks = new Leaks();
    private volatile String enabling;
    private volatile String building;
    private volatile long buildingSince;
    private volatile Process process;
    private volatile boolean cancelled;
    private ExecutorService builds;
    private ProjectRegistry registry;
    private PluginSwapper swapper;
    private Reporter reporter;
    private LogTap tap;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!getConfig().getBoolean("allow-non-local") && !LocalGuard.isLocal(getServer().getIp())) {
            getLogger().severe("Uru only runs on local development servers. Set server-ip=127.0.0.1 in server.properties.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        Path data = getDataFolder().toPath();
        try {
            registry = new ProjectRegistry(data.resolve("projects.properties"));
            swapper = new PluginSwapper(data.resolve("runtime"));
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Uru could not start", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        reporter = new Reporter(getLogger());
        tap = new LogTap(reporter, getName(), this::logged);
        tap.attach();
        builds = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("uru-build").factory());
        getCommand("uru").setExecutor(new UruCommand(this));
        registry.all().forEach(this::start);
    }

    @Override
    public void onDisable() {
        if (builds != null) builds.shutdownNow();
        Process running = process;
        if (running != null) Builder.cancel(running);
        watchers.values().forEach(this::close);
        watchers.clear();
        if (tap != null) tap.detach();
    }

    Collection<Project> projects() {
        return registry.all();
    }

    void add(CommandSender sender, String raw) {
        Path dir = Path.of(raw.startsWith("~") ? System.getProperty("user.home") + raw.substring(1) : raw).toAbsolutePath().normalize();
        if (!Files.isDirectory(dir) || !Builder.supports(dir)) {
            Reporter.reply(sender, "No Gradle or Maven project found at " + dir, NamedTextColor.RED);
            return;
        }
        String name = dir.getFileName().toString();
        if (registry.get(name).isPresent()) {
            Reporter.reply(sender, "A project named " + name + " already exists", NamedTextColor.RED);
            return;
        }
        Project project = new Project(name, dir, "");
        try {
            registry.add(project);
        } catch (IOException e) {
            reporter.error("Could not save project " + name, e);
            return;
        }
        Reporter.reply(sender, "Added " + name + ", watching " + dir, NamedTextColor.GREEN);
        start(project);
    }

    void remove(CommandSender sender, String name) {
        project(sender, name, project -> {
            close(watchers.remove(project.name()));
            try {
                unload(project.name());
                registry.remove(project.name());
                tap.forget(project.name());
                errors.forget(project.name());
                Set.of(paused, dirty).forEach(set -> set.remove(project.name()));
                Reporter.reply(sender, "Removed " + project.name(), NamedTextColor.GREEN);
            } catch (Exception e) {
                reporter.error("Could not remove " + project.name(), e);
            }
        });
    }

    void reload(CommandSender sender, String name) {
        project(sender, name, project -> queue(project.name(), true));
    }

    void task(CommandSender sender, String name, String task) {
        project(sender, name, project -> {
            try {
                registry.add(project.withTask(task));
                Reporter.reply(sender, project.name() + " builds with " + (task.isBlank() ? "the default task" : task), NamedTextColor.GREEN);
            } catch (IOException e) {
                reporter.error("Could not save project " + project.name(), e);
            }
        });
    }

    void pause(CommandSender sender, String name) {
        project(sender, name, project -> {
            paused.add(project.name());
            Reporter.reply(sender, project.name() + " paused, changes are collected until /uru resume " + project.name(), NamedTextColor.GOLD);
        });
    }

    void resume(CommandSender sender, String name) {
        project(sender, name, project -> {
            paused.remove(project.name());
            boolean changed = dirty.remove(project.name());
            Reporter.reply(sender, project.name() + " resumed" + (changed ? ", building collected changes" : ""), NamedTextColor.GREEN);
            if (changed) queue(project.name(), false);
        });
    }

    void status(CommandSender sender) {
        if (registry.all().isEmpty()) Reporter.reply(sender, "No projects. Use /uru add <path>", NamedTextColor.GRAY);
        registry.all().forEach(project -> {
            String name = project.name();
            boolean active = name.equals(building);
            String state = active ? "building for " + (System.currentTimeMillis() - buildingSince) / 1000 + " s"
                : queued.containsKey(name) ? "queued"
                : paused.contains(name) ? "paused" + (dirty.contains(name) ? ", changes waiting" : "")
                : "watching";
            String last = results.get(name);
            Reporter.reply(sender, name + ": " + state + (last == null ? "" : ", last " + last), active || queued.containsKey(name) ? NamedTextColor.AQUA : paused.contains(name) ? NamedTextColor.GOLD : NamedTextColor.GRAY);
        });
    }

    void cancel(CommandSender sender, String name) {
        List<String> dropped = queued.keySet().stream().filter(key -> name.isBlank() || key.equalsIgnoreCase(name)).toList();
        dropped.forEach(queued::remove);
        String active = building;
        Process running = process;
        boolean stopped = active != null && running != null && (name.isBlank() || active.equalsIgnoreCase(name));
        if (stopped) {
            cancelled = true;
            Builder.cancel(running);
        }
        Reporter.reply(sender, stopped || !dropped.isEmpty()
            ? (stopped ? "Cancelled the build of " + active : "") + (stopped && !dropped.isEmpty() ? ", " : "") + (dropped.isEmpty() ? "" : "dropped " + dropped.size() + " queued build" + (dropped.size() == 1 ? "" : "s"))
            : "Nothing to cancel", NamedTextColor.GOLD);
    }

    void errors(CommandSender sender, String argument) {
        String[] parts = argument.trim().split("\\s+", 2);
        if (parts[0].equalsIgnoreCase("clear")) {
            String name = parts.length > 1 ? parts[1] : "";
            if (name.isBlank()) registry.all().forEach(project -> errors.clear(project.name(), Kind.values()));
            else project(sender, name, project -> errors.clear(project.name(), Kind.values()));
            Reporter.reply(sender, "Errors cleared", NamedTextColor.GREEN);
            return;
        }
        String name = argument.trim();
        if (!name.isBlank() && registry.get(name).isEmpty()) {
            Reporter.reply(sender, "Unknown project " + name, NamedTextColor.RED);
            return;
        }
        List<Map.Entry<String, ErrorLog.Entry>> all = numbered();
        int shown = 0;
        for (int i = 0; i < all.size(); i++) {
            Map.Entry<String, ErrorLog.Entry> item = all.get(i);
            if (!name.isBlank() && !item.getKey().equalsIgnoreCase(name)) continue;
            shown++;
            ErrorLog.Entry entry = item.getValue();
            Reporter.reply(sender, "#" + (i + 1) + " " + item.getKey() + " " + entry.kind().name().toLowerCase(Locale.ROOT) + ": " + entry.describe(),
                entry.kind() == Kind.BUILD ? NamedTextColor.GOLD : NamedTextColor.RED, entry.trace().isEmpty() ? null : entry.trace());
        }
        Reporter.reply(sender, shown == 0 ? "No errors" : "/uru trace <number> shows the full trace", shown == 0 ? NamedTextColor.GREEN : NamedTextColor.GRAY);
    }

    void trace(CommandSender sender, String number, String page) {
        List<Map.Entry<String, ErrorLog.Entry>> all = numbered();
        int index = parse(number, 0) - 1;
        if (index < 0 || index >= all.size()) {
            Reporter.reply(sender, "No error #" + number + ", see /uru errors", NamedTextColor.RED);
            return;
        }
        ErrorLog.Entry entry = all.get(index).getValue();
        List<String> lines = entry.trace().lines().toList();
        int pages = Math.max(1, (lines.size() + TRACE_PAGE - 1) / TRACE_PAGE);
        int current = Math.clamp(parse(page, 1), 1, pages);
        Reporter.reply(sender, "#" + (index + 1) + " " + all.get(index).getKey() + ": " + entry.describe() + " (page " + current + "/" + pages + ")", NamedTextColor.RED);
        lines.stream().skip((long) (current - 1) * TRACE_PAGE).limit(TRACE_PAGE).forEach(line -> sender.sendMessage(Component.text(line, NamedTextColor.GRAY)));
        if (current < pages) Reporter.reply(sender, "/uru trace " + (index + 1) + " " + (current + 1) + " for the next page", NamedTextColor.GRAY);
    }

    void watchErrors(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            Reporter.reply(sender, "Only players can get error alerts", NamedTextColor.RED);
            return;
        }
        boolean enabled = reporter.toggleAlerts(player.getUniqueId());
        Reporter.reply(sender, "Error alerts " + (enabled ? "on, new errors appear on screen" : "off"), enabled ? NamedTextColor.GREEN : NamedTextColor.GRAY);
    }

    void logs(CommandSender sender, String name, String count) {
        project(sender, name, project -> {
            List<String> lines = tap.recent(project.name(), Math.clamp(parse(count, 20), 1, 200));
            if (lines.isEmpty()) Reporter.reply(sender, "No logs from " + project.name() + " yet", NamedTextColor.GRAY);
            lines.forEach(line -> sender.sendMessage(Component.text(line, line.contains(" ERROR ") ? NamedTextColor.RED : line.contains(" WARN ") ? NamedTextColor.YELLOW : NamedTextColor.WHITE)));
        });
    }

    void config(CommandSender sender, String name) {
        project(sender, name, project -> {
            Path dir = data(project.name());
            if (dir == null) {
                Reporter.reply(sender, project.name() + " is not loaded", NamedTextColor.GRAY);
                return;
            }
            Reporter.reply(sender, project.name() + " data folder: " + dir, NamedTextColor.AQUA);
            if (Files.notExists(dir)) {
                Reporter.reply(sender, "  empty", NamedTextColor.GRAY);
                return;
            }
            try (Stream<Path> files = Files.list(dir)) {
                files.sorted().forEach(file -> Reporter.reply(sender, "  " + file.getFileName() + describe(file), NamedTextColor.GRAY));
            } catch (IOException e) {
                reporter.error("Could not read " + dir, e);
            }
        });
    }

    void reset(CommandSender sender, String name, boolean confirmed) {
        project(sender, name, project -> {
            Path dir = data(project.name());
            if (dir == null) {
                Reporter.reply(sender, project.name() + " is not loaded", NamedTextColor.GRAY);
                return;
            }
            if (!confirmed) {
                Reporter.reply(sender, "This deletes " + dir + " and starts " + project.name() + " fresh. Run /uru reset " + project.name() + " confirm", NamedTextColor.GOLD);
                return;
            }
            try {
                unload(project.name());
                if (Files.exists(dir)) {
                    try (Stream<Path> files = Files.walk(dir)) {
                        for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
                    }
                }
                Reporter.reply(sender, "Deleted " + dir + ", starting " + project.name() + " fresh", NamedTextColor.GREEN);
                queue(project.name(), true);
            } catch (Exception e) {
                reporter.error("Could not reset " + project.name(), e);
            }
        });
    }

    void leaks(CommandSender sender, String name) {
        List<Project> projects = name.isBlank() ? List.copyOf(registry.all()) : registry.get(name).stream().toList();
        if (projects.isEmpty()) {
            Reporter.reply(sender, name.isBlank() ? "No projects" : "Unknown project " + name, NamedTextColor.RED);
            return;
        }
        List<String> found = projects.stream().flatMap(project -> leaks.check(project.name()).stream().map(finding -> project.name() + " " + finding)).toList();
        found.forEach(finding -> Reporter.reply(sender, finding, NamedTextColor.GOLD));
        if (found.isEmpty()) Reporter.reply(sender, "No leaks from previous versions", NamedTextColor.GREEN);
    }

    void list(CommandSender sender) {
        if (registry.all().isEmpty()) Reporter.reply(sender, "No projects. Use /uru add <path>", NamedTextColor.GRAY);
        registry.all().forEach(project -> {
            Plugin plugin = getServer().getPluginManager().getPlugin(loaded.getOrDefault(project.name(), ""));
            String state = (plugin == null ? "not loaded" : plugin.getName() + (plugin.isEnabled() ? " enabled" : " disabled")) + (project.task().isBlank() ? "" : ", task " + project.task());
            Reporter.reply(sender, project.name() + " (" + state + ") " + project.dir(), plugin != null && plugin.isEnabled() ? NamedTextColor.GREEN : NamedTextColor.GRAY);
        });
    }

    private void project(CommandSender sender, String name, Consumer<Project> action) {
        registry.get(name).ifPresentOrElse(action, () -> Reporter.reply(sender, "Unknown project " + name, NamedTextColor.RED));
    }

    private List<Map.Entry<String, ErrorLog.Entry>> numbered() {
        return registry.all().stream().flatMap(project -> errors.get(project.name()).stream().map(entry -> Map.entry(project.name(), entry))).toList();
    }

    private Path data(String project) {
        String plugin = loaded.get(project);
        return plugin == null ? null : getServer().getPluginsFolder().toPath().toAbsolutePath().normalize().resolve(plugin);
    }

    private static int parse(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String describe(Path path) {
        try (Stream<Path> files = Files.walk(path)) {
            List<Path> regular = files.filter(Files::isRegularFile).toList();
            long bytes = 0;
            for (Path file : regular) bytes += Files.size(file);
            String size = bytes < 1024 ? bytes + " B" : bytes < 1048576 ? bytes / 1024 + " KB" : bytes / 1048576 + " MB";
            return Files.isDirectory(path) ? "/ (" + regular.size() + " file" + (regular.size() == 1 ? "" : "s") + ", " + size + ")" : " " + size;
        } catch (IOException e) {
            return "";
        }
    }

    private void start(Project project) {
        try {
            watchers.put(project.name(), new Watcher(project.dir(), () -> queue(project.name(), false)));
            queue(project.name(), true);
        } catch (IOException e) {
            reporter.error(project.name() + ": cannot watch " + project.dir(), e);
        }
    }

    private void queue(String name, boolean force) {
        if (!force && paused.contains(name)) {
            dirty.add(name);
            return;
        }
        if (queued.putIfAbsent(name, force) != null) {
            if (force) queued.put(name, true);
            return;
        }
        builds.execute(() -> {
            Boolean forced = queued.remove(name);
            if (forced != null) build(name, forced);
        });
    }

    private void unload(String project) throws ReflectiveOperationException {
        String name = loaded.remove(project);
        Plugin plugin = name == null ? null : getServer().getPluginManager().getPlugin(name);
        if (plugin == null) return;
        List<Thread> threads = Leaks.threads(roots.getOrDefault(project, ""));
        swapper.unload(plugin);
        PluginSwapper.syncCommands();
        retire(project, plugin, threads);
    }

    private void retire(String project, Plugin plugin, List<Thread> threads) {
        leaks.retire(project, plugin, roots.getOrDefault(project, ""), threads);
        getServer().getScheduler().runTaskLater(this, () -> {
            int found = leaks.check(project).size();
            if (found > 0) reporter.warn(project + ": previous version left " + found + " leak" + (found == 1 ? "" : "s") + ", /uru leaks " + project);
        }, LEAK_DELAY);
    }

    private void build(String name, boolean force) {
        Project project = registry.get(name).orElse(null);
        if (project == null) return;
        long start = System.currentTimeMillis();
        building = name;
        buildingSince = start;
        cancelled = false;
        reporter.info(name + ": building");
        List<String> output = new ArrayList<>();
        try {
            List<Path> jars = Builder.build(project, output::add, started -> process = started);
            errors.clear(name, Kind.BUILD);
            if (jars.isEmpty() && force) jars = Builder.outputs(project.dir());
            for (Path jar : jars) {
                PluginDescriptionFile description = PluginSwapper.describe(jar);
                if (description == null) continue;
                if (description.getName().equals(getName())) {
                    reporter.warn(name + ": Uru cannot reload itself");
                    return;
                }
                String root = PluginSwapper.root(jar, description.getMain());
                getServer().getScheduler().runTask(this, () -> swap(project, jar, description, root, start));
                return;
            }
            String outcome = jars.isEmpty() ? "no changes" : "no plugin.yml in build output";
            result(name, outcome);
            reporter.info(name + ": " + outcome);
        } catch (IOException e) {
            if (!cancelled) failed(project, output, e.getMessage());
            else {
                result(name, "build cancelled");
                reporter.warn(name + ": build cancelled");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            building = null;
            process = null;
        }
    }

    private void result(String project, String result) {
        results.put(project, LocalTime.now().truncatedTo(ChronoUnit.SECONDS) + " " + result);
    }

    private void failed(Project project, List<String> output, String reason) {
        output.forEach(line -> reporter.console(project.name() + " | " + line));
        errors.clear(project.name(), Kind.BUILD);
        List<Diagnostics.CompileError> compile = Diagnostics.compileErrors(output);
        String trace = String.join("\n", output.subList(Math.max(0, output.size() - 40), output.size()));
        if (compile.isEmpty()) errors.add(project.name(), Kind.BUILD, reason, "", trace);
        compile.forEach(error -> errors.add(project.name(), Kind.BUILD, error.message(), error.location(), trace));
        String summary = "build failed, " + (compile.isEmpty() ? reason : compile.size() + " compile error" + (compile.size() == 1 ? "" : "s"));
        result(project.name(), summary);
        reporter.fail(project.name() + ": " + summary + ", old version still running", trace);
        reporter.alert(project.name(), compile.isEmpty() ? summary : compile.getFirst().location() + " " + compile.getFirst().message());
        compile.stream().limit(5).forEach(error -> reporter.players("  " + error.location() + " " + error.message(), NamedTextColor.GOLD, null));
        if (compile.size() > 5) reporter.players("  and " + (compile.size() - 5) + " more, /uru errors " + project.name(), NamedTextColor.GRAY, null);
    }

    private void logged(LogTap.Target target, LogEvent event) {
        Throwable thrown = event.getThrown();
        String message = LogTap.plain(event);
        String summary = thrown == null ? message : Diagnostics.summary(thrown);
        String location = thrown == null ? "" : Diagnostics.location(Diagnostics.locate(thrown, target.root()));
        String trace = thrown == null ? message : message + "\n" + Reporter.trace(thrown);
        ErrorLog.Entry entry = errors.add(target.project(), target.project().equals(enabling) ? Kind.ENABLE : Kind.RUNTIME, summary, location, trace);
        if (entry.count() > 1) return;
        reporter.players(target.project() + ": " + entry.describe(), NamedTextColor.RED, trace);
        reporter.alert(target.project(), entry.describe());
    }

    private void swap(Project project, Path jar, PluginDescriptionFile description, String root, long start) {
        String name = project.name();
        errors.clear(name, Kind.ENABLE, Kind.RUNTIME);
        Set<String> loggers = description.getPrefix() == null ? Set.of(description.getName()) : Set.of(description.getName(), description.getPrefix());
        tap.watch(new LogTap.Target(name, description.getName(), loggers, root));
        enabling = name;
        try {
            Plugin previous = getServer().getPluginManager().getPlugin(loaded.getOrDefault(name, description.getName()));
            List<Thread> threads = previous == null ? List.of() : Leaks.threads(roots.getOrDefault(name, root));
            if (previous != null && !previous.getName().equals(description.getName())) swapper.unload(previous);
            Plugin plugin = swapper.swap(jar, description);
            if (previous != null) retire(name, previous, threads);
            roots.put(name, root);
            loaded.put(name, plugin.getName());
            String result = plugin.getName() + " " + description.getVersion() + " in " + (System.currentTimeMillis() - start) + " ms";
            int count = errors.get(name).size();
            if (!plugin.isEnabled()) {
                result(name, "failed to enable");
                reporter.error(name + ": failed to enable " + result + ", /uru errors " + name, null);
                reporter.alert(name, "failed to enable");
            } else {
                result(name, "reloaded in " + (System.currentTimeMillis() - start) + " ms");
                if (count > 0) reporter.warn(name + ": reloaded " + result + " with " + count + " error" + (count == 1 ? "" : "s") + ", /uru errors " + name);
                else reporter.success(name + ": reloaded " + result);
            }
        } catch (Throwable e) {
            result(name, "reload failed");
            reporter.error(name + ": reload failed", e);
        } finally {
            enabling = null;
        }
    }

    private void close(Watcher watcher) {
        if (watcher == null) return;
        try {
            watcher.close();
        } catch (IOException ignored) {
        }
    }
}
