package com.null_codes.echoes.history;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HistoryCaptureListenerTest {
  @Test
  void identifiesRecipeAdvancements() {
    assertTrue(
        HistoryCaptureListener.isRecipeAdvancementKey(
            "minecraft:recipes/building_blocks/oak_planks"));
    assertTrue(
        HistoryCaptureListener.isRecipeAdvancementKey("custom:recipes/tools/special_pickaxe"));
  }

  @Test
  void preservesRealAdvancements() {
    assertFalse(HistoryCaptureListener.isRecipeAdvancementKey("minecraft:story/mine_stone"));
    assertFalse(HistoryCaptureListener.isRecipeAdvancementKey("custom:quest/dragon"));
  }
}
