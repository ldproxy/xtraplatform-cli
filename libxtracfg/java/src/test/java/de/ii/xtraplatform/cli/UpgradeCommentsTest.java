package de.ii.xtraplatform.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.ii.ldproxy.cfg.LdproxyCfg;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import shadow.com.fasterxml.jackson.annotation.JsonInclude;
import shadow.com.fasterxml.jackson.core.type.TypeReference;
import shadow.com.fasterxml.jackson.databind.ObjectMapper;

class UpgradeCommentsTest {

  private static final ObjectMapper JSON = new ObjectMapper();

  private static String yaml(String... lines) {
    return String.join("\n", lines) + "\n";
  }

  // The upgrade drops the redundant connectorType and dialect, adds enabled and reorders
  // host/database and role/geometryType.
  private static final String PROVIDER =
      yaml(
          "# yaml-language-server: $schema=https://example.org/provider.json",
          "---",
          "# the provider id",
          "id: foo",
          "providerType: FEATURE",
          "providerSubType: SQL # PostGIS",
          "connectionInfo:",
          "  # default, goes away",
          "  connectorType: SLICK",
          "  dialect: PGIS # goes away too",
          "  host: localhost # dev box",
          "  database: db",
          "types:",
          "  bar:",
          "    sourcePath: /bar",
          "    type: OBJECT",
          "    # legend color",
          "    label: '#ff0000'",
          "    description: |",
          "      #2 is not a comment",
          "      See https://example.org/docs#bar",
          "    properties:",
          "      id:",
          "        sourcePath: id",
          "        type: INTEGER",
          "        role: ID",
          "        description: https://example.org/ids#id",
          "      geom:",
          "        sourcePath: geom",
          "        type: GEOMETRY",
          "        geometryType: MULTI_POLYGON # 2D only",
          "        role: PRIMARY_GEOMETRY");

  @TempDir Path store;

  private Path provider;

  @BeforeEach
  void createStore() throws IOException {
    provider = store.resolve("entities/instances/providers/foo.yml");
    Files.createDirectories(provider.getParent());
  }

  private List<String> upgrade(boolean force) throws Exception {
    Map<String, Object> call = new LinkedHashMap<>();
    call.put("command", "upgrade");
    call.put("subcommand", "entities");
    call.put("source", store.toString());
    call.put("force", force);

    Map<String, Object> response =
        JSON.readValue(
            new CommandHandler().handleCommand(JSON.writeValueAsString(call)), Map.class);

    return ((List<Map<String, String>>) response.get("results"))
        .stream().map(result -> result.get("message")).toList();
  }

  @Test
  void upgradeKeepsCommentsOnTheirKeys() throws Exception {
    Files.writeString(provider, PROVIDER);

    assertEquals(
        List.of("Entity configuration upgraded: entities/instances/providers/foo.yml"),
        upgrade(false));
    assertEquals(
        yaml(
            "---",
            "# yaml-language-server: $schema=https://example.org/provider.json",
            "# the provider id",
            "id: foo",
            "enabled: true",
            "providerType: FEATURE",
            "providerSubType: SQL # PostGIS",
            "connectionInfo:",
            "  database: db",
            "  host: localhost # dev box",
            "types:",
            "  bar:",
            "    sourcePath: /bar",
            "    type: OBJECT",
            "    # legend color",
            "    label: '#ff0000'",
            "    description: |",
            "      #2 is not a comment",
            "      See https://example.org/docs#bar",
            "    properties:",
            "      id:",
            "        sourcePath: id",
            "        type: INTEGER",
            "        role: ID",
            "        description: https://example.org/ids#id",
            "      geom:",
            "        sourcePath: geom",
            "        type: GEOMETRY",
            "        role: PRIMARY_GEOMETRY",
            "        geometryType: MULTI_POLYGON # 2D only"),
        Files.readString(provider));
  }

  @Test
  void forceWithoutCommentsWritesWhatJacksonWrites() throws Exception {
    Files.writeString(provider, PROVIDER.replaceAll("(?m)^\\s*# .*\\n| # .*", ""));

    upgrade(true);

    assertEquals(jacksonYaml(provider), Files.readString(provider));
  }

  @Test
  void forceKeepsCommentsAndUsesJacksonQuoting() throws Exception {
    Files.writeString(provider, PROVIDER);

    upgrade(true);

    String upgraded = Files.readString(provider);
    assertEquals(
        jacksonYaml(provider),
        upgraded.replaceAll("(?m)^\\s*# .*\\n| # .*", ""),
        "same as Jackson once the comments are gone");
    assertEquals(
        List.of(
            "# yaml-language-server: $schema=https://example.org/provider.json",
            "# the provider id",
            "providerSubType: SQL # PostGIS",
            "  host: localhost # dev box",
            "    # legend color",
            "    label: \"#ff0000\"",
            "        geometryType: MULTI_POLYGON # 2D only"),
        linesWithComments(upgraded));
  }

  @Test
  void fileTheMergeCannotReadIsReportedAndLeftAlone() throws Exception {
    String twoDocuments = PROVIDER + "---\nid: second\n";
    Files.writeString(provider, twoDocuments);

    assertEquals(
        List.of("Could not upgrade " + provider + ": expected a single document in the stream"),
        upgrade(false).stream().map(message -> message.lines().findFirst().get()).toList());
    assertEquals(twoDocuments, Files.readString(provider));
  }

  private static List<String> linesWithComments(String yaml) {
    return yaml.lines()
        .filter(line -> line.matches(".*(^|\\s)# .*") || line.contains("\"#ff0000\""))
        .toList();
  }

  private String jacksonYaml(Path file) throws IOException {
    ObjectMapper mapper =
        LdproxyCfg.create(store)
            .getObjectMapper()
            .copy()
            .setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);
    return mapper.writeValueAsString(
        mapper.readValue(file.toFile(), new TypeReference<LinkedHashMap<String, Object>>() {}));
  }
}
