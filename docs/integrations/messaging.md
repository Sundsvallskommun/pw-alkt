# messaging

pw-alkt uses messaging for two things: it posts an alert to Slack when a step stops on an incident or is skipped after
failing, and it sends the permit certificate to the permit holder as digital mail or as a letter.

## Used by

|                                    Class                                    |                                           Called from                                           |                     What it sends                      |
|-----------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------|--------------------------------------------------------|
| `src/main/java/se/sundsvall/alkt/businesslogic/handler/FailureHandler.java` | every worker, when a step stops on an incident or a skippable step is skipped because it failed | a Slack message                                        |
| `src/main/java/se/sundsvall/alkt/service/PermitCertificateService.java`     | `SendPermitCertificateTask`                                                                     | the permit certificate, as digital mail or as a letter |

`SendPermitCertificateTask` runs in [alcohol-serving](../processes/alcohol-serving.md),
[alcohol-serving-addition](../processes/alcohol-serving-addition.md),
[alcohol-serving-change](../processes/alcohol-serving-change.md), [tobacco-sales](../processes/tobacco-sales.md) and
[tobacco-sales-change](../processes/tobacco-sales-change.md).

## Calls

|                            Method and path                             |                                                Used for                                                 |
|------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------|
| `POST /{municipalityId}/slack`                                         | the alert. The body carries the Slack token, the channel and the message.                               |
| `POST /{municipalityId}/{organizationNumber}/mailboxes`                | whether the permit holder (by party id) has a reachable digital mailbox                                 |
| `POST /{municipalityId}/{organizationNumber}/digital-mail?async=false` | the certificate as digital mail, with the subject and body of the process's letter and the support info |
| `POST /{municipalityId}/snail-mail?batchId=`                           | the certificate as a letter to the permit holder's address, in a batch of its own                       |
| `POST /{municipalityId}/snail-mail/batch/{batchId}`                    | sends that batch off at once                                                                            |

`organizationNumber` is the sender, `permit-certificate.organization-number`. The alert goes to the municipality of the
process instance.

## Authentication

OAuth2 client credentials through the registration `messaging` in `spring.security.oauth2.client`. The token URI,
client id and secret come from `config.messaging.token-uri`, `.client-id` and `.client-secret`. The dept44 interceptor
(`withRetryableOAuth2InterceptorForClientRegistration`) adds a `device_<uuid>` scope.

The Slack token is separate: `integration.messaging.slack.token` (from `config.messaging.slack.token`), sent in the
request body.

## Code and configuration

- Client: `src/main/java/se/sundsvall/alkt/integration/messaging/MessagingClient.java`.
- Wrapper: `src/main/java/se/sundsvall/alkt/integration/messaging/MessagingIntegration.java`.
- Mapper: `src/main/java/se/sundsvall/alkt/integration/messaging/mapper/MessagingMapper.java`.
- Feign setup: `src/main/java/se/sundsvall/alkt/integration/messaging/configuration/MessagingConfiguration.java`.
- Specification: `src/main/resources/integrations/messaging.yaml` (version 7.12), generated into
  `generated.se.sundsvall.messaging`.
- `integration.messaging.url`, `connectTimeout` 5 s, `readTimeout` 30 s in `application.yaml`.
- `integration.messaging.slack.token` and `.channel` for the alert.
- The sender, department, support info and the letter per process key are set under `permit-certificate` (see
  `README.md`).
- Circuit breaker `messaging`. It ignores `ClientProblem`, so only 5xx answers and calls without an answer count. The
  thresholds are the dept44 defaults: it opens at 50 % failures over the last 10 calls (at least 5) and stays open 10 s.
- Every request carries `X-Request-Group-Id` (the current request id; in a step, the one the process instance was
  started with) and `X-Sent-By: pw-alkt; type=processEngine`.

## Behaviour worth knowing

- The error decoder keeps no status. Every error answer reaches the caller as 502 Bad Gateway, a 4xx still as a
  `ClientProblem` and a 5xx as a `ServerProblem`.
- A failed alert is logged and nothing else. It never changes what happens to the step.
- The alert reads `[municipalityId][namespace][processKey] Incident in <activity> for errand <errandId> (process
  instance <id>): <description>`, or `Skipped` for a skipped step. The description carries no response text from
  another service (`src/main/java/se/sundsvall/alkt/util/FailureDescription.java`).
- Each letter gets a new batch id. If sending the batch off fails, that is only logged, as the letter is already in the
  batch.
- The certificate goes as digital mail when the holder has a reachable mailbox. It goes as a letter when there is no
  mailbox, or when the digital mail was refused, not delivered or has an unknown outcome. Without a mailbox and without
  a complete name and address the step fails without retry.
- Before it sends, the step writes `PENDING` to the errand parameter `permitCertificateDelivery` in Support Management,
  and after it writes the channel and the message id. A run that finds `PENDING` does not send again. It stops on an
  incident that asks the case worker to check in messaging whether the certificate arrived.
- A 4xx, an open circuit or an undelivered result means the send went nowhere. The marker is removed and the step is
  retried, unless a digital mail before it may have gone out. Any other failure keeps the marker and raises the
  incident at once.

