package com.null_codes.echoes.history;

import java.util.List;

public record HistoryPage(List<HistoryEvent> events, int page, int pageSize, long total) {
  public HistoryPage {
    events = List.copyOf(events);
  }

  public int totalPages() {
    return total == 0 ? 0 : (int) Math.ceil((double) total / pageSize);
  }

  public boolean hasNext() {
    return page + 1 < totalPages();
  }
}
