package com.null_codes.echoes.investigation;

import com.null_codes.echoes.model.Echo;
import java.util.List;

public record EchoQueryResult(EchoQuery query, List<Echo> echoes, boolean hasNextPage) {
  public EchoQueryResult {
    echoes = List.copyOf(echoes);
  }

  public int firstDisplayIndex() {
    return (query.page() - 1) * query.pageSize() + 1;
  }
}
