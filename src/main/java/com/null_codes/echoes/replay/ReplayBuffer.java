package com.null_codes.echoes.replay;

import com.null_codes.echoes.model.ReplayFrame;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

public final class ReplayBuffer {
    private final int capacity;
    private final Deque<ReplayFrame> frames;

    public ReplayBuffer(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        this.capacity = capacity;
        this.frames = new ArrayDeque<>(capacity);
    }

    public void add(ReplayFrame frame) {
        frames.addLast(frame.copy());
        while (frames.size() > capacity) {
            frames.removeFirst();
        }
    }

    public List<ReplayFrame> snapshot() {
        List<ReplayFrame> copy = new ArrayList<>(frames.size());
        for (ReplayFrame frame : frames) {
            copy.add(frame.copy());
        }
        return copy;
    }

    public void clear() {
        frames.clear();
    }

    public int size() {
        return frames.size();
    }

    public int capacity() {
        return capacity;
    }
}