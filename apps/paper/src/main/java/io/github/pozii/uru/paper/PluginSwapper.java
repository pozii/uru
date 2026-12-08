package io.github.pozii.uru.paper;

import io.github.pozii.uru.core.Diagnostics;
import io.papermc.paper.plugin.configuration.PluginMeta;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.InvalidPluginException;
import org.bukkit.plugin.PluginManager;

final class PluginSwapper {

    private final Path runtime;
    private final Map<String, List<Object>> properties = new ConcurrentHashMap<>();

    PluginSwapper(Path runtime) throws IOException {
        this.runtime = runtime;
        clean("");
        Files.createDirectories(runtime);
    }

    static PluginDescriptionFile describe(Path jar) {
        try (JarFile file = new JarFile(jar.toFile())) {
            var entry = file.getJarEntry("plugin.yml");
            return entry == null ? null : new PluginDescriptionFile(file.getInputStream(entry));
        } catch (Exception e) {
            return null;
        }
    }

    static String root(Path jar, String main) {
        try (JarFile file = new JarFile(jar.toFile())) {
            return Diagnostics.rootPackage(file.stream().map(JarEntry::getName).filter(name -> name.endsWith(".class")).map(name -> name.substring(0, name.length() - 6).replace('/', '.')), main);
        } catch (IOException e) {
            return Diagnostics.rootPackage(Stream.empty(), main);
        }
    }

    Plugin swap(Path jar, PluginDescriptionFile description) throws Exception {
        PluginManager manager = Bukkit.getPluginManager();
        Plugin old = manager.getPlugin(description.getName());
        if (old != null) unload(old);
        clean(description.getName() + "-");
        Set<Object> before = Set.copyOf(System.getProperties().keySet());
        Plugin plugin = manager.loadPlugin(Files.copy(jar, runtime.resolve(description.getName() + "-" + System.currentTimeMillis() + ".jar")).toFile());
        if (plugin == null) throw new InvalidPluginException("Paper rejected " + jar.getFileName());
        description.getPermissions().stream().filter(permission -> manager.getPermission(permission.getName()) == null).forEach(manager::addPermission);
        try {
            manager.enablePlugin(plugin);
        } finally {
            properties.put(plugin.getName(), System.getProperties().keySet().stream().filter(key -> !before.contains(key)).toList());
        }
        syncCommands();
        return plugin;
    }

    void unload(Plugin plugin) throws ReflectiveOperationException {
        PluginManager manager = Bukkit.getPluginManager();
        manager.disablePlugin(plugin);
        properties.getOrDefault(plugin.getName(), List.of()).forEach(System.getProperties()::remove);
        properties.remove(plugin.getName());
        Map<String, Command> commands = Bukkit.getCommandMap().getKnownCommands();
        commands.entrySet().stream()
            .filter(entry -> entry.getValue() instanceof PluginIdentifiableCommand command && command.getPlugin() == plugin)
            .map(Map.Entry::getKey).toList().forEach(commands::remove);
        plugin.getPluginMeta().getPermissions().forEach(manager::removePermission);
        Object instances = field(Class.forName("io.papermc.paper.plugin.manager.PaperPluginManagerImpl").getMethod("getInstance").invoke(null), "instanceManager");
        ((List<?>) field(instances, "plugins")).remove(plugin);
        ((Map<?, ?>) field(instances, "lookupNames")).values().removeIf(plugin::equals);
        Class.forName("io.papermc.paper.plugin.entrypoint.dependency.MetaDependencyTree").getMethod("remove", PluginMeta.class).invoke(field(instances, "dependencyTree"), plugin.getPluginMeta());
        Object launch = Class.forName("io.papermc.paper.plugin.entrypoint.LaunchEntryPointHandler").getField("INSTANCE").get(null);
        var meta = Class.forName("io.papermc.paper.plugin.provider.PluginProvider").getMethod("getMeta");
        for (Object storage : ((Map<?, ?>) field(launch, "storage")).values()) {
            ((List<?>) field(storage, "providers")).removeIf(provider -> {
                try {
                    return ((PluginMeta) meta.invoke(provider)).getName().equals(plugin.getName());
                } catch (ReflectiveOperationException e) {
                    return false;
                }
            });
        }
    }

    static void syncCommands() {
        Bukkit.getOnlinePlayers().forEach(Player::updateCommands);
    }

    private void clean(String prefix) throws IOException {
        if (Files.notExists(runtime)) return;
        try (Stream<Path> files = Files.list(runtime)) {
            for (Path file : files.filter(file -> file.getFileName().toString().startsWith(prefix)).toList()) Files.deleteIfExists(file);
        }
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(owner);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }
}
