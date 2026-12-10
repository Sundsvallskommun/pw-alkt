# employee

The employee register gives the name of the case worker the errand is assigned to, for the decision basis.

## Used by

|                                Class                                |           Topic           |                                           What it is for                                           |
|---------------------------------------------------------------------|---------------------------|----------------------------------------------------------------------------------------------------|
| `src/main/java/se/sundsvall/alkt/service/DecisionBasisService.java` | `CreateDecisionBasisTask` | the name of the assigned case worker (`assignedUserId` of the errand), shown in the decision basis |

The process files list which processes run `CreateDecisionBasisTask`, for example
[alcohol-serving](../processes/alcohol-serving.md) and [tobacco-sales](../processes/tobacco-sales.md).

## Calls

|                        Method and path                        |                                      Used for                                       |
|---------------------------------------------------------------|-------------------------------------------------------------------------------------|
| `GET /{municipalityId}/portalpersondata/personal/{loginName}` | the person data of the case worker. pw-alkt joins the given name and the last name. |

The domain is always `personal` (`src/main/java/se/sundsvall/alkt/integration/employee/EmployeeIntegration.java`).

## Authentication

OAuth2 client credentials through the registration `employee` in `spring.security.oauth2.client`. The token URI,
client id and secret come from `config.employee.token-uri`, `.client-id` and `.client-secret`. The dept44 interceptor
(`withRetryableOAuth2InterceptorForClientRegistration`) adds a `device_<uuid>` scope.

## Code and configuration

- Client: `src/main/java/se/sundsvall/alkt/integration/employee/EmployeeClient.java`.
- Wrapper: `src/main/java/se/sundsvall/alkt/integration/employee/EmployeeIntegration.java`.
- Feign setup: `src/main/java/se/sundsvall/alkt/integration/employee/configuration/EmployeeConfiguration.java`.
- Specification: `src/main/resources/integrations/employee.yaml` (version v2), generated into
  `generated.se.sundsvall.employee`.
- `integration.employee.url`, `connectTimeout` 5 s, `readTimeout` 20 s in `application.yaml`.
- Circuit breaker `employee`. It ignores `ClientProblem`, so only 5xx answers and calls without an answer count. The
  thresholds are the dept44 defaults: it opens at 50 % failures over the last 10 calls (at least 5) and stays open 10 s.
- Unlike the other integrations, the requests carry neither `X-Request-Group-Id` nor `X-Sent-By`.

## Behaviour worth knowing

- The error decoder keeps 404 as it is. Every other error status reaches the caller as 502 Bad Gateway.
- A 404 is replaced by a 404 problem of pw-alkt's own that says the register does not know the case worker. It is
  retried like any other failure before the step stops on an incident.
- A name part that is blank is left out of the name.

