package com.wci.umls.server.jpa.algo.report;

import static org.junit.Assert.assertEquals;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import com.wci.umls.server.jpa.algo.report.DailyEditingReport.ReportPeriod;

/** Verifies the editing report dates used by the nightly run. */
public class DailyEditingReportUnitTest {

  /** A Thursday report uses the Friday UTC cutoff for both tallies. */
  @Test
  public void reportsThursdayThenTheSevenDaysEndingThursday() {
    assertEquals(List.of(period("2026-12-17", "2026-12-18"),
        period("2026-12-11", "2026-12-18")),
        ReportPeriod.forRun(Instant.parse("2026-12-18T01:30:00Z"),
            ZoneOffset.UTC));
  }

  /** The weekly tally begins only once Thursday's UTC period closes. */
  @Test
  public void onlyReportsWednesdayBeforeThursdayPeriodCloses() {
    assertEquals(List.of(period("2026-12-16", "2026-12-17")),
        ReportPeriod.forRun(Instant.parse("2026-12-17T23:59:59Z"),
            ZoneOffset.UTC));
  }

  /** Consecutive weekly periods meet at Friday midnight. */
  @Test
  public void consecutiveWeeklyTalliesShareACutoffAcrossNewYear() {
    final List<ReportPeriod> first = ReportPeriod.forRun(
        Instant.parse("2027-01-01T01:30:00Z"), ZoneOffset.UTC);
    final List<ReportPeriod> next = ReportPeriod.forRun(
        Instant.parse("2027-01-08T01:30:00Z"), ZoneOffset.UTC);

    assertEquals(period("2026-12-25", "2027-01-01"), first.get(1));
    assertEquals(period("2027-01-01", "2027-01-08"), next.get(1));
    assertEquals(first.get(1).end(), next.get(1).start());
  }

  /** Weekly percentages use the total number of approval actions. */
  @Test
  public void weeklySharesMatchTheReportedApprovalCounts() {
    assertEquals(Map.of("E-CFC", 967, "E-GSC", 33),
        WeeklyApprovalPercentages.roundToTenths(Map.of("E-CFC", 619, "E-GSC", 21)));
  }

  /** The displayed shares total 100.0% even when rounding produces a remainder. */
  @Test
  public void weeklySharesDistributeRoundingRemainders() {
    assertEquals(Map.of("E-A", 334, "E-B", 333, "S-C", 333, "S-D", 0),
        WeeklyApprovalPercentages.roundToTenths(
            Map.of("E-A", 1, "E-B", 1, "S-C", 1, "S-D", 0)));
  }

  /** Authorities with no approvals have zero shares. */
  @Test
  public void weeklySharesAreZeroWhenThereAreNoApprovals() {
    assertEquals(Map.of("E-CFC", 0, "E-GSC", 0),
        WeeklyApprovalPercentages.roundToTenths(Map.of("E-CFC", 0, "E-GSC", 0)));
  }

  /**
   * Creates an expected period using ISO dates.
   * @param start inclusive date
   * @param end exclusive date
   * @return the expected report period
   */
  private static ReportPeriod period(String start, String end) {
    return new ReportPeriod(LocalDate.parse(start), LocalDate.parse(end));
  }
}
