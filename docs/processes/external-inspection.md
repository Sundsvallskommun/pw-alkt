# external-inspection

An external inspection of licensed premises. Each phase waits for the case worker. After the investigation the process
renders the inspection protocol, and in the decision phase the case worker either approves the inspection or hands its
deficiencies to an [action-errand](action-errand.md).

Model: `src/main/resources/processmodels/inspection/external-inspection.bpmn`. Process type: `EXTERNAL_INSPECTION` in
`src/main/java/se/sundsvall/alkt/service/model/ProcessType.java`. It has no asset type, so no step of this process
touches a permit.

The model is the same as [internal-inspection](internal-inspection.md) apart from its key. The protocol it renders
depends on the type of the investigation, not on the process (see step 3.2).

## Started by

1. Support Management sends an errand event to `POST /{municipalityId}/{namespace}/process/errand-events`
   (`src/main/java/se/sundsvall/alkt/api/ProcessResource.java`) with `processKey` `external-inspection` and
   `startAllowed` set.
2. `src/main/java/se/sundsvall/alkt/service/ProcessService.java` finds no running instance for the errand in tenant
   `ALKT` and starts one, with the errand id as business key. It then reports the first wait state to Support
   Management.

TODO: which errands Support Management gives the process key `external-inspection` (label metadata per namespace) is
configured in Support Management and not visible here.

## Phases and steps

1. **Registration** (`registration_phase`). Gate `registration_completed`.
2. **Review** (`review_phase`). Gate `review_completed`: the errand is complete enough to be investigated.
3. **Investigation** (`investigation_phase`).
   1. Gate `investigation_completed`.
   2. Step `CreateProtocolTask` (`external_task_create_protocol`) renders the inspection protocol and attaches it to
      the errand as a PDF, see [Create inspection protocol](#create-inspection-protocol).
4. **Decision** (`decision_phase`). No decision is made on the errand. The case worker records what follows the
   inspection.
   1. Event gateway `gateway_inspection_outcome` offers two gates:
      - `inspection_approved` (`await_inspection_approved`): nothing to remedy, the phase ends;
      - `action_errand_requested` (`await_action_errand_requested`): go to step 4.2.
   2. Step `CreateActionErrandTask` (`external_task_create_action_errand`) creates the action errand, see
      [Create action errand](#create-action-errand). It sets `actionErrandCreated`.
   3. Gateway `gateway_action_errand_created`. `true` ends the phase. `false` goes back to step 4.1, so the case worker
      can complete the inspection and choose again.
5. **Follow up** (`follow_up_phase`). Gate `follow_up_completed`.
6. **Closure** (`closure_phase`). Gate `closure_completed`.
7. Step `CompleteProcessTask` (`external_task_complete_process`) reports the process as `COMPLETED` to Support
   Management. The process ends.

**Cancellation.** The event subprocess `cancel_process_subprocess` starts on message `process_cancelled` in any phase
and interrupts the phase or step that runs. Its step `CancelProcessTask` (`external_task_cancel_process`) reports the
process as `COMPLETED`, and the process ends.

### Create inspection protocol

`src/main/java/se/sundsvall/alkt/service/InspectionProtocolService.java`:

1. Reads the investigations of the errand and takes the one with status `COMPLETED`.
2. Picks the template and the key of the JSON parameter that holds the answers by the type of the investigation:

   |  Investigation type   |              Template              |           JSON parameter           |
   |-----------------------|------------------------------------|------------------------------------|
   | `external_inspection` | `aot-external-inspection-protocol` | `aot_external_inspection_protocol` |
   | `internal_inspection` | `aot-internal-inspection-protocol` | `aot_internal_inspection_protocol` |

3. Names the file `Tillsynsprotokoll <case number>.pdf`. The case number is the errand number, or in Timrå (`2262`)
   the errand parameter `externalCaseRegistrationNumber`.

4. Looks for an attachment with that name uploaded at or after the time the investigation was completed. If one is
   there, an earlier attempt made it, and the step ends.

5. Otherwise reads the answers, builds the template parameters
   (`src/main/java/se/sundsvall/alkt/integration/templating/mapper/InspectionProtocolMapper.java`), renders the PDF
   with templating under the premises municipality and uploads it to the errand.

The parameters are the answers, a ticked box per choice made, the active checkpoints (measures of type `INTERNAL`) and
the case number. The external protocol also gets the order, built from the active observations (measures of type
`OBSERVATION`) per place. The places, observations and choices the protocol knows are listed in
`InspectionProtocolMapper`.

### Create action errand

`src/main/java/se/sundsvall/alkt/service/ActionErrandService.java`:

1. Looks for an errand with the external tag `inspectionErrandId` set to this errand's id. If one is there, an earlier
   attempt created it, and the step ends with `actionErrandCreated` `true`.
2. Otherwise builds the action errand from the inspection
   (`src/main/java/se/sundsvall/alkt/integration/supportmanagement/mapper/ActionErrandMapper.java`): title
   `Åtgärdsärende`, status `NEW`, the label `action-errand.label-id`, the inspection's assigned user as reporter and
   assignee, its `premisesMunicipalityId`, the permit holder and the persons of significant influence, and the active
   action points (measures of type `EXTERNAL`) as deficiencies.
3. Without deficiencies, or without an assigned user, the step creates nothing, sets `actionErrandCreated` `false`
   and logs the refusal in the activity log.
4. Otherwise creates the errand in Support Management, with a `LINK` relation to the inspection errand, and sets
   `actionErrandCreated` `true`.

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
(`LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS`), so a slow run is not picked up by a second pod while it still
writes.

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

The general rule is in [external tasks](../operaton/external-tasks.md): a failing step is retried
`camunda.worker.max.retries` (3) times, `camunda.worker.retry.timeout` (10 s) apart, then stops on an incident, which is
reported to Support Management and alerted to Slack. Neither step has a boundary event, so no failure skips a step.

`CreateProtocolTask` raises the incident at once when:

- the errand has more than one completed investigation;
- the investigation type is neither `external_inspection` nor `internal_inspection`;
- the errand has no `premisesMunicipalityId`, or one that is neither `2281` nor `2262`;
- an errand in Timrå has no `externalCaseRegistrationNumber`;
- the investigation lacks the JSON parameter with the answers, or it has no value, or the value is not a JSON object;
- the errand has no active checkpoint;
- an answer, a place or an observation is not one the protocol knows;
- templating answers 400.

An errand with no completed investigation at all is retried, and so is any other failure from Support Management or
templating.

`CreateActionErrandTask` raises the incident at once when the inspection has deficiencies but no permit holder (a
stakeholder with role `PRIMARY` and an external id). Missing deficiencies or a missing assigned user are not failures.
The step logs a refusal and the process goes back to the choice.

An update of the errand (event subtype `ERRAND`, `DECISION` or `PROCESS`) gives a step that stands on an incident a new
attempt. An instance that ended without a final report is picked up by
[process-reconciliation](process-reconciliation.md).
