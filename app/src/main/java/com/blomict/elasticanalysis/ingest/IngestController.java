package com.blomict.elasticanalysis.ingest;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Starts an ingest run for one source over HTTP. */
@RestController
public class IngestController {

  private static final int MAX_BATCHES = 50;

  private final IngestService service;
  private final Map<String, SourcePlugin> plugins;

  /**
   * Creates the controller.
   *
   * @param service runs the plug-ins
   * @param plugins every source plug-in in the application
   */
  public IngestController(IngestService service, List<SourcePlugin> plugins) {
    this.service = service;
    this.plugins =
        plugins.stream()
            .collect(Collectors.toUnmodifiableMap(SourcePlugin::name, Function.identity()));
  }

  /**
   * Collects from a source.
   *
   * @param source the source's name, such as {@code tweedekamer}
   * @param batches the most batches to fetch, between 1 and 50
   * @return what the run did
   * @throws IOException if the source, the database or the index fails
   * @throws InterruptedException if the thread is interrupted while waiting
   */
  @PostMapping("/api/ingest/{source}")
  public IngestReport ingest(
      @PathVariable("source") String source,
      @RequestParam(name = "batches", defaultValue = "1") int batches)
      throws IOException, InterruptedException {
    SourcePlugin plugin = plugins.get(source);
    if (plugin == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown source: " + source);
    }
    return service.run(plugin, Math.clamp(batches, 1, MAX_BATCHES));
  }
}
