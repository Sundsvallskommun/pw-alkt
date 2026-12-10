# process-reconciliation

The five-minute sweep that tells Support Management what the work steps could not: an incident stands, or an instance
ended without a final report. The model is
`src/main/resources/processmodels/reconciliation/process-reconciliation.bpmn`, named `Process reconciliation`, with
history kept for one day (`P1D`). It is deployed in tenant `ALKT` under the deployment name `Alkt reconciliation`
(`src/main/resources/application.yaml`). [process-reconciliation-nightly](process-reconciliation-nightly.md) runs the
same step once a night over a wider window.

## Started by

The timer start event `start_reconciliation` with the cycle `0 0/5 * * * ?`, every five minutes. The engine starts one
instance per firing, and one pod locks its task.

No errand event can start it. The key is `Constants.PROCESS_KEY_RECONCILIATION` in
`src/main/java/se/sundsvall/alkt/Constants.java` and has no value in `ProcessType`, so `ProcessService` answers 422 to an
event that names it with `startAllowed` `true`.

## Phases and steps

The model has no phases and no gates.

1. Timer start `start_reconciliation`, every five minutes.
2. Reconcile processes (`external_task_reconcile_processes`). Calls
   `src/main/java/se/sundsvall/alkt/service/ProcessReconciliationService.java` with the window
   `reconciliation.lookback` (`PT2H`). It does two things, each on its own:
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

The worker picks the window by the process key of the task. `process-reconciliation` gets `reconciliation.lookback`,
`process-reconciliation-nightly` gets `reconciliation.nightly-lookback`, and any other key gets `reconciliation.lookback`
with a warning in the log. It is not an `AbstractTaskWorker`: it reports no state of its own and has no errand. It locks
its task for 30 minutes. `reconciliation.worker.enabled` set to `false` turns the worker off; it is on when the property
is missing. How tasks are fetched and locked is in [external tasks](../operaton/external-tasks.md).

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

The next run reads the same window again, since two hours is much longer than five minutes, and the check against the
rows in Support Management keeps a report from going out twice.

TODO: confirm what the external task client does when the handler throws, and that the task is fetched again once the
30-minute lock expires.
