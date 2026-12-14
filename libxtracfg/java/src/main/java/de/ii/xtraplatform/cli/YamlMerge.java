/*
 * Copyright 2026 interactive instruments GmbH
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package de.ii.xtraplatform.cli;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.DumperOptions.FlowStyle;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.comments.CommentLine;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/**
 * Writes an upgraded YAML document over the original one while keeping the original's comments.
 *
 * <p>The upgraded document decides content and key order. Nodes whose content did not change are
 * taken from the original, so they keep their quoting and style. A node that replaces an original
 * one inherits its comments. In force mode every node comes from the upgraded document and only
 * the comments are carried over.
 */
final class YamlMerge {

  private final boolean force;

  private YamlMerge(boolean force) {
    this.force = force;
  }

  static String apply(String originalYaml, String upgradedYaml, boolean force) {
    Optional<Node> original = compose(originalYaml);
    Optional<Node> upgraded = compose(upgradedYaml);

    if (original.isEmpty() || upgraded.isEmpty()) {
      return upgradedYaml;
    }

    return serialize(new YamlMerge(force).merge(original.get(), upgraded.get()));
  }

  private Node merge(Node original, Node upgraded) {
    if (original instanceof MappingNode originalMap && upgraded instanceof MappingNode upgradedMap) {
      return mergeMappings(originalMap, upgradedMap);
    }
    if (original instanceof SequenceNode originalList
        && upgraded instanceof SequenceNode upgradedList
        && originalList.getValue().size() == upgradedList.getValue().size()) {
      return mergeSequences(originalList, upgradedList);
    }
    if (!force && sameScalar(original, upgraded)) {
      return original;
    }
    return withCommentsOf(original, upgraded);
  }

  private Node mergeMappings(MappingNode original, MappingNode upgraded) {
    Map<String, NodeTuple> originalByKey = new LinkedHashMap<>();
    for (NodeTuple tuple : original.getValue()) {
      if (tuple.getKeyNode() instanceof ScalarNode key) {
        originalByKey.put(key.getValue(), tuple);
      }
    }

    List<NodeTuple> tuples =
        upgraded.getValue().stream()
            .map(
                tuple -> {
                  NodeTuple match =
                      tuple.getKeyNode() instanceof ScalarNode key
                          ? originalByKey.get(key.getValue())
                          : null;
                  return match == null
                      ? tuple
                      : tuple(
                          merge(match.getKeyNode(), tuple.getKeyNode()),
                          merge(match.getValueNode(), tuple.getValueNode()));
                })
            .toList();

    return withCommentsOf(
        original, new MappingNode(upgraded.getTag(), tuples, flowStyle(original, upgraded)));
  }

  // The emitter can only write an inline comment after a scalar or a flow collection. When a flow
  // collection turned into a block one, its comment goes to the end of the key line instead.
  private static NodeTuple tuple(Node key, Node value) {
    if (isBlockCollection(value) && value.getInLineComments() != null) {
      List<CommentLine> comments = new ArrayList<>();
      Optional.ofNullable(key.getInLineComments()).ifPresent(comments::addAll);
      comments.addAll(value.getInLineComments());
      key.setInLineComments(comments);
      value.setInLineComments(null);
    }
    return new NodeTuple(key, value);
  }

  private static boolean isBlockCollection(Node node) {
    return (node instanceof MappingNode mapping && mapping.getFlowStyle() == FlowStyle.BLOCK)
        || (node instanceof SequenceNode sequence && sequence.getFlowStyle() == FlowStyle.BLOCK);
  }

  private Node mergeSequences(SequenceNode original, SequenceNode upgraded) {
    List<Node> items =
        IntStream.range(0, original.getValue().size())
            .mapToObj(i -> merge(original.getValue().get(i), upgraded.getValue().get(i)))
            .toList();

    return withCommentsOf(
        original, new SequenceNode(upgraded.getTag(), items, flowStyle(original, upgraded)));
  }

  private FlowStyle flowStyle(Node original, Node upgraded) {
    Node source = force ? upgraded : original;
    return source instanceof MappingNode mapping
        ? mapping.getFlowStyle()
        : ((SequenceNode) source).getFlowStyle();
  }

  // The tag is ignored on purpose: Jackson writes the string "5" unquoted, and keeping the
  // original '5' is the only way to not turn it into a number.
  private static boolean sameScalar(Node original, Node upgraded) {
    return original instanceof ScalarNode originalScalar
        && upgraded instanceof ScalarNode upgradedScalar
        && originalScalar.getValue().equals(upgradedScalar.getValue());
  }

  private static Node withCommentsOf(Node original, Node replacement) {
    replacement.setBlockComments(original.getBlockComments());
    replacement.setInLineComments(original.getInLineComments());
    replacement.setEndComments(original.getEndComments());
    return replacement;
  }

  private static Optional<Node> compose(String yaml) {
    LoaderOptions options = new LoaderOptions();
    options.setProcessComments(true);

    return Optional.ofNullable(new Yaml(options).compose(new StringReader(yaml)));
  }

  private static String serialize(Node root) {
    DumperOptions options = new DumperOptions();
    options.setProcessComments(true);
    options.setDefaultFlowStyle(FlowStyle.BLOCK);
    options.setExplicitStart(true);
    options.setSplitLines(false);

    StringWriter yaml = new StringWriter();
    new Yaml(options).serialize(root, yaml);
    return yaml.toString();
  }
}
