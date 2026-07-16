package com.null_codes.echoes.api;

import com.null_codes.echoes.history.HistoryEvent;
import com.null_codes.echoes.landmark.Landmark;
import com.null_codes.echoes.landmark.LandmarkStatus;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import org.bukkit.Location;

public interface EchoesLandmarkApi {
  CompletionStage<Landmark> createFromHistory(
      List<HistoryEvent> events, double radius, LandmarkStatus status);

  Optional<Landmark> find(String idOrName);

  List<Landmark> nearby(Location location, double radius, boolean includeHidden);
}
