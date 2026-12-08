package io.github.pozii.uru.paper;

import io.github.pozii.uru.core.Project;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

final class UruCommand implements TabExecutor {

    private static final List<String> HELP = List.of(
        "add <path>", "remove <project>", "reload <project>", "task <project> [tasks]",
        "pause <project>", "resume <project>", "status", "cancel [project]",
        "logs <project> [lines]", "config <project>", "reset <project>",
        "errors [project]", "errors clear [project]", "trace <number> [page]", "watch-errors",
        "leaks [project]", "list");
    private static final List<String> ACTIONS = HELP.stream().map(line -> line.split(" ")[0]).distinct().toList();
    private static final Set<String> PROJECT_ACTIONS = Set.of("remove", "reload", "task", "pause", "resume", "cancel", "logs", "config", "reset", "errors", "leaks");
    private static final Set<String> NEEDS_PROJECT = Set.of("add", "remove", "reload", "task", "pause", "resume", "logs", "config", "reset", "trace");

    private final UruPaper uru;

    UruCommand(UruPaper uru) {
        this.uru = uru;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        String argument = String.join(" ", Arrays.copyOfRange(args, Math.min(1, args.length), args.length));
        String second = args.length > 2 ? args[2] : "";
        if (!ACTIONS.contains(action) || NEEDS_PROJECT.contains(action) && argument.isBlank()) {
            HELP.forEach(line -> Reporter.reply(sender, "/uru " + line, NamedTextColor.GRAY));
            return true;
        }
        switch (action) {
            case "add" -> uru.add(sender, argument);
            case "remove" -> uru.remove(sender, argument);
            case "reload" -> uru.reload(sender, argument);
            case "task" -> uru.task(sender, args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            case "pause" -> uru.pause(sender, argument);
            case "resume" -> uru.resume(sender, argument);
            case "status" -> uru.status(sender);
            case "cancel" -> uru.cancel(sender, argument);
            case "logs" -> uru.logs(sender, args[1], second);
            case "config" -> uru.config(sender, argument);
            case "reset" -> uru.reset(sender, args[1], second.equalsIgnoreCase("confirm"));
            case "errors" -> uru.errors(sender, argument);
            case "trace" -> uru.trace(sender, args[1], second);
            case "watch-errors" -> uru.watchErrors(sender);
            case "leaks" -> uru.leaks(sender, argument);
            default -> uru.list(sender);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        String action = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1) return matching(ACTIONS, action);
        if (args.length == 2 && PROJECT_ACTIONS.contains(action)) {
            List<String> names = uru.projects().stream().map(Project::name).toList();
            return matching(action.equals("errors") ? Stream.concat(names.stream(), Stream.of("clear")).toList() : names, args[1]);
        }
        if (args.length == 3 && action.equals("errors") && args[1].equalsIgnoreCase("clear")) return matching(uru.projects().stream().map(Project::name).toList(), args[2]);
        if (args.length == 3 && action.equals("reset")) return matching(List.of("confirm"), args[2]);
        return List.of();
    }

    private static List<String> matching(List<String> options, String typed) {
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(typed.toLowerCase(Locale.ROOT))).toList();
    }
}
