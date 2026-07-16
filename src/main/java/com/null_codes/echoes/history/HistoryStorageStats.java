package com.null_codes.echoes.history;

public record HistoryStorageStats(
    long eventCount, Long oldestEventMillis, Long newestEventMillis) {}
