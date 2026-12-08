package io.github.pozii.uru.core;

import java.nio.file.Path;

public record Project(String name, Path dir, String task) {

    public Project withTask(String task) {
        return new Project(name, dir, task);
    }
}
