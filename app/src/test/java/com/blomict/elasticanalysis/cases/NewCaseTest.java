package com.blomict.elasticanalysis.cases;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class NewCaseTest {

  private static final String PURPOSE = "Map who lobbies on the Luisterlijn budget cut.";

  private static NewCase request(
      @Nullable String reference,
      @Nullable String purpose,
      @Nullable List<@Nullable String> members,
      @Nullable Integer days) {
    return new NewCase(reference, "Luisterlijn", purpose, members, days);
  }

  private static void assertInvalid(NewCase request, String reasonStart) {
    InvalidCaseException e = assertThrows(InvalidCaseException.class, request::validated);
    assertEquals(reasonStart, e.reason().substring(0, reasonStart.length()), e::reason);
  }

  @Test
  void aCompleteRequestIsTrimmedAndRepeatedMembersCountOnce() {
    NewCase.Draft draft =
        request(" OND-2026-001 ", PURPOSE, List.of("analyst", " analyst", "second"), 90)
            .validated();

    assertEquals(
        new NewCase.Draft("OND-2026-001", "Luisterlijn", PURPOSE, List.of("analyst", "second"), 90),
        draft);
  }

  @Test
  void everyTextMustBeGivenAndBounded() {
    assertInvalid(request(null, PURPOSE, List.of("analyst"), 90), "reference must be given");
    assertInvalid(request("  ", PURPOSE, List.of("analyst"), 90), "reference must be given");
    assertInvalid(
        request("x".repeat(2001), PURPOSE, List.of("analyst"), 90), "reference must be given");
    assertInvalid(
        new NewCase("OND-1", null, PURPOSE, List.of("analyst"), 90), "title must be given");
    assertInvalid(request("OND-1", null, List.of("analyst"), 90), "purpose must be given");
  }

  @Test
  void aPurposeMustSaySomething() {
    assertInvalid(request("OND-1", "Because.", List.of("analyst"), 90), "purpose must be at least");
  }

  @Test
  void aCaseHasOneToFiftyNamedMembers() {
    assertInvalid(request("OND-1", PURPOSE, null, 90), "members must name 1 to 50");
    assertInvalid(request("OND-1", PURPOSE, List.of(), 90), "members must name 1 to 50");
    assertInvalid(
        request("OND-1", PURPOSE, Collections.nCopies(51, "analyst"), 90),
        "members must name 1 to 50");
    List<@Nullable String> withBlank = new ArrayList<>(List.of("analyst"));
    withBlank.add(null);
    assertInvalid(request("OND-1", PURPOSE, withBlank, 90), "each member must be given");
  }

  @Test
  void aCaseLastsOneDayToOneYear() {
    assertInvalid(request("OND-1", PURPOSE, List.of("analyst"), null), "durationDays must be 1");
    assertInvalid(request("OND-1", PURPOSE, List.of("analyst"), 0), "durationDays must be 1");
    assertInvalid(request("OND-1", PURPOSE, List.of("analyst"), 366), "durationDays must be 1");
    assertEquals(
        365, request("OND-1", PURPOSE, List.of("analyst"), 365).validated().durationDays());
  }
}
