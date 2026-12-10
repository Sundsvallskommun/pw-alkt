# Retries

## An unknown case worker is retried

`EmployeeIntegration.getPortalPersonData` turns a 404 from employee ("the employee register does not know the case
worker") into a plain `Problem`. `AbstractTaskWorker` treats it as retryable, so the step runs four times before the
incident, though no retry can find the case worker.

Done when a 404 from employee raises the incident on the first attempt, as `NonRetryableException` does.
