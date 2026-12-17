package com.portfolio.contracts;

import java.nio.file.Files;
import java.nio.file.Path;

/** Locates repo-level resources (infra/, ...) from any working directory below the repository root. */
public final class RepoPaths {

    private RepoPaths() {
    }

    public static Path infra(String first, String... more) {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("infra"))) {
            dir = dir.getParent();
        }
        if (dir == null) {
            throw new IllegalStateException("infra/ directory not found above " + Path.of("").toAbsolutePath());
        }
        return dir.resolve("infra").resolve(Path.of(first, more));
    }
}
