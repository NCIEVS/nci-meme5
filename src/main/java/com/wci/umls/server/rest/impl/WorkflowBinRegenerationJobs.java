/*
 * Copyright 2026 West Coast Informatics, LLC
 */
package com.wci.umls.server.rest.impl;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PreDestroy;

import org.apache.log4j.Logger;
import org.springframework.stereotype.Component;

/** Runs and tracks workflow bin regeneration requests within this server. */
@Component
public class WorkflowBinRegenerationJobs {

  private static final Logger LOGGER = Logger.getLogger(WorkflowBinRegenerationJobs.class);
  private static final int HISTORY_LIMIT = 100;

  private final Map<UUID, Job> jobs = new LinkedHashMap<>();
  private final ExecutorService worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(16), task -> new Thread(task, "workflow-bin-regeneration"));

  /** The current state of a regeneration request. */
  public enum State {
    QUEUED, RUNNING, SUCCEEDED, FAILED
  }

  /** Snapshot returned to the editor. */
  public record Status(UUID id, State state) {
  }

  @FunctionalInterface
  interface Regeneration {
    void run(Runnable markRunning) throws Exception;
  }

  private static final class Job {
    private final UUID id = UUID.randomUUID();
    private final Long projectId;
    private final String type;
    private volatile State state = State.QUEUED;

    private Job(Long projectId, String type) {
      this.projectId = projectId;
      this.type = type;
    }

    private Status status() {
      return new Status(id, state);
    }

    private boolean isFinished() {
      final State currentState = state;
      return currentState == State.SUCCEEDED || currentState == State.FAILED;
    }
  }

  synchronized Status start(Long projectId, String type, Regeneration regeneration) {
    for (Job job : jobs.values()) {
      if (job.projectId.equals(projectId) && job.type.equals(type) && !job.isFinished()) {
        return job.status();
      }
    }

    final Job job = new Job(projectId, type);
    worker.execute(() -> run(job, regeneration));
    if (jobs.size() >= HISTORY_LIMIT) {
      jobs.values().stream().filter(Job::isFinished).findFirst()
          .ifPresent(finished -> jobs.remove(finished.id));
    }
    jobs.put(job.id, job);
    LOGGER.info("Accepted workflow bin regeneration for project " + projectId
        + ", type " + type + ", job " + job.id);
    return job.status();
  }

  synchronized Status get(Long projectId, UUID id) {
    final Job job = jobs.get(id);
    return job != null && job.projectId.equals(projectId) ? job.status() : null;
  }

  private static void run(Job job, Regeneration regeneration) {
    State result = State.FAILED;
    try {
      regeneration.run(() -> job.state = State.RUNNING);
      result = State.SUCCEEDED;
    } catch (Exception e) {
      LOGGER.error("Workflow bin regeneration failed for project " + job.projectId
          + ", type " + job.type + ", job " + job.id, e);
    } finally {
      job.state = result;
    }
  }

  @PreDestroy
  void shutdown() {
    worker.shutdownNow();
  }
}
