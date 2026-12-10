# Unmatched messages

## `errandUpdated` reaches no model

`ProcessService.toMessageName` sends `Constants.MESSAGE_ERRAND_UPDATED` (`errandUpdated`) for every errand event whose
subtype is not `SIGNAL` or `DECISION`. No model under `src/main/resources/processmodels/` has a message catch event
with that name. The engine answers 400, and `ProcessService.correlateMessage` logs it at info and drops it. Every such
event costs a call to the engine for nothing.

Done when either a model catches `errandUpdated`, or `ProcessService` no longer correlates a message for those events
and the constant is gone.
