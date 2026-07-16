package com.null_codes.echoes.api;

import com.null_codes.echoes.history.HistoryEvent;
import com.null_codes.echoes.history.HistoryEventListener;
import com.null_codes.echoes.history.HistoryPage;
import com.null_codes.echoes.history.HistoryQuery;
import com.null_codes.echoes.history.HistoryStorageStats;
import java.util.concurrent.CompletionStage;

public interface EchoesHistoryApi {
  CompletionStage<Void> record(HistoryEvent event);

  CompletionStage<HistoryPage> query(HistoryQuery query);

  CompletionStage<HistoryStorageStats> storageStats();

  void subscribe(HistoryEventListener listener);

  void unsubscribe(HistoryEventListener listener);
}
