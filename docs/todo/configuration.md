# Configuration

## `application.yaml` carries comments

`src/main/resources/application.yaml` has three comment lines under `camunda.bpm.client`, on
`async-response-timeout` and `backoff`. The rule in `docs/CLAUDE.md` is that a property's meaning lives in the
Configuration section of `README.md`, and `application.yaml` has no comments.

Done when the comments are gone and `README.md` explains both properties.
