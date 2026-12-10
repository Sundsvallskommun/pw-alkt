# catering-occasion

The process behind a notification of a catering occasion. The model is
`src/main/resources/processmodels/notification/catering-occasion.bpmn`, named `PROCESS Catering occasion`. It is deployed in tenant `ALKT` under the
deployment name `Alkt processes` (`src/main/resources/application.yaml`). In
`src/main/java/se/sundsvall/alkt/service/model/ProcessType.java` the key is `CATERING_OCCASION`, with asset type
`CateringOccasionNotification` and the decision title `Anmälan om cateringtillfälle`.

## Started by

Support Management posts an errand event to `POST /{municipalityId}/{namespace}/process/errand-events`
(`src/main/java/se/sundsvall/alkt/api/ProcessResource.java`, see [architecture](../architecture.md)).
`src/main/java/se/sundsvall/alkt/service/ProcessService.java` starts an instance when all of these hold:

1. The event type is `CREATE` or `UPDATE`.
2. The engine has no running instance of `catering-occasion` for the errand in tenant `ALKT`.
3. The event carries `processKey` `catering-occasion`.
4. The event carries `startAllowed` `true`.

The instance gets the errand id as business key and the variables `municipalityId`, `namespace`, `errandId` and
`requestId` (`src/main/java/se/sundsvall/alkt/integration/operaton/mapper/OperatonMapper.java`). The service then
reports the wait state of the new instance to Support Management. A `DELETE` event on the errand deletes every
instance of it in tenant `ALKT`, this one included.

## Phases and steps

Each phase is a subprocess. A gate is a message catch event. A case worker opens it in the user interface, and
Support Management sends that as an event with `eventSubType` `SIGNAL` and the message name in `signalName`. The model
has no timers.

1. **Registration** (`registration_phase`)
   1. Create submission PDF (`external_task_create_submission_pdf`). For an errand with channel `ESERVICE`, the step
      renders the first JSON parameter of the errand with template `alkt.form-pdf` version `1.0` and attaches the PDF to
      the errand. An attachment with the same file name already on the errand counts as done. For any other channel the
      step is skipped, and the boundary event `boundary_create_submission_pdf_skipped` (error code `step_skipped`) takes
      the process to the gate below.
   2. Gate `registration_completed` (`await_registration_completed`). Only the skip above leads here, so only an errand
      a case worker created waits for it.
   3. Check case number required (`external_task_check_case_number_required`). Sets `caseNumberRequired` to `true`
      when the errand parameter `premisesMunicipalityId` is `2262` (Timrå), else `false`.
2. **Review** (`review_phase`)
   1. Notify customer notification received (`external_task_notify_notification_received`, input parameter `message`
      = `notification-received`). Posts the configured text in the external conversation of the errand. Skippable
      through `boundary_notify_notification_received_skipped`.
   2. Gateway `gateway_case_number_required`. `${!caseNumberRequired}` ends the phase. `${caseNumberRequired}` goes to
      the gate.
   3. Gate `review_completed` (`await_review_completed`).
   4. Check case number (`external_task_check_case_number`). Sets `caseNumberAccepted` to `false` when the errand
      parameter `externalCaseRegistrationNumber` is missing, and writes a rejected entry in the activity log. Sets it to
      `true` otherwise.
   5. Gateway `gateway_case_number_accepted`. `${caseNumberAccepted}` ends the phase. `${!caseNumberAccepted}` goes
      back to the gate in step 3.
3. **Investigation** (`investigation_phase`). No steps. The phase starts and ends at once.
4. **Decision** (`decision_phase`)
   1. Create decision (`external_task_create_decision`). Writes an automatic decision titled `Anmälan om cateringtillfälle` as a draft,
      links every attachment of the errand except the submission PDF, and completes it. A rerun picks up the draft an
      earlier attempt left. A completed decision already on the errand is kept as it is and no new one is written.
      The input parameter `validToParameter` = `occasionEndDate` names the errand parameter with the last day of the
      occasion. The decision, and so the asset, ends on that date.
   2. Create asset (`external_task_create_asset`). Creates an asset of type `CateringOccasionNotification` in party-assets for the
      stakeholder with role `PRIMARY`, built from the form JSON parameter of the errand and the completed decision. It
      adds the decision attachments to the draft asset and activates it, then sets `assetId`. A rerun finds the asset by
      permit holder and decision id instead of creating a second one.
   3. Notify customer notification registered (`external_task_notify_notification_registered`, input parameter
      `message` = `notification-registered`). Skippable through `boundary_notify_notification_registered_skipped`.
5. **Follow up** (`follow_up_phase`)
   1. Gate `follow_up_completed` (`await_follow_up_completed`).
6. **Closure** (`closure_phase`)
   1. Gate `closure_completed` (`await_closure_completed`).
7. Complete process (`external_task_complete_process`), outside any phase. Reports the process as `COMPLETED`.
8. End process (`end_process`).

**Cancellation.** The event subprocess `cancel_process_subprocess` starts on the message `process_cancelled` in any
phase and interrupts the step or gate that is active. It runs Cancel process (`external_task_cancel_process`), which
reports the process as `COMPLETED`, and ends.

## Workers

Every worker below also reports `RUNNING`, its result and the next wait state to Support Management through
`src/main/java/se/sundsvall/alkt/service/ProcessReportService.java`. The integrations column lists the calls the step
itself makes. How tasks are fetched and locked is in [external tasks](../operaton/external-tasks.md).

|             Topic             |                                           Class                                           |                                                                                   Integrations it calls                                                                                    |
|-------------------------------|-------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `CreateSubmissionPdfTask`     | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CreateSubmissionPdfWorker.java`     | [support-management](../integrations/support-management.md), [json-schema](../integrations/json-schema.md), [party](../integrations/party.md), [templating](../integrations/templating.md) |
| `CheckCaseNumberRequiredTask` | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CheckCaseNumberRequiredWorker.java` | [support-management](../integrations/support-management.md)                                                                                                                                |
| `NotifyCustomerTask`          | `src/main/java/se/sundsvall/alkt/businesslogic/worker/NotifyCustomerWorker.java`          | [support-management](../integrations/support-management.md)                                                                                                                                |
| `CheckCaseNumberTask`         | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CheckCaseNumberWorker.java`         | [support-management](../integrations/support-management.md)                                                                                                                                |
| `CreateDecisionTask`          | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CreateDecisionWorker.java`          | [support-management](../integrations/support-management.md)                                                                                                                                |
| `CreateAssetTask`             | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CreateAssetWorker.java`             | [support-management](../integrations/support-management.md), [party-assets](../integrations/party-assets.md)                                                                               |
| `CompleteProcessTask`         | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CompleteProcessWorker.java`         | [support-management](../integrations/support-management.md), the report only                                                                                                               |
| `CancelProcessTask`           | `src/main/java/se/sundsvall/alkt/businesslogic/worker/CancelProcessWorker.java`           | [support-management](../integrations/support-management.md), the report only                                                                                                               |

## Messages and variables

|         Message          |                    Kind                    |                                   Where                                   |
|--------------------------|--------------------------------------------|---------------------------------------------------------------------------|
| `registration_completed` | Gate                                       | Registration                                                              |
| `review_completed`       | Gate                                       | Review                                                                    |
| `follow_up_completed`    | Gate                                       | Follow up                                                                 |
| `closure_completed`      | Gate                                       | Closure                                                                   |
| `process_cancelled`      | Start of the cancellation event subprocess | Any phase. `OperatonMapper` correlates it to every instance of the errand |

`ProcessService` correlates `decision_updated` for an event with `eventSubType` `DECISION` and `errandUpdated` for
other non-signal events. This model waits for neither, so the engine answers 400 and the service logs it and moves on.
An `UPDATE` event with `eventSubType` `ERRAND`, `DECISION` or `PROCESS` also gives every external task of the instance
that has no retries left one more attempt.

|                        Variable                        |                             Set by                              |                                            Read by                                            |
|--------------------------------------------------------|-----------------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| `municipalityId`, `namespace`, `errandId`, `requestId` | The start, see above                                            | Every worker                                                                                  |
| `caseNumberRequired`                                   | `CheckCaseNumberRequiredWorker`                                 | `gateway_case_number_required`                                                                |
| `caseNumberAccepted`                                   | `CheckCaseNumberWorker`                                         | `gateway_case_number_accepted`                                                                |
| `assetId`                                              | `CreateAssetWorker`                                             | Nothing in this model                                                                         |
| `message` (input parameter)                            | The model: `notification-received` or `notification-registered` | `NotifyCustomerWorker`, as the key under `customer-message.texts`                             |
| `validToParameter` (input parameter)                   | The model: `occasionEndDate`                                    | `CreateDecisionWorker`, as the name of the errand parameter with the last day of the decision |

The texts under `customer-message.texts` are set in the configuration of each environment, not in `src/main/resources/application.yaml`. A missing text makes `CustomerMessageService` throw `NonRetryableException`, and the step is skipped with a Slack alert.

## When a step fails

A worker signals failure by throwing. Retries, incidents and the Slack alert are described in
[external tasks](../operaton/external-tasks.md) and [architecture](../architecture.md). The failures this model adds:

|            Step            |                                                       Failure                                                        |                                                                    Result                                                                     |
|----------------------------|----------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------|
| Create submission PDF      | The errand did not come in through the e-service                                                                     | Skipped through `step_skipped`, no alert. The process waits at `registration_completed`                                                       |
| Create submission PDF      | An errand from the e-service has no JSON parameters                                                                  | Incident at once                                                                                                                              |
| Check case number required | The errand has no `premisesMunicipalityId`                                                                           | Incident at once                                                                                                                              |
| Notify customer (both)     | Retries spent, or a failure no retry can fix, such as no `message` input parameter or no text configured for it      | Skipped through `step_skipped`, logged as skipped and alerted on Slack through [messaging](../integrations/messaging.md). The process goes on |
| Check case number          | `externalCaseRegistrationNumber` is missing                                                                          | Not a failure. A rejected entry in the activity log, and the process goes back to `review_completed`                                          |
| Create decision            | The errand has a decision pw-alkt did not make and none is completed                                                 | Incident at once                                                                                                                              |
| Create decision            | The errand has no stakeholder with role `PRIMARY`                                                                    | Incident at once                                                                                                                              |
| Create decision            | `occasionEndDate` is missing, not a date on the form `yyyy-MM-dd`, or not after today                                | Incident at once                                                                                                                              |
| Create asset               | The completed decision has an outcome other than `APPROVAL` or `APPROVAL_WITH_CONDITIONS`                            | Retried, then incident                                                                                                                        |
| Create asset               | No permit holder, no form JSON parameter, an existing asset of another type, or a decision `validTo` not after today | Incident at once                                                                                                                              |
| Create asset               | The draft asset cannot be completed                                                                                  | The draft is removed again, then the failure goes on as retried or as incident by its kind                                                    |

