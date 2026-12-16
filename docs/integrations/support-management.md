# support-management

Support Management owns the errand. pw-alkt reads the errand and what hangs on it, writes the results of its steps back
to it, and reports the state of every process instance and its activity log on the errand. Support Management also
sends the errand events that start and move the processes; that inbound endpoint is described in
[architecture](../architecture.md).

## Used by

Every worker reports through `src/main/java/se/sundsvall/alkt/service/ProcessReportService.java` (from
`src/main/java/se/sundsvall/alkt/businesslogic/worker/AbstractTaskWorker.java`), and so does
`src/main/java/se/sundsvall/alkt/businesslogic/handler/FailureHandler.java` when a step fails. The other callers are
services behind specific topics. The process files list which processes run each topic.

|             Class              |                                                                                  Called from                                                                                  |                                             What it uses Support Management for                                             |
|--------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------|
| `ProcessReportService`         | every worker, `FailureHandler`, `ProcessService`, `ProcessReconciliationService`                                                                                              | process state reports, and the process rows to tell whether a phase was entered                                             |
| `ProcessReconciliationService` | `ReconcileProcessesTask` ([process-reconciliation](../processes/process-reconciliation.md), [process-reconciliation-nightly](../processes/process-reconciliation-nightly.md)) | the process rows of an errand, to see what is already reported                                                              |
| `DecisionService`              | `CheckDecisionTask`, `CreateDecisionTask`, `CreateChangeDraftTask`                                                                                                            | reads decisions, creates and completes the automatic decision, creates the change draft                                     |
| `AssetService`                 | `CreateAssetTask`, `UpdateAssetTask`, `CheckPermitTask`, `CloseAssetTask`                                                                                                     | reads the errand, its form and the decision's JSON parameter, copies decision attachments, uploads the certificate          |
| `RestaurantNumberService`      | `ResolveRestaurantNumberTask`, `FindRestaurantNumberTask`, `AssignRestaurantNumberTask`                                                                                       | reads the decision's JSON parameter and writes the new restaurant number back to it                                         |
| `DecisionBasisService`         | `CreateDecisionBasisTask`                                                                                                                                                     | reads investigations, statements and outcome names, uploads the decision basis                                              |
| `SubmissionPdfService`         | `CreateSubmissionPdfTask`                                                                                                                                                     | reads the errand, uploads the submission PDF                                                                                |
| `InspectionProtocolService`    | `CreateProtocolTask`                                                                                                                                                          | reads the investigation and its answers, uploads the inspection protocol                                                    |
| `ActionErrandService`          | `CreateActionErrandTask`                                                                                                                                                      | finds or creates the action errand                                                                                          |
| `ErrandService`                | `CheckCaseNumberTask`, `CheckCaseNumberRequiredTask`, `SetCompleteAtTask`                                                                                                     | reads the errand, writes `completeAt`                                                                                       |
| `CustomerMessageService`       | `NotifyCustomerTask`, `PublishDocumentTask`                                                                                                                                   | finds or creates the conversation and posts the message to the customer, with a PDF on the errand for `PublishDocumentTask` |
| `PartialApprovalService`       | `CreatePartialApprovalDocumentTask`                                                                                                                                           | reads the errand and the decision, uploads the partial approval document                                                    |
| `PermitCertificateService`     | `SendPermitCertificateTask`                                                                                                                                                   | reads the permit holder, writes the delivery marker `permitCertificateDelivery`                                             |

All classes are in `src/main/java/se/sundsvall/alkt/service/`.

## Calls

Paths are relative to `integration.support-management.url`. Every path starts with `/{municipalityId}/{namespace}`,
left out below.

|                                         Method and path                                         |                                                      Used for                                                       |
|-------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------|
| `GET /errands/{errandId}`                                                                       | the errand: parameters, stakeholders, measures, assigned user, version                                              |
| `PATCH /errands/{errandId}/parameters`                                                          | replaces the errand parameters, with the errand version in `If-Match`                                               |
| `PUT /errands/{errandId}/processes/{processInstanceId}`                                         | the state report of a process instance, with activity log entries                                                   |
| `GET /errands/{errandId}/processes`                                                             | the process rows of the errand                                                                                      |
| `GET /errands/{errandId}/attachments`                                                           | the attachment list, used to find a PDF an earlier attempt uploaded or one to send to the customer                  |
| `GET /errands/{errandId}/attachments/{attachmentId}`                                            | the content of a decision attachment, copied to party-assets                                                        |
| `POST /errands/{errandId}/attachments`                                                          | uploads a PDF (multipart part `errandAttachment`)                                                                   |
| `GET /errands/{errandId}/decisions`                                                             | the decisions of the errand                                                                                         |
| `POST /errands/{errandId}/decisions`                                                            | creates the automatic decision or the change draft                                                                  |
| `PATCH /errands/{errandId}/decisions/{decisionId}`                                              | completes the automatic decision                                                                                    |
| `POST /errands/{errandId}/decisions/{decisionId}/attachments/{attachmentId}`                    | links an errand attachment to the decision                                                                          |
| `GET /errands/{errandId}/decisions/{decisionId}/json-parameters/{key}`                          | the JSON parameter of the decision, which the permit is built from                                                  |
| `PUT /errands/{errandId}/decisions/{decisionId}/json-parameters/{key}`                          | writes the new restaurant number into it, with its version in `If-Match`                                            |
| `GET /errands/{errandId}/investigations`                                                        | the investigations of the errand                                                                                    |
| `GET /errands/{errandId}/investigations/{investigationId}/json-parameters/{key}`                | the answers of the inspection protocol                                                                              |
| `GET /errands/{errandId}/investigations/{investigationId}/sections/{sectionId}/json-parameters` | the premises section of the investigation, for the decision basis                                                   |
| `GET /errands/{errandId}/statements`                                                            | the statements, for the decision basis                                                                              |
| `GET /metadata/decisionoutcomes`                                                                | display names of the decision outcomes                                                                              |
| `GET /metadata/statementoutcomes`                                                               | display names of the statement outcomes                                                                             |
| `GET /errands/{errandId}/communication/conversations`                                           | finds the conversation with the customer                                                                            |
| `POST /errands/{errandId}/communication/conversations`                                          | creates it                                                                                                          |
| `GET /errands/{errandId}/communication/conversations/{conversationId}/messages`                 | reads its messages, so a rerun does not post twice                                                                  |
| `POST /errands/{errandId}/communication/conversations/{conversationId}/messages`                | posts the message (multipart part `message`, written as JSON), with the errand attachments named in `attachmentIds` |
| `GET /errands?filter=...`                                                                       | finds the action errand by the external tag `inspectionErrandId`                                                    |
| `POST /errands?referredFrom=...`                                                                | creates the action errand with a relation to the inspection errand                                                  |

## Authentication

OAuth2 client credentials through the registration `support-management` in `spring.security.oauth2.client`. The token
URI, client id and secret come from `config.support-management.token-uri`, `.client-id` and `.client-secret`. The
dept44 interceptor (`withRetryableOAuth2InterceptorForClientRegistration`) adds a `device_<uuid>` scope.

## Code and configuration

- Client: `src/main/java/se/sundsvall/alkt/integration/supportmanagement/SupportManagementClient.java`.
- Wrapper: `src/main/java/se/sundsvall/alkt/integration/supportmanagement/SupportManagementIntegration.java`.
- Mappers: `src/main/java/se/sundsvall/alkt/integration/supportmanagement/mapper/`.
- Feign setup: `src/main/java/se/sundsvall/alkt/integration/supportmanagement/configuration/SupportManagementConfiguration.java`.
- Specification: `src/main/resources/integrations/support-management.yaml` (version 18.4), generated into
  `generated.se.sundsvall.supportmanagement`.
- `integration.support-management.url`, `connectTimeout` 5 s, `readTimeout` 20 s in `application.yaml`.
- Circuit breaker `support-management`. It ignores `ClientProblem`, so only 5xx answers and calls without an answer
  count. The thresholds are the dept44 defaults: it opens at 50 % failures over the last 10 calls (at least 5) and stays
  open 10 s.
- Every request carries `X-Request-Group-Id` (the current request id; in a step, the one the process instance was
  started with) and
  `X-Sent-By: pw-alkt; type=processEngine`.

## Behaviour worth knowing

- The error decoder keeps 404, 409 and 412 as they are. Every other error status reaches the caller as 502 Bad Gateway.
  The description in the activity log and the incident still names the remote status, never the response text
  (`src/main/java/se/sundsvall/alkt/util/FailureDescription.java`).
- A failed state report never fails a step: `AbstractTaskWorker` and `FailureHandler` log it and go on. The exception is
  a 412 while a step runs. It propagates, and the step runs again on a fresh read of the errand.
- `ProcessReconciliationService` does not retry a report that fails with 404 (errand gone) or 409 (refused for good).
- `PATCH .../parameters` replaces every parameter of the errand, so the callers send back the parameters they read,
  with the version in `If-Match`. A change made since the read fails with 412 and the step reruns. The same holds for
  the decision's JSON parameter.
- Every write to the errand sends `X-Trigger-Process: false`, which the specification describes as keeping the write
  from waking the process that made it. The state report and the creation of the action errand send no such header.
- `X-Sent-By` names `pw-alkt`, the value of `PROCESS_SERVICE` in `src/main/java/se/sundsvall/alkt/Constants.java`. The
  process consumer configured for the namespace in Support Management must match it, or the reports are refused.
- A missing JSON parameter (404) on a decision or an investigation, or one without a value, fails the step without
  retry. The case worker writes those, so a retry does not fix them.
- Ids of created decisions, attachments, conversations and errands are read from the `Location` header. A create
  answered without one fails as 502 and is retried.
- A `GET` of the errand without a body, or an attachment download without content, fails as 502 and is retried.
- The submission PDF, the decision basis, the partial approval document and the inspection protocol are looked up by file name before they are
  rendered, so a rerun does not upload a second copy. The action errand is found again by its external tag.
- TODO: the namespace setup in Support Management (status `NEW`, decision outcomes, label of the action errand) is
  listed in `README.md` but cannot be checked from the code.

