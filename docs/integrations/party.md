# party

Party translates a party id, the external id of a stakeholder on the errand, into a legal id: a personal identity
number or an organisation number.

## Used by

|                                 Class                                  |                                          Topic                                          |                                               What the legal id is for                                               |
|------------------------------------------------------------------------|-----------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------|
| `src/main/java/se/sundsvall/alkt/service/RestaurantNumberService.java` | `ResolveRestaurantNumberTask`, `AssignRestaurantNumberTask`, `FindRestaurantNumberTask` | the organisation number of the permit holder, which [licensed-business](licensed-business.md) keys the assignment on |
| `src/main/java/se/sundsvall/alkt/service/DecisionBasisService.java`    | `CreateDecisionBasisTask`                                                               | the legal ids of the persons of significant influence, shown in the decision basis                                   |
| `src/main/java/se/sundsvall/alkt/service/SubmissionPdfService.java`    | `CreateSubmissionPdfTask`                                                               | the legal ids of the stakeholders, shown in the submission PDF                                                       |

The restaurant number topics run in [alcohol-serving](../processes/alcohol-serving.md) and
[alcohol-serving-addition](../processes/alcohol-serving-addition.md). The process files list which processes run the
other two.

## Calls

|                  Method and path                  |                 Used for                 |
|---------------------------------------------------|------------------------------------------|
| `GET /{municipalityId}/partyId/{partyId}/legalId` | the legal id of one party, as plain text |

`findLegalIds` calls it once per distinct party id that is not null.

## Authentication

OAuth2 client credentials through the registration `party` in `spring.security.oauth2.client`. The token URI, client
id and secret come from `config.party.token-uri`, `.client-id` and `.client-secret`. The dept44 interceptor
(`withRetryableOAuth2InterceptorForClientRegistration`) adds a `device_<uuid>` scope.

## Code and configuration

- Client: `src/main/java/se/sundsvall/alkt/integration/party/PartyClient.java`, with `dismiss404 = true`.
- Wrapper: `src/main/java/se/sundsvall/alkt/integration/party/PartyIntegration.java`.
- Feign setup: `src/main/java/se/sundsvall/alkt/integration/party/configuration/PartyConfiguration.java`.
- Specification: `src/main/resources/integrations/party.yaml` (version 2.2). `pom.xml` generates no code from it. The
  client returns the plain text answer as a string.
- `integration.party.url`, `connectTimeout` 5 s, `readTimeout` 20 s in `application.yaml`.
- Circuit breaker `party`. It ignores `ClientProblem`, so only 5xx answers and calls without an answer count. The
  thresholds are the dept44 defaults: it opens at 50 % failures over the last 10 calls (at least 5) and stays open 10 s.
- Every request carries `X-Request-Group-Id` (the current request id; in a step, the one the process instance was
  started with). It sends no `X-Sent-By`.

## Behaviour worth knowing

- `dismiss404` turns a 404 into an empty answer: the register does not know the party.
- For the permit holder's organisation number (`getLegalId`) an empty answer fails the step without retry.
- For the documents (`findLegalIds`) a party without a legal id is left out, and the document is rendered without it.
- The error decoder also keeps 404 as it is, in case `dismiss404` is removed. Every other error status reaches the
  caller as 502 Bad Gateway and is retried.

