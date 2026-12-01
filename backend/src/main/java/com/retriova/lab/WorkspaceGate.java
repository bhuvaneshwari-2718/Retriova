package com.retriova.lab;

import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

@Component
class WorkspaceGate {
    private final ReentrantReadWriteLock[] locks = IntStream.range(0, 64)
            .mapToObj(i -> new ReentrantReadWriteLock(true)).toArray(ReentrantReadWriteLock[]::new);

    <T> T access(String workspace, boolean exclusive, Supplier<T> task) {
        var gate = locks[Math.floorMod(workspace.hashCode(), locks.length)];
        var lock = exclusive ? gate.writeLock() : gate.readLock();
        lock.lock();
        try {
            return task.get();
        } finally {
            lock.unlock();
        }
    }
}
