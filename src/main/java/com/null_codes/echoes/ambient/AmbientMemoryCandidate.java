package com.null_codes.echoes.ambient;

import com.null_codes.echoes.model.Echo;
import java.util.List;

public record AmbientMemoryCandidate(
    Echo echo, List<Echo> relatedEchoes, AmbientSignificance significance) {
  public AmbientMemoryCandidate {
    relatedEchoes = List.copyOf(relatedEchoes);
  }
}
