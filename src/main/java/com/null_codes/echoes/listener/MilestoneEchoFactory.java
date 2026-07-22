package com.null_codes.echoes.listener;

import com.null_codes.echoes.lifecycle.EchoCreationRequest;
import com.null_codes.echoes.lifecycle.EchoCreationSource;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import com.null_codes.echoes.model.ReplayFrame;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.entity.EntityType;

/** Pure request mapping for automatic milestone sources. */
final class MilestoneEchoFactory {
  private MilestoneEchoFactory() {}

  static boolean isRecipeAdvancement(String advancementKey) {
    return advancementKey == null || advancementKey.startsWith("minecraft:recipes/");
  }

  static boolean isSupportedBoss(EntityType entityType) {
    return entityType == EntityType.ENDER_DRAGON
        || entityType == EntityType.WITHER
        || entityType == EntityType.WARDEN;
  }

  static Optional<EchoCreationRequest> create(
      UUID playerId,
      String playerName,
      EchoLocation location,
      List<ReplayFrame> frames,
      boolean exempt,
      EchoCreationSource source,
      String reason,
      Map<String, String> metadata) {
    if (playerId == null
        || playerName == null
        || playerName.isBlank()
        || location == null
        || exempt) {
      return Optional.empty();
    }
    Map<String, String> details = new HashMap<>(metadata);
    details.put("milestone", reason);
    return Optional.of(
        new EchoCreationRequest(
            EchoType.MILESTONE,
            location,
            playerId,
            playerName,
            null,
            null,
            null,
            reason,
            frames,
            details,
            "milestone",
            null,
            false,
            source));
  }
}
