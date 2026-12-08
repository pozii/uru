package io.github.pozii.uru.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ConcurrentSkipListMap;

public final class ProjectRegistry {

    private static final String PATH = ".path";
    private static final String TASK = ".task";

    private final Path file;
    private final Map<String, Project> projects = new ConcurrentSkipListMap<>(String.CASE_INSENSITIVE_ORDER);

    public ProjectRegistry(Path file) throws IOException {
        this.file = file;
        if (Files.notExists(file)) return;
        Properties properties = new Properties();
        try (var reader = Files.newBufferedReader(file)) {
            properties.load(reader);
        }
        properties.stringPropertyNames().stream().filter(key -> key.endsWith(PATH)).forEach(key -> {
            String name = key.substring(0, key.length() - PATH.length());
            projects.put(name, new Project(name, Path.of(properties.getProperty(key)), properties.getProperty(name + TASK, "")));
        });
    }

    public Collection<Project> all() {
        return projects.values();
    }

    public Optional<Project> get(String name) {
        return Optional.ofNullable(projects.get(name));
    }

    public void add(Project project) throws IOException {
        projects.put(project.name(), project);
        save();
    }

    public boolean remove(String name) throws IOException {
        if (projects.remove(name) == null) return false;
        save();
        return true;
    }

    private void save() throws IOException {
        Properties properties = new Properties();
        projects.values().forEach(project -> {
            properties.setProperty(project.name() + PATH, project.dir().toString());
            if (!project.task().isBlank()) properties.setProperty(project.name() + TASK, project.task());
        });
        Files.createDirectories(file.getParent());
        try (var writer = Files.newBufferedWriter(file)) {
            properties.store(writer, null);
        }
    }
}
