# tobacco-sales-change

The process behind an application to change a permit to sell tobacco products. The errand names the permit in the errand
parameter `assetId`. The process drafts the decision from the change, changes the permit of type
`TobaccoSalesPermit` in party-assets once the decision approves it, and sends the new permit certificate to the permit
holder.

- Model: `src/main/resources/processmodels/application/tobacco-sales-change.bpmn`
- Process type: `TOBACCO_SALES_CHANGE` in `src/main/java/se/sundsvall/alkt/service/model/ProcessType.java`, with the
  change draft title `Ändring av tobakstillstånd`
- Integration test: `src/integration-test/java/apptest/TobaccoSalesChangeIT.java`

## Started by

Support Management posts an errand event to `POST /{municipalityId}/{namespace}/process/errand-events`
(`src/main/java/se/sundsvall/alkt/api/ProcessResource.java`). `src/main/java/se/sundsvall/alkt/service/ProcessService.java`
starts the process when all of these hold:

1. The event type is not `DELETE`.
2. Tenant `ALKT` has no instance of `tobacco-sales-change` with the errand id as business key.
3. The event has `processKey` `tobacco-sales-change` and `startAllowed` `true`.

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
   2. Create change draft (`CreateChangeDraftTask`). Checks the permit the errand names and drafts the decision in
      Support Management from the change the customer asks for, with the change draft title of the process type. The
      case worker completes the draft. When the errand already has a decision, the step takes it as the draft of an
      earlier attempt and writes nothing.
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
   2. Gate `investigation_completed`. Waits for the case worker to complete the investigation.
   3. Create decision basis (`CreateDecisionBasisTask`, input parameter `decisionBasisTemplate` =
      `tobacco-sales-change-decision-basis`). Renders the decision basis from the errand, its investigation, its statements and
      the permit the errand names, and attaches it to the errand as `Beslutsunderlag <case number>.pdf`.
4. Decision (`decision_phase`)
   1. Check decision (`CheckDecisionTask`). Reads the completed decision in Support Management and sets
      `decisionOutcome`, `NONE` while there is none.
   2. Gateway `Decision outcome`:
      - `NONE`: event-based gateway `Await decision`. Either the message `decision_updated` or the timer `Every hour`
        (`PT1H`) takes the process back to step 1.
      - `APPROVAL`, `APPROVAL_WITH_CONDITIONS` or `PARTIAL_APPROVAL`: the steps from 3 on.
      - `REJECTED`, `DISMISSED` or `INADMISSIBLE`: the phase ends and the permit stays as it is.
   3. Update asset (`UpdateAssetTask`). Puts the JSON parameter of the change decision on top of the one of the permit
      in party-assets, replaces its permit certificate and uploads a copy of the new certificate to the errand as
      `Tillståndsbevis <case number>.pdf`. party-assets keeps the earlier content as a revision.
   4. Gateway `Partial approval?`. `PARTIAL_APPROVAL` goes through steps 5 and 6. Every other outcome goes straight to
      step 7.
   5. Create partial approval document (`CreatePartialApprovalDocumentTask`). Compares the hours and the beverages in the
      application with the permit in party-assets, and renders what differs, the justification of the decision and how to
      appeal. Attaches the PDF to the errand as `Beslut om delvis bifall <case number>.pdf`. Why it runs after the permit is
      in [ADR 0001](../adr/0001-partial-approval-document-after-the-permit.md).
   6. Publish partial approval document (`PublishDocumentTask`, input parameters `message` = `partial-approval-decision` and
      `documentTitle` = `Beslut om delvis bifall`). Sends the document in the external conversation of the errand, which
      the customer reads on Mina sidor. It is not sent as digital mail or as a letter.
   7. Send permit certificate (`SendPermitCertificateTask`). Sends the certificate as digital mail when the permit holder
      has a reachable mailbox, and otherwise as a letter to the address on the errand.
   8. Publish permit certificate (`PublishDocumentTask`, input parameters `message` = `permit-certificate` and
      `documentTitle` = `Tillståndsbevis`). Sends the copy of the certificate on the errand in the same conversation.
5. Follow up (`follow_up_phase`)
   1. Gate `follow_up_completed`. Waits for the case worker to complete the follow up.
6. Closure (`closure_phase`)
   1. Gate `closure_completed`. Waits for the case worker to close the errand.
7. Complete process (`CompleteProcessTask`). Reports the process as completed to Support Management. Then the process
   ends.

A rejected application also passes Follow up and Closure before it completes.

Cancellation (`cancel_process_subprocess`) is an interrupting event subprocess. The message `process_cancelled` stops
the phase or step that runs, in any phase. Cancel process (`CancelProcessTask`) then reports the process as completed to
Support Management, and the process ends.

## Workers

Every class is in `src/main/java/se/sundsvall/alkt/businesslogic/worker/` and extends `AbstractTaskWorker`, which
reports each run to [support-management](../integrations/support-management.md). The table lists the integrations the
step itself calls.

|                Topic                |                 Class                 |                                                                                                                                     Integrations                                                                                                                                     |
|-------------------------------------|---------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `CreateSubmissionPdfTask`           | `CreateSubmissionPdfWorker`           | [support-management](../integrations/support-management.md), [json-schema](../integrations/json-schema.md), [templating](../integrations/templating.md), [party](../integrations/party.md)                                                                                           |
| `CreateChangeDraftTask`             | `CreateChangeDraftWorker`             | [support-management](../integrations/support-management.md), [party-assets](../integrations/party-assets.md)                                                                                                                                                                         |
| `NotifyCustomerTask`                | `NotifyCustomerWorker`                | [support-management](../integrations/support-management.md)                                                                                                                                                                                                                          |
| `CheckCaseNumberTask`               | `CheckCaseNumberWorker`               | [support-management](../integrations/support-management.md)                                                                                                                                                                                                                          |
| `SetCompleteAtTask`                 | `SetCompleteAtWorker`                 | [support-management](../integrations/support-management.md)                                                                                                                                                                                                                          |
| `CreateDecisionBasisTask`           | `CreateDecisionBasisWorker`           | [support-management](../integrations/support-management.md), [templating](../integrations/templating.md), [party](../integrations/party.md), [json-schema](../integrations/json-schema.md), [employee](../integrations/employee.md), [party-assets](../integrations/party-assets.md) |
| `CheckDecisionTask`                 | `CheckDecisionWorker`                 | [support-management](../integrations/support-management.md)                                                                                                                                                                                                                          |
| `UpdateAssetTask`                   | `UpdateAssetWorker`                   | [support-management](../integrations/support-management.md), [party-assets](../integrations/party-assets.md), [templating](../integrations/templating.md)                                                                                                                            |
| `CreatePartialApprovalDocumentTask` | `CreatePartialApprovalDocumentWorker` | [support-management](../integrations/support-management.md), [party-assets](../integrations/party-assets.md), [templating](../integrations/templating.md)                                                                                                                            |
| `PublishDocumentTask`               | `PublishDocumentWorker`               | [support-management](../integrations/support-management.md)                                                                                                                                                                                                                          |
| `SendPermitCertificateTask`         | `SendPermitCertificateWorker`         | [support-management](../integrations/support-management.md), [party-assets](../integrations/party-assets.md), [messaging](../integrations/messaging.md)                                                                                                                              |
| `CompleteProcessTask`               | `CompleteProcessWorker`               | [support-management](../integrations/support-management.md)                                                                                                                                                                                                                          |
| `CancelProcessTask`                 | `CancelProcessWorker`                 | [support-management](../integrations/support-management.md)                                                                                                                                                                                                                          |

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

|                        Variable                        |                      Set by                      |                                                  Read by                                                  |
|--------------------------------------------------------|--------------------------------------------------|-----------------------------------------------------------------------------------------------------------|
| `municipalityId`, `namespace`, `errandId`, `requestId` | The start                                        | Every worker. `requestId` is the request id of the calls a worker makes                                   |
| `message` (input parameter)                            | The model, `processing-started`                  | `NotifyCustomerWorker`, as the key under `customer-message.texts`                                         |
| `message`, `documentTitle` (input parameters)          | The model, in the two publish steps              | `PublishDocumentWorker`, as the key under `customer-message.texts` and the title of the PDF on the errand |
| `decisionBasisTemplate` (input parameter)              | The model, `tobacco-sales-change-decision-basis` | `CreateDecisionBasisWorker`, as the template in templating                                                |
| `caseNumberAccepted`                                   | `CheckCaseNumberWorker`                          | Gateway `Case number accepted?`                                                                           |
| `decisionOutcome`                                      | `CheckDecisionWorker`                            | Gateways `Decision outcome` and `Partial approval?`                                                       |
| `assetId`                                              | `UpdateAssetWorker`                              | `CreatePartialApprovalDocumentWorker`, `SendPermitCertificateWorker`                                      |

Errand parameters in Support Management:

- `assetId` names the permit to change. Create change draft, Create decision basis and Update asset read it.
- `premisesMunicipalityId` decides between Sundsvall (`2281`) and Timrå (`2262`). Any other value raises an incident.
- `externalCaseRegistrationNumber` holds the case number of an errand in Timrå.
- `completeAt` is written by Set complete at.
- `permitCertificateDelivery` is written by Send permit certificate. It holds `PENDING` during the send, then the channel
  and the message id.

The texts under `customer-message.texts` are set in the configuration of each environment, not in `src/main/resources/application.yaml`. A missing text makes `CustomerMessageService` throw `NonRetryableException`. Notify customer is then skipped with a Slack alert, while the publish steps raise an incident. An environment without the text `permit-certificate` therefore stops every granted application, after the certificate has gone out as mail.

The letters under `permit-certificate.letters` are set in the configuration of each environment. `PermitCertificateLetterCheck` stops the service at startup when a process that sends the permit certificate has no letter.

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
- Create change draft raises an incident when the permit the errand names is not one the process can change: no
  `assetId`, an `assetId` that is not an asset id, a permit of another permit holder or of another type, a permit that
  is not active, or one without its JSON parameter.
- Notify customer never raises an incident. Once the retries are spent, or at once for a failure no retry can fix, the
  step is skipped through its boundary event and the skip is alerted to Slack.
- A missing case number in Timrå is not a failure. Check case number logs a rejection and the process goes back to the
  review gate. An errand without `premisesMunicipalityId` raises an incident.
- Create decision basis raises an incident when the errand has no investigation that is not cancelled, or more than one,
  when it has no assigned case worker, or when an errand in Timrå has no case number.
- Check decision raises an incident for an outcome that is not one of the outcomes above.
- Update asset makes the same checks of the permit as Create change draft. It also raises an incident when the decision
  is valid to a date that has passed.
- Create partial approval document raises an incident when the decision has no justification, or when the permit has no
  JSON parameter to compare with. Without any difference in hours or beverages the document is still made, and tells only
  the justification and how to appeal.
- Publish partial approval document and Publish permit certificate are never skipped. They raise an incident when the PDF
  is not on the errand. A rerun finds the message in the conversation by its text and does not send it again.
- Send permit certificate raises an incident when `permitCertificateDelivery` already holds `PENDING`, which means an
  earlier attempt does not know whether the certificate went out. The incident message says how to set or remove the
  parameter. It also raises one when the permit holder has neither a reachable mailbox nor a complete name and address.

A step on an incident gets one more attempt when Support Management sends an `UPDATE` event with `eventSubType`
`ERRAND`, `DECISION` or `PROCESS` for the errand.

A cancellation takes away the task that runs. The worker then finds the task gone, logs it and stops without reporting
a failure.
