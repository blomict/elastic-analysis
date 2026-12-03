package com.blomict.elasticanalysis.search;

import java.util.List;

/**
 * One search result: the document without its full text, and the passages of the text that match,
 * with the matching words in {@code <em>} tags.
 *
 * @param document the indexed document, with its provenance
 * @param highlights up to two matching passages of its text
 */
public record SearchHit(IndexedDocument document, List<String> highlights) {

  /** Copies the list, so the hit cannot change afterwards. */
  public SearchHit {
    highlights = List.copyOf(highlights);
  }
}
