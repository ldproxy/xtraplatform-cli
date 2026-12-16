package de.ii.xtraplatform.cli;

import de.ii.ldproxy.cfg.DeprecatedKeyword;
import de.ii.ldproxy.cfg.LdproxyCfg;
import de.ii.xtraplatform.cli.cmd.FileType.FileInfo;
import de.ii.xtraplatform.entities.app.MapSubtractor;
import de.ii.xtraplatform.values.domain.Identifier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import shadow.com.networknt.schema.Error;
import shadow.com.networknt.schema.keyword.KeywordType;
import shadow.com.networknt.schema.path.NodePath;
import shadow.com.networknt.schema.path.PathType;

public class Validation extends Messages {

  private final FileInfo fileInfo;

  public Validation(
      EntitiesHandler.Type type, Identifier identifier, Path path, FileInfo fileInfo) {
    super(type, identifier, path);
    this.fileInfo = fileInfo;
  }

  public Validation(
      EntitiesHandler.Type type,
      Identifier identifier,
      Path path,
      FileInfo fileInfo,
      String error) {
    super(type, identifier, path, error);
    this.fileInfo = fileInfo;
  }

  @Override
  public String getSummary() {
    return String.format("%s configuration %s: %s", getType().name(), getQualifiers(), getPath());
  }

  private String getQualifiers() {
    if (hasErrors()) {
      return "has errors";
    } else if (hasWarnings()) {
      List<String> kinds = new ArrayList<>();
      if (getMessages().stream().anyMatch(Validation::isUnknown)) {
        kinds.add("unknown");
      }
      if (getMessages().stream().anyMatch(DeprecatedKeyword::isDeprecated)) {
        kinds.add("deprecated");
      }
      if (getMessages().stream().anyMatch(Validation::isRedundant)) {
        kinds.add("redundant");
      }

      return String.format("has %s settings", String.join(" and ", kinds));
    }
    return "is fine";
  }

  public void validate(LdproxyCfg ldproxyCfg, FileInfo fileInfo) {
    if (!fileInfo.isValid()) {
      return;
    }

    try {
      String fileContent =
          loadFileContent(ldproxyCfg.getDataDirectory().resolve(getPath()), getType(), fileInfo);

      for (Error validatorMsg : ldproxyCfg.validateEntity(fileContent, fileInfo.entityType)) {
        if (isIgnored(validatorMsg)) {
          continue;
        }

        Error msg = withLegacyPath(validatorMsg);

        if (fileInfo.subProperty.isPresent()) {
          String newMessage =
              msg.getMessage().startsWith("$." + fileInfo.subProperty.get() + ".")
                  ? msg.getMessage().replace(fileInfo.subProperty.get() + ".", "")
                  : msg.getMessage().startsWith("$." + fileInfo.subProperty.get() + "[")
                      ? msg.getMessage()
                          .replaceFirst(fileInfo.subProperty.get() + "\\[[0-9]+\\]\\.", "")
                      : msg.getMessage();

          msg = copyWith(msg, newMessage);
        }

        addMessage(msg);
      }
    } catch (IOException e) {
      setError(e.getMessage());
    }
  }

  private static final Set<String> NOT_REQUIRED_IN_DEFAULTS =
      Set.of("providerSubType", "featureProviderType");

  private boolean isIgnored(Error msg) {
    NodePath location = msg.getInstanceLocation();
    if (DeprecatedKeyword.isDeprecated(msg)
        && location.getNameCount() > 0
        && "tileProviderId".equals(location.getElement(location.getNameCount() - 1))) {
      return true;
    }

    return getType() == EntitiesHandler.Type.Defaults
        && Objects.equals(msg.getKeyword(), KeywordType.REQUIRED.getValue())
        && NOT_REQUIRED_IN_DEFAULTS.contains(msg.getProperty());
  }

  /**
   * The validator reports JSON pointer locations and no longer prefixes messages with them (or
   * fills the {0} placeholder of deprecated messages). The editor and the subProperty handling
   * below expect the "$.a.b: message" format, so restore it.
   */
  private static Error withLegacyPath(Error msg) {
    NodePath location = legacyPath(msg.getInstanceLocation());
    String text =
        DeprecatedKeyword.isDeprecated(msg)
            ? "is deprecated and should be upgraded"
            : msg.getMessage();

    return copyWith(msg, location, String.format("%s: %s", location, text));
  }

  private static NodePath legacyPath(NodePath location) {
    NodePath legacy = new NodePath(PathType.LEGACY);
    for (int i = 0; i < location.getNameCount(); i++) {
      Object element = location.getElement(i);
      legacy =
          element instanceof Integer index ? legacy.append(index) : legacy.append(element.toString());
    }
    return legacy;
  }

  private static Error copyWith(Error msg, String newMessage) {
    return copyWith(msg, msg.getInstanceLocation(), newMessage);
  }

  private static Error copyWith(Error msg, NodePath instanceLocation, String newMessage) {
    return new Error.Builder()
        .keyword(msg.getKeyword())
        .messageKey(msg.getMessageKey())
        .instanceLocation(instanceLocation)
        .property(msg.getProperty())
        .messageSupplier(() -> newMessage)
        .schemaLocation(msg.getSchemaLocation())
        .build();
  }

  static String loadFileContent(Path path, EntitiesHandler.Type type, FileInfo fileInfo)
      throws IOException {
    String fileContent = Files.readString(path);
    String entityType = fileInfo.entityType;

    if (type == EntitiesHandler.Type.Defaults && fileInfo.entitySubType.isPresent()) {

      if (fileContent.startsWith("---")) {
        fileContent = fileContent.substring(fileContent.indexOf("\n") + 1);
      }

      if (fileInfo.discriminatorKey.isPresent() && fileInfo.discriminatorValue.isPresent()) {
        String discriminatorKey = fileInfo.discriminatorKey.get();
        String discriminatorValue = fileInfo.discriminatorValue.get();
        fileContent =
            "- "
                + discriminatorKey
                + ": "
                + discriminatorValue
                + "\n  "
                + fileContent.replace("\n", "\n  ");
      }

      if (fileInfo.subProperty.isPresent()) {
        String subProperty = fileInfo.subProperty.get();
        fileContent =
            Arrays.stream(fileContent.split("\n"))
                .map(line -> "  " + line)
                .collect(Collectors.joining("\n"));
        fileContent = subProperty + ":\n" + fileContent;
      }

      fileContent =
          fileContent
              + "\n"
              + entityType.substring(0, entityType.length() - 1)
              + "Type: "
              + fileInfo.entitySubType.get().toUpperCase();
    }

    if (type == EntitiesHandler.Type.Overrides && fileInfo.entitySubType.isPresent()) {
      String singular = entityType.substring(0, entityType.length() - 1);
      String[] mainAndSubType = fileInfo.entitySubType.get().toUpperCase().split("/", 2);

      fileContent = fileContent + "\n" + singular + "Type: " + mainAndSubType[0] + "\n";

      if (mainAndSubType.length > 1) {
        fileContent = fileContent + singular + "SubType: " + mainAndSubType[1] + "\n";
      }
    }
    return fileContent;
  }

  public void validateRedundant(Map<String, Object> original, Map<String, Object> upgraded) {
    // TODO
    Map<String, Object> redundant =
        MapSubtractor.subtract(
            original,
            upgraded,
            List.of(),
            Map.of("api", "buildingBlock", "extensions", "type"),
            true);
    List<String> redundantPath = paths(redundant, "");
    List<String> upgradedPaths = paths(upgraded, "");

    List<String> coveredPaths =
        getMessages().stream()
            .flatMap(
                vm -> {
                  String path = dottedPath(vm);
                  // allow single values instead of list like yaml parser
                  return Stream.of(path, path.replaceAll("\\[0\\]", ""));
                })
            .collect(Collectors.toList());

    for (String path : redundantPath) {
      // allow single values instead of list like yaml parser
      String pathSingles = path.replaceAll("\\[0\\]", "");
      if (!coveredPaths.contains(path)
          && !coveredPaths.contains(pathSingles)
          && !upgradedPaths.contains(path)
          && !upgradedPaths.contains(pathSingles)) {

        if (coveredPaths.stream()
            .anyMatch(cp -> path.startsWith(cp + ".") || pathSingles.startsWith(cp + "."))) {
          continue;
        }

        addMessage(redundant(path));
      }
    }
  }

  private static String dottedPath(Error vm) {
    NodePath location = vm.getInstanceLocation();
    StringBuilder path = new StringBuilder();

    for (int i = 0; i < location.getNameCount(); i++) {
      Object element = location.getElement(i);
      if (element instanceof Integer index) {
        path.append('[').append(index).append(']');
      } else {
        appendSegment(path, element.toString());
      }
    }

    if (Objects.nonNull(vm.getProperty())) {
      appendSegment(path, vm.getProperty());
    }

    return path.toString();
  }

  private static void appendSegment(StringBuilder path, String segment) {
    if (!path.isEmpty()) {
      path.append('.');
    }
    path.append(segment);
  }

  private static List<String> paths(Map<String, Object> map, String prefix) {
    List<String> paths = new ArrayList<>();

    for (String key : map.keySet()) {
      String newPrefix = prefix.isEmpty() ? key : prefix + "." + key;
      if (map.get(key) instanceof Map) {
        paths.addAll(paths((Map<String, Object>) map.get(key), newPrefix));
      } else if (map.get(key) instanceof List) {
        for (int i = 0; i < ((List<Object>) map.get(key)).size(); i++) {
          Object item = ((List<Object>) map.get(key)).get(i);
          if (item instanceof Map) {
            paths.addAll(paths((Map<String, Object>) item, newPrefix + "[" + i + "]"));
          } else if (Objects.nonNull(item)) {
            paths.add(newPrefix);
          }
        }
      } else if (!newPrefix.endsWith("buildingBlock") && Objects.nonNull(map.get(key))) {
        paths.add(newPrefix);
      }
    }

    return paths;
  }

  @Override
  protected boolean isWarning(Error vm) {
    return DeprecatedKeyword.isDeprecated(vm) || isUnknown(vm) || isRedundant(vm);
  }

  @Override
  protected String getMessage(Error vm) {
    if (isUnknown(vm)) {
      return String.format(
          "%s.%s is unknown for type %s",
          vm.getInstanceLocation(),
          vm.getProperty(),
          vm.getSchemaLocation()
              .toString()
              .replace("#/$defs/", "")
              .replace("/additionalProperties", ""));
    }

    return vm.getMessage();
  }

  private static boolean isUnknown(Error vm) {
    return Objects.equals(vm.getKeyword(), KeywordType.ADDITIONAL_PROPERTIES.getValue());
  }

  private static boolean isRedundant(Error vm) {
    return Objects.equals(vm.getKeyword(), REDUNDANT);
  }

  private static final String REDUNDANT = "redundant";

  static Error redundant(String path) {
    NodePath nodePath = new NodePath(PathType.LEGACY);
    String[] parts = path.split("\\.");
    for (int i = 0; i < parts.length - 1; i++) {
      nodePath = nodePath.append(parts[i]);
    }

    return new Error.Builder()
        .keyword(REDUNDANT)
        .instanceLocation(nodePath)
        .property(parts[parts.length - 1])
        .messageSupplier(() -> String.format("$.%s: is redundant and can be removed", path))
        .build();
  }
}
