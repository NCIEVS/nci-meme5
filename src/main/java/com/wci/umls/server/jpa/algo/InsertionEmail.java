package com.wci.umls.server.jpa.algo;

import java.util.Locale;
import java.util.Properties;

import org.apache.commons.lang3.StringUtils;

import com.wci.umls.server.helpers.LocalException;

/** Status emails sent at the start and end of an insertion. */
public enum InsertionEmail {
  IN_PROGRESS("pre-insertion", "in progress"),
  COMPLETE("post-insertion", "complete");

  final String label;
  private final String status;

  InsertionEmail(String label, String status) {
    this.label = label;
    this.status = status;
  }

  /** Returns a log message when delivery is disabled, or null to send. */
  String skipReason(Properties config, String recipients) {
    if (StringUtils.isBlank(recipients)) {
      return " No insertion notification recipients configured; skipping "
          + label + " email.";
    }
    if ("false".equals(config.getProperty("mail.enabled"))) {
      return " Mail disabled; skipping " + label + " email.";
    }
    return null;
  }

  String subject(String name, String environment, String type) {
    final String prefix = "test".equals(type) ? "Test Insertion" : "Insertion";
    return prefix + " of " + name + ": " + status.toUpperCase(Locale.ROOT)
        + " (" + environment.toUpperCase(Locale.ROOT) + ")";
  }

  String body(String name, String environment, String type,
    String estimatedCompletion, String signature) throws LocalException {
    final String message = "Hi all,\n\nThe " + type + " insertion of " + name
        + " is " + status + " on " + environment.toLowerCase(Locale.ROOT) + ".";
    final String estimate = this == IN_PROGRESS
        ? " We expect that it will be complete " + asSentence(estimatedCompletion)
        : "";
    return message + estimate + "\n\n" + signature;
  }

  private static String asSentence(String estimate) throws LocalException {
    if (StringUtils.isBlank(estimate)) {
      throw new LocalException(
          "Required property estimatedCompletion missing for pre-insertion email.");
    }
    final String trimmed = estimate.trim();
    if (trimmed.endsWith(".") || trimmed.endsWith("!")
        || trimmed.endsWith("?")) {
      return trimmed;
    }
    return trimmed + ".";
  }
}
