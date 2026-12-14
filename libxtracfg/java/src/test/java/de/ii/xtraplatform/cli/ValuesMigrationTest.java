package de.ii.xtraplatform.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import shadow.com.fasterxml.jackson.databind.JsonNode;
import shadow.com.fasterxml.jackson.databind.ObjectMapper;
import shadow.com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

class ValuesMigrationTest {

  private static final ObjectMapper JSON = new ObjectMapper();

  private static final String PARAMETER_MIGRATION =
      "stored query parameters: use the deprecated form";

  private static final String YAML_QUERY =
      String.join(
          "\n",
          "---",
          "# keep me",
          "id: by-bbox",
          "collections: [unfaelle2]",
          "filter:",
          "  op: s_intersects",
          "  args:",
          "    - property: geometry",
          "    - $parameter:",
          "        $ref: '#/parameters/bbox'",
          "parameters:",
          "  bbox:",
          "    type: array",
          "");

  @TempDir Path store;

  @Test
  void storedQueryParameterReferenceIsMigrated() throws Exception {
    Path query = write("values/queries/strassen/unfaelle.json", resource("stored-query.json"));

    assertTrue(
        messages(handle("check")).stream().anyMatch(m -> m.contains(PARAMETER_MIGRATION)),
        "check reports the migration");

    assertEquals(
        List.of("Value configuration upgraded: values/queries/strassen/unfaelle.json"),
        messages(handle("upgrade")));

    JsonNode bbox = JSON.readTree(query.toFile()).at("/filter/args/1/args/1/$parameter/bbox/$ref");
    assertEquals("#/parameters/bbox", bbox.asText());
    assertEquals(List.of("Everything is fine"), messages(handle("check")));
  }

  @Test
  void yamlValueKeepsCommentsOnUpgrade() throws Exception {
    Path query = write("values/queries/strassen/by-bbox.yml", YAML_QUERY);

    assertEquals(
        List.of("Value configuration upgraded: values/queries/strassen/by-bbox.yml"),
        messages(handle("upgrade")));

    String upgraded = Files.readString(query);
    assertTrue(upgraded.contains("# keep me"), upgraded);
    JsonNode bbox =
        new ObjectMapper(new YAMLFactory())
            .readTree(upgraded)
            .at("/filter/args/1/$parameter/bbox/$ref");
    assertEquals("#/parameters/bbox", bbox.asText(), upgraded);
  }

  private Path write(String relativePath, String content) throws IOException {
    Path file = store.resolve(relativePath);
    Files.createDirectories(file.getParent());
    return Files.writeString(file, content);
  }

  private static String resource(String name) throws IOException, URISyntaxException {
    return Files.readString(Path.of(ValuesMigrationTest.class.getResource("/values/" + name).toURI()));
  }

  private Map<String, Object> handle(String command) throws Exception {
    Map<String, Object> call = new LinkedHashMap<>();
    call.put("command", command);
    call.put("subcommand", "values");
    call.put("verbose", true);
    call.put("source", store.toString());

    return JSON.readValue(
        new CommandHandler().handleCommand(JSON.writeValueAsString(call)), Map.class);
  }

  private static List<String> messages(Map<String, Object> response) {
    return ((List<Map<String, String>>) response.get("results"))
        .stream().map(result -> result.get("message")).toList();
  }
}
