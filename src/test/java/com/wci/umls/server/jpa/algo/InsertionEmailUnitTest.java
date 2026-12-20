package com.wci.umls.server.jpa.algo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import java.util.Properties;

import org.junit.Test;

import com.wci.umls.server.helpers.LocalException;

/** Checks insertion notices without contacting a mail server or database. */
public class InsertionEmailUnitTest {

  @Test
  public void realInsertionEndsWithSignedCompletionAndNoEstimate() throws Exception {
    final InsertionEmail email = InsertionEmail.COMPLETE;
    assertEquals("Insertion of NCI_2026_10D: COMPLETE (MEME-EDIT)",
        email.subject("NCI_2026_10D", "meme-edit", "real"));
    assertEquals("Hi all,\n\nThe real insertion of NCI_2026_10D is complete on "
        + "meme-edit.\n\nAlex Smith",
        email.body("NCI_2026_10D", "MEME-EDIT", "real", null, "Alex Smith"));
  }

  @Test
  public void testInsertionIsIdentifiedAtBothEnds() throws Exception {
    final InsertionEmail start = InsertionEmail.IN_PROGRESS;
    final InsertionEmail end = InsertionEmail.COMPLETE;
    assertEquals("Test Insertion of SCT_2026: IN PROGRESS (MEME-TEST)",
        start.subject("SCT_2026", "meme-test", "test"));
    assertEquals("Test Insertion of SCT_2026: COMPLETE (MEME-TEST)",
        end.subject("SCT_2026", "meme-test", "test"));
    assertEquals("Hi all,\n\nThe test insertion of SCT_2026 is in progress on "
        + "meme-test. We expect that it will be complete by Friday.\n\nAlex",
        start.body("SCT_2026", "meme-test", "test", "by Friday", "Alex"));
    assertEquals("Hi all,\n\nThe test insertion of SCT_2026 is complete on "
        + "meme-test.\n\nAlex",
        end.body("SCT_2026", "meme-test", "test", "by Friday", "Alex"));
  }

  @Test
  public void startStillRequiresAnEstimate() {
    assertThrows(LocalException.class, () -> InsertionEmail.IN_PROGRESS
        .body("NCI_2026", "meme-edit", "real", "  ", "Alex"));
  }

  @Test
  public void bothNoticesRespectMailAndRecipientSettings() {
    final String recipients = "team@example.org";
    for (InsertionEmail email : InsertionEmail.values()) {
      final Properties config = new Properties();
      assertNotNull(email.skipReason(config, null));
      assertNotNull(email.skipReason(config, "  "));
      assertNull(email.skipReason(config, recipients));
      config.setProperty("mail.enabled", "false");
      assertNotNull(email.skipReason(config, recipients));
    }
  }
}
