package de.ii.xtraplatform.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CfgValidationTest {

  @Test
  void deprecatedSettingIsAWarningWithItsPath() {
    CfgValidation validation = new CfgValidation(Path.of("cfg.yml"));
    validation.addMessage(CfgValidation.deprecated("proj.location"));

    assertEquals(List.of(), validation.getErrors());
    assertEquals(
        List.of("$.proj.location: is deprecated and should be upgraded"),
        validation.getWarnings());
  }

  @Test
  void redundantSettingIsAWarningWithItsPath() {
    CfgValidation validation = new CfgValidation(Path.of("cfg.yml"));
    validation.addMessage(CfgValidation.redundant("store.mode"));

    assertEquals(List.of(), validation.getErrors());
    assertEquals(
        List.of("$.store.mode: is redundant and can be removed"), validation.getWarnings());
  }
}
