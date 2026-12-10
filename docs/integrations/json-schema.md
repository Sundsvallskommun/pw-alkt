# json-schema

json-schema holds the JSON schema and UI schema of the e-service form an errand arrived with. pw-alkt reads them to lay
out the submission PDF and the decision basis.

## Used by

|                                Class                                |           Topic           |                                     What it reads                                      |
|---------------------------------------------------------------------|---------------------------|----------------------------------------------------------------------------------------|
| `src/main/java/se/sundsvall/alkt/service/SubmissionPdfService.java` | `CreateSubmissionPdfTask` | the schema and the UI schema of the submission, the first JSON parameter of the errand |
| `src/main/java/se/sundsvall/alkt/service/DecisionBasisService.java` | `CreateDecisionBasisTask` | the schema of the form parameter of the errand, when it has one                        |

The schema id is the `schemaId` of the JSON parameter on the errand. The process files list which processes run each
topic, for example [alcohol-serving](../processes/alcohol-serving.md) and
[catering-occasion](../processes/catering-occasion.md).

## Calls

|                Method and path                 |                Used for                 |
|------------------------------------------------|-----------------------------------------|
| `GET /{municipalityId}/schemas/{id}`           | the schema; pw-alkt uses its `value`    |
| `GET /{municipalityId}/schemas/{id}/ui-schema` | the UI schema; pw-alkt uses its `value` |

## Authentication

OAuth2 client credentials through the registration `json-schema` in `spring.security.oauth2.client`. The token URI,
client id and secret come from `config.json-schema.token-uri`, `.client-id` and `.client-secret`. The dept44 interceptor
(`withRetryableOAuth2InterceptorForClientRegistration`) adds a `device_<uuid>` scope.

## Code and configuration

- Client: `src/main/java/se/sundsvall/alkt/integration/jsonschema/JsonSchemaClient.java`.
- Wrapper: `src/main/java/se/sundsvall/alkt/integration/jsonschema/JsonSchemaIntegration.java`.
- Feign setup: `src/main/java/se/sundsvall/alkt/integration/jsonschema/configuration/JsonSchemaConfiguration.java`.
- Specification: `src/main/resources/integrations/json-schema.yaml` (version 1.0), generated into
  `generated.se.sundsvall.jsonschema`.
- `integration.json-schema.url`, `connectTimeout` 5 s, `readTimeout` 20 s in `application.yaml`.
- Circuit breaker `json-schema`. It ignores `ClientProblem`, so only 5xx answers and calls without an answer count. The
  thresholds are the dept44 defaults: it opens at 50 % failures over the last 10 calls (at least 5) and stays open 10 s.
- Every request carries `X-Request-Group-Id` (the current request id; in a step, the one the process instance was
  started with). It sends no `X-Sent-By`.

## Behaviour worth knowing

- The error decoder keeps 404 as it is. Every other error status reaches the caller as 502 Bad Gateway and is retried.
- A 404 on either call fails the step without retry: the schema the errand names does not exist.
- An answer without a body fails as 502 and is retried.
- The decision basis is rendered without the schema when the errand has no form parameter, so the call is skipped.

