# 0001. The partial approval document is made after the permit

## Status

Accepted

## Context

A partial approval (`PARTIAL_APPROVAL`) grants a permit that differs from the application, such as serving until 03:00
instead of 04:00. The customer gets a document that shows what was applied for, what was granted, why, and how to appeal.

The document could be made from the JSON parameter of the decision before the permit exists. Creating the permit can fail,
and the customer would then have been told of a permit that is not there.

## Decision

The document is made after the permit has been created, and reads what was granted from the JSON parameter of the permit
in party-assets. It is compared with the current form of the errand. The document is then sent before the permit
certificate, and only in the conversation the customer reads on Mina sidor.

A missing justification does not stop the document. The document says that it is missing.

## Consequences

- The document and the permit certificate read the same data, so they cannot disagree.
- The customer gets the explanation before the certificate that differs from the application.
- The permit is active when the document is made, so a failure there holds back the certificate. Support Management refuses
  changes to a completed decision, so a step that stopped on a missing justification could never go on. The justification
  has to be required where the decision is made.

