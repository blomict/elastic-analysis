package com.blomict.elasticanalysis.ingest;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.net.URI;
import org.junit.jupiter.api.Test;

class CollectedDocumentTest {

  @Test
  void keepsItsOwnCopyOfTheBytes() {
    byte[] original = {1, 2, 3};
    CollectedDocument document =
        new CollectedDocument(
            "id",
            URI.create("https://example.org/id"),
            "application/pdf",
            original,
            new Description("title", null, null, null, null));

    original[0] = 9;
    document.content()[1] = 9;

    assertArrayEquals(new byte[] {1, 2, 3}, document.content());
  }
}
