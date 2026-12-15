# templating

Templating renders the PDFs the processes put on the errand or on the permit: the submission PDF, the decision basis,
the permit certificate, the partial approval document and the inspection protocol. pw-alkt sends a template id and its parameters and gets the PDF
back.

## Used by

|                                  Class                                   |                Topic                 |                                                                                                   Template                                                                                                   |
|--------------------------------------------------------------------------|--------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `src/main/java/se/sundsvall/alkt/service/SubmissionPdfService.java`      | `CreateSubmissionPdfTask`            | `alkt.form-pdf`, version `1.0`                                                                                                                                                                               |
| `src/main/java/se/sundsvall/alkt/service/DecisionBasisService.java`      | `CreateDecisionBasisTask`            | the input parameter `decisionBasisTemplate` of the step in the BPMN model                                                                                                                                    |
| `src/main/java/se/sundsvall/alkt/service/AssetService.java`              | `CreateAssetTask`, `UpdateAssetTask` | the certificate template of the asset type (`src/main/java/se/sundsvall/alkt/service/model/AssetType.java`): `serving-permit-certificate` or `tobacco-permit-certificate`. Notifications get no certificate. |
| `src/main/java/se/sundsvall/alkt/service/PartialApprovalService.java`    | `CreatePartialApprovalDocumentTask`  | `partial-approval-decision`                                                                                                                                                                                  |
| `src/main/java/se/sundsvall/alkt/service/InspectionProtocolService.java` | `CreateProtocolTask`                 | `aot-external-inspection-protocol` or `aot-internal-inspection-protocol`, by the type of the investigation                                                                                                   |

The process files list which processes run each topic, for example [alcohol-serving](../processes/alcohol-serving.md)
and [external-inspection](../processes/external-inspection.md).

## Calls

|           Method and path           |                                                                                        Used for                                                                                        |
|-------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `POST /{municipalityId}/render/pdf` | renders a template with its parameters. The body names the template (`identifier`), an optional `version` and the `parameters`. The answer carries the PDF base64 encoded in `output`. |

Every caller passes the premises municipality of the errand (`premisesMunicipalityId`, `2281` or `2262`, Sundsvall when
blank) as `municipalityId`, not the municipality of the errand.

## Authentication

OAuth2 client credentials through the registration `templating` in `spring.security.oauth2.client`. The token URI,
client id and secret come from `config.templating.token-uri`, `.client-id` and `.client-secret`. The dept44 interceptor
(`withRetryableOAuth2InterceptorForClientRegistration`) adds a `device_<uuid>` scope.

## Code and configuration

- Client: `src/main/java/se/sundsvall/alkt/integration/templating/TemplatingClient.java`.
- Wrapper: `src/main/java/se/sundsvall/alkt/integration/templating/TemplatingIntegration.java`.
- Parameter mappers: `src/main/java/se/sundsvall/alkt/integration/templating/mapper/` (one per document) and the
  section model in `src/main/java/se/sundsvall/alkt/integration/templating/model/`.
- Feign setup: `src/main/java/se/sundsvall/alkt/integration/templating/configuration/TemplatingConfiguration.java`.
- Specification: `src/main/resources/integrations/templating.yaml` (version 2.2), generated into
  `generated.se.sundsvall.templating`.
- `integration.templating.url`, `connectTimeout` 5 s, `readTimeout` 20 s in `application.yaml`.
- Circuit breaker `templating`. It ignores `ClientProblem`, so only 5xx answers and calls without an answer count. The
  thresholds are the dept44 defaults: it opens at 50 % failures over the last 10 calls (at least 5) and stays open 10 s.
- Every request carries `X-Request-Group-Id` (the current request id; in a step, the one the process instance was
  started with) and `X-Sent-By: pw-alkt; type=processEngine`.

## Behaviour worth knowing

- The error decoder keeps 400 as it is. Every other error status reaches the caller as 502 Bad Gateway and is retried.
- A 400 means the parameters do not fill the template. The step fails without retry and goes to an incident. When
  templating names a missing template parameter, its name is the one piece of templating's answer that reaches the
  activity log and the incident (`src/main/java/se/sundsvall/alkt/util/FailureDescription.java`).
- An answer without `output` fails as 502 and is retried.
- Only the submission PDF pins a template version. The other documents render whatever version templating serves for
  the template id.
- The places, observations and choices of the inspection protocol are fixed in
  `src/main/java/se/sundsvall/alkt/integration/templating/mapper/InspectionProtocolMapper.java`. A value the mapper does
  not know fails the step without retry, see [external-inspection](../processes/external-inspection.md#when-a-step-fails).

