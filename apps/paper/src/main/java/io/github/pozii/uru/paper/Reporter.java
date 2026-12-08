package io.github.pozii.uru.paper;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import static net.kyori.adventure.text.Component.text;

final class Reporter {

    static final String PERMISSION = "uru.use";
    private static final Component PREFIX = text("Uru ", NamedTextColor.DARK_AQUA).append(text("» ", NamedTextColor.DARK_GRAY));
    private static final int HOVER_LINES = 20;

    private final Logger console;
    private final Set<UUID> alerts = ConcurrentHashMap.newKeySet();

    Reporter(Logger console) {
        this.console = console;
    }

    void info(String message) {
        console.info(message);
        players(message, NamedTextColor.GRAY, null);
    }

    void success(String message) {
        console.info(message);
        players(message, NamedTextColor.GREEN, null);
    }

    void warn(String message) {
        console.warning(message);
        players(message, NamedTextColor.YELLOW, null);
    }

    void error(String message, Throwable thrown) {
        console.log(Level.SEVERE, message, thrown);
        players(message, NamedTextColor.RED, thrown == null ? null : trace(thrown));
    }

    void fail(String message, String trace) {
        console.severe(message);
        players(message, NamedTextColor.RED, trace);
    }

    boolean toggleAlerts(UUID player) {
        return !alerts.remove(player) && alerts.add(player);
    }

    void alert(String project, String message) {
        Title title = Title.title(text(project, NamedTextColor.RED), text(message.length() > 60 ? message.substring(0, 57) + "..." : message, NamedTextColor.GRAY));
        Bukkit.getOnlinePlayers().stream().filter(player -> alerts.contains(player.getUniqueId())).forEach(player -> player.showTitle(title));
    }

    void console(String message) {
        console.warning(message);
    }

    void players(String message, NamedTextColor color, String trace) {
        Component line = PREFIX.append(text(message, color)).append(trace == null ? Component.empty() : button(trace));
        Bukkit.getOnlinePlayers().stream().filter(player -> player.hasPermission(PERMISSION)).forEach(player -> player.sendMessage(line));
    }

    static void reply(CommandSender sender, String message, NamedTextColor color) {
        reply(sender, message, color, null);
    }

    static void reply(CommandSender sender, String message, NamedTextColor color, String trace) {
        sender.sendMessage(PREFIX.append(text(message, color)).append(trace == null ? Component.empty() : button(trace)));
    }

    private static Component button(String trace) {
        return text(" [trace]", NamedTextColor.DARK_RED)
            .hoverEvent(HoverEvent.showText(text(String.join("\n", trace.lines().limit(HOVER_LINES).toList()))))
            .clickEvent(ClickEvent.copyToClipboard(trace));
    }

    static String trace(Throwable thrown) {
        StringWriter writer = new StringWriter();
        thrown.printStackTrace(new PrintWriter(writer));
        return writer.toString();
    }
}
