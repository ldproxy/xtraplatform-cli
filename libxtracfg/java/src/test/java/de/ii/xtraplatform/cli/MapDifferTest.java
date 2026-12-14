package de.ii.xtraplatform.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MapDifferTest {

  @Test
  void listOnOneSideAndMapOnTheOtherIsADifference() {
    Map<String, Object> original =
        Map.of("api", Map.of("buildingBlock", "TILES", "enabled", true));
    Map<String, Object> upgraded =
        Map.of(
            "api",
            List.of(
                Map.of("buildingBlock", "TILES", "enabled", true),
                Map.of("buildingBlock", "STYLES", "enabled", true)));

    assertEquals(
        Map.of("api", "'" + original.get("api") + "' != '" + upgraded.get("api") + "'"),
        MapDiffer.diff(original, upgraded, true));
    assertEquals(1, MapDiffer.diff(upgraded, original, true).size());
  }

  @Test
  void singleMapStandsInForAListWithOneEntry() {
    Map<String, Object> entry = Map.of("buildingBlock", "TILES", "enabled", true);

    assertEquals(Map.of(), MapDiffer.diff(Map.of("api", entry), Map.of("api", List.of(entry)), true));
    assertEquals(
        Map.of("api.enabled", "'true' != 'false'"),
        MapDiffer.diff(
            Map.of("api", entry),
            Map.of("api", List.of(Map.of("buildingBlock", "TILES", "enabled", false))),
            true));
  }

  @Test
  void nestedKeysKeepTheirParentPath() {
    Map<String, Object> original =
        Map.of(
            "connectionInfo", Map.of("host", "localhost", "dialect", "PGIS"),
            "api", List.of(Map.of("buildingBlock", "TILES", "enabled", true)));
    Map<String, Object> upgraded =
        Map.of(
            "connectionInfo", Map.of("host", "db"),
            "api", List.of(Map.of("buildingBlock", "TILES", "enabled", false)));

    assertEquals(
        Map.of(
            "connectionInfo.host", "'localhost' != 'db'",
            "connectionInfo.dialect", "other missing",
            "api[0].enabled", "'true' != 'false'"),
        MapDiffer.diff(original, upgraded, true));
  }
}
