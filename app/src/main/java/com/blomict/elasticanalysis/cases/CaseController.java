package com.blomict.elasticanalysis.cases;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Opens, lists and closes cases over HTTP; coordinators open and close, overseers read. */
@RestController
public class CaseController {

  private final CaseService service;

  /**
   * Creates the controller.
   *
   * @param service opens, lists and closes cases
   */
  public CaseController(CaseService service) {
    this.service = service;
  }

  /**
   * Opens a case.
   *
   * @param request the reference, title, purpose, members and duration
   * @param authentication who opens it
   * @return the open case
   */
  @PostMapping("/api/cases")
  @ResponseStatus(HttpStatus.CREATED)
  public InvestigationCase open(@RequestBody NewCase request, Authentication authentication) {
    return service.open(request, authentication.getName());
  }

  /**
   * Lists every case, newest first.
   *
   * @return the cases
   */
  @GetMapping("/api/cases")
  public List<InvestigationCase> all() {
    return service.all();
  }

  /**
   * Closes a case before its end.
   *
   * @param id the case's identifier
   * @param authentication who closes it
   * @return the closed case
   */
  @PostMapping("/api/cases/{id}/close")
  public InvestigationCase close(@PathVariable("id") UUID id, Authentication authentication) {
    return service
        .close(id, authentication.getName())
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no such case"));
  }

  /** Answers an incomplete or out-of-bounds request with 400 and what is wrong. */
  @ExceptionHandler(InvalidCaseException.class)
  ProblemDetail invalid(InvalidCaseException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.reason());
  }

  /** Answers a conflicting request with 409 and what conflicts. */
  @ExceptionHandler(CaseConflictException.class)
  ProblemDetail conflict(CaseConflictException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.reason());
  }
}
