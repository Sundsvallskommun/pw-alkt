# Architecture

pw-alkt runs the processes of the alcohol and tobacco unit (ALKT) in a shared Operaton engine. Support Management owns
the errand: its data, decisions, attachments and status. pw-alkt owns the process behind it. Support Management sends
an event when an errand changes, pw-alkt starts or moves the process, and the workers do the steps and report each step
back to the errand.

## Who it talks to

|       System       |                                                  What for                                                   |                         Document                         |
|--------------------|-------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| Support Management | Sends errand events. Errands, decisions, investigations, conversations and the process report on the errand | [support-management](integrations/support-management.md) |
| Operaton           | Runs the models. Deployment, start, message correlation, external tasks                                     | [operaton/](operaton/external-tasks.md)                  |
| party-assets       | Permits as assets, and drafts of changes                                                                    | [party-assets](integrations/party-assets.md)             |
| licensed-business  | Addresses and restaurant numbers                                                                            | [licensed-business](integrations/licensed-business.md)   |
| templating         | PDFs: decision basis, decision, permit certificate, protocol, submission                                    | [templating](integrations/templating.md)                 |
| json-schema        | The schemas the JSON parameters are written by                                                              | [json-schema](integrations/json-schema.md)               |
| messaging          | Digital mail to the customer, and Slack alerts                                                              | [messaging](integrations/messaging.md)                   |
| party              | Legal id of a party                                                                                         | [party](integrations/party.md)                           |
| employee           | The case worker's details                                                                                   | [employee](integrations/employee.md)                     |

## Endpoints

|                      Method and path                       |                                                                          What it does                                                                           |
|------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `POST /{municipalityId}/{namespace}/process/errand-events` | Takes an errand event from Support Management and acts on it, see below. Answers 202 when handled or ignored, 422 when the process key matches no process type. |

`ProcessService.handleErrandEvent` decides what an event does:

1. `DELETE` deletes every process instance of the errand.
2. No running instance of the event's process key: starts the process, if the event has a process key and
   `startAllowed` is set. A key with no value in `ProcessType` gives 422. The wait state the new process stands in is
   reported to the errand.
3. A running instance: correlates a message to it. Subtype `SIGNAL` sends the event's `signalName`, `DECISION` sends
   the decision-updated message and anything else the errand-updated message (`Constants`). A message that matches no
   wait state (400 from the engine) is logged and dropped. Otherwise the new wait state is reported to the errand.
4. An `UPDATE` with subtype `ERRAND`, `DECISION` or `PROCESS` also gives each task on an incident one more attempt.

Request and response fields are in the OpenAPI specification.

## Layers

| Package under `se.sundsvall.alkt` |                                                          Holds                                                           |
|-----------------------------------|--------------------------------------------------------------------------------------------------------------------------|
| `api`                             | `ProcessResource` and the event model                                                                                    |
| `businesslogic.worker`            | One worker per external task topic, all on `AbstractTaskWorker`                                                          |
| `businesslogic.handler`           | `FailureHandler`: retries, incidents, skipped steps, alerts                                                              |
| `service`                         | What a step does: assets, decisions, documents, messages, restaurant numbers, the process report and log, reconciliation |
| `service.model`                   | `ProcessType`, reports and other internal models                                                                         |
| `integration.<name>`              | One Feign client, integration class, configuration and mappers per external system                                       |
| `integration.operaton`            | The engine client, deployment, subscriptions, backoff and the cache of deployed models                                   |
| `configuration`                   | Properties classes and the clock                                                                                         |
| `exception`                       | `NonRetryableException` and `StepSkippedException`                                                                       |
| `util`                            | `FailureDescription`, JSON helpers, multipart helpers                                                                    |

## Rules across the service

### Reporting to the errand

Every step reports to the process row on the errand in Support Management through `ProcessReportService`: started,
done, retrying, failed or the wait state it moved to. Each report can add an entry to the activity log, written by
`ProcessLog`. The text a case worker reads comes from `process-log` in configuration, then from the element's name in
the model, then from its id. `ProcessModelCache` reads names and phases from the deployed XML.

The buttons a case worker sees (awaiting signals) are read from the engine's message subscriptions where the process
waits. A gate in a model is a named message catch event, so a new gate needs no Java change.

A report that fails never fails the step, except a 412, see [external-tasks.md](operaton/external-tasks.md#running-a-task).

### When a step fails

The engine retries, then raises an incident, and Slack gets an alert. A failure a retry cannot fix raises the incident
at once. A step with nothing to do throws `step_skipped`, which the model catches. The details are in
[external-tasks.md](operaton/external-tasks.md#when-a-task-fails).

### What a failure message holds

`FailureDescription` turns an exception into the message for the incident, the log entry and the alert. It keeps the
kind of failure, the HTTP status and the service. It leaves out the text of another service's response, since there is
no telling what it holds. Two exceptions are kept, since they are what the case worker needs to fix the errand:

- the name of a template parameter templating reports missing,
- the schema paths and rules a JSON parameter breaks when party-assets refuses it with 400.

Log lines run every value from outside through `sanitizeForLogging`.

### Reconciliation

Two processes in `processmodels/reconciliation/` run on timers: `process-reconciliation` every five minutes and
`process-reconciliation-nightly` at 03:02. Both run `ReconcileProcessesWorker`, which calls
`ProcessReconciliationService.reconcile`. It tells Support Management what no step could report: an incident that
stands, or an instance that ended or was deleted. The windows are `reconciliation.lookback` and
`reconciliation.nightly-lookback`. See [process-reconciliation](processes/process-reconciliation.md).

### Decision outcomes

The outcome a case worker sets on the decision drives the gateways in the models. The values are in `Constants`, and
`DecisionOutcomeGatewayTest` checks that every model with a decision gateway agrees with them.

`PARTIAL_APPROVAL` grants a permit that differs from what the applicant asked for. It takes the same way to the permit as
an approval, and the customer also gets a document on what differs. Only `alcohol-serving` and
`alcohol-serving-addition` know it. A tobacco permit, a change and a closure are granted whole or not at all.
