package com.null_codes.echoes.history;

@FunctionalInterface
public interface HistoryEventListener {
  void onHistoryEvent(HistoryEvent event);
}
