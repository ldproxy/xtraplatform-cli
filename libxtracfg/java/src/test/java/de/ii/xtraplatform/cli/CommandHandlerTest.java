package de.ii.xtraplatform.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import shadow.com.fasterxml.jackson.databind.ObjectMapper;

class CommandHandlerTest {

  private static final ObjectMapper JSON = new ObjectMapper();

  @TempDir Path store;

  private static Map<String, Object> handle(String command) throws Exception {
    return JSON.readValue(new CommandHandler().handleCommand(command), Map.class);
  }

  @Test
  void malformedJsonReturnsParseableError() throws Exception {
    Map<String, Object> response = handle("{\"command\": \"check\", \"path\": \"a\\\"b");

    assertTrue(((String) response.get("error")).startsWith("Invalid call: "));
  }

  @Test
  void unknownCommandReturnsError() throws Exception {
    assertEquals(Map.of("error", "Unknown command: chek"), handle("{\"command\":\"chek\"}"));
  }

  @Test
  void missingCommandReturnsError() throws Exception {
    assertEquals(Map.of("error", "No command given"), handle("{\"verbose\":true}"));
    assertEquals(Map.of("error", "No command given"), handle("null"));
  }

  @Test
  void unknownSubcommandReturnsError() throws Exception {
    assertEquals(
        Map.of("error", "Unknown subcommand: nope"),
        handle(
            JSON.writeValueAsString(
                Map.of("command", "check", "subcommand", "nope", "source", store.toString()))));
  }

  @Test
  void missingRequiredSubcommandReturnsError() throws Exception {
    assertEquals(
        Map.of("error", "No subcommand given"),
        handle(JSON.writeValueAsString(Map.of("command", "auto", "source", store.toString()))));
  }
}
