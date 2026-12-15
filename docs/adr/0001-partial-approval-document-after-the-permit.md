# 0001. The partial approval document is made after the permit

## Status

Accepted

## Context

A partial approval (`PARTIAL_APPROVAL`) grants a permit that differs from the application, such as serving until 03:00
instead of 04:00. The customer gets a document that shows what was applied for, what was granted, why, and how to appeal.

The document could be rendered from the JSON parameter of the decision before the permit exists. In a change process that
parameter holds only what changes. Hours left out of it are still granted by the permit, but a document made from the
decision would call them not granted.

## Decision

The document is made after the permit has been created or changed, and reads what was granted from the JSON parameter of
the permit in party-assets. It is compared with the current form of the errand. The document is then sent before the
permit certificate, and only in the conversation the customer reads on Mina sidor.

## Consequences

- The document and the permit certificate read the same data, so they cannot disagree.
- The customer gets the explanation before the certificate that differs from the application.
- A decision without a justification stops the process after the permit has become active, with neither document nor
  certificate sent. Support Management refuses changes to a completed decision, so the justification cannot be added
  afterwards. It must be required before the decision is completed.

