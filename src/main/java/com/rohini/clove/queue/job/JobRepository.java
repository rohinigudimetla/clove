package com.rohini.clove.queue.job;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface JobRepository extends JpaRepository<Job, Long> {
    @Modifying
    @Transactional
    @Query(value = "UPDATE jobs SET progress = :progress WHERE id= :id AND status = 'PROCESSING'", nativeQuery = true)
    int updateProgress(Long id,int progress);

    @Modifying
    @Transactional
    @Query(value = "UPDATE jobs SET status = 'COMPLETED', result_key = :resultKey, duration_ms = :durationMs, last_error = NULL WHERE id = :id AND status <> 'COMPLETED'", nativeQuery = true)
    int complete(Long id, String resultKey, int durationMs);

    @Modifying
    @Transactional
    @Query(value = "UPDATE jobs SET status = 'CANCELLED' WHERE id = :id AND status = 'PENDING'", nativeQuery = true)
    int cancel(Long id);

    @Modifying
    @Transactional
    @Query(value = "UPDATE jobs SET status = 'FAILED', attempts_made = :attemptsMade, failed_at = now(), last_error = :lastError WHERE id = :id AND status = 'PROCESSING' AND worker_id = :workerId", nativeQuery = true)
    int markFailed(Long id, int attemptsMade, String lastError, String workerId);

    @Modifying
    @Transactional
    @Query(value = "UPDATE jobs SET status = 'PENDING', attempts_made = 0, run_at = now(), failed_at = NULL, last_error = NULL, progress = 0 WHERE id = :id AND status = 'FAILED'", nativeQuery = true)
    int resetForRetry(Long id);

    @Modifying
    @Transactional
    @Query(value = "UPDATE jobs SET status = 'PENDING', attempts_made = :attemptsMade, run_at = now() + interval '1 second' * :waitSeconds, failed_at = NULL, last_error = :lastError, progress = 0 WHERE id = :id AND status = 'PROCESSING' AND worker_id = :workerId", nativeQuery = true)
    int scheduleRetry(Long id, int attemptsMade, String lastError, long waitSeconds, String workerId);

    @Modifying
    @Transactional
    @Query(value = "UPDATE jobs SET last_progress_at = now() WHERE status = 'PROCESSING' AND worker_id LIKE :workerPattern", nativeQuery = true)
    int heartbeat(String workerPattern);

    @Modifying
    @Transactional
    @Query(value = "UPDATE jobs SET attempts_made = attempts_made + 1, status = CASE WHEN attempts_made + 1 < max_attempts THEN CAST('PENDING' AS job_status) ELSE CAST('FAILED' AS job_status) END, failed_at = CASE WHEN attempts_made + 1 < max_attempts THEN NULL ELSE now() END, last_error = 'stalled: no heartbeat', run_at = now(), progress = 0 WHERE status = 'PROCESSING' AND last_progress_at < now() - interval '1 second' * :thresholdSeconds", nativeQuery = true)
    int releaseStalled(int thresholdSeconds);

    @Transactional
    @Query(value = "UPDATE jobs SET status = 'PROCESSING', claimed_at = now(), last_progress_at = now(), worker_id = :workerId WHERE id = (SELECT id FROM jobs WHERE status = 'PENDING' AND run_at <= now() AND lane = :lane ORDER BY priority ASC, created_at ASC LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING *", nativeQuery = true)
    Job claimNext(String lane, String workerId);

    @Query(value = "SELECT * FROM jobs WHERE status = CAST(:status AS job_status) ORDER BY id DESC LIMIT :limit OFFSET :offset", nativeQuery = true)
    List<Job> findMany(String status, int limit, int offset);

    @Query(value = "SELECT CAST(status AS text) AS status, COUNT(*) AS total FROM jobs GROUP BY status", nativeQuery = true)
    List<StatusCount> countByStatus();
}