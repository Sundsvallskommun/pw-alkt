# party-assets

party-assets keeps the permits and notifications the processes create, change and end, as assets of the permit holder.
A permit carries its data as a JSON parameter and its certificate as an attachment.

## Used by

All calls go through `src/main/java/se/sundsvall/alkt/service/AssetService.java`, except the certificate download in
`src/main/java/se/sundsvall/alkt/service/PermitCertificateService.java` and the read of the granted permit in
`src/main/java/se/sundsvall/alkt/service/PartialApprovalService.java`.

|                Topic                |                                    Caller                                    |                                                    What it does in party-assets                                                    |
|-------------------------------------|------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------|
| `CreateAssetTask`                   | `AssetService.findOrCreateAsset`                                             | finds the asset an earlier attempt made, or creates a draft, adds the decision's attachments and the certificate, and activates it |
| `UpdateAssetTask`                   | `AssetService.updateAsset`                                                   | reads the permit the errand names, writes the changed permit and replaces its certificate                                          |
| `CheckPermitTask`                   | `AssetService.checkPermit`                                                   | reads the permit the errand names and checks that it is active or expired                                                          |
| `CloseAssetTask`                    | `AssetService.closeAsset`                                                    | ends the permit the errand names                                                                                                   |
| `CreateChangeDraftTask`             | `DecisionService.createChangeDraft` through `AssetService.getPermitToChange` | reads the permit the change errand names                                                                                           |
| `CreateDecisionBasisTask`           | `DecisionBasisService` through `AssetService.findPermitJson`                 | reads the JSON parameter of the permit the errand names, if it names one                                                           |
| `CreatePartialApprovalDocumentTask` | `PartialApprovalService.createDocument`                                      | reads the permit the process just created or changed, to compare the application with it                                           |
| `SendPermitCertificateTask`         | `PermitCertificateService.sendCertificate`                                   | downloads the certificate to send it to the permit holder                                                                          |

The process files list which processes run each topic, for example [alcohol-serving](../processes/alcohol-serving.md),
[alcohol-serving-change](../processes/alcohol-serving-change.md) and
[tobacco-sales-closure](../processes/tobacco-sales-closure.md).

## Calls

|                           Method and path                           |                                                          Used for                                                          |
|---------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------|
| `GET /{municipalityId}/assets?partyId=&assetId=`                    | finds the asset a rerun of `CreateAssetTask` made, by the permit holder's party id and the decision id as `assetId`        |
| `GET /{municipalityId}/assets/{id}`                                 | reads the asset the errand names in its parameter `assetId`, or the permit the process created or changed, with its `ETag` |
| `PATCH /{municipalityId}/assets/{id}`                               | changes or ends the asset, with the `ETag` in `If-Match`                                                                   |
| `GET /{municipalityId}/asset-drafts?partyId=&assetId=`              | finds drafts left by an earlier attempt                                                                                    |
| `DELETE /{municipalityId}/assets/{id}`                              | removes such a draft, or a draft that could not be completed                                                               |
| `POST /{municipalityId}/asset-drafts?sourceReference=`              | creates the draft, with a relation to the errand as `sourceReference`                                                      |
| `PATCH /{municipalityId}/asset-drafts/{id}`                         | activates the draft (status `ACTIVE`)                                                                                      |
| `POST /{municipalityId}/assets/{assetId}/attachments`               | adds an attachment (multipart parts `attachment`, `category`, `replaces`)                                                  |
| `GET /{municipalityId}/assets/{assetId}/attachments`                | lists the attachments, to find the certificate (category `Tillståndsbevis`)                                                |
| `GET /{municipalityId}/assets/{assetId}/attachments/{attachmentId}` | downloads the certificate                                                                                                  |

All calls use the municipality of the errand.

## Authentication

OAuth2 client credentials through the registration `party-assets` in `spring.security.oauth2.client`. The token URI,
client id and secret come from `config.party-assets.token-uri`, `.client-id` and `.client-secret`. The dept44
interceptor (`withRetryableOAuth2InterceptorForClientRegistration`) adds a `device_<uuid>` scope.

## Code and configuration

- Client: `src/main/java/se/sundsvall/alkt/integration/partyassets/PartyAssetsClient.java`.
- Wrapper: `src/main/java/se/sundsvall/alkt/integration/partyassets/PartyAssetsIntegration.java`.
- Mappers: `src/main/java/se/sundsvall/alkt/integration/partyassets/mapper/` (`PartyAssetsMapper`, `PermitJsonMapper`,
  `NotificationJsonMapper`).
- Feign setup: `src/main/java/se/sundsvall/alkt/integration/partyassets/configuration/PartyAssetsConfiguration.java`.
- Specification: `src/main/resources/integrations/party-assets.yaml` (version 6.8), generated into
  `generated.se.sundsvall.partyassets`.
- `integration.party-assets.url`, `connectTimeout` 5 s, `readTimeout` 20 s in `application.yaml`.
- `integration.party-assets.relationType`: the relation type of the `sourceReference`, from
  `config.party-assets.relation-type`, `LINK` when unset. It must not be blank.
- The schema a permit's JSON parameter follows is set under `permit-json` (see `README.md`).
- Circuit breaker `party-assets`. It ignores `ClientProblem`, so only 5xx answers and calls without an answer count.
  The thresholds are the dept44 defaults: it opens at 50 % failures over the last 10 calls (at least 5) and stays open
  10 s.
- Every request carries `X-Request-Group-Id` (the current request id; in a step, the one the process instance was
  started with) and `X-Sent-By: pw-alkt; type=processEngine`.

## Behaviour worth knowing

- The error decoder keeps 404 and 400 as they are. Every other error status reaches the caller as 502 Bad Gateway.
- These answers fail the step without retry, since a retry does not change them:
  - 404 on reading the asset the errand names (the customer chose the id);
  - 400 on creating a draft, activating it or changing an asset. A 400 with the title `Constraint Violation` names the
    paths and rules of the schema the JSON parameter breaks. That part of the answer is kept in the activity log and
    the incident (`src/main/java/se/sundsvall/alkt/util/FailureDescription.java`).
- A change sends the `ETag` of the read in `If-Match`. A change made since the read is answered 412, which is not in the
  decoder's list, so it reaches the step as 502 and the step is retried on a fresh read.
- Creating an asset is several calls. Before the draft is created, any draft for the same party and `assetId` is
  deleted.
  If adding an attachment or activating fails, the draft is deleted again, and the failure says whether that worked.
  A draft that could not be removed is named by its id in the failure, since nothing else leads to it.
- A rerun of `CreateAssetTask` finds the asset by the permit holder's party id and the decision id, and makes no second
  one.
- A new certificate replaces the old one through the `replaces` part, so party-assets keeps the old one in the revision
  history. Ending a permit leaves its certificate as it is.
- The id of a created draft is read from the `Location` header. An answer without one fails as 502 and is retried.

