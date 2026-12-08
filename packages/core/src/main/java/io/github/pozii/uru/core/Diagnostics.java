package io.github.pozii.uru.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class Diagnostics {

    public record CompileError(String file, int line, String message) {

        public String location() {
            return file + ":" + line;
        }
    }

    private static final List<Pattern> COMPILE_ERRORS = List.of(
        Pattern.compile("^\\s*(\\S.*?\\.java):(\\d+): error: (.+)$"),
        Pattern.compile("^\\[ERROR] (\\S.*?\\.java):\\[(\\d+),\\d+] (.+)$"),
        Pattern.compile("^e: (?:file://)?(\\S.*?\\.kts?):(\\d+):\\d+ (.+)$"));

    private Diagnostics() {}

    public static List<CompileError> compileErrors(List<String> output) {
        Set<CompileError> errors = new LinkedHashSet<>();
        for (String line : output) {
            for (Pattern pattern : COMPILE_ERRORS) {
                Matcher matcher = pattern.matcher(line);
                if (!matcher.matches()) continue;
                errors.add(new CompileError(Path.of(matcher.group(1)).getFileName().toString(), Integer.parseInt(matcher.group(2)), matcher.group(3).trim()));
                break;
            }
        }
        return List.copyOf(errors);
    }

    public static String summary(Throwable thrown) {
        Throwable root = thrown;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        return root.getClass().getSimpleName() + (root.getMessage() == null ? "" : ": " + root.getMessage());
    }

    public static StackTraceElement locate(Throwable thrown, String root) {
        List<Throwable> chain = new ArrayList<>();
        for (Throwable current = thrown; current != null && !chain.contains(current); current = current.getCause()) chain.add(current);
        for (int i = chain.size() - 1; i >= 0; i--) {
            for (StackTraceElement frame : chain.get(i).getStackTrace()) if (owns(root, frame.getClassName())) return frame;
        }
        return null;
    }

    public static String location(StackTraceElement frame) {
        if (frame == null) return "";
        String type = frame.getClassName().substring(frame.getClassName().lastIndexOf('.') + 1);
        return frame.getFileName() + ":" + frame.getLineNumber() + " (" + type + "." + frame.getMethodName() + ")";
    }

    public static boolean owns(String root, String className) {
        return !root.isEmpty() && className.startsWith(root + ".");
    }

    public static String rootPackage(Stream<String> classNames, String mainClass) {
        String main = mainClass.substring(0, Math.max(0, mainClass.lastIndexOf('.')));
        if (main.isEmpty()) return "";
        String top = main.split("\\.")[0] + ".";
        String root = classNames.filter(name -> name.startsWith(top)).map(name -> name.substring(0, name.lastIndexOf('.'))).reduce(main, Diagnostics::common);
        return root.contains(".") ? root : main;
    }

    private static String common(String first, String second) {
        String[] a = first.split("\\."), b = second.split("\\.");
        int shared = 0;
        while (shared < Math.min(a.length, b.length) && a[shared].equals(b[shared])) shared++;
        return String.join(".", Arrays.copyOf(a, shared));
    }
}
