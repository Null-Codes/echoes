package com.null_codes.echoes;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class PluginManifestTest {
  @Test
  void permissionChildrenAreBooleanGrants() {
    YamlConfiguration manifest = new YamlConfiguration();
    try (var stream = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
      assertNotNull(stream, "plugin.yml must be present on the test classpath");
      manifest.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
    } catch (Exception exception) {
      throw new AssertionError("plugin.yml must be valid YAML", exception);
    }

    ConfigurationSection permissions = manifest.getConfigurationSection("permissions");
    assertNotNull(permissions);
    assertTrue(permissions.contains("echoes.admin"));
    assertTrue(permissions.contains("echoes.exempt.creation"));
    assertTrue(manifest.contains("website"));
    assertTrue(manifest.getString("api-version", "").startsWith("26.1"));

    for (String permission : permissions.getKeys(false)) {
      ConfigurationSection children = permissions.getConfigurationSection(permission + ".children");
      if (children == null) {
        continue;
      }
      for (Object value : children.getValues(false).values()) {
        assertInstanceOf(
            Boolean.class,
            value,
            permission + " children must be boolean grants, not nested permission definitions");
      }
    }
  }
}
