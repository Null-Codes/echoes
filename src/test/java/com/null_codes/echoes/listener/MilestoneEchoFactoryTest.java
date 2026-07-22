package com.null_codes.echoes.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.null_codes.echoes.lifecycle.EchoCreationSource;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

class MilestoneEchoFactoryTest {
  @Test
  void mapsMilestoneCreationWithSourceAndMetadata() {
    UUID playerId = UUID.randomUUID();
    var request =
        MilestoneEchoFactory.create(
            playerId,
            "Ada",
            new EchoLocation(UUID.randomUUID(), "world", 1, 64, 2, 0, 0),
            List.of(),
            false,
            EchoCreationSource.BOSS_VICTORY,
            "boss_victory",
            Map.of("boss", "WITHER"));

    assertTrue(request.isPresent());
    assertEquals(EchoType.MILESTONE, request.get().requestedType());
    assertEquals(EchoCreationSource.BOSS_VICTORY, request.get().source());
    assertEquals("boss_victory", request.get().metadata().get("milestone"));
    assertEquals("WITHER", request.get().metadata().get("boss"));
  }

  @Test
  void refusesExemptOrIncompleteSubjects() {
    EchoLocation location = new EchoLocation(UUID.randomUUID(), "world", 1, 64, 2, 0, 0);
    assertTrue(
        MilestoneEchoFactory.create(
                UUID.randomUUID(),
                "Ada",
                location,
                List.of(),
                true,
                EchoCreationSource.PLAYER_DEPARTURE,
                "player_departure",
                Map.of())
            .isEmpty());
    assertTrue(
        MilestoneEchoFactory.create(
                null,
                "Ada",
                location,
                List.of(),
                false,
                EchoCreationSource.RAID_VICTORY,
                "raid_victory",
                Map.of())
            .isEmpty());
  }

  @Test
  void classifiesRecipesAndSupportedBosses() {
    assertTrue(MilestoneEchoFactory.isRecipeAdvancement("minecraft:recipes/tools/iron_pickaxe"));
    assertFalse(MilestoneEchoFactory.isRecipeAdvancement("minecraft:end/kill_dragon"));
    assertTrue(MilestoneEchoFactory.isSupportedBoss(EntityType.ENDER_DRAGON));
    assertTrue(MilestoneEchoFactory.isSupportedBoss(EntityType.WARDEN));
    assertFalse(MilestoneEchoFactory.isSupportedBoss(EntityType.ZOMBIE));
  }
}
