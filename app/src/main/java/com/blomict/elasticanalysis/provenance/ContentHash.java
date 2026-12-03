package com.blomict.elasticanalysis.provenance;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.jspecify.annotations.Nullable;

/**
 * The SHA-256 of a document's original bytes: the anchor of its provenance.
 *
 * <p>Every derived artefact (extracted text, entities, index entries) refers back to this hash, so
 * anyone holding the original bytes can check that nothing was changed after collection. Only one
 * text form is accepted: 64 lowercase hexadecimal digits, so two equal hashes always print the
 * same.
 */
public final class ContentHash {

  private static final int HEX_LENGTH = 64;
  private static final HexFormat HEX = HexFormat.of();

  private final String hex;

  private ContentHash(String hex) {
    this.hex = hex;
  }

  /**
   * Hashes a document's original bytes.
   *
   * @param content the bytes exactly as collected from the source
   * @return their SHA-256
   */
  public static ContentHash of(byte[] content) {
    return new ContentHash(HEX.formatHex(newDigest("SHA-256").digest(content)));
  }

  /**
   * Creates a message digest, turning an unknown algorithm into an unchecked exception.
   *
   * @param algorithm the JCA algorithm name
   * @return a fresh digest
   * @throws IllegalStateException if the JDK does not provide the algorithm
   */
  static MessageDigest newDigest(String algorithm) {
    try {
      return MessageDigest.getInstance(algorithm);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("the JDK does not provide " + algorithm, e);
    }
  }

  /**
   * Parses the canonical text form of a hash.
   *
   * @param text 64 lowercase hexadecimal digits
   * @return the hash
   * @throws IllegalArgumentException if the text is not in that exact form
   */
  public static ContentHash parse(String text) {
    if (text.length() != HEX_LENGTH || !text.chars().allMatch(ContentHash::isLowercaseHexDigit)) {
      throw new IllegalArgumentException("not a SHA-256 in 64 lowercase hex digits: " + text);
    }
    return new ContentHash(text);
  }

  private static boolean isLowercaseHexDigit(int c) {
    return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
  }

  /**
   * Returns the hash as 64 lowercase hexadecimal digits.
   *
   * @return the canonical text form
   */
  public String hex() {
    return hex;
  }

  @Override
  public boolean equals(@Nullable Object other) {
    return other instanceof ContentHash that && hex.equals(that.hex);
  }

  @Override
  public int hashCode() {
    return hex.hashCode();
  }

  /** Returns the hash prefixed with its algorithm, such as {@code sha256:e3b0...}. */
  @Override
  public String toString() {
    return "sha256:" + hex;
  }
}
