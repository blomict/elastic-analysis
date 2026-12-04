package com.blomict.elasticanalysis.cases;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/** Opens, lists and closes cases. */
@Service
public class CaseService {

  private final CaseStore store;

  /**
   * Creates the service.
   *
   * @param store where cases are kept
   */
  public CaseService(CaseStore store) {
    this.store = store;
  }

  /**
   * Opens a case.
   *
   * @param request the request
   * @param openedBy who opens it
   * @return the open case
   * @throws InvalidCaseException if the request is incomplete or out of bounds
   * @throws CaseConflictException if the reference is in use
   */
  public InvestigationCase open(NewCase request, String openedBy) {
    NewCase.Draft draft = request.validated();
    UUID id = UUID.randomUUID();
    try {
      store.insert(id, draft, openedBy, Instant.now());
    } catch (DuplicateKeyException e) {
      throw new CaseConflictException("reference " + draft.reference() + " is in use");
    }
    return store.find(id).orElseThrow();
  }

  /**
   * Finds a case.
   *
   * @param id the case's identifier
   * @return the case, or empty if there is none with this identifier
   */
  public Optional<InvestigationCase> find(UUID id) {
    return store.find(id);
  }

  /**
   * Lists every case, newest first.
   *
   * @return the cases
   */
  public List<InvestigationCase> all() {
    return store.all();
  }

  /**
   * Closes a case before its end.
   *
   * @param id the case's identifier
   * @param closedBy who closes it
   * @return the closed case, or empty if there is none with this identifier
   * @throws CaseConflictException if the case is already closed
   */
  public Optional<InvestigationCase> close(UUID id, String closedBy) {
    Optional<InvestigationCase> found = store.find(id);
    if (found.isEmpty()) {
      return found;
    }
    if (!store.close(id, closedBy, Instant.now())) {
      throw new CaseConflictException("case " + found.get().reference() + " is already closed");
    }
    return store.find(id);
  }
}
