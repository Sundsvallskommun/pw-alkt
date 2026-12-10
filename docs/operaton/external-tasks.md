# External tasks

Every service task in the models is an external task. The workers in
`src/main/java/se/sundsvall/alkt/businesslogic/worker/` fetch and run them with the camunda-bpm external task client.
The process documents list which worker serves which topic.

## Fetching

- Each worker subscribes to one topic with `@ExternalTaskSubscription`.
- `TenantAwareSubscriptions` limits every subscription to the tenant `ALKT`. Other process services poll the same
  engine and may use the same topic names.
- The client long-polls with `camunda.bpm.client.async-response-timeout` (5000 ms). A new task is picked up at once.
  The timeout bounds how long a shutdown waits and how late a retried task is picked up, since a retry wakes no poll.
- `BackoffConfiguration` replaces the client's default backoff with `ExponentialErrorBackoffStrategy`, which backs off
  only after a failed fetch. It starts at `initTime` (500 ms), multiplies by `factor` (2) and stops at `maxTime`
  (15000 ms), all under `camunda.bpm.client.backoff`.
- `ReconcileProcessesWorker` only runs when `reconciliation.worker.enabled` is `true` or missing.

## Locking

|                                                                                                Workers                                                                                                |                                       Lock                                       |
|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------|
| Steps that create or change something outside the process                                                                                                                                             | `AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS`, 15 minutes |
| `ReconcileProcessesWorker`                                                                                                                                                                            | `ReconcileProcessesWorker.LOCK_DURATION_IN_MILLISECONDS`, 30 minutes             |
| Steps that only read or report (`CancelProcessTask`, `CheckCaseNumberRequiredTask`, `CheckCaseNumberTask`, `CheckDecisionTask`, `CheckPermitTask`, `CompleteProcessTask`, `FindRestaurantNumberTask`) | The client's default                                                             |

The long lock covers every call of a run timing out. A lock that runs out mid-run would let another pod write a second
time.

## Running a task

`AbstractTaskWorker.execute` runs every task the same way:

1. Sets the request id from the process variable `requestId`.
2. Reports the step started to Support Management (`ProcessReportService.reportStarted`).
3. Runs the worker's `executeBusinessLogic`. A step that fails says so by throwing.
4. Reports the step done (`ProcessReportService.reportDone`) and completes the task with the variables the report
   carries.
5. If the process is not at an end, reports the wait state it moved to (`ProcessReportService.reportWaitState`).

A failed report does not fail the task. The exception is a 412 from Support Management, which means the errand changed
under the step. It propagates, and the step runs again on the next attempt.

## When a task fails

`FailureHandler` tells the engine and writes an entry in the activity log on the errand. What happens depends on what
the worker threw.

|               Thrown                |                                                                                                                                                     Handling                                                                                                                                                     |
|-------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `NotFoundException` from the engine | The task is gone: the process was cancelled or deleted, or another worker completed it. Logged, nothing else.                                                                                                                                                                                                    |
| `StepSkippedException`              | The step has nothing to do for this errand. `handleSkipped` throws the BPMN error `step_skipped`, which a boundary event in the model catches. Logged as skipped, no alert.                                                                                                                                      |
| `NonRetryableException`             | `handleIncident`: no retries left, the engine raises an incident at once, the log gets a failed entry, and Slack gets an alert.                                                                                                                                                                                  |
| Any other exception                 | `handleException`: the engine retries the task after `camunda.worker.retry.timeout` (10000 ms), up to `camunda.worker.max.retries` (3) times, so four attempts in all. Each retry writes a retry entry. When none are left, the engine raises an incident, the log gets a failed entry, and Slack gets an alert. |

`NotifyCustomerWorker` uses `handleSkippableFailure` instead. Once its retries are spent it throws `step_skipped`
rather than raising an incident, so the process goes on without the message. The log gets a skipped entry and Slack an
alert.

The message on the incident and in the log comes from `FailureDescription`, plus the attempt and the request id. See
[architecture.md](../architecture.md#what-a-failure-message-holds).

An `UPDATE` errand event with subtype `ERRAND`, `DECISION` or `PROCESS` gives every task of the errand's process that
stands on an incident one more attempt (`ProcessService.retryStuckTasks`). The case worker fixes the errand, and the
step runs again.

## Code and configuration

- `src/main/java/se/sundsvall/alkt/businesslogic/worker/AbstractTaskWorker.java`
- `src/main/java/se/sundsvall/alkt/businesslogic/handler/FailureHandler.java`
- `src/main/java/se/sundsvall/alkt/integration/operaton/TenantAwareSubscriptions.java`
- `src/main/java/se/sundsvall/alkt/integration/operaton/configuration/BackoffConfiguration.java`
- `camunda.bpm.client.*` and `camunda.worker.*` in `src/main/resources/application.yaml`

