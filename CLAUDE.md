# CLAUDE.md

pw-alkt is a dept44 Spring Boot service (parent `se.sundsvall.dept44:dept44-service-parent`, Java 25) that runs the
BPMN process models of the alcohol and tobacco unit (ALKT) in a shared Operaton engine. Support Management owns the
errand. This service owns the process behind it.

Documentation lives in `docs/`, in English. `docs/README.md` is the index.

Keep `docs/` true to the code at every commit. Each change updates the documentation it affects in the same commit,
not in a later one. A change is done when every statement in `docs/` and `README.md` about the code it touched still
holds. The usual cases:

- A process model added or removed, or its steps, messages, timers or variables changed →
  `docs/processes/<process-key>.md`.
- A worker added or removed, or its topic or the calls it makes changed → the process documents that use it.
- A DMN decision evaluated for the first time or no longer, or the inputs it is given or the outputs read from it
  changed → `docs/dmn/<deployment-name>.md`.
- How models are deployed, how the service authenticates to Operaton, or how external tasks are fetched, locked or
  failed, changed → `docs/operaton/<topic>.md`.
- An integration added or removed, or its calls or authentication changed → `docs/integrations/<integration>.md`.
- An endpoint added or removed, or what it does changed → `docs/architecture.md`.
- A rule that holds across the service added or changed, such as how a failing call is retried →
  `docs/architecture.md`.
- A choice that is not obvious from the code and could reasonably be undone → a new record in `docs/adr/`.
- A configuration property added, renamed or removed → `README.md`.
- Work found but left for later → an item in `docs/todo/`; work that finishes an item → that item deleted.

A change a client or an operator notices (an endpoint, a response, a status, configuration, a dependency bump) adds
one line to `CHANGELOG.md` under today's date (`## YYYY-MM-DD`), newest date first. A refactoring adds one line naming
what was reworked, not each change in it. Tests and documentation add none. Create the heading if today has none. One
short sentence in English, in the imperative ("Add …", "Fix …"), saying what changed rather than how, with the Jira
key in parentheses when there is one.

Read `docs/CLAUDE.md` before editing anything under `docs/`.

## Commands

```
mvn test                                         # unit tests, fast loop
mvn test -Dtest=CheckDecisionWorkerTest          # one unit test class
mvn verify -Dit.test=AlcoholServingIT            # one integration test (needs Docker)
mvn dept44-formatting:apply clean verify         # before push: format, all tests, jacoco check
```

Use `mvn test` while iterating and run it once at the end, not after every edit. jacoco:check needs a clean build, so
run the full `clean verify` before pushing.

Integration tests live in `src/integration-test`. `AbstractOperatonAppTest` starts one real Operaton container
(`operaton/operaton:2.1.3`) per JVM through Testcontainers, and WireMock stubs every other service. Each IT has a
resource folder `<ClassName>/__files/<testName>/mappings` with numbered stubs per phase, plus a `common` folder. ITs
turn auto-fetching off and drive the external tasks by hand.

Feign clients come from OpenAPI specs in `src/main/resources/integrations`. The models land in
`generated.se.sundsvall.*`. Change the spec and rebuild, never the generated code.

## Rules that are easy to break

- A gate is a named message catch event, never a user task. The awaiting signals reported to Support Management are
  read from the engine's message subscriptions, so adding a gate is a BPMN-only change.
- No `asyncBefore`/`asyncAfter` between a wakeup and the next wait state, or the report misses the wait state.
- A new decision outcome needs `Constants` and the gateway conditions in every model with a decision gateway.
  `DecisionOutcomeGatewayTest` lists those models and checks that they agree with `Constants`.
- Every step and phase needs texts under `process-log` in configuration (`done`, `retry`, `failed`, plus `skipped` or
  `rejected` where the model allows it). A missing step falls back to its name in the model, so the service still
  starts. `application-junit.yaml` and `application-it.yaml` hold the full set. A key containing an underscore must be
  bracketed, `"[external_task_create_asset]"`, or Spring drops the underscore.
- The technical message of a log entry or incident never contains another service's response text, only the failure
  kind, status and service (`FailureDescription`). The exceptions are the name of a template parameter templating
  missed and the schema violations party-assets gives for a refused JSON parameter.
- The `id` of `bpmn:process` is the process key and needs a matching value in `ProcessType`. A model placed directly
  in `processmodels/` is not deployed.

## Code conventions

- Let names and structure explain the code. Add a comment only for a genuinely complex case the code cannot make
  clear on its own, such as a quirk in another service, and keep it short.
- No ternary operators, in production or test code. Use an `Optional` chain instead.
- References run one way: `docs/` points at the code, and nothing outside `docs/` points into it. Code, comments,
  validation and error messages, `application.yaml`, `openapi.yaml` and `CHANGELOG.md` state what they need in their
  own words, without naming an ADR or a docs file.

