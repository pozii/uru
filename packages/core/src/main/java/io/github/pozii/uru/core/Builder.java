package io.github.pozii.uru.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class Builder {

    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    private static final int WORKERS = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
    private static final Set<String> OUTPUT_DIRS = Set.of("libs", "target");
    private static final Pattern SKIPPED = Pattern.compile("original-.*|.*-(sources|javadoc|plain|tests)\\.jar");
    private static final List<String> BUILD_FILES = List.of("pom.xml", "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts");

    private Builder() {}

    public static boolean supports(Path dir) {
        return BUILD_FILES.stream().anyMatch(file -> Files.isRegularFile(dir.resolve(file)));
    }

    public static List<Path> build(Project project, Consumer<String> output, Consumer<Process> started) throws IOException, InterruptedException {
        Path dir = project.dir();
        long start = System.currentTimeMillis();
        Process process = new ProcessBuilder(command(dir, project.task())).directory(dir.toFile()).redirectErrorStream(true).start();
        started.accept(process);
        try (var reader = process.inputReader()) {
            reader.lines().forEach(output);
        }
        int code = process.waitFor();
        if (code != 0) throw new IOException("Build failed with exit code " + code);
        return outputs(dir).stream().filter(jar -> modified(jar) >= start).toList();
    }

    public static void cancel(Process process) {
        process.descendants().forEach(ProcessHandle::destroy);
        process.destroy();
    }

    public static List<Path> outputs(Path dir) throws IOException {
        try (Stream<Path> paths = Files.walk(dir)) {
            return paths.filter(Builder::isArtifact).sorted(Comparator.comparingLong(Builder::modified).reversed()).toList();
        }
    }

    private static List<String> command(Path dir, String task) {
        boolean maven = Files.isRegularFile(dir.resolve("pom.xml"));
        String extension = WINDOWS ? maven ? ".cmd" : ".bat" : "";
        Path wrapper = dir.resolve((maven ? "mvnw" : "gradlew") + extension);
        List<String> command = new ArrayList<>();
        command.add(Files.isRegularFile(wrapper) ? wrapper.toString() : (maven ? "mvn" : "gradle") + extension);
        command.addAll(maven ? List.of("-q", "-B") : List.of("-q", "--console=plain", "--priority=low", "--max-workers=" + WORKERS));
        command.addAll(task.isBlank() ? maven ? List.of("package", "-DskipTests") : List.of("assemble") : List.of(task.trim().split("\\s+")));
        return command;
    }

    private static boolean isArtifact(Path path) {
        String name = path.getFileName().toString();
        return name.endsWith(".jar") && OUTPUT_DIRS.contains(path.getParent().getFileName().toString()) && !SKIPPED.matcher(name).matches();
    }

    private static long modified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }
}
