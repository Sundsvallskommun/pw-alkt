# process-reconciliation-nightly

The nightly sweep. It does the same as [process-reconciliation](process-reconciliation.md) over a wider window, so it
also catches incidents and ended instances older than the five-minute sweep looks. The model is
`src/main/resources/processmodels/reconciliation/process-reconciliation-nightly.bpmn`, named
`Nightly process reconciliation`, with history kept for one day (`P1D`). It is deployed in tenant `ALKT` under the
deployment name `Alkt reconciliation` (`src/main/resources/application.yaml`).

## Started by

The timer start event `start_reconciliation` with the cycle `0 2 3 * * ?`, every night at 03:02. The engine starts one
instance per firing, and one pod locks its task.

TODO: the cycle is read in the time zone of the engine. Find which zone the Operaton engine runs in.

No errand event can start it. The key is `Constants.PROCESS_KEY_RECONCILIATION_NIGHTLY` in
`src/main/java/se/sundsvall/alkt/Constants.java` and has no value in `ProcessType`, so `ProcessService` answers 422 to an
event that names it with `startAllowed` `true`.

## Phases and steps

The model has no phases and no gates.

1. Timer start `start_reconciliation`, every night at 03:02.
2. Reconcile processes (`external_task_reconcile_processes`). Calls
   `src/main/java/se/sundsvall/alkt/service/ProcessReconciliationService.java` with the window
   `reconciliation.nightly-lookback` (`P7D`). It does two things, each on its own:
   1. Incidents. Reads the open incidents in tenant `ALKT` on the process keys in `ProcessType` that were raised
      within the window. For each it reports `FAILED` with error code `INCIDENT` at the activity of the incident, with an
      activity log entry and the cancellation button. It skips the incident when Support Management already has an
      incident row for the instance, or a row changed after the incident was raised.
   2. Ended instances. Reads the finished instances in tenant `ALKT` on the same keys that ended within the window. An
      instance that ended `COMPLETED` or `INTERNALLY_TERMINATED` is reported `COMPLETED`, at `external_task_cancel_process`
      when that activity ran. One that ended `EXTERNALLY_TERMINATED` is reported `FAILED` with error code `TERMINATED`.
      It skips the instance when Support Management already has a `COMPLETED` or `FAILED` row for it that is not an
      incident.
3. End `end_reconciliation`.

Both parts find the errand through the historic variables `municipalityId`, `namespace` and `errandId` of the instance.
An instance without them is logged and skipped.

## Workers

|          Topic           |                                        Class                                         |                                                                Integrations it calls                                                                 |
|--------------------------|--------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------|
| `ReconcileProcessesTask` | `src/main/java/se/sundsvall/alkt/businesslogic/worker/ReconcileProcessesWorker.java` | [support-management](../integrations/support-management.md), and the Operaton REST API through `OperatonClient` for incidents, history and variables |

Both reconciliation models share the topic and the worker. The worker picks the window by the process key of the task:
`process-reconciliation-nightly` gets `reconciliation.nightly-lookback`. It is not an `AbstractTaskWorker`: it reports
no state of its own and has no errand. It locks its task for 30 minutes. `reconciliation.worker.enabled` set to `false`
turns the worker off for both models; it is on when the property is missing. How tasks are fetched and locked is in
[external tasks](../operaton/external-tasks.md).

## Messages and variables

The model has no messages. The worker sets no variables and reads only the process definition key of its task.

## When a step fails

The step does not use `FailureHandler`. It has no retries, raises no incident and sends no Slack alert.

|                       Failure                       |                                                 Result                                                  |
|-----------------------------------------------------|---------------------------------------------------------------------------------------------------------|
| A query for incidents or for ended instances fails  | Logged. The other part still runs, and the task is completed                                            |
| One incident or one instance cannot be handled      | Logged. The others are still handled                                                                    |
| Support Management answers 404 (errand gone) or 409 | Logged, nothing reported                                                                                |
| Completing the task fails                           | The exception leaves the worker. The worker's own comment says a sweep of a crashed pod is redone later |

A night that fails leaves its window to the next night, whose window overlaps it by six days.

TODO: confirm what the external task client does when the handler throws, and that the task is fetched again once the
30-minute lock expires.
