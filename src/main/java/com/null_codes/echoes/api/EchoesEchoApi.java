package com.null_codes.echoes.api;

import com.null_codes.echoes.lifecycle.EchoCreationRequest;
import com.null_codes.echoes.lifecycle.EchoCreationResult;
import com.null_codes.echoes.model.Echo;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;

/** Public integration API for creating and finding Echoes. */
public interface EchoesEchoApi {
  CompletionStage<EchoCreationResult> create(EchoCreationRequest request);

  Optional<Echo> find(String idOrShortId);

  List<Echo> allEchoes();
}
