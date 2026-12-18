package com.wci.umls.server.jpa.algo.report;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Calculates each authority's share of a week's approvals. */
final class WeeklyApprovalPercentages {

  /** One hundred percent in tenths of a percentage point. */
  private static final int TOTAL_TENTHS = 1000;

  private WeeklyApprovalPercentages() {
    // Utility class.
  }

  /**
   * Rounds shares to one decimal place using the largest remainders so the
   * displayed percentages add to 100.0% when the week has approvals.
   *
   * @param approvals counts of approval actions by authority
   * @return shares in tenths of a percentage point by authority
   */
  static Map<String, Integer> roundToTenths(Map<String, Integer> approvals) {
    final long total = approvals.values().stream().mapToLong(Integer::longValue)
        .sum();
    if (total == 0) {
      return Map.copyOf(approvals);
    }

    final Map<String, Integer> shares = new HashMap<>();
    int remaining = TOTAL_TENTHS;
    for (final Map.Entry<String, Integer> entry : approvals.entrySet()) {
      final long scaled = entry.getValue().longValue() * TOTAL_TENTHS;
      final int share = (int) (scaled / total);
      shares.put(entry.getKey(), share);
      remaining -= share;
    }
    if (remaining > 0) {
      final List<String> authorities = new ArrayList<>(approvals.keySet());
      authorities.sort(Comparator
          .comparingLong((String authority) ->
              (long) approvals.get(authority) * TOTAL_TENTHS % total)
          .reversed().thenComparing(Comparator.naturalOrder()));
      for (int i = 0; i < remaining; i++) {
        final String authority = authorities.get(i);
        shares.put(authority, shares.get(authority) + 1);
      }
    }
    return shares;
  }
}
