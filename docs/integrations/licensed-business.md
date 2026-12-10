# licensed-business

licensed-business keeps the addresses of premises, the restaurant numbers at each address and the assignments that
give a number to a permit holder. pw-alkt finds or creates the restaurant number of an alcohol serving permit and
assigns it to the permit holder.

## Used by

All calls go through `src/main/java/se/sundsvall/alkt/service/RestaurantNumberService.java`.

|             Topic             |                               Process                                |             Method             |                                                                                What it does in licensed-business                                                                                |
|-------------------------------|----------------------------------------------------------------------|--------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `ResolveRestaurantNumberTask` | [alcohol-serving](../processes/alcohol-serving.md)                   | `resolveRestaurantNumber`      | finds or creates the address, then takes the number the case worker chose, a new one when the decision asks for it, or else the first free number at the address or a new one when none is free |
| `AssignRestaurantNumberTask`  | [alcohol-serving](../processes/alcohol-serving.md)                   | `assignRestaurantNumber`       | assigns the number to the permit holder from the first day of the permit                                                                                                                        |
| `FindRestaurantNumberTask`    | [alcohol-serving-addition](../processes/alcohol-serving-addition.md) | `findRestaurantNumberOfHolder` | finds the number the permit holder already holds at the address. Writes nothing.                                                                                                                |

The address comes from the premises in the JSON parameter of the decision
(`src/main/java/se/sundsvall/alkt/integration/licensedbusiness/mapper/LicensedBusinessMapper.java`). The permit
holder's organisation number comes from [party](party.md).

## Calls

|                             Method and path                              |                                                          Used for                                                          |
|--------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------|
| `GET /{municipalityId}/addresses/lookup?streetAddress=&postalCode=`      | finds the address of the premises                                                                                          |
| `POST /{municipalityId}/addresses`                                       | creates it when it is not there                                                                                            |
| `GET /{municipalityId}/addresses/{addressId}/restaurant-numbers`         | the numbers at the address, to check a chosen number and to find the numbers the holder holds                              |
| `GET /{municipalityId}/restaurant-numbers/available?addressId=`          | the free numbers at the address                                                                                            |
| `POST /{municipalityId}/restaurant-numbers?addressId=`                   | creates a new number at the address                                                                                        |
| `GET /{municipalityId}/restaurant-numbers/{restaurantNumber}`            | the id of a number, which the assignment refers to                                                                         |
| `GET /{municipalityId}/restaurant-numbers/{restaurantNumber}/assignment` | the latest assignment of a number                                                                                          |
| `POST /{municipalityId}/assignments`                                     | assigns a number to the permit holder: number, address, organisation number, holder name, premises name, valid from and to |

Every call passes the premises municipality of the errand (`premisesMunicipalityId`, `2281` or `2262`, Sundsvall when
blank) as `municipalityId`, not the municipality of the errand.

## Authentication

OAuth2 client credentials through the registration `licensed-business` in `spring.security.oauth2.client`. The token
URI, client id and secret come from `config.licensed-business.token-uri`, `.client-id` and `.client-secret`. The dept44
interceptor (`withRetryableOAuth2InterceptorForClientRegistration`) adds a `device_<uuid>` scope.

## Code and configuration

- Client: `src/main/java/se/sundsvall/alkt/integration/licensedbusiness/LicensedBusinessClient.java`, with
  `dismiss404 = true`.
- Wrapper: `src/main/java/se/sundsvall/alkt/integration/licensedbusiness/LicensedBusinessIntegration.java`.
- Mapper: `src/main/java/se/sundsvall/alkt/integration/licensedbusiness/mapper/LicensedBusinessMapper.java`.
- Feign setup: `src/main/java/se/sundsvall/alkt/integration/licensedbusiness/configuration/LicensedBusinessConfiguration.java`.
- Specification: `src/main/resources/integrations/licensed-business.yaml` (version 1.0), generated into
  `generated.se.sundsvall.licensedbusiness`.
- `integration.licensed-business.url`, `connectTimeout` 5 s, `readTimeout` 20 s in `application.yaml`.
- Circuit breaker `licensed-business`. It ignores `ClientProblem`, so only 5xx answers and calls without an answer
  count. The thresholds are the dept44 defaults: it opens at 50 % failures over the last 10 calls (at least 5) and stays
  open 10 s.
- Every request carries `X-Request-Group-Id` (the current request id; in a step, the one the process instance was
  started with). It sends no `X-Sent-By`.

## Behaviour worth knowing

- `dismiss404` turns a 404 on a read into an empty answer: no address, no assignment, no numbers. It does the same to a
  create, so every create checks for a 2xx answer and fails as 502 otherwise.
- The error decoder keeps 404 and 409 as they are. Every other error status reaches the caller as 502 Bad Gateway and
  is retried.
- A 409 on creating the address means someone created the same address between the lookup and the create. The address
  is looked up again. If it is still not there, the step fails as 502 and is retried.
- A 409 on creating the assignment means the number has an assignment that overlaps the new one. pw-alkt never ends an
  existing assignment. The step fails without retry, and the incident tells the case worker to end the old assignment
  in licensed-business and then update the errand, which gives the step a new attempt.
- A number that `GET .../restaurant-numbers/{restaurantNumber}` does not know fails as 502 and is retried.
- Ids of created addresses and numbers are read from the `Location` header. An answer without one fails as 502.
- Organisation numbers are compared on their last ten digits, so a twelve-digit number with the century prefix matches
  the ten-digit one.

