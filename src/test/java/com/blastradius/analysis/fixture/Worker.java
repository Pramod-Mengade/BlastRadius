package com.blastradius.analysis.fixture;

class Worker {
    Worker() {}

    int run(int number) {
        return Math.abs(number);
    }

    String run(String text) {
        return text.trim();
    }

    Runnable deferred() {
        return () -> run(7);
    }
}
