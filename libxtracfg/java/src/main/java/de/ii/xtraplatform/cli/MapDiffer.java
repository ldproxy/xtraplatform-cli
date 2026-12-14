/*
 * Copyright 2023 interactive instruments GmbH
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package de.ii.xtraplatform.cli;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class MapDiffer {

  public static Map<String, String> diff(
      Map<String, Object> source, Map<String, Object> other, boolean ignoreSourceMissing) {
    return diff(source, other, "", ignoreSourceMissing);
  }

  private static Map<String, String> diff(
      Map<String, Object> source,
      Map<String, Object> other,
      String parentKey,
      boolean ignoreSourceMissing) {
    Map<String, String> result = new LinkedHashMap<>();

    source.forEach(
        (key, value) -> {
          String path = parentKey.isEmpty() ? key : parentKey + "." + key;
          if (!other.containsKey(key)) {
            result.put(path, "other missing");
          } else {
            result.putAll(diffValues(value, other.get(key), path, ignoreSourceMissing));
          }
        });

    other.forEach(
        (key, value) -> {
          if (!ignoreSourceMissing && !source.containsKey(key)) {
            result.put(parentKey.isEmpty() ? key : parentKey + "." + key, "source missing");
          }
        });

    return result;
  }

  private static Map<String, String> diff(
      List<Object> source, List<Object> other, String parentKey, boolean ignoreSourceMissing) {
    Map<String, String> result = new LinkedHashMap<>();

    for (int i = 0; i < source.size(); i++) {
      String path = String.format("%s[%d]", parentKey, i);

      if (other.size() < i + 1) {
        result.put(path, "other missing");
      } else {
        result.putAll(diffValues(source.get(i), other.get(i), path, ignoreSourceMissing));
      }
    }

    for (int i = source.size(); i < other.size(); i++) {
      if (!ignoreSourceMissing) {
        result.put(String.format("%s[%d]", parentKey, i), "source missing");
      }
    }

    return result;
  }

  private static Map<String, String> diffValues(
      Object source, Object other, String path, boolean ignoreSourceMissing) {
    if (Objects.equals(source, other)) {
      return Map.of();
    }
    if (source instanceof Map && other instanceof Map) {
      return diff(
          (Map<String, Object>) source, (Map<String, Object>) other, path, ignoreSourceMissing);
    }
    if (source instanceof List && other instanceof List) {
      return diff((List<Object>) source, (List<Object>) other, path, ignoreSourceMissing);
    }
    // a single map may stand in for a list with one entry, like the yaml parser allows
    if (isSingleMap(source) && other instanceof Map) {
      return diffValues(((List<?>) source).get(0), other, path, ignoreSourceMissing);
    }
    if (source instanceof Map && isSingleMap(other)) {
      return diffValues(source, ((List<?>) other).get(0), path, ignoreSourceMissing);
    }
    return Map.of(path, String.format("'%s' != '%s'", source, other));
  }

  private static boolean isSingleMap(Object value) {
    return value instanceof List<?> list && list.size() == 1 && list.get(0) instanceof Map;
  }
}
