package com.blomict.elasticanalysis.cases;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A case: a named investigation with a stated purpose, the analysts who work on it, and a fixed
 * end.
 *
 * @param id the case's identifier
 * @param reference the case's reference, such as {@code OND-2026-001}; unique
 * @param title a short title
 * @param purpose why the case exists and what searching in it is for
 * @param members the usernames of the analysts who may search in it
 * @param openedBy who opened it
 * @param openedAt when it was opened
 * @param closesAt when it ends by itself
 * @param closedBy who closed it, if it was closed early
 * @param closedAt when it was closed, if it was closed early
 */
public record InvestigationCase(
    UUID id,
    String reference,
    String title,
    String purpose,
    List<String> members,
    String openedBy,
    OffsetDateTime openedAt,
    OffsetDateTime closesAt,
    @Nullable String closedBy,
    @Nullable OffsetDateTime closedAt) {

  /** Copies the list, so the case cannot change afterwards. */
  public InvestigationCase {
    members = List.copyOf(members);
  }

  /**
   * Returns whether searching is allowed in the case at a moment: it was not closed and has not
   * ended.
   *
   * @param moment the moment
   * @return whether the case is open then
   */
  public boolean isOpenAt(Instant moment) {
    return closedAt == null && moment.isBefore(closesAt.toInstant());
  }

  /**
   * Returns whether someone is a member of the case.
   *
   * @param username their username; a person without one is no member
   * @return whether they may search in the case
   */
  public boolean hasMember(@Nullable String username) {
    return username != null && members.contains(username);
  }
}
