package com.factory.central.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("TC4")
class AccessModuleNoLogbookImportsTest {

  @Test
  void accessSourcesDoNotImportLogbook() throws IOException {
    Path accessRoot = Path.of("src/main/java/com/factory/central/access");
    try (Stream<Path> files = Files.walk(accessRoot)) {
      files.filter(path -> path.toString().endsWith(".java")).forEach(path -> {
        try {
          String source = Files.readString(path);
          assertThat(source)
              .as(path.toString())
              .doesNotContain("import com.factory.central.logbook");
        } catch (IOException ex) {
          throw new RuntimeException(ex);
        }
      });
    }
  }
}