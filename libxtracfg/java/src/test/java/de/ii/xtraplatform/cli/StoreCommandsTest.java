package de.ii.xtraplatform.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import shadow.com.fasterxml.jackson.databind.ObjectMapper;

class StoreCommandsTest {

  private static final ObjectMapper JSON = new ObjectMapper();

  private static final String PROVIDER =
      String.join(
          "\n",
          "---",
          "id: foo",
          "providerType: FEATURE",
          "providerSubType: SQL",
          "connectionInfo:",
          "  host: localhost",
          "  database: db",
          "types:",
          "  bar:",
          "    sourcePath: /bar",
          "    type: OBJECT",
          "    properties:",
          "      id:",
          "        sourcePath: id",
          "        type: INTEGER",
          "        role: ID",
          "");

  @TempDir Path store;

  private Path provider;

  @BeforeEach
  void createStore() throws IOException {
    provider = write("entities/instances/providers/foo.yml", PROVIDER);
  }

  private Path write(String relativePath, String content) throws IOException {
    Path file = store.resolve(relativePath);
    Files.createDirectories(file.getParent());
    return Files.writeString(file, content);
  }

  private Map<String, Object> handle(Map<String, Object> parameters) throws Exception {
    Map<String, Object> call = new LinkedHashMap<>(parameters);
    call.put("source", store.toString());

    return JSON.readValue(
        new CommandHandler().handleCommand(JSON.writeValueAsString(call)), Map.class);
  }

  private static List<String> messages(Map<String, Object> response) {
    return ((List<Map<String, String>>) response.get("results"))
        .stream().map(result -> result.get("message")).toList();
  }

  @Test
  void cfgWithOnlyProjLocationUpgrades() throws Exception {
    write("cfg.yml", "---\nproj:\n  location: /opt/proj\n");

    Map<String, Object> response = handle(Map.of("command", "upgrade", "subcommand", "cfg"));

    assertEquals(List.of("Global configuration upgraded: cfg.yml"), messages(response));
    Map<String, Object> cfg =
        new ObjectMapper(new shadow.com.fasterxml.jackson.dataformat.yaml.YAMLFactory())
            .readValue(store.resolve("cfg.yml").toFile(), Map.class);
    assertEquals(
        Map.of(
            "sources",
            List.of(
                Map.of("type", "FS", "content", "RESOURCES", "src", "/opt/proj", "prefix", "proj"))),
        cfg.get("store"));
    assertFalse(cfg.containsKey("proj"));
  }

  @Test
  void pathFilterMatchesEquivalentPaths() throws Exception {
    for (String path :
        List.of(
            "./entities/instances/providers/foo.yml",
            "entities/instances/../instances/providers/foo.yml",
            provider.toString())) {
      Map<String, Object> response =
          handle(
              Map.of(
                  "command", "check", "subcommand", "entities", "path", path, "verbose", true));

      assertTrue(
          messages(response).stream()
              .anyMatch(message -> message.endsWith("entities/instances/providers/foo.yml")),
          path + " -> " + response);
    }
  }

  @Test
  void pathFilterWithoutMatchReportsIt() throws Exception {
    String path = "entities/instances/providers/nope.yml";

    Map<String, Object> response =
        handle(Map.of("command", "check", "subcommand", "entities", "path", path));

    assertEquals(List.of("No files matched path: " + path), messages(response));
  }

  @Test
  void valuesPathFilterMatchesEquivalentPaths() throws Exception {
    Path query = write("values/queries/api/q.json", "{}\n");

    for (String path :
        List.of("./values/queries/api/q.json", "values/queries/../queries/api/q.json", query.toString())) {
      Map<String, Object> response =
          handle(Map.of("command", "check", "subcommand", "values", "path", path));

      assertEquals(List.of("Everything is fine"), messages(response), path + " -> " + response);
    }
  }

  @Test
  void valuesPathFilterWithoutMatchReportsIt() throws Exception {
    String path = "values/queries/api/nope.json";

    for (String command : List.of("check", "pre_upgrade", "upgrade")) {
      Map<String, Object> response =
          handle(Map.of("command", command, "subcommand", "values", "path", path));

      assertEquals(List.of("No files matched path: " + path), messages(response), command);
    }
  }

  @Test
  void unreadableValueDoesNotAskForConfirmation() throws Exception {
    write("values/queries/api/broken.json", "{");

    Map<String, Object> response =
        handle(Map.of("command", "pre_upgrade", "subcommand", "values"));

    List<String> statuses =
        ((List<Map<String, String>>) response.get("results"))
            .stream().map(result -> result.get("status")).toList();
    assertFalse(statuses.contains("CONFIRMATION"), response.toString());
  }

  @Test
  void invalidOverrideIsReported() throws Exception {
    write("entities/overrides/providers/foo.yml", "---\nconnectionInfo:\n  hostx: other\n");

    Map<String, Object> response = handle(Map.of("command", "check", "subcommand", "entities"));

    assertTrue(
        messages(response)
            .contains(
                "Overrides configuration has unknown settings:"
                    + " entities/overrides/providers/foo.yml"),
        response.toString());
  }

  @Test
  void validOverrideIsFine() throws Exception {
    write("entities/overrides/providers/foo.yml", "---\nconnectionInfo:\n  host: other\n");

    Map<String, Object> response =
        handle(Map.of("command", "check", "subcommand", "entities", "verbose", true));

    assertTrue(
        messages(response)
            .contains("Overrides configuration is fine: entities/overrides/providers/foo.yml"),
        response.toString());
  }

  @Test
  void generateRefusesToOverwriteExistingProvider() throws Exception {
    Map<String, Object> response =
        handle(
            Map.of(
                "command", "auto", "subcommand", "generate", "id", "foo", "createOption",
                "fromScratch"));

    assertEquals(
        Map.of(
            "error",
            "Refusing to overwrite existing files: entities/instances/providers/foo.yml"),
        response);
    assertEquals(PROVIDER, Files.readString(provider));
  }

  @Test
  void copyResolvesRelativeSelectedConfigAgainstStoreAndRefusesOverwrite() throws Exception {
    Map<String, Object> copy =
        Map.of(
            "command", "auto",
            "subcommand", "generate",
            "id", "bar",
            "createOption", "copy",
            "selectedConfig", "entities/instances/providers/foo.yml");

    Map<String, Object> first = handle(copy);

    assertEquals(List.of("Config copied successfully"), messages(first), first.toString());
    assertTrue(Files.exists(store.resolve("entities/instances/providers/bar.yml")));

    Map<String, Object> second = handle(copy);

    assertEquals(
        Map.of(
            "error",
            "Refusing to overwrite existing files: entities/instances/providers/bar.yml"),
        second);
  }
}
