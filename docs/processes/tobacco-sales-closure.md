# tobacco-sales-closure

The process behind an errand that ends a permit to sell tobacco products. The errand names the permit in the errand
parameter `assetId`. Once the decision approves the closure, the process ends the permit of type `TobaccoSalesPermit` in
party-assets. The permit certificate stays as it is and nothing is sent to the permit holder.

- Model: `src/main/resources/processmodels/application/tobacco-sales-closure.bpmn`
- Process type: `TOBACCO_SALES_CLOSURE` in `src/main/java/se/sundsvall/alkt/service/model/ProcessType.java`
- Integration test: `src/integration-test/java/apptest/TobaccoSalesClosureIT.java`

## Started by

Support Management posts an errand event to `POST /{municipalityId}/{namespace}/process/errand-events`
(`src/main/java/se/sundsvall/alkt/api/ProcessResource.java`). `src/main/java/se/sundsvall/alkt/service/ProcessService.java`
starts the process when all of these hold:

1. The event type is not `DELETE`.
2. Tenant `ALKT` has no instance of `tobacco-sales-closure` with the errand id as business key.
3. The event has `processKey` `tobacco-sales-closure` and `startAllowed` `true`.

An event without a process key, or with `startAllowed` `false`, starts nothing. A process key that has no value in
`ProcessType` gets a `422`.

The instance runs in tenant `ALKT` with the errand id as business key. It starts with the variables `municipalityId`,
`namespace`, `errandId` and `requestId` (`src/main/java/se/sundsvall/alkt/integration/operaton/mapper/OperatonMapper.java`).
When an instance of the errand already exists, the event is correlated as a message instead, see
[Messages and variables](#messages-and-variables).

## Phases and steps

The phases are subprocesses and run in this order. Each phase ends at a gate a case worker opens, except the decision
phase, which waits for the decision itself.

1. Registration (`registration_phase`)
   1. Create submission PDF (`CreateSubmissionPdfTask`). Renders the form of an errand from the e-service as a PDF and
      attaches it to the errand. An errand from another channel has no submission, so the step is skipped through the
      boundary event `No submission`. Both paths go on to step 2.
   2. Check permit (`CheckPermitTask`). Checks the permit the errand names, so a fault in it shows before the case
      worker handles the errand. A permit that has already expired passes.
   3. Gate `registration_completed`. Waits for the case worker to complete the registration.
2. Review (`review_phase`)
   1. Notify customer processing started (`NotifyCustomerTask`, input parameter `message` = `processing-started`).
      Writes the configured text to the external conversation of the errand. A failing notice is skipped through the
      boundary event `Notice skipped` once its retries are spent.
   2. Gate `review_completed`. Waits for the case worker to complete the review.
   3. Check case number (`CheckCaseNumberTask`). Sets `caseNumberAccepted`. An errand in Timrå needs a case number in the
      errand parameter `externalCaseRegistrationNumber`, an errand in Sundsvall needs none.
   4. Gateway `Case number accepted?`. `${caseNumberAccepted}` ends the phase. `${!caseNumberAccepted}` goes back to the
      gate in step 2, past the customer message, so the customer is told once.
3. Investigation (`investigation_phase`)
   1. Set complete at (`SetCompleteAtTask`). Writes the errand parameter `completeAt`, the day the process reached the
      step.
   2. Gate `investigation_completed`. Waits for the case worker to complete the investigation. This process creates no
      decision basis.
4. Decision (`decision_phase`)
   1. Check decision (`CheckDecisionTask`). Reads the completed decision in Support Management and sets
      `decisionOutcome`, `NONE` while there is none.
   2. Gateway `Decision outcome`:
      - `NONE`: event-based gateway `Await decision`. Either the message `decision_updated` or the timer `Every hour`
        (`PT1H`) takes the process back to step 1.
      - `APPROVAL` or `APPROVAL_WITH_CONDITIONS`: step 3. The flow is labelled `Permit granted` in the model.
      - `REJECTED`, `DISMISSED` or `INADMISSIBLE`: the phase ends and the permit stays as it is.
   3. Close asset (`CloseAssetTask`). Ends the permit in party-assets. The last day is the `validTo` of the decision,
      else the day it was decided, else today, and never later than the permit's own last day. A last day before today
      also sets the status `EXPIRED`. A permit that is already closed is left alone.
5. Follow up (`follow_up_phase`)
   1. Gate `follow_up_completed`. Waits for the case worker to complete the follow up.
6. Closure (`closure_phase`)
   1. Gate `closure_completed`. Waits for the case worker to close the errand.
7. Complete process (`CompleteProcessTask`). Reports the process as completed to Support Management. Then the process
   ends.

A rejected closure also passes Follow up and Closure before it completes.

Cancellation (`cancel_process_subprocess`) is an interrupting event subprocess. The message `process_cancelled` stops
the phase or step that runs, in any phase. Cancel process (`CancelProcessTask`) then reports the process as completed to
Support Management, and the process ends.

## Workers

Every class is in `src/main/java/se/sundsvall/alkt/businesslogic/worker/` and extends `AbstractTaskWorker`, which
reports each run to [support-management](../integrations/support-management.md). The table lists the integrations the
step itself calls.

|           Topic           |            Class            |                                                                                        Integrations                                                                                        |
|---------------------------|-----------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `CreateSubmissionPdfTask` | `CreateSubmissionPdfWorker` | [support-management](../integrations/support-management.md), [json-schema](../integrations/json-schema.md), [templating](../integrations/templating.md), [party](../integrations/party.md) |
| `CheckPermitTask`         | `CheckPermitWorker`         | [support-management](../integrations/support-management.md), [party-assets](../integrations/party-assets.md)                                                                               |
| `NotifyCustomerTask`      | `NotifyCustomerWorker`      | [support-management](../integrations/support-management.md)                                                                                                                                |
| `CheckCaseNumberTask`     | `CheckCaseNumberWorker`     | [support-management](../integrations/support-management.md)                                                                                                                                |
| `SetCompleteAtTask`       | `SetCompleteAtWorker`       | [support-management](../integrations/support-management.md)                                                                                                                                |
| `CheckDecisionTask`       | `CheckDecisionWorker`       | [support-management](../integrations/support-management.md)                                                                                                                                |
| `CloseAssetTask`          | `CloseAssetWorker`          | [support-management](../integrations/support-management.md), [party-assets](../integrations/party-assets.md)                                                                               |
| `CompleteProcessTask`     | `CompleteProcessWorker`     | [support-management](../integrations/support-management.md)                                                                                                                                |
| `CancelProcessTask`       | `CancelProcessWorker`       | [support-management](../integrations/support-management.md)                                                                                                                                |

## Messages and variables

All messages are correlated on the errand id as business key in tenant `ALKT`. `ProcessService` maps the event to a
message name.

|                                                       Message                                                       |                   Caught by                    |                                                          Sent when                                                           |
|---------------------------------------------------------------------------------------------------------------------|------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------|
| `registration_completed`, `review_completed`, `investigation_completed`, `follow_up_completed`, `closure_completed` | The gate of each phase                         | An event with `eventSubType` `SIGNAL` and the message name in `signalName`                                                   |
| `decision_updated`                                                                                                  | `await_decision_updated` in the decision phase | An event with `eventSubType` `DECISION`                                                                                      |
| `process_cancelled`                                                                                                 | The start of `cancel_process_subprocess`       | An event with `eventSubType` `SIGNAL` and `signalName` `process_cancelled`. It is correlated to every instance of the errand |

An event of any other sub type is correlated as `errandUpdated`, which no element of this model catches. The engine
answers `400` and the service logs it and goes on. A message that reaches no wait state is handled the same way.

The awaiting signals reported to Support Management are read from the message subscriptions of the instance.
`decision_updated` is left out of them, and `process_cancelled` is offered in every phase.

The model also defines the BPMN error `step_skipped`, which the boundary events of the skippable steps catch.

|                        Variable                        |             Set by              |                                 Read by                                 |
|--------------------------------------------------------|---------------------------------|-------------------------------------------------------------------------|
| `municipalityId`, `namespace`, `errandId`, `requestId` | The start                       | Every worker. `requestId` is the request id of the calls a worker makes |
| `message` (input parameter)                            | The model, `processing-started` | `NotifyCustomerWorker`, as the key under `customer-message.texts`       |
| `caseNumberAccepted`                                   | `CheckCaseNumberWorker`         | Gateway `Case number accepted?`                                         |
| `decisionOutcome`                                      | `CheckDecisionWorker`           | Gateway `Decision outcome`                                              |

Errand parameters in Support Management:

- `assetId` names the permit to end. Check permit and Close asset read it.
- `premisesMunicipalityId` decides between Sundsvall (`2281`) and Timrå (`2262`). Any other value raises an incident.
- `externalCaseRegistrationNumber` holds the case number of an errand in Timrå.
- `completeAt` is written by Set complete at.

The texts under `customer-message.texts` are set in the configuration of each environment, not in `src/main/resources/application.yaml`. A missing text makes `CustomerMessageService` throw `NonRetryableException`, and the step is skipped with a Slack alert.

## When a step fails

A worker fails by throwing. `src/main/java/se/sundsvall/alkt/businesslogic/handler/FailureHandler.java` retries the step
`camunda.worker.max.retries` times, `camunda.worker.retry.timeout` milliseconds apart, and then raises an incident. A
`NonRetryableException` raises the incident on the first attempt. Support Management sees the step as retrying and
then failed, and each incident is alerted to Slack through [messaging](../integrations/messaging.md). How tasks are
fetched, locked and failed is in [external-tasks](../operaton/external-tasks.md). The rules that hold for every
process are in [architecture](../architecture.md).

What is special in this process:

- Create submission PDF is skipped, not failed, for an errand whose channel is not `ESERVICE`. No alert goes out. An
  errand from the e-service without JSON parameters raises an incident.
- Check permit raises an incident when the permit the errand names is not one the process can end: no `assetId`, an
  `assetId` that is not an asset id, a permit of another permit holder or of another type, or a permit that is neither
  active nor expired.
- Notify customer never raises an incident. Once the retries are spent, or at once for a failure no retry can fix, the
  step is skipped through its boundary event and the skip is alerted to Slack.
- A missing case number in Timrå is not a failure. Check case number logs a rejection and the process goes back to the
  review gate. An errand without `premisesMunicipalityId` raises an incident.
- Check decision raises an incident for an outcome that is not one of the outcomes above. `PARTIAL_APPROVAL` is one of
  those, as a closure is granted whole or not at all.
- Close asset makes the same checks of the permit as Check permit. It also raises an incident when the last day would
  fall before the day the permit was issued.

A step on an incident gets one more attempt when Support Management sends an `UPDATE` event with `eventSubType`
`ERRAND`, `DECISION` or `PROCESS` for the errand.

A cancellation takes away the task that runs. The worker then finds the task gone, logs it and stops without reporting
a failure.
