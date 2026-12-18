/*
 * Copyright 2026 West Coast Informatics, LLC
 */
package com.wci.umls.server.rest.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.After;
import org.junit.Test;

import com.wci.umls.server.rest.impl.WorkflowBinRegenerationJobs.State;
import com.wci.umls.server.rest.impl.WorkflowBinRegenerationJobs.Status;

/** Tests the lifecycle of background workflow bin regeneration. */
public class WorkflowBinRegenerationJobsUnitTest {

  private final WorkflowBinRegenerationJobs jobs = new WorkflowBinRegenerationJobs();

  @After
  public void stopWorker() {
    jobs.shutdown();
  }

  @Test
  public void reusesQueuedAndRunningJobsAndKeepsTheirResults() throws Exception {
    final CountDownLatch running = new CountDownLatch(1);
    final CountDownLatch finish = new CountDownLatch(1);
    final AtomicBoolean duplicateRan = new AtomicBoolean();
    final Status first = jobs.start(1L, "QUALITY_ASSURANCE", markRunning -> {
      markRunning.run();
      running.countDown();
      assertTrue(finish.await(5, TimeUnit.SECONDS));
    });

    try {
      assertTrue(running.await(5, TimeUnit.SECONDS));
      assertEquals(State.RUNNING, jobs.get(1L, first.id()).state());
      assertNull(jobs.get(2L, first.id()));
      assertEquals(first.id(), jobs.start(1L, "QUALITY_ASSURANCE",
          markRunning -> duplicateRan.set(true)).id());

      final Status second = jobs.start(1L, "MUTUALLY_EXCLUSIVE", Runnable::run);
      assertEquals(State.QUEUED, second.state());
      assertEquals(second.id(), jobs.start(1L, "MUTUALLY_EXCLUSIVE",
          markRunning -> duplicateRan.set(true)).id());

      finish.countDown();
      awaitState(first.id(), State.SUCCEEDED);
      awaitState(second.id(), State.SUCCEEDED);
      assertFalse(duplicateRan.get());

      final Status rerun = jobs.start(1L, "QUALITY_ASSURANCE", Runnable::run);
      assertNotEquals(first.id(), rerun.id());
      awaitState(rerun.id(), State.SUCCEEDED);
      assertEquals(State.SUCCEEDED, jobs.get(1L, first.id()).state());
    } finally {
      finish.countDown();
    }
  }

  @Test
  public void recordsFailureAndAllowsRetry() throws Exception {
    final Status failed = jobs.start(1L, "QUALITY_ASSURANCE", markRunning -> {
      markRunning.run();
      throw new IllegalStateException("Test regeneration failed");
    });
    awaitState(failed.id(), State.FAILED);

    final Status retry = jobs.start(1L, "QUALITY_ASSURANCE", Runnable::run);
    assertNotEquals(failed.id(), retry.id());
    awaitState(retry.id(), State.SUCCEEDED);
  }

  private void awaitState(UUID id, State expected) throws InterruptedException {
    final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (jobs.get(1L, id).state() != expected && System.nanoTime() < deadline) {
      TimeUnit.MILLISECONDS.sleep(10);
    }
    assertEquals(expected, jobs.get(1L, id).state());
  }
}
