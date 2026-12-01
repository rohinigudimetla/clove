# Clove: System Design

## Introduction

### Objective

Many applications perform work that takes a long time to finish. Examples: preparing month-end account statements, sending notices to every customer, and applying a rate change across thousands of accounts. An application that runs a long task as soon as it receives a request causes every person and program to wait for its reply.

The objective of Clove is to run long tasks in the background, so the rest of the application keeps responding. Clove records each task in a database and completes it separately from whatever asked for it. If the server stops partway through a task, Clove runs that task again.

### What is Clove?

Clove is a self-hosted background job processing server. In this document, a job is one piece of work, such as one export. A self-hosted server runs on machines that its owner controls. A background job runs separately from the person or application that asked for it.

Clove handles every job in the same way, whatever work the job performs. The code for each kind of work is written separately and added to Clove.

Clove is a single application built with Java and Spring Boot. It stores every job in a PostgreSQL database. Workers inside the application take jobs from the database and run them.

The rest of this document describes the complete system and its components, the lifecycle of a job, the design decisions and their trade-offs, the low-level design of the main classes, and the measured performance of the system.

## The Complete System of Clove

```mermaid
flowchart LR
    staff[Cafe staff] -->|Request an export| page[Web page<br/>React]
    page <-->|Requests with API key| clove[Clove<br/>API and workers]
    clove <--> db[(PostgreSQL<br/>Jobs and orders)]
    clove --> s3[(Amazon S3<br/>Export files)]
    s3 -->|File, through a download link| page
```

*Figure 1. The complete system of Clove.*

Figure 1 shows the complete system. The cafe's staff use a web page in their browser. The page sends each request to Clove's API, and every request carries an API key. When the staff ask for an export, Clove saves the request in a PostgreSQL database as a new job. Clove then takes the job from the database, reads the orders it needs, and runs the job. Clove writes each change in the job's status back to the database, and the page shows that status to the staff. When the export is finished, Clove puts the file in Amazon S3. To download the file, the page asks Clove for a download link, and the browser fetches the file from Amazon S3 with that link.

## Components of Clove

### Built-in Simulation: The Cozy Acorn Cafe

To demonstrate how Clove works end to end, it comes with a built-in example modeled after a small fictional cafe called the Cozy Acorn Cafe. The cafe stores its past orders in a database table containing 400,000 records. Each order includes an order number, timestamp, item (such as a latte, cappuccino, chai, croissant, or scone), quantity, and price.

The simulation gives Clove one type of job to run: The cafe's "staff" can request an export of these orders, specifying how many records to include. Each export runs as a single job. To execute the job, Clove loads the orders from the database and writes each one as a line in a CSV file. While the job runs, Clove tracks its progress as a percentage and uploads the finished file to Amazon S3.

### Jobs

A job is a single unit of work that Clove executes, such as one export. Clove stores each job as a row in the `jobs` database table, capturing everything needed to run the task, including execution history while the job ran. When a job is created, its row stores the work type (such as an export), request details (such as how many orders to include), assigned lane (covered in a later section), and priority.

During execution, Clove periodically updates the row with the job's status, percentage progress, assigned worker name, and attempt count. Upon completion, the row records the total runtime and the output file's storage location. If the job fails, the row logs the error that caused it to stop.

### Workers

A worker is a thread inside Clove that takes jobs from the jobs table and runs them. A thread is one path of execution within a program, and many threads can run at the same time inside a single application. When Clove starts, it creates a fixed number of workers and gives each one a unique name. The name combines the lane, the worker's number, and a short identifier that Clove generates at startup (for example, heavy-1-3acac32e).

Two seconds after each check finishes, a worker looks in its lane for a job that is ready to run. It selects the `PENDING` job with the highest priority, or the oldest job when priorities are equal, and marks that job as `PROCESSING` under its own name. Clove performs the selection and marking as one database operation that locks the chosen row, so two workers never take the same job (ADR-0004).

The worker then finds the handler for the job's type (covered in a later section) and runs it. When the handler finishes, the worker marks the job as `COMPLETED` and records how long it took and where its file is stored. If the handler stops with an error, the worker marks the job as `FAILED` and records the error that stopped it.

### Handlers

A handler is the code that performs one type of job. Each handler states the job type it performs (for example, export) and contains the steps for that work. The cafe export described in the simulation section is one example.

When Clove starts, it collects every handler and stores each one under its job type in the handler registry. When a worker takes a job, it looks up that job's type in the registry and runs the matching handler. To add a new type of job, a developer writes one new handler, and the rest of Clove stays the same.

The worker passes the handler a job context, which contains only what the handler needs: the job's ID, the attempt number, and the request details. The handler reports its progress as a percentage through that same context. When the handler finishes, it returns the storage location of the produced file to the worker.

### Lanes

Jobs can vary widely in how long they take to finish. Some examples are:

* generating one customer's monthly statement takes a moment, while generating statements for every customer at month end takes far longer, because the same work repeats once for each customer.
* Sending a notice to one customer takes a moment, while sending the same notice to every customer takes far longer, because the message goes out once for each customer.

When every job sits in a single queue, each one waits for its turn behind the jobs ahead of it. So, if a short job arrives behind several long jobs, it has to wait for all of them to finish, even though it needs much less time to be completed. Engineers call this head-of-line blocking.

Clove prevents this with "lanes". A lane is a separate queue with its own workers, and each worker takes jobs only from its own lane. Clove has three lanes: heavy, medium, and light. Each job belongs to one lane, which is set when the job is requested, and a job requested without a lane goes to the medium lane by default. Long jobs go to the heavy lane and short jobs go to the light lane, so a short job starts right away even while every heavy worker is busy.

The number of workers in each lane is a setting. Clove runs two workers in the heavy lane, one in the medium lane, and one in the light lane. I chose two heavy workers so that when two long jobs are requested at the same moment, both start at once.

### Sweep

A worker can stop partway through a job. For example:

* A server restarts to install an update while a long job is running.
* A server runs out of memory or loses power in the middle of a job.

In each case, the job is still recorded to be in the `PROCESSING` state, even though no worker is running it anymore. Without intervention, the job stays stuck in that state, and whoever requested it never receives the result. Engineers call this a stalled job.

Clove finds stalled jobs using a "heartbeat" and a "sweep". Every 10 seconds, Clove writes the current time into the row of every job its own workers are running. This regular update is called a heartbeat. At the same interval, Clove runs a sweep: it looks for `PROCESSING` jobs whose last heartbeat is more than 30 seconds old. The sweep puts each of those jobs back in its lane as `PENDING` so another worker can pick it up, counting the stopped run as one attempt. When a job has used up all of its attempts, the sweep marks it as `FAILED` instead.

The time limit is a setting, and the heartbeat interval is always one-third of it. I chose 30 seconds because Clove writes a heartbeat every 10 seconds, meaning a job with no heartbeat for 30 seconds has missed three heartbeats in a row.

### Deployment

Clove runs as a single application inside a Docker container. A container is a package that holds an application together with everything it needs to run, so it behaves the same way on any machine. Render, a cloud hosting service, builds the container from Clove's code and runs it.

Clove stores its data in two places. The `jobs` table and the cafe's orders table are in a PostgreSQL database hosted by Neon, a cloud database service, while finished export files are stored in Amazon S3. When Clove starts, it creates or updates its database tables automatically using Flyway, a tool that applies database changes in order (ADR-0006).

The database address, username, and password reach Clove as environment variables. An environment variable is a setting that the hosting service passes to the application at startup, keeping these credentials out of the code.

I chose Render to run Clove and Neon to host its database because both offer free plans.

## The lifecycle of a job

```mermaid
stateDiagram-v2
    direction LR
    [*] --> PENDING: Request saved
    PENDING --> PROCESSING: A worker takes the job
    PROCESSING --> COMPLETED: Handler finishes
    PROCESSING --> FAILED: Error, or no attempts left
    PROCESSING --> PENDING: Sweep finds no heartbeat
    PENDING --> CANCELLED: Staff cancel
    FAILED --> PENDING: Staff retry
    COMPLETED --> [*]
    CANCELLED --> [*]
```

*Figure 2. The statuses of a job and the events that move it between them.*

Figure 2 shows every status a job can have and the events that move a job from one status to the next. A job always has exactly one status, stored in its row.

A job begins when someone requests it. In the context of the Cozy Acorn Cafe, a request for an export of the past orders is made by an employee. Clove saves the request as a new row with the status `PENDING` in the lane named by the request.

A worker in that lane takes the job and changes its status to `PROCESSING`. While the handler runs, Clove updates the job's progress as a percentage, and the heartbeat records that the worker is still running it.

When the handler finishes, the worker changes the status to `COMPLETED` and records how long the job took and where its file is stored. The person who requested the job can then download the file through a link.

A job can also leave `PROCESSING` in two other ways. If the handler stops with an error, the worker changes the status to `FAILED` and records the error. If the worker itself stops, the sweep notices the missing heartbeat and returns the job to `PENDING` so another worker can take it. Once a job has used up all of its attempts, the sweep changes its status to `FAILED` instead.

A job that is still `PENDING` can be cancelled, which changes its status to `CANCELLED`. A job that has `FAILED` can be retried, which returns it to `PENDING` with its attempts counted from zero again.

## Design Decisions & Trade-offs

Every design decision in Clove brings a benefit and a trade-off. The tables below list the main decisions. Where a decision has its own Architecture Decision Record (ADR), the ADR number follows the decision. An ADR is a short document that records one decision, the options considered, and the reasons for the choice.

### How Clove runs jobs

| Decision | Benefit | Trade-off |
|---|---|---|
| Clove stores every job in a database instead of a message broker, which is a service that passes messages between programs (ADR-0001). | Every job's status, error, and attempt count are stored in one table, and the database is the only outside service Clove uses for its jobs. | A database handles far fewer jobs per second than a message broker such as Kafka. Clove also has to keep two workers from taking the same job, which a message broker does on its own. The `jobs` table keeps every finished job, so it grows over time. |
| Workers claim jobs with database row locks (ADR-0004). | Workers that claim jobs at the same time each get a different job, and no worker waits for another. | When a worker stops after claiming a job, the job stays marked `PROCESSING`, so a separate sweep has to find such jobs and return them to their lanes. |
| Workers check the jobs table on a schedule (ADR-0001). | Clove uses no separate service to announce new jobs because each worker queries the jobs table directly. | A new job waits up to about two seconds before a worker sees it, and every worker queries the database about every two seconds, even when its lane is empty. |
| Workers are threads inside Clove. | Workers share the application's memory and database connections. | Because workers share memory, two workers changing the same value at the same moment can overwrite each other's change. |
| Each worker serves one lane. | A short job starts right away, even while long jobs keep every heavy worker busy. | A worker takes jobs only from its own lane, so it stays idle while another lane still has `PENDING` jobs. |
| Handlers are found by job type. | Adding a new type of job needs only one new handler, and the rest of Clove stays the same. | Every handler is Java code that runs inside Clove, so every new type of job must be written in Java. A job server such as Faktory runs jobs written in any language. |
| The sweep reads a heartbeat. | A job may run for as long as it needs because the sweep checks only whether Clove is still running it. | If a handler hangs, its worker stays busy until the handler returns because Clove itself keeps writing the heartbeat. |
| The export builds the whole file before uploading it. | Amazon S3 receives each file in one piece, so storage only ever holds finished files. | Clove holds the whole file in memory until the upload, so memory use grows with the size of the export. |
| The API and the workers run as one application. | Clove deploys and runs as a single service. | A long export uses the same processor and memory that answer API requests, so a busy export can slow the API down. |

### The tools Clove is built with

| Decision | Benefit | Trade-off |
|---|---|---|
| Clove uses a relational database instead of a document store, which is a database that keeps each record as a free-form document (ADR-0002). | The database refuses any job with a missing required field, and its row locks let workers claim jobs at the same time without collisions. | Every new field for a job needs a change to the table's definition first. |
| Clove uses PostgreSQL instead of MySQL (ADR-0003). | A worker claims a job in one statement that finds a `PENDING` job, marks it as `PROCESSING`, and returns it to the worker. | The claim statement uses SQL written for PostgreSQL, so moving Clove to another database means rewriting it. |
| Clove uses Spring Data JPA with Hibernate, a library that turns table rows into Java objects, instead of plain JDBC (ADR-0005). | A new column in the `jobs` table needs only a new field in the `Job` class. | Hibernate writes the SQL for standard methods such as `save`, so a developer sees that SQL only in the logs when SQL logging is turned on. |
| Clove uses Flyway instead of Liquibase (ADR-0006). | Each database change is written directly in SQL, the language PostgreSQL reads, and Flyway records every change it has applied in a history table. | Reversing a change means writing a new change by hand that undoes it. |
| Clove uses Spring Boot in Java instead of Go (ADR-0007). | Spring Boot sets up Flyway and Spring Data JPA from configuration with no setup code. | The Java virtual machine takes several seconds to start and uses more memory at rest than an equivalent Go program. |

## Low Level Design

This section shows the main classes inside Clove and how they work together. A class is a unit of Java code that groups related data with the actions on that data. Figure 3 shows the classes that claim a job, run it and recover it, and it shows how they call each other. Figure 3 is a class diagram in the Unified Modeling Language (UML), the standard notation for drawing classes.

Each box in Figure 3 is one class or interface. An interface is a list of methods that a class promises to provide. The upper part of a box lists the class's fields, which hold its data, and the lower part lists its methods, which are its actions. A minus sign marks a private member, which only the class itself can use. A plus sign marks a public member, which other classes can call. A tilde marks a package member, which only classes in the same package can use. The diagram leaves out constructors, simple getters and the classes that only hold settings.

The lines between the boxes follow UML:

* A solid line with a filled arrowhead means that a class keeps a reference to another class in a field and calls it.
* A dashed line with a filled arrowhead means that a class uses another class only inside one method.
* A dashed line with a hollow triangle means that a class implements an interface.
* A solid line with a hollow triangle means that an interface extends another interface.
* A line with a hollow diamond means that a class holds a collection of objects of another class.

```mermaid
classDiagram
    direction TB
    class ApplicationRunner {
        <<interface>>
        +run(ApplicationArguments args) void
    }
    class WorkerStarter {
        -ThreadPoolTaskScheduler scheduler
        -LaneProperties laneProperties
        -JobWorker jobWorker
        -StalledJobSweep stalledJobSweep
        -SweepProperties sweepProperties
        +run(ApplicationArguments args) void
    }
    class JobWorker {
        -JobRepository jobRepository
        -HandlerRegistry registry
        +pollAndProcess(String lane, String workerId) void
    }
    class StalledJobSweep {
        -JobRepository jobRepository
        -SweepProperties sweepProperties
        +sweep(String copyId) void
    }
    class HandlerRegistry {
        -Map~String, JobHandler~ handlers
        +get(String jobType) JobHandler
    }
    class JobHandler {
        <<interface>>
        +handle(JobContext context) String
        +jobType() String
    }
    class ExportHandler {
        -JsonMapper jsonMapper
        -OrderRepository orderRepository
        -S3Client s3Client
        -String bucket
        +handle(JobContext context) String
        +jobType() String
    }
    class JobContext {
        -long id
        -int attempt
        -String payload
        -JobRepository jobRepository
        +reportProgress(int progress) void
    }
    class JpaRepository~Job, Long~ {
        <<interface>>
    }
    class JobRepository {
        <<interface>>
        +claimNext(String lane, String workerId) Job
        +updateProgress(Long id, int progress) int
        +complete(Long id, String resultKey, int durationMs) int
        +markFailed(Long id, int attemptsMade, String lastError, String workerId) int
        +scheduleRetry(Long id, int attemptsMade, String lastError, long waitSeconds, String workerId) int
        +cancel(Long id) int
        +resetForRetry(Long id) int
        +heartbeat(String workerPattern) int
        +releaseStalled(int thresholdSeconds) int
    }
    class Job {
        ~Long id
        ~String jobType
        ~String lane
        ~String payload
        ~Integer priority
        ~String workerId
        ~Integer maxAttempts
        ~JobStatus status
        ~Instant createdAt
        ~Instant runAt
        ~int attemptsMade
        ~int progress
        ~Instant claimedAt
        ~Instant lastProgressAt
        ~String lastError
        ~String resultKey
        ~Integer durationMs
        ~Instant failedAt
    }
    ApplicationRunner <|.. WorkerStarter
    WorkerStarter --> JobWorker
    WorkerStarter --> StalledJobSweep
    JobWorker --> JobRepository
    JobWorker --> HandlerRegistry
    JobWorker ..> JobContext : creates
    JobWorker ..> JobHandler : runs
    JobWorker ..> Job : reads
    StalledJobSweep --> JobRepository
    HandlerRegistry "1" o-- "*" JobHandler : handlers
    JobHandler <|.. ExportHandler
    JobHandler ..> JobContext : receives
    ExportHandler ..> JobContext : uses
    JobContext --> JobRepository
    JpaRepository <|-- JobRepository
    JobRepository ..> Job : returns
```

*Figure 3. The main classes of Clove and how they relate.*

### `WorkerStarter`

`WorkerStarter` starts the workers and the sweep. It implements Spring's `ApplicationRunner` interface, so Spring calls its `run` method once, after the application has started. The `run` method generates the short identifier for this startup. It then schedules one repeating task for each worker in each lane, and each task calls `JobWorker.pollAndProcess` two seconds after the previous call finishes. Last, it schedules the sweep to run at one third of the time limit.

### `JobWorker`

`JobWorker` performs one round of work for one worker. Clove has one `JobWorker` object, and every worker calls that same object with its own lane and its own name. The `pollAndProcess` method claims the next job in the lane through `JobRepository` and returns at once if no job is ready. Otherwise, it gets the handler for the job's type from `HandlerRegistry`, creates a `JobContext`, and runs the handler. When the handler returns, the method records the job as `COMPLETED`. When the handler throws an exception, the method records the job as `FAILED`.

### `JobRepository`

`JobRepository` is the only class that reads and writes the `jobs` table. It is an interface, and Spring Data builds the class that implements it (ADR-0005). Each method that changes a job's status is one SQL statement. That statement changes the row only if the row has the status the method expects, and the method returns the number of rows it changed. The `claimNext` method finds a `PENDING` job, locks its row, marks it as `PROCESSING` and returns it, all in one statement (ADR-0004).

### `Job`

`Job` holds one row of the `jobs` table as a Java object. `JobRepository` returns a `Job` when a worker claims a job, and `JobWorker` reads the job's type, ID, attempt count and request details from it. Figure 3 shows its fields only, because its methods are simple getters.

### `StalledJobSweep`

`StalledJobSweep` runs the sweep. Its `sweep` method first writes the heartbeat for every job that this startup's workers are running. It then calls `releaseStalled`, which returns each stalled job to its lane or marks it as `FAILED`.

### `HandlerRegistry`

`HandlerRegistry` keeps every handler in a map, stored under its job type. When Clove starts, Spring passes the registry a list of every class that implements `JobHandler`. The `get` method returns the handler for a job type.

### `JobHandler` and `ExportHandler`

`JobHandler` is the interface that every handler implements. It declares two methods: `jobType` returns the job type that the handler performs, and `handle` performs the job and returns the storage location of the produced file. `ExportHandler` is the cafe's handler. It reads the orders through `OrderRepository`, writes them as CSV, and uploads the file to Amazon S3 through `S3Client`.

### `JobContext`

`JobContext` holds what a handler needs to know about one job: its ID, the attempt number and the request details. Its `reportProgress` method checks that the percentage is between 0 and 100, then saves it through `JobRepository`. The handler reaches the `jobs` table only through this one method.

## System Performance & Metrics

This section reports how Clove performed in a set of tests. The tests measure how long a long job takes, how much memory it uses, how quickly a short job starts while a long job runs, how Clove recovers a job after a stop, and how fast workers claim jobs at the same time.

Every test uses the export job from the fictional Cozy Acorn Cafe, the built-in simulation described earlier. In these tests, each export reads all 400,000 records from the cafe's orders table and writes them into one CSV file. I ran the tests on two machines: my laptop, and Render's free plan, the cloud service that hosts Clove.

### Export time and file size

On the laptop, I ran the export five times. Each export took between 9.8 and 14.2 seconds, averaging 11.7 seconds. These times include uploading the finished file to Amazon S3. On Render, a single export took 27.1 seconds.

The finished file is 18.4 MB, about 45 bytes per record.

### Memory during an export

Clove builds the whole export file in memory before uploading it, so the memory an export uses matters. Java frees memory that is no longer needed in regular cleanups, called garbage collection. On the laptop, the export kept at most 103 MB of memory in use after a cleanup. Counting memory still waiting for the next cleanup, it used at most 175 MB.

### Short jobs during a long job

Lanes exist so that a short job starts without waiting for a long one. To test this on the laptop, I started a long export in the heavy lane and then a short export in the light lane, four times. A light worker picked up the short export within 0.93 seconds on average, and within 1.54 seconds at the slowest. Each wait was shorter than the 2-second pause between a worker's checks, showing that the long export added no delay to the short one.

### Recovering a stopped job

On the laptop, I stopped Clove in the middle of an export, the way a crash would, and started it again. The sweep in the new instance of Clove found the job, returned it to its lane, and counted the stopped run as one attempt. A worker then took the job, and the export completed.

The sweep must never mistake a healthy worker for a stopped one, so its time limit has to be longer than the longest gap between two heartbeats. While exports ran on the laptop, the longest gap was 10.01 seconds. On Render, with no job running, the longest gap was 10.21 seconds. The sweep's 30-second time limit is about three times either gap.

### Claiming jobs at the same time

Several workers claim jobs from the same table at once, so each job must go to exactly one worker. I tested this on the laptop with 200 jobs and four threads claiming jobs at the same time, against a PostgreSQL database running in Docker. Every job went to exactly one thread. Together, the threads claimed jobs at a rate of about 317 per second. The test only claimed jobs and ran no job work, so this rate measures the claim alone.

### Choosing the number of heavy workers

The fictional Cozy Acorn Cafe has no actual traffic, so I chose a figure for the simulation: ten long exports in the cafe's "busiest hour". At 11.7 seconds per export, ten exports keep one heavy worker busy for about 3 percent of that hour. One heavy worker is therefore enough for the workload, and I run two only so that two exports requested at the same moment can both start at once.