# Deployment

The service deploys its own models to the shared Operaton engine when it starts. Nothing is deployed from the
modeler or by hand.

## How models reach the engine

1. `TenantAwareAutoDeployment` runs once at startup (`@PostConstruct`), unless
   `process-engine.deployment.auto-deploy-enabled` is `false`. It is `true` by default (`DeploymentProperties`).
2. It walks the entries under `process-engine.deployment.processes` in `src/main/resources/application.yaml`. Each
   entry has a name, a tenant and one resource pattern per file type (`bpmn`, `dmn`, `form`).
3. For every file a pattern matches, it calls `POST deployment/create` on the engine through `OperatonClient.deploy`,
   one deployment per file, with `deploy-changed-only` and `enable-duplicate-filtering` set. An unchanged file
   therefore creates no new version.
4. The deployment name is `<entry name> (<tenant>) - <file name>`.
5. Any failure throws `DeploymentException`, and the service does not start.

## Folders and tenants

| Folder under `src/main/resources/processmodels/` |     Entry name      | Tenant |
|--------------------------------------------------|---------------------|--------|
| `application/`                                   | Alkt processes      | `ALKT` |
| `notification/`                                  | Alkt processes      | `ALKT` |
| `inspection/`                                    | Alkt processes      | `ALKT` |
| `reconciliation/`                                | Alkt reconciliation | `ALKT` |

A file placed directly in `processmodels/` matches no pattern and is not deployed. A new folder needs an entry of its
own in `application.yaml`.

The `id` of `bpmn:process` is the process key. `ProcessService` refuses to start a key that has no value in
`ProcessType` (`src/main/java/se/sundsvall/alkt/service/model/ProcessType.java`) and answers 422.

There are no `.dmn` or `.form` files in the repository today. The patterns for them are in place but match nothing.

## Code and configuration

- `src/main/java/se/sundsvall/alkt/integration/operaton/deployment/TenantAwareAutoDeployment.java`
- `src/main/java/se/sundsvall/alkt/integration/operaton/deployment/DeploymentProperties.java`
- `process-engine.deployment.*` in `src/main/resources/application.yaml`

