package com.null_codes.echoes.ambient;

import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoLocation;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public record AmbientMemoryCluster(
    UUID id,
    EchoLocation center,
    long startMillis,
    long endMillis,
    Set<String> participants,
    List<Echo> echoes,
    AmbientSignificance significance) {
  public AmbientMemoryCluster {
    participants = Set.copyOf(participants);
    echoes = List.copyOf(echoes);
  }

  public Echo representative() {
    return echoes.stream().max(Comparator.comparingLong(Echo::createdAtMillis)).orElseThrow();
  }

  public static Set<String> participantNames(List<Echo> echoes) {
    return echoes.stream()
        .map(Echo::victimName)
        .filter(name -> name != null && !name.isBlank())
        .collect(Collectors.toSet());
  }
}
