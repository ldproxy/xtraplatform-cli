package de.ii.xtraplatform.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.ii.ldproxy.cfg.LdproxyCfg;
import de.ii.xtraplatform.cli.cmd.FileType.FileInfo;
import de.ii.xtraplatform.values.domain.Identifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import shadow.com.networknt.schema.Error;
import shadow.com.networknt.schema.path.NodePath;
import shadow.com.networknt.schema.path.PathType;

class ValidationTest {

  @ParameterizedTest
  @EnumSource(PathType.class)
  void redundantCheckHandlesMessagesAtTheDocumentRoot(PathType pathType) {
    Validation validation = validation();
    validation.addMessage(rootMessage(new NodePath(pathType), null));
    validation.addMessage(rootMessage(new NodePath(pathType), "createdAt"));

    validation.validateRedundant(
        Map.of("id", "foo", "enabled", true, "createdAt", 1), Map.of("id", "foo"));

    assertEquals(List.of("enabled"), redundantPaths(validation));
  }

  @Test
  void redundantCheckSkipsPathsCoveredByJsonPointerMessages() {
    Validation validation = validation();
    NodePath connectionInfo = new NodePath(PathType.JSON_POINTER).append("connectionInfo");
    validation.addMessage(rootMessage(connectionInfo, "dialect"));

    validation.validateRedundant(
        Map.of("id", "foo", "connectionInfo", Map.of("dialect", "PGIS", "host", "db")),
        Map.of("id", "foo"));

    assertEquals(List.of("connectionInfo.host"), redundantPaths(validation));
  }

  @Test
  void redundantSettingIsReportedWithItsFullPath() {
    Validation validation = validation();

    validation.validateRedundant(
        Map.of("id", "foo", "connectionInfo", Map.of("dialect", "PGIS", "host", "db")),
        Map.of("id", "foo", "connectionInfo", Map.of("host", "db")));

    assertEquals(
        List.of("$.connectionInfo.dialect: is redundant and can be removed"),
        validation.getWarnings());
  }

  @Test
  void redundantCheckHandlesBuildingBlocksThatOnlyGainSettings() {
    Validation validation = validation();

    validation.validateRedundant(
        Map.of("id", "foo", "api", List.of(Map.of("buildingBlock", "QUERYABLES", "enabled", true))),
        Map.of(
            "id",
            "foo",
            "api",
            List.of(Map.of("buildingBlock", "QUERYABLES", "enabled", true, "caching", Map.of()))));

    assertEquals(List.of(), validation.getWarnings());
  }

  @Test
  void validatorMessagesUseLegacyPaths(@TempDir Path store) throws Exception {
    Path relPath = Path.of("entities/instances/providers/foo.yml");
    Path file = store.resolve(relPath);
    Files.createDirectories(file.getParent());
    Files.writeString(
        file,
        String.join(
            "\n",
            "---",
            "id: foo",
            "labell: x",
            "providerType: FEATURE",
            "providerSubType: SQL",
            "connectionInfo:",
            "  host: localhost",
            "  database: db",
            "  assumeExternalChanges: true",
            "types:",
            "  my-type:",
            "    sourcePath: /bar",
            "    type: OBJECT",
            "    label: [1]",
            ""));
    FileInfo fileInfo = new FileInfo("providers", null, null, null, null);
    Validation validation =
        new Validation(
            EntitiesHandler.Type.Entity, Identifier.from("foo", "providers"), relPath, fileInfo);

    validation.validate(LdproxyCfg.create(store), fileInfo);

    assertEquals(
        List.of("$.types.my-type.label: array found, [string, number, boolean, null] expected"),
        validation.getErrors());
    assertEquals(
        List.of(
            "$.connectionInfo.assumeExternalChanges: is deprecated and should be upgraded",
            "$.labell is unknown for type FeatureProviderSqlData"),
        validation.getWarnings().stream().sorted().toList());
  }

  private static Validation validation() {
    return new Validation(
        EntitiesHandler.Type.Entity,
        Identifier.from("foo", "providers"),
        Path.of("entities/instances/providers/foo.yml"),
        new FileInfo(null, null, null, null, null));
  }

  private static Error rootMessage(NodePath location, String property) {
    return new Error.Builder()
        .keyword("type")
        .instanceLocation(location)
        .property(property)
        .format(new MessageFormat("root message"))
        .build();
  }

  private static List<String> redundantPaths(Validation validation) {
    return validation.getMessages().stream()
        .filter(message -> "redundant".equals(message.getKeyword()))
        .map(message -> joined(message.getInstanceLocation().toString(), message.getProperty()))
        .sorted()
        .toList();
  }

  private static String joined(String location, String property) {
    String parent = location.replaceFirst("^\\$\\.?", "");
    return parent.isEmpty() ? property : parent + "." + property;
  }
}
