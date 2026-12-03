package com.blomict.elasticanalysis.provenance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ContentHashTest {

  private static final String EMPTY =
      "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";
  private static final String ABC =
      "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

  @Test
  void hashesMatchTheFips180Vectors() {
    assertEquals(EMPTY, ContentHash.of(new byte[0]).hex());
    assertEquals(ABC, ContentHash.of("abc".getBytes(StandardCharsets.US_ASCII)).hex());
  }

  @Test
  void parsesItsOwnTextForm() {
    ContentHash hash = ContentHash.of("abc".getBytes(StandardCharsets.US_ASCII));
    assertEquals(hash, ContentHash.parse(hash.hex()));
    assertEquals(hash.hashCode(), ContentHash.parse(ABC).hashCode());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b85",
        "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b8555",
        "E3B0C44298FC1C149AFBF4C8996FB92427AE41E4649B934CA495991B7852B855",
        "g3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        "/3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b85 "
      })
  void rejectsEveryOtherTextForm(String text) {
    assertThrows(IllegalArgumentException.class, () -> ContentHash.parse(text));
  }

  @Test
  void differentContentGivesADifferentHash() {
    assertNotEquals(ContentHash.parse(EMPTY), ContentHash.parse(ABC));
    Object text = EMPTY;
    assertNotEquals(ContentHash.parse(EMPTY), text);
  }

  @Test
  void anUnknownAlgorithmIsAnUncheckedError() {
    IllegalStateException e =
        assertThrows(IllegalStateException.class, () -> ContentHash.newDigest("NO-SUCH-DIGEST"));
    assertEquals("the JDK does not provide NO-SUCH-DIGEST", e.getMessage());
  }

  @Test
  void printsWithItsAlgorithm() {
    assertEquals("sha256:" + EMPTY, ContentHash.parse(EMPTY).toString());
  }
}
