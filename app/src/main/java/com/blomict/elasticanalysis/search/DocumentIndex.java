package com.blomict.elasticanalysis.search;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Refresh;
import co.elastic.clients.elasticsearch._types.mapping.DynamicMapping;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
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
  private static final DateTimeFormatter MONTH =
      DateTimeFormatter.ofPattern("yyyy-MM").withZone(ZoneOffset.UTC);

  private final ElasticsearchClient client;
  private boolean templateReady;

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
    ensureTemplate();
    String index = PREFIX + MONTH.format(Instant.parse(document.collectedAt()));
    client.index(request ->
        request
            .index(index)
            .id(document.source() + ":" + document.sourceId())
            .document(document)
            .refresh(Refresh.WaitFor));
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
   * Searches titles, subjects, document types and document numbers.
   *
   * @param text the words to search for
   * @param size the most hits to return
   * @return the best hits, best first
   * @throws IOException if Elasticsearch cannot be reached
   */
  public List<IndexedDocument> search(String text, int size) throws IOException {
    SearchResponse<IndexedDocument> response =
        client.search(
            request ->
                request
                    .index(PATTERN)
                    .size(size)
                    .query(query ->
                        query.multiMatch(match ->
                            match.query(text).fields("title^2", "subject", "kind", "reference"))),
            IndexedDocument.class);
    return response.hits().hits().stream().map(Hit::source).filter(Objects::nonNull).toList();
  }

  private void ensureTemplate() throws IOException {
    if (templateReady) {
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
                            .properties("title", p -> p.text(t -> t.analyzer("dutch")))
                            .properties("subject", p -> p.text(t -> t.analyzer("dutch")))
                            .properties("kind", p -> p.keyword(k -> k))
                            .properties("date", p -> p.date(d -> d.ignoreMalformed(true)))
                            .properties("reference", p -> p.keyword(k -> k)))));
    templateReady = true;
  }
}
