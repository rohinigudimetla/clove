package com.rohini.clove.queue.job;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class JobRepositoryTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    private JobRepository jobRepository;
    private JdbcTemplate jdbcTemplate;

    @Autowired
    JobRepositoryTest(JobRepository repository, JdbcTemplate template) {
        jobRepository = repository;
        jdbcTemplate = template;
    }

    @Test
    void eachJobGoesToExactlyOneThread() throws Exception {
        jdbcTemplate.update("INSERT INTO jobs (job_type, lane, payload) SELECT 'export', 'heavy', '{}' FROM generate_series(1, 200)");

        Queue<Long> claimed = new ConcurrentLinkedQueue<>();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Future<?>> tasks = new ArrayList<>();

        long start = System.nanoTime();
        for (int t = 1; t <= 4; t++) {
            String workerId = "test-" + t;
            tasks.add(pool.submit(() -> {
                Job job = jobRepository.claimNext("heavy", workerId);
                while (job != null) {
                    claimed.add(job.getId());
                    job = jobRepository.claimNext("heavy", workerId);
                }
            }));
        }
        pool.shutdown();
        pool.awaitTermination(60, TimeUnit.SECONDS);
        long end = System.nanoTime();

        for (Future<?> task : tasks) {
            task.get();
        }

        double seconds = (end - start) / 1000000000.0;
        System.out.println("jobs per second: " + (200 / seconds));

        assertThat(claimed).hasSize(200);
        assertThat(claimed).doesNotHaveDuplicates();
    }
}
