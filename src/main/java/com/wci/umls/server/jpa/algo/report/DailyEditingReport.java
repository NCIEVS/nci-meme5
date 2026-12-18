/*
 *    Copyright 2015 West Coast Informatics, LLC
 */
package com.wci.umls.server.jpa.algo.report;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.Query;

import com.wci.umls.server.model.algo.AlgorithmParameter;
import com.wci.umls.server.model.algo.ValidationResult;
import com.wci.umls.server.helpers.ConfigUtility;
import com.wci.umls.server.helpers.PropertyUtility;
import com.wci.umls.server.jpa.model.ValidationResultJpa;
import com.wci.umls.server.jpa.algo.AbstractReportAlgorithm;
import com.wci.umls.server.model.actions.MolecularAction;

/**
 * Implementation of an algorithm to perform a recomputation of Metathesaurus
 * concept status based on component status and validation.
 */
public class DailyEditingReport extends AbstractReportAlgorithm {

  /** The concept ids. */
  public Set<Long> conceptIds = null;

  /**
   * Instantiates an empty {@link DailyEditingReport}.
   * @throws Exception if anything goes wrong
   */
  public DailyEditingReport() throws Exception {
    super();
    setActivityId(UUID.randomUUID().toString());
    setWorkId("MIDVALIDATION");
    setLastModifiedBy("admin");
  }

  /* see superclass */
  @Override
  public ValidationResult checkPreconditions() throws Exception {

    if (getProject() == null) {
      throw new Exception("Daily editing report requires a project to be set");
    }
    // n/a - NO preconditions
    return new ValidationResultJpa();
  }

  /**
   * Compute.
   *
   * @throws Exception the exception
   */
  /* see superclass */
  @Override
  public void compute() throws Exception {
    final Instant runTime = Instant.now();
    final ZoneId reportZone =
        ConfigUtility.DATE_YYYYMMDD.getTimeZone().toZoneId();
    for (final ReportPeriod period : ReportPeriod.forRun(runTime, reportZone)) {
      generateReport(period, reportZone, Date.from(runTime));
    }
  }

  /**
   * A half-open editing report window in the daily report's calendar.
   * @param start inclusive report date
   * @param end exclusive report date
   */
  record ReportPeriod(LocalDate start, LocalDate end) {

    /**
     * Adds a weekly period when the daily report covers Thursday.
     * @param runTime report run time
     * @param reportZone timezone used to determine the report date
     * @return the report periods in execution order
     */
    static List<ReportPeriod> forRun(Instant runTime, ZoneId reportZone) {
      final LocalDate end = LocalDate.ofInstant(runTime, reportZone);
      final LocalDate reportDate = end.minusDays(1);
      final ReportPeriod daily = new ReportPeriod(reportDate, end);
      if (reportDate.getDayOfWeek() == DayOfWeek.THURSDAY) {
        return List.of(daily, new ReportPeriod(end.minusWeeks(1), end));
      }
      return List.of(daily);
    }

    /**
     * Indicates whether the period spans a week.
     * @return true for the weekly period
     */
    boolean isWeekly() {
      return start.plusDays(1).isBefore(end);
    }
  }

  /**
   * Builds and sends the editing tally for the specified reporting period.
   * @param period the reporting period
   * @param reportZone timezone used by the reporting period
   * @param generatedAt the report run time
   * @throws Exception if the report cannot be generated
   */
  private void generateReport(ReportPeriod period, ZoneId reportZone,
    Date generatedAt) throws Exception {
    final boolean weekly = period.isWeekly();
    final String reportName =
        weekly ? "Weekly Editing Report" : "Daily Editing Report";
    final String periodLabel = weekly ? "this week" : "this day";
    final Date startDate =
        Date.from(period.start().atStartOfDay(reportZone).toInstant());
    final Date endDate =
        Date.from(period.end().atStartOfDay(reportZone).toInstant());
    final LocalDate lastDay = period.end().minusDays(1);

    logInfo("Generating " + reportName.toLowerCase(Locale.ROOT));
    logInfo("  email = " + getEmail());
    try {
      final StringBuilder report = new StringBuilder();

      Query query =
          getEntityManager().createQuery("select m from MolecularActionJpa m "
              + "where lastModified >= :startDate and lastModified < :endDate");
      query.setParameter("startDate", startDate);
      query.setParameter("endDate", endDate);
      @SuppressWarnings("unchecked")
      final List<MolecularAction> actions = query.getResultList();
      // int[] - total, approvals, rels, stys, splits, merges
      final Map<String, int[]> actionStats = new HashMap<>();
      final Map<String, Set<Long>> conceptStats = new HashMap<>();
      final Set<Long> approvedConcepts = new HashSet<>();
      int approvalCt = 0;
      int actionCt = 0;
      for (final MolecularAction action : actions) {
        final String editor = action.getLastModifiedBy();
        // Skip non editor actions and undone actions
        if ((!editor.startsWith("E-") && !editor.startsWith("S-"))
            || action.isUndoneFlag()) {
          continue;
        }
        actionCt++;
        if (!actionStats.containsKey(editor)) {
          int[] stats = new int[] {
              0, 0, 0, 0, 0, 0, 0
          };
          actionStats.put(editor, stats);
          conceptStats.put(editor, new HashSet<>());
        }
        // concept stats
        conceptStats.get(editor).add(action.getComponentId());

        // Total stats[0]
        actionStats.get(editor)[0]++;

        // Approval stats[1]
        if (action.getName().equals("APPROVE")) {
          actionStats.get(editor)[1]++;
          approvalCt++;
          approvedConcepts.add(action.getComponentId());
        }

        // Rels stats[2]
        if (action.getName().equals("ADD_RELATIONSHIP")) {
          actionStats.get(editor)[2]++;
        }

        // STY stats[3]
        if (action.getName().equals("ADD_SEMANTIC_TYPE")) {
          actionStats.get(editor)[3]++;
        }

        // SPLIT stats[4]
        if (action.getName().equals("SPLIT")) {
          actionStats.get(editor)[4]++;
        }

        // MERGE stats[5]
        if (action.getName().equals("MERGE")) {
          actionStats.get(editor)[5]++;
        }

      }

      // EMS v3 Daily Editing Report for Dec 01, 2016
      // Database: memestg
      // Time now: Fri Dec 2 06:02:22 EST 2016
      //
      // Concepts Approved this day: 105
      // Distinct: 105
      // Number of actions this day: 193
      //
      // Shown below are editing statistics for each authority. The E-{initials}
      // authority shows approvals done in the interface while the S-{initials}
      // authority counts batch or stamping approvals. The percentages show
      // the proportion of each, by editor.
      //
      // Authority Actions Concepts Approved Rels Inserted STYs Inserted Splits
      // Merges
      // --------- ------- ----------------- ------------- ------------- ------
      // ------
      // E-LAR 100 38 (100.0%) 19 1 1 15
      //
      // E-LLW 93 67 (100.0%) 4 4 2 0
      //
      // --------------------------------------------
      // For more detail, follow this link to the EMS
      report.append("<html><body><pre>").append("\n");
      report.append("EMS v3 " + reportName + " for ");
      if (weekly) {
        report.append(period.start()).append(" through ").append(lastDay)
            .append(" (" + reportZone + ")");
      } else {
        report.append(startDate);
      }
      report.append("\n");
      report.append("Database : " + PropertyUtility.getProperties()
          .getProperty("jakarta.persistence.jdbc.url").replaceAll("\\?.*", ""))
          .append("\n");
      report.append("Time now: " + generatedAt).append("\n");
      report.append("\n");
      report.append("Concepts Approved " + periodLabel + ": "
          + approvalCt).append("\n");
      report.append("                  Distinct: " + approvedConcepts.size())
          .append("\n");
      report.append("Number of actions " + periodLabel + ": " + actionCt)
          .append("\n\n");
      report.append(
          "Shown below are editing statistics for each authority.  The E-{initials}\n");
      report.append(
          "authority shows approvals done in the interface while the S-{initials}\n");
      report.append(
          "authority counts batch or stamping approvals.  The percentages show\n");
      report.append(weekly
          ? "each authority's share of all approval actions this week.\n"
          : "the proportion of each, by editor.\n");
      report.append("\n");
      report.append(
          "Authority  Actions  Concepts Approved  Rels Inserted  STYs Inserted  Splits  Merges\n");
      report.append(
          "---------  -------  -----------------  -------------  -------------  ------  ------\n");
      final Map<String, Integer> weeklyApprovalTenths = weekly
          ? WeeklyApprovalPercentages.roundToTenths(actionStats.entrySet()
              .stream().collect(Collectors.toMap(Map.Entry::getKey,
                  entry -> entry.getValue()[1])))
          : Map.of();
      for (final Map.Entry<String, int[]> entry : actionStats.entrySet()) {
        final String editor = entry.getKey();
        final int[] stats = entry.getValue();
        final String approvals;
        if (weekly) {
          final String share = String.format(Locale.ROOT, "(%.1f%%)",
              weeklyApprovalTenths.get(editor) / 10.0);
          approvals = String.format("%8d %8s", stats[1], share);
        } else {
          final int rate = (int) (stats[1] * 100.0
              / conceptStats.get(editor).size());
          approvals = String.format("%10d %6s", stats[1], "(" + rate + "%)");
        }
        report.append(String.format("%9s  %7d  %s  %13d  %12d  %7d  %6d\n",
            editor, stats[0], approvals, stats[2], stats[3], stats[4], stats[5]));
      }

      report.append("--------------------------------------------\n");
      report.append(
          "For more detail, see the execution of this report in the 'Process' tab\n");
      final String url = config.getProperty("base.url") + "/#/process";
      report.append("  <a href=\"" + url + "\">" + url + "</a>\n");
      report.append("<html><body><pre>").append("\n");

      // Send email if configured.
      if (!ConfigUtility.isEmpty(getEmail())) {
        String from = null;
        if (config.containsKey("mail.smtp.from")) {
          from = config.getProperty("mail.smtp.from");
        } else {
          from = config.getProperty("mail.smtp.user");
        }
        try {
          final String subject = "MEME " + reportName + " - "
              + (weekly ? "Week Ending " : "")
              + DateTimeFormatter.BASIC_ISO_DATE.format(lastDay);
          ConfigUtility.sendEmail(subject, from, getEmail(), report.toString(),
              config);
        } catch (Exception e) {
          e.printStackTrace();
          // do nothing - this just means email couldn't be sent
        }
      }
      logInfo("  report = \n\n" + report);
      logInfo("Finished " + reportName.toLowerCase(Locale.ROOT));
    } catch (Exception e) {
      logError("Unexpected problem - " + e.getMessage());
      throw e;
    }
  }

  /* see superclass */
  @Override
  public void reset() throws Exception {
    // n/a - No reset
  }

  /* see superclass */
  @Override
  public List<AlgorithmParameter> getParameters() throws Exception {
    return super.getParameters();
  }

  /* see superclass */
  @Override
  public String getDescription() {
    return "Daily Editing Report";
  }

  /**
   * Sets the concept ids.
   *
   * @param conceptIds the concept ids
   */
  public void setConceptIds(Set<Long> conceptIds) {
    this.conceptIds = conceptIds;
  }
}
