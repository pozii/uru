package io.github.pozii.uru.core;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_DELETE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY;

public final class Watcher implements AutoCloseable {

    private static final Set<String> IGNORED = Set.of("build", "target", "out", "bin", "run", "node_modules");
    private static final long QUIET_MILLIS = 300;

    private final WatchService service;

    public Watcher(Path root, Runnable onChange) throws IOException {
        service = root.getFileSystem().newWatchService();
        register(root);
        Thread.ofPlatform().daemon().name("uru-watcher-" + root.getFileName()).start(() -> loop(onChange));
    }

    private static boolean ignored(Path path) {
        String name = path.getFileName().toString();
        return name.startsWith(".") || name.endsWith("~") || IGNORED.contains(name);
    }

    private void register(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) throws IOException {
                if (!dir.equals(root) && ignored(dir)) return FileVisitResult.SKIP_SUBTREE;
                dir.register(service, ENTRY_CREATE, ENTRY_MODIFY, ENTRY_DELETE);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void loop(Runnable onChange) {
        try {
            while (true) if (collect()) onChange.run();
        } catch (InterruptedException | ClosedWatchServiceException ignored) {
        }
    }

    private boolean collect() throws InterruptedException {
        boolean changed = false;
        for (WatchKey key = service.take(); key != null; key = service.poll(QUIET_MILLIS, TimeUnit.MILLISECONDS)) {
            for (var event : key.pollEvents()) {
                if (!(event.context() instanceof Path name) || ignored(name)) continue;
                Path path = ((Path) key.watchable()).resolve(name);
                if (Files.isDirectory(path)) {
                    try {
                        register(path);
                    } catch (IOException ignored) {
                    }
                }
                changed = true;
            }
            key.reset();
        }
        return changed;
    }

    @Override
    public void close() throws IOException {
        service.close();
    }
}
