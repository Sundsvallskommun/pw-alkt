# Documentation rules

These rules apply to every change under `docs/` and keep its structure the same from one change to the next.

## Layout

```
docs/
  README.md          index, one line per document
  architecture.md    components, endpoints, cross-cutting rules
  processes/         one file per BPMN process
  dmn/               the contract each DMN deployment must meet, one file per deployment
  operaton/          how the service uses the engine: deployment, authentication, external tasks
  integrations/      one file per external system
  adr/               decision records, created with the first record
  todo/              known work not done yet, one file per kind
```

- A process file is named after the process key that starts it (`<process-key>.md`). It has these sections:
  **Started by**, **Phases and steps** (as a numbered list, gates and timers included), **Workers** (a table of topic,
  class and the integrations it calls), **Messages and variables**, **When a step fails**.
- A DMN file is named after the deployment name the decisions are published under (`<deployment-name>.md`). The
  tables are edited in the modeler, not in this repository, so the file states what the callers need and nothing about
  the rules themselves. It starts with the deployment name and tenant, then has one section per decision key (or per
  group of keys that share one contract) with **Called by** (class and when), **Inputs** and **Outputs** (tables of
  name, type and allowed values), **Rows** (how many rows the caller reads) and **When it fails** (what the caller
  does when the decision is missing, the result is empty or an output is missing). Rules that hold for every decision
  are in `architecture.md`.
- Operaton is the service's runtime, not one integration among others, so it has a directory of its own with one file
  per topic: `deployment.md` (how models reach the engine), `authentication.md` (how the service proves itself to it),
  `external-tasks.md` (how tasks are fetched, locked and run, and what a failing worker does). A new topic gets a file
  of its own there. Operaton has no file under `integrations/`.
- An integration file is named after the integration's key under `integration:` in
  `src/main/resources/application.yaml`. It has these sections: **Used by**, **Calls**, **Authentication**,
  **Code and configuration**, **Behaviour worth knowing**.
- A new subdirectory starts once it has at least two files; until then the file sits directly in `docs/`.
- File names are kebab-case. Decision records are named `adr/NNNN-short-title.md`, numbered from `0001`.
- Every file added, renamed or removed is reflected in `docs/README.md` in the same change.
- A todo item says what is wrong, where, and when it is done. The change that does it deletes the item, and the file
  once it is empty.

## Where each kind of knowledge lives

Each fact has one home. The documentation links to the others instead of restating them.

|                             Knowledge                             |                                            Home                                             |
|-------------------------------------------------------------------|---------------------------------------------------------------------------------------------|
| The map: what talks to what, knowledge spanning several classes   | `docs/`                                                                                     |
| A process's steps and the workers behind them                     | `docs/processes/`. The BPMN model is the truth                                              |
| What a DMN decision must take in and give back                    | `docs/dmn/`. The rules themselves live in the modeler and the engine                        |
| How the service deploys to, authenticates with and polls Operaton | `docs/operaton/`                                                                            |
| A complex case in a single class the code cannot make clear       | A short comment in that class, see Code conventions in the root `CLAUDE.md`                 |
| What a configuration property means                               | Its row under Configuration in the root `README.md`. `application.yaml` carries no comments |
| Work known but not done yet                                       | `docs/todo/`                                                                                |
| Request and response fields                                       | The OpenAPI specification                                                                   |
| Ownership, environments, contacts, operations                     | Confluence, linked from `docs/README.md`                                                    |

## Writing

- Plain Markdown in English. Describe flows as numbered lists or tables.
- Reference code by repository-relative path, e.g. `src/main/java/.../<Name>Service.java`.
- Mark anything you could not verify from the code as `TODO:` followed by what is missing.

## Decision records

Write one when a choice is not obvious from the code and someone could reasonably undo it. Sections: **Status**
(proposed, accepted, superseded by NNNN), **Context**, **Decision**, **Consequences**. Half a page is enough.
