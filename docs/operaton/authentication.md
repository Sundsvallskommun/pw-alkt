# Authentication

Operaton sits behind the WSO2 gateway. The service talks to it in two ways, and both use the `operaton`
client-credentials registration under `spring.security.oauth2.client` in `src/main/resources/application.yaml`.

## REST calls (Feign)

`OperatonClient` covers deployment, starting processes, correlating messages, and reading instances, history,
incidents, subscriptions and external tasks. `OperatonConfiguration` builds it with dept44's
`FeignMultiCustomizer` and `withRetryableOAuth2InterceptorForClientRegistration`, the same setup as every other
integration. The base URL is `integration.operaton.url`.

## External task client

The camunda-bpm external task client does not go through Feign, so it needs its own token.
`OperatonExternalTaskClientConfiguration` registers `OperatonExternalTaskAuthInterceptor` as a
`ClientRequestInterceptor` bean, which the client picks up on its own.

The interceptor removes the stored authorized client and asks for a new token on every request: fetch-and-lock,
complete and handle-failure. An interceptor never sees the response, so it cannot drop a token that WSO2 rejected with
a 401. If no token can be had, the request throws `IllegalStateException`.

The client's base URL is `camunda.bpm.client.base-url`.

## Code and configuration

- `src/main/java/se/sundsvall/alkt/integration/operaton/configuration/OperatonConfiguration.java`
- `src/main/java/se/sundsvall/alkt/integration/operaton/configuration/OperatonExternalTaskClientConfiguration.java`
- `src/main/java/se/sundsvall/alkt/integration/operaton/configuration/OperatonExternalTaskAuthInterceptor.java`
- `spring.security.oauth2.client.registration.operaton`, `integration.operaton.*`, `camunda.bpm.client.base-url`

