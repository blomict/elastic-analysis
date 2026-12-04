package com.blomict.elasticanalysis.cases;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class InvestigationCaseTest {

  private static final OffsetDateTime OPENED =
      OffsetDateTime.of(2026, 12, 1, 9, 0, 0, 0, ZoneOffset.UTC);
  private static final OffsetDateTime ENDS = OPENED.plusDays(30);

  private static InvestigationCase investigation(
      @Nullable String closedBy, @Nullable OffsetDateTime closedAt) {
    return new InvestigationCase(
        UUID.randomUUID(),
        "OND-2026-001",
        "Luisterlijn",
        "Map who lobbies on the Luisterlijn budget cut.",
        List.of("analyst"),
        "coordinator",
        OPENED,
        ENDS,
        closedBy,
        closedAt);
  }

  @Test
  void aCaseIsOpenUntilItsEndUnlessClosedEarlier() {
    InvestigationCase open = investigation(null, null);
    assertTrue(open.isOpenAt(OPENED.plusDays(1).toInstant()));
    assertFalse(open.isOpenAt(ENDS.toInstant()), "the end itself is outside the case");
    assertFalse(open.isOpenAt(Instant.parse("2027-06-01T00:00:00Z")));

    InvestigationCase closed = investigation("coordinator", OPENED.plusDays(2));
    assertFalse(closed.isOpenAt(OPENED.plusDays(1).toInstant()));
  }

  @Test
  void onlyNamedMembersBelongToACase() {
    InvestigationCase open = investigation(null, null);
    assertTrue(open.hasMember("analyst"));
    assertFalse(open.hasMember("someone-else"));
    assertFalse(open.hasMember(null), "a person without a username belongs to no case");
  }
}
