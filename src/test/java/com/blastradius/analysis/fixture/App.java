package com.blastradius.analysis.fixture;

import org.springframework.web.bind.annotation.GetMapping;

public class App {
    static {
        if (Boolean.parseBoolean("true")) throw new AssertionError("Fixture must never initialize");
    }

    public static void main(String[] args) {
        new Worker().run(args.length);
    }

    public static void main(int ignored) {}

    @GetMapping("/fixture")
    public String endpoint() {
        return new Worker().run("hello");
    }
}
