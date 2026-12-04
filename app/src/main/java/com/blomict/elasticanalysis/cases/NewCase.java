package com.blomict.elasticanalysis.cases;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A request to open a case, as it arrives; any field may be missing until {@link #validated()}.
 *
 * @param reference the case's reference, such as {@code OND-2026-001}
 * @param title a short title
 * @param purpose why the case exists and what searching in it is for
 * @param members the usernames of the analysts who may search in it
 * @param durationDays how many days the case stays open, at most 365
 */
public record NewCase(
    @Nullable String reference,
    @Nullable String title,
    @Nullable String purpose,
    @Nullable List<@Nullable String> members,
    @Nullable Integer durationDays) {

  /** The longest a case may stay open: a year, after which it must be opened again on review. */
  public static final int MAX_DURATION_DAYS = 365;

  /** The most analysts in one case. */
  public static final int MAX_MEMBERS = 50;

  /** The shortest purpose accepted; a purpose must say something. */
  public static final int MIN_PURPOSE_LENGTH = 20;

  private static final int MAX_TEXT_LENGTH = 2000;

  /**
   * Checks the request and returns it with every field present.
   *
   * @return the checked request
   * @throws InvalidCaseException if a field is missing, blank or out of bounds
   */
  public Draft validated() {
    String checkedReference = text("reference", reference);
    String checkedTitle = text("title", title);
    String checkedPurpose = text("purpose", purpose);
    if (checkedPurpose.length() < MIN_PURPOSE_LENGTH) {
      throw new InvalidCaseException(
          "purpose must be at least " + MIN_PURPOSE_LENGTH + " characters");
    }
    List<@Nullable String> names = members;
    if (names == null || names.isEmpty() || names.size() > MAX_MEMBERS) {
      throw new InvalidCaseException("members must name 1 to " + MAX_MEMBERS + " analysts");
    }
    List<String> checkedMembers =
        names.stream().map(member -> text("each member", member)).distinct().toList();
    Integer days = durationDays;
    if (days == null || days < 1 || days > MAX_DURATION_DAYS) {
      throw new InvalidCaseException("durationDays must be 1 to " + MAX_DURATION_DAYS);
    }
    return new Draft(checkedReference, checkedTitle, checkedPurpose, checkedMembers, days);
  }

  private static String text(String field, @Nullable String value) {
    if (value == null || value.isBlank() || value.strip().length() > MAX_TEXT_LENGTH) {
      throw new InvalidCaseException(
          field + " must be given, with at most " + MAX_TEXT_LENGTH + " characters");
    }
    return value.strip();
  }

  /**
   * A checked request to open a case.
   *
   * @param reference the case's reference
   * @param title a short title
   * @param purpose why the case exists
   * @param members the usernames of the member analysts, without repeats
   * @param durationDays how many days the case stays open
   */
  public record Draft(
      String reference, String title, String purpose, List<String> members, int durationDays) {}
}
