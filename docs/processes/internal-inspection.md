# internal-inspection

An internal inspection. Each phase waits for the case worker. After the investigation the process renders the
inspection protocol, and in the decision phase the case worker either approves the inspection or hands its deficiencies
to an [action-errand](action-errand.md).

Model: `src/main/resources/processmodels/inspection/internal-inspection.bpmn`. Process type: `INTERNAL_INSPECTION` in
`src/main/java/se/sundsvall/alkt/service/model/ProcessType.java`. It has no asset type, so no step of this process
touches a permit.

The model is the same as [external-inspection](external-inspection.md) apart from its key, and the two steps that do
work run the same code. Their details are described once, in that file.

## Started by

1. Support Management sends an errand event to `POST /{municipalityId}/{namespace}/process/errand-events`
   (`src/main/java/se/sundsvall/alkt/api/ProcessResource.java`) with `processKey` `internal-inspection` and
   `startAllowed` set.
2. `src/main/java/se/sundsvall/alkt/service/ProcessService.java` finds no running instance for the errand in tenant
   `ALKT` and starts one, with the errand id as business key. It then reports the first wait state to Support
   Management.

TODO: which errands Support Management gives the process key `internal-inspection` (label metadata per namespace) is
configured in Support Management and not visible here.

## Phases and steps

1. **Registration** (`registration_phase`). Gate `registration_completed`.
2. **Review** (`review_phase`). Gate `review_completed`.
3. **Investigation** (`investigation_phase`).
   1. Gate `investigation_completed`.
   2. Step `CreateProtocolTask` (`external_task_create_protocol`) renders the inspection protocol and attaches it to
      the errand as a PDF, see [Create inspection protocol](external-inspection.md#create-inspection-protocol). The
      template follows the type of the completed investigation. An investigation of type `internal_inspection` gets
      `aot-internal-inspection-protocol`, which carries no order built from observed places.
4. **Decision** (`decision_phase`). No decision is made on the errand.
   1. Event gateway `gateway_inspection_outcome` offers two gates:
      - `inspection_approved` (`await_inspection_approved`): nothing to remedy, the phase ends;
      - `action_errand_requested` (`await_action_errand_requested`): go to step 4.2.
   2. Step `CreateActionErrandTask` (`external_task_create_action_errand`) creates the action errand, see
      [Create action errand](external-inspection.md#create-action-errand). It sets `actionErrandCreated`.
   3. Gateway `gateway_action_errand_created`. `true` ends the phase. `false` goes back to step 4.1, so the case worker
      can complete the inspection and choose again.
5. **Follow up** (`follow_up_phase`). Gate `follow_up_completed`.
6. **Closure** (`closure_phase`). Gate `closure_completed`.
7. Step `CompleteProcessTask` (`external_task_complete_process`) reports the process as `COMPLETED` to Support
   Management. The process ends.

**Cancellation.** The event subprocess `cancel_process_subprocess` starts on message `process_cancelled` in any phase
and interrupts the phase or step that runs. Its step `CancelProcessTask` (`external_task_cancel_process`) reports the
process as `COMPLETED`, and the process ends.

## Workers

Every worker extends `src/main/java/se/sundsvall/alkt/businesslogic/worker/AbstractTaskWorker.java`, so each step also
reports its state to [support-management](../integrations/support-management.md), and a step that ends on an incident
alerts Slack through [messaging](../integrations/messaging.md). The table lists the calls the step itself makes.

|          Topic           |                                        Class                                         |                                          Integrations it calls                                           |
|--------------------------|--------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------|
| `CreateProtocolTask`     | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CreateProtocolWorker.java`     | [support-management](../integrations/support-management.md), [templating](../integrations/templating.md) |
| `CreateActionErrandTask` | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CreateActionErrandWorker.java` | [support-management](../integrations/support-management.md)                                              |
| `CompleteProcessTask`    | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CompleteProcessWorker.java`    | none beyond the report                                                                                   |
| `CancelProcessTask`      | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CancelProcessWorker.java`      | none beyond the report                                                                                   |

`CreateProtocolTask` and `CreateActionErrandTask` lock their task for 15 minutes
(`LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS`).

## Messages and variables

`ProcessService` correlates the messages on the business key (the errand id) in tenant `ALKT`. Each comes from an
errand event with `eventSubType` `SIGNAL` and the message name as `signalName`.

|          Message          |                                    Caught at                                    |
|---------------------------|---------------------------------------------------------------------------------|
| `registration_completed`  | `await_registration_completed`                                                  |
| `review_completed`        | `await_review_completed`                                                        |
| `investigation_completed` | `await_investigation_completed`                                                 |
| `inspection_approved`     | `await_inspection_approved`                                                     |
| `action_errand_requested` | `await_action_errand_requested`                                                 |
| `follow_up_completed`     | `await_follow_up_completed`                                                     |
| `closure_completed`       | `await_closure_completed`                                                       |
| `process_cancelled`       | start of `cancel_process_subprocess`, correlated to every process of the errand |

An event of subtype `DECISION` correlates `decision_updated`, and any other non-signal event `errandUpdated`. This model
catches neither. Operaton answers 400, and `ProcessService` logs it and drops it.

|                        Variable                        |                                          Set by                                           |                                Value                                |
|--------------------------------------------------------|-------------------------------------------------------------------------------------------|---------------------------------------------------------------------|
| `municipalityId`, `namespace`, `errandId`, `requestId` | start (`src/main/java/se/sundsvall/alkt/integration/operaton/mapper/OperatonMapper.java`) | taken from the errand event and the request                         |
| `actionErrandCreated`                                  | `CreateActionErrandTask`                                                                  | `true` when the action errand exists, `false` when the step refused |

## When a step fails

The same as in [external-inspection](external-inspection.md#when-a-step-fails). A failing step is retried
`camunda.worker.max.retries` (3) times, `camunda.worker.retry.timeout` (10 s) apart, then stops on an incident (see
[external tasks](../operaton/external-tasks.md)). The listed faults in the errand or the investigation raise the
incident at once. Neither step has a boundary event, so no failure skips a step.

An update of the errand (event subtype `ERRAND`, `DECISION` or `PROCESS`) gives a step that stands on an incident a new
attempt. An instance that ended without a final report is picked up by
[process-reconciliation](process-reconciliation.md).
