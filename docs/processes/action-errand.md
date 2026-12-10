# action-errand

The action errand that an inspection creates for its deficiencies. The case worker checks that the permit holder has
acted on them, and the process waits for a decision on a reprimand, a warning or a revocation, or for the case worker
to say that no decision is needed.

Model: `src/main/resources/processmodels/inspection/action-errand.bpmn`. Process type: `ACTION_ERRAND` in
`src/main/java/se/sundsvall/alkt/service/model/ProcessType.java`. It has no asset type, so no step of this process
touches a permit.

## Started by

1. The step `CreateActionErrandTask` of [external-inspection](external-inspection.md) or
   [internal-inspection](internal-inspection.md) creates the errand in Support Management. The errand gets the label
   configured as `action-errand.label-id` (`src/main/java/se/sundsvall/alkt/configuration/ActionErrandProperties.java`).
   The metadata of that label in Support Management names the process key `action-errand`.
2. Support Management sends an errand event for the new errand to `POST /{municipalityId}/{namespace}/process/errand-events`
   (`src/main/java/se/sundsvall/alkt/api/ProcessResource.java`), with `processKey` `action-errand` and `startAllowed`
   set.
3. `src/main/java/se/sundsvall/alkt/service/ProcessService.java` finds no running instance for the errand in tenant
   `ALKT` and starts one, with the errand id as business key. It then reports the first wait state to Support
   Management.

TODO: confirm that Support Management sends a start event with `startAllowed` for an errand created through its API.
The code in pw-alkt shows only a comment saying so in
`src/main/java/se/sundsvall/alkt/integration/supportmanagement/SupportManagementClient.java`.

## Phases and steps

1. **Registration** (`registration_phase`). Passes straight through. The inspection already put the deficiencies and
   the permit holder on the errand.
2. **Review** (`review_phase`). Gate `review_completed`: the case worker checks that the permit holder acted on the
   measures.
3. **Investigation** (`investigation_phase`). Gate `investigation_completed`. The case worker may open a supervisory
   investigation in the user interface. The process does nothing here.
4. **Decision** (`decision_phase`).
   1. Step `CheckDecisionTask` (`external_task_check_decision`) reads the completed decision of the errand and sets
      `decisionOutcome`.
   2. Gateway `gateway_decision_outcome`. `REPRIMAND`, `WARNING` or `REVOCATION` ends the phase. `NONE` (no completed
      decision yet) goes to the event gateway below.
   3. Event gateway `gateway_await_decision` waits for whichever comes first:
      - message `decision_updated` (`await_decision_updated`): back to step 4.1;
      - timer `PT1H` (`timer_recheck_decision`): back to step 4.1, in case the decision event arrived while the
        process was not waiting for it;
      - gate `decision_not_needed` (`await_decision_not_needed`): the phase ends without a decision.
        A revocation does not change the permit. No step in the model acts on the outcome.
5. **Follow up** (`follow_up_phase`). Gate `follow_up_completed`. Nothing else is modelled here yet.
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

|         Topic         |                                       Class                                       |                                              Integrations it calls                                               |
|-----------------------|-----------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------|
| `CheckDecisionTask`   | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CheckDecisionWorker.java`   | [support-management](../integrations/support-management.md) (decisions of the errand, through `DecisionService`) |
| `CompleteProcessTask` | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CompleteProcessWorker.java` | none beyond the report                                                                                           |
| `CancelProcessTask`   | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CancelProcessWorker.java`   | none beyond the report                                                                                           |

## Messages and variables

`ProcessService` correlates the messages on the business key (the errand id) in tenant `ALKT`.

|          Message          |              Caught at               |                           Comes from                            |
|---------------------------|--------------------------------------|-----------------------------------------------------------------|
| `review_completed`        | `await_review_completed`             | errand event with `eventSubType` `SIGNAL` and this `signalName` |
| `investigation_completed` | `await_investigation_completed`      | `SIGNAL` event                                                  |
| `decision_not_needed`     | `await_decision_not_needed`          | `SIGNAL` event                                                  |
| `decision_updated`        | `await_decision_updated`             | errand event with `eventSubType` `DECISION`                     |
| `follow_up_completed`     | `await_follow_up_completed`          | `SIGNAL` event                                                  |
| `closure_completed`       | `await_closure_completed`            | `SIGNAL` event                                                  |
| `process_cancelled`       | start of `cancel_process_subprocess` | `SIGNAL` event, correlated to every process of the errand       |

An event of any other subtype correlates `errandUpdated`, which this model does not catch. Operaton answers 400, and
`ProcessService` logs it and drops it.

|                        Variable                        |                                          Set by                                           |                                               Value                                               |
|--------------------------------------------------------|-------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------|
| `municipalityId`, `namespace`, `errandId`, `requestId` | start (`src/main/java/se/sundsvall/alkt/integration/operaton/mapper/OperatonMapper.java`) | taken from the errand event and the request                                                       |
| `decisionOutcome`                                      | `CheckDecisionTask`                                                                       | `NONE`, `REPRIMAND`, `WARNING` or `REVOCATION` (`src/main/java/se/sundsvall/alkt/Constants.java`) |

## When a step fails

The general rule is in [external tasks](../operaton/external-tasks.md): a failing step is retried
`camunda.worker.max.retries` (3) times, `camunda.worker.retry.timeout` (10 s) apart, then stops on an incident, which is
reported to Support Management and alerted to Slack.

- `CheckDecisionTask` raises the incident at once when the completed decision has an outcome that is none of `REPRIMAND`,
  `WARNING` and `REVOCATION`, for example `APPROVAL`. A failing read from Support Management is retried.
- `CompleteProcessTask` and `CancelProcessTask` only report. A failed report is logged and does not fail the step,
  except a 412 from Support Management, which makes the step run again.
- An update of the errand or its decision (event subtype `ERRAND`, `DECISION` or `PROCESS`) gives a step that stands on
  an incident a new attempt, so a case worker who fixed the decision does not need to retry the incident by hand.
- An instance that ended without a final report is picked up by [process-reconciliation](process-reconciliation.md).

