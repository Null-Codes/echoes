package com.null_codes.echoes.ambient;

import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.model.Echo;

public final class AmbientMemoryEligibilityPolicy {
  private final EchoesConfig config;
  private final AmbientMemorySettings settings;

  public AmbientMemoryEligibilityPolicy(EchoesConfig config, AmbientMemorySettings settings) {
    this.config = config;
    this.settings = settings;
  }

  public EligibilityResult evaluate(
      Echo echo, AmbientSignificance significance, long nowMillis, boolean recentlyShown) {
    if (echo == null || echo.location() == null || echo.location().worldId() == null) {
      return EligibilityResult.rejected("missing spatial data");
    }
    if (echo.isExpired()) {
      return EligibilityResult.rejected("source echo expired");
    }
    if (!config.isWorldEnabled(echo.location())) {
      return EligibilityResult.rejected("world disabled");
    }
    long age = nowMillis - echo.createdAtMillis();
    if (age < settings.minimumAgeMillis()) {
      return EligibilityResult.rejected("younger than public memory minimum age");
    }
    if (age > settings.maximumAgeMillis()) {
      return EligibilityResult.rejected("older than ambient memory maximum age");
    }
    if (significance.score() < settings.minimumScore()) {
      return EligibilityResult.rejected("significance below configured minimum");
    }
    if (recentlyShown) {
      return EligibilityResult.rejected("recently shown");
    }
    if ("true".equalsIgnoreCase(echo.metadata().get("public_hidden"))) {
      return EligibilityResult.rejected("hidden from public history");
    }
    return EligibilityResult.accepted();
  }

  public record EligibilityResult(boolean eligible, String reason) {
    public static EligibilityResult accepted() {
      return new EligibilityResult(true, "eligible");
    }

    public static EligibilityResult rejected(String reason) {
      return new EligibilityResult(false, reason);
    }
  }
}
