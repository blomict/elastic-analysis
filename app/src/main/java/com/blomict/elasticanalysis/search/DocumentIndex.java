package com.blomict.elasticanalysis.search;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Conflicts;
import co.elastic.clients.elasticsearch._types.Refresh;
import co.elastic.clients.elasticsearch._types.mapping.DynamicMapping;
import co.elastic.clients.elasticsearch._types.mapping.Property;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.HighlightField;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.elasticsearch.indices.resolve_index.ResolveIndexItem;
import co.elastic.clients.json.JsonData;
import co.elastic.clients.util.NamedValue;
import co.elastic.clients.util.ObjectBuilder;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * The Elasticsearch index of collected documents. Documents go into one index per month of
 * collection ({@code elastic-analysis-standard-2026-12}), so that retention can later drop whole
 * months; an index template gives every month the same strict mapping with Dutch analysis.
 */
@Component
public class DocumentIndex {

  /** The prefix of every monthly index of the standard tier. */
  public static final String PREFIX = "elastic-analysis-standard-";

  private static final String PATTERN = PREFIX + "*";
  private static final String TEMPLATE = "elastic-analysis-standard";
  private static final String TEXT = "text";
  private static final DateTimeFormatter MONTH =
      DateTimeFormatter.ofPattern("yyyy-MM").withZone(ZoneOffset.UTC);

  /** Below Elasticsearch's default limit of 1,000,000, so long texts never fail a search. */
  private static final int MAX_ANALYZED_OFFSET = 900_000;

  private final ElasticsearchClient client;
  private boolean mappingReady;

  /**
   * Creates the index.
   *
   * @param client the Elasticsearch client
   */
  public DocumentIndex(ElasticsearchClient client) {
    this.client = client;
  }

  /**
   * Indexes a document version into the index of its collection month. The entry's identifier is
   * the source and its identifier, so a later version in the same month replaces it.
   *
   * @param document the entry
   * @throws IOException if Elasticsearch cannot be reached or refuses the entry
   */
  public synchronized void add(IndexedDocument document) throws IOException {
    ensureMapping();
    String index = PREFIX + MONTH.format(Instant.parse(document.collectedAt()));
    client.index(request ->
        request
            .index(index)
            .id(document.source() + ":" + document.sourceId())
            .document(document)
            .refresh(Refresh.WaitFor));
  }

  /**
   * Sets the text of every indexed entry whose original has this hash, in every month.
   *
   * @param contentHash the original's SHA-256, in hex
   * @param text the text extracted from it
   * @throws IOException if Elasticsearch cannot be reached
   */
  public synchronized void addText(String contentHash, String text) throws IOException {
    ensureMapping();
    client.updateByQuery(request ->
        request
            .index(PATTERN)
            .query(query -> query.term(term -> term.field("contentHash").value(contentHash)))
            .script(script ->
                script
                    .source(source -> source.scriptString("ctx._source.text = params.text"))
                    .params(TEXT, JsonData.of(text)))
            .conflicts(Conflicts.Proceed)
            .refresh(true));
  }

  /**
   * Removes every indexed version of a document, in every month.
   *
   * @param source the source's name
   * @param sourceId the source's identifier for the document
   * @throws IOException if Elasticsearch cannot be reached
   */
  public synchronized void remove(String source, String sourceId) throws IOException {
    client.deleteByQuery(request ->
        request
            .index(PATTERN)
            .query(query ->
                query.bool(bool ->
                    bool.filter(filter -> filter.term(t -> t.field("source").value(source)))
                        .filter(filter -> filter.term(t -> t.field("sourceId").value(sourceId)))))
            .refresh(true));
  }

  /**
   * Searches titles, subjects, document types, document numbers and the extracted text.
   *
   * @param words the words to search for
   * @param size the most hits to return
   * @return the best hits, best first, each without its full text but with matching passages
   * @throws IOException if Elasticsearch cannot be reached
   */
  public List<SearchHit> search(String words, int size) throws IOException {
    SearchResponse<IndexedDocument> response =
        client.search(
            request ->
                request
                    .index(PATTERN)
                    .size(size)
                    .query(query ->
                        query.multiMatch(match ->
                            match
                                .query(words)
                                .fields("title^2", "subject", "kind", "reference", TEXT)))
                    .source(source -> source.filter(filter -> filter.excludes(TEXT)))
                    .highlight(highlight ->
                        highlight
                            .maxAnalyzedOffset(MAX_ANALYZED_OFFSET)
                            .fields(
                                NamedValue.of(
                                    TEXT,
                                    HighlightField.of(
                                        field -> field.fragmentSize(160).numberOfFragments(2))))),
            IndexedDocument.class);
    return response.hits().hits().stream().map(DocumentIndex::toSearchHit).toList();
  }

  private static SearchHit toSearchHit(Hit<IndexedDocument> hit) {
    return new SearchHit(
        Objects.requireNonNull(hit.source()), hit.highlight().getOrDefault(TEXT, List.of()));
  }

  /**
   * Creates or updates the index template, and adds fields that were introduced later to the
   * monthly indices that already exist. Both requests are idempotent; the second is sent only when
   * such indices exist.
   */
  private void ensureMapping() throws IOException {
    if (mappingReady) {
      return;
    }
    client
        .indices()
        .putIndexTemplate(request ->
            request
                .name(TEMPLATE)
                .indexPatterns(PATTERN)
                .template(template ->
                    template.mappings(mappings ->
                        mappings
                            .dynamic(DynamicMapping.Strict)
                            .properties("documentId", p -> p.keyword(k -> k))
                            .properties("source", p -> p.keyword(k -> k))
                            .properties("sourceId", p -> p.keyword(k -> k))
                            .properties("sourceUrl", p -> p.keyword(k -> k))
                            .properties("contentHash", p -> p.keyword(k -> k))
                            .properties("mediaType", p -> p.keyword(k -> k))
                            .properties("collectedAt", p -> p.date(d -> d))
                            .properties("title", DocumentIndex::dutchText)
                            .properties("subject", DocumentIndex::dutchText)
                            .properties("kind", p -> p.keyword(k -> k))
                            .properties("date", p -> p.date(d -> d.ignoreMalformed(true)))
                            .properties("reference", p -> p.keyword(k -> k))
                            .properties(TEXT, DocumentIndex::dutchText))));
    List<String> existing =
        client.indices().resolveIndex(request -> request.name(PATTERN)).indices().stream()
            .map(ResolveIndexItem::name)
            .toList();
    if (!existing.isEmpty()) {
      client
          .indices()
          .putMapping(
              request -> request.index(existing).properties(TEXT, DocumentIndex::dutchText));
    }
    mappingReady = true;
  }

  private static ObjectBuilder<Property> dutchText(Property.Builder property) {
    return property.text(text -> text.analyzer("dutch"));
  }
}
