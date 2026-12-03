package com.blomict.elasticanalysis.ingest;

import java.net.URI;

/** A document downloaded from a source: its original bytes exactly as received, and what it is. */
public final class CollectedDocument implements Change {

  private final String sourceId;
  private final URI sourceUrl;
  private final String mediaType;
  private final byte[] content;
  private final Description description;

  /**
   * Creates a collected document. The bytes are copied, so later changes to the array do not change
   * the document.
   *
   * @param sourceId the source's identifier for the document
   * @param sourceUrl where the bytes were downloaded from
   * @param mediaType the media type the source declares, such as {@code application/pdf}
   * @param content the original bytes
   * @param description what the source says about the document
   */
  public CollectedDocument(
      String sourceId, URI sourceUrl, String mediaType, byte[] content, Description description) {
    this.sourceId = sourceId;
    this.sourceUrl = sourceUrl;
    this.mediaType = mediaType;
    this.content = content.clone();
    this.description = description;
  }

  @Override
  public String sourceId() {
    return sourceId;
  }

  /**
   * Returns where the bytes were downloaded from.
   *
   * @return the download URL
   */
  public URI sourceUrl() {
    return sourceUrl;
  }

  /**
   * Returns the media type the source declares.
   *
   * @return the media type
   */
  public String mediaType() {
    return mediaType;
  }

  /**
   * Returns a copy of the original bytes.
   *
   * @return the bytes exactly as received
   */
  public byte[] content() {
    return content.clone();
  }

  /**
   * Returns what the source says about the document.
   *
   * @return the description
   */
  public Description description() {
    return description;
  }
}
