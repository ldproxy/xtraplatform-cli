package de.ii.xtraplatform.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class YamlMergeTest {

  private static String yaml(String... lines) {
    return String.join("\n", lines) + "\n";
  }

  private static final String SERVICE =
      yaml(
          "---",
          "# the service id",
          "id: demo",
          "serviceType: OGC_API",
          "label: Demo # shown on the landing page",
          "metadata:",
          "  # where users find the docs",
          "  contactUrl: https://example.org/contact#form",
          "  keywords: [demo, test] # flow style",
          "  # will be dropped",
          "  licenseName: old",
          "api:",
          "  # styles first",
          "  - buildingBlock: STYLES",
          "    defaultStyle: default # the house style",
          "  - buildingBlock: TILES",
          "    # red background",
          "    backgroundColor: '#ff0000'",
          "    note: |",
          "      # not a comment",
          "      see https://example.org/tiles#zoom",
          "featureProvider: demo # old name",
          "# end of file");

  @Test
  void keepsCommentsOnKeptChangedAndMovedKeys() {
    String upgraded =
        yaml(
            "---",
            "id: demo",
            "serviceType: OGC_API",
            "label: Demo Service",
            "metadata:",
            "  contactUrl: https://example.org/contact#form",
            "  keywords:",
            "  - demo",
            "  - test",
            "api:",
            "- buildingBlock: STYLES",
            "  defaultStyle: corporate",
            "- buildingBlock: TILES",
            "  backgroundColor: \"#ff0000\"",
            "  note: |",
            "    # not a comment",
            "    see https://example.org/tiles#zoom",
            "providers:",
            "  features: demo");

    assertEquals(
        yaml(
            "---",
            "# the service id",
            "id: demo",
            "serviceType: OGC_API",
            "label: Demo Service # shown on the landing page",
            "metadata:",
            "  # where users find the docs",
            "  contactUrl: https://example.org/contact#form",
            "  keywords: [demo, test] # flow style",
            "api:",
            "- # styles first",
            "  buildingBlock: STYLES",
            "  defaultStyle: corporate # the house style",
            "- buildingBlock: TILES",
            "  # red background",
            "  backgroundColor: '#ff0000'",
            "  note: |",
            "    # not a comment",
            "    see https://example.org/tiles#zoom",
            "providers:",
            "  features: demo",
            "# end of file"),
        YamlMerge.apply(SERVICE, upgraded, false));
  }

  @Test
  void forceUsesUpgradedStylesAndOrderButKeepsComments() {
    String upgraded =
        yaml(
            "---",
            "id: demo",
            "label: Demo",
            "serviceType: OGC_API",
            "metadata:",
            "  keywords:",
            "  - demo",
            "  - test",
            "  contactUrl: https://example.org/contact#form",
            "  licenseName: old",
            "api:",
            "- buildingBlock: STYLES",
            "  defaultStyle: default",
            "- buildingBlock: TILES",
            "  backgroundColor: \"#ff0000\"",
            "  note: |",
            "    # not a comment",
            "    see https://example.org/tiles#zoom",
            "featureProvider: demo");

    assertEquals(
        yaml(
            "---",
            "# the service id",
            "id: demo",
            "label: Demo # shown on the landing page",
            "serviceType: OGC_API",
            "metadata:",
            "  keywords: # flow style",
            "    - demo",
            "    - test",
            "  # where users find the docs",
            "  contactUrl: https://example.org/contact#form",
            "  # will be dropped",
            "  licenseName: old",
            "api:",
            "- # styles first",
            "  buildingBlock: STYLES",
            "  defaultStyle: default # the house style",
            "- buildingBlock: TILES",
            "  # red background",
            "  backgroundColor: \"#ff0000\"",
            "  note: |",
            "    # not a comment",
            "    see https://example.org/tiles#zoom",
            "featureProvider: demo # old name",
            "# end of file"),
        YamlMerge.apply(SERVICE, upgraded, true));
  }

  @Test
  void changedSequenceLengthReplacesTheWholeSequence() {
    String original =
        yaml("---", "# collections", "collections:", "  # first", "  - a", "  - b # second");
    String upgraded = yaml("---", "collections:", "- a", "- b", "- c");

    assertEquals(
        yaml("---", "# collections", "collections:", "- a", "- b", "- c"),
        YamlMerge.apply(original, upgraded, false));
  }

  @Test
  void quotedStringThatJacksonWritesPlainStaysQuoted() {
    String original = yaml("---", "id: demo", "version: '5'", "enabled: 'true'");
    String upgraded = yaml("---", "id: demo", "version: 5", "enabled: \"true\"", "added: 1");

    assertEquals(
        yaml("---", "id: demo", "version: '5'", "enabled: 'true'", "added: 1"),
        YamlMerge.apply(original, upgraded, false));
  }

  @Test
  void longValuesAreNotSplitLikeJackson() {
    String longText = "word ".repeat(30).trim();
    String upgraded = yaml("---", "id: demo", "description: " + longText);

    assertEquals(upgraded, YamlMerge.apply(yaml("id: demo"), upgraded, true));
  }
}
