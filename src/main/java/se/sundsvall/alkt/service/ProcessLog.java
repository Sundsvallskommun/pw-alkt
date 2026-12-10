package se.sundsvall.alkt.service;

import generated.se.sundsvall.supportmanagement.ProcessActivity;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.camunda.bpm.client.task.ExternalTask;
import org.springframework.stereotype.Component;
import se.sundsvall.alkt.configuration.ProcessLogProperties;
import se.sundsvall.alkt.configuration.ProcessLogProperties.PhaseTexts;
import se.sundsvall.alkt.configuration.ProcessLogProperties.StepTexts;
import se.sundsvall.alkt.integration.operaton.OperatonIntegration;
import se.sundsvall.dept44.requestid.RequestId;

import static java.time.ZoneOffset.UTC;
import static org.apache.commons.lang3.StringUtils.abbreviate;
import static se.sundsvall.alkt.Constants.ERROR_CODE_INCIDENT;
import static se.sundsvall.alkt.Constants.ERROR_CODE_RETRY;
import static se.sundsvall.alkt.Constants.ERROR_CODE_TERMINATED;

/**
 * Writes the entries of the activity log: activityName is what the case worker reads, message is for whoever debugs.
 * The texts come from configuration, then from the name in the model, then from the id.
 */
@Component
public class ProcessLog {

	private static final String ACTIVITY_TYPE_TASK = "TASK";
	private static final String ACTIVITY_TYPE_PHASE = "PHASE";
	private static final String ACTIVITY_TYPE_INCIDENT = "INCIDENT";
	private static final String ACTIVITY_TYPE_RECONCILIATION = "RECONCILIATION";
	private static final String ERROR_CODE_SKIPPED = "SKIPPED";
	private static final String ERROR_CODE_REJECTED = "REJECTED";
	// Support Management refuses a severity it does not know.
	private static final String SEVERITY_INFO = "INFO";
	private static final String SEVERITY_WARN = "WARN";
	private static final String SEVERITY_ERROR = "ERROR";

	public enum Outcome {
		DONE,
		RETRY,
		FAILED,
		SKIPPED,
		REJECTED,
		SETTLED_COMPLETED,
		SETTLED_TERMINATED
	}

	// The lengths Support Management accepts. A longer value costs the whole report, so it is cut here.
	private static final int MAX_ID_LENGTH = 255;
	private static final int MAX_NAME_LENGTH = 255;
	private static final int MAX_ERROR_CODE_LENGTH = 64;
	private static final int MAX_MESSAGE_LENGTH = 2048;

	private final ProcessLogProperties properties;
	private final OperatonIntegration operatonIntegration;
	private final Clock clock;

	ProcessLog(final ProcessLogProperties properties, final OperatonIntegration operatonIntegration, final Clock clock) {
		this.properties = properties;
		this.operatonIntegration = operatonIntegration;
		this.clock = clock;
	}

	/**
	 * The incident the reconciliation writes for this task has the bare activity id, so a task that succeeds on a retry
	 * from Cockpit needs another id. A fixed suffix still lets a replayed done report be dropped.
	 */
	public ProcessActivity taskDone(final ExternalTask externalTask, final String logMessage) {
		return entry(ACTIVITY_TYPE_TASK, externalTask.getActivityId() + "#done", nameOf(externalTask, Outcome.DONE), SEVERITY_INFO, null,
			"%s, x-request-id %s".formatted(logMessage, RequestId.get()), now());
	}

	/** As taskDone, named with the done text of the variant when the step has one, else with its done text. */
	public ProcessActivity taskDone(final ExternalTask externalTask, final String logMessage, final String doneVariant) {
		final var entry = taskDone(externalTask, logMessage);
		Optional.ofNullable(properties.steps().get(externalTask.getActivityId()))
			.map(StepTexts::doneVariants)
			.map(variants -> variants.get(doneVariant))
			.ifPresent(name -> entry.activityName(abbreviate(name, MAX_NAME_LENGTH)));
		return entry;
	}

	/** A step with nothing to do for this errand. Nothing failed, so it is no warning. */
	public ProcessActivity taskSkipped(final ExternalTask externalTask, final String technicalMessage) {
		return entry(ACTIVITY_TYPE_TASK, externalTask.getActivityId() + "#skipped", nameOf(externalTask, Outcome.SKIPPED), SEVERITY_INFO, null, technicalMessage, now());
	}

	/**
	 * Every choice by the case worker runs the step as a new external task, so its id gives each refusal an entry of its
	 * own while a replayed report of the same run is dropped.
	 */
	public ProcessActivity taskRejected(final ExternalTask externalTask, final String logMessage) {
		return entry(ACTIVITY_TYPE_TASK, "%s#rejected#%s".formatted(externalTask.getActivityId(), externalTask.getId()), nameOf(externalTask, Outcome.REJECTED),
			SEVERITY_WARN, ERROR_CODE_REJECTED, "%s, x-request-id %s".formatted(logMessage, RequestId.get()), now());
	}

	/**
	 * Support Management keeps one entry per task and id, and every run of a task, a retry from Cockpit included, is the
	 * same task. The time of the failure goes into the id, since the attempt count starts over when Cockpit sets retries.
	 */
	public ProcessActivity taskFailed(final ExternalTask externalTask, final Outcome outcome, final String technicalMessage) {
		final var severity = Optional.of(SEVERITY_ERROR).filter(level -> outcome == Outcome.FAILED).orElse(SEVERITY_WARN);
		final var errorCode = switch (outcome) {
			case FAILED -> ERROR_CODE_INCIDENT;
			case SKIPPED -> ERROR_CODE_SKIPPED;
			default -> ERROR_CODE_RETRY;
		};
		final var occurredAt = now();
		return entry(ACTIVITY_TYPE_TASK, "%s#%d".formatted(externalTask.getActivityId(), occurredAt.toInstant().toEpochMilli()), nameOf(externalTask, outcome),
			severity, errorCode, technicalMessage, occurredAt);
	}

	public ProcessActivity phaseEntered(final String phaseId, final String phaseName) {
		final var name = Optional.ofNullable(properties.phases().get(phaseId))
			.map(PhaseTexts::entered)
			.orElseGet(() -> orId(phaseName, phaseId));
		return entry(ACTIVITY_TYPE_PHASE, phaseId, name, SEVERITY_INFO, null, "Phase '%s' entered".formatted(phaseId), now());
	}

	/** The id is the activity alone, so that an incident already in the log is not written again. */
	public ProcessActivity incident(final String processDefinitionId, final String activityId, final String message, final OffsetDateTime occurredAt) {
		final var name = stepText(activityId, Outcome.FAILED).orElseGet(() -> orId(operatonIntegration.labelOf(processDefinitionId, activityId), activityId));
		return entry(ACTIVITY_TYPE_INCIDENT, activityId, name, SEVERITY_ERROR, ERROR_CODE_INCIDENT, message, orNow(occurredAt));
	}

	public ProcessActivity settled(final Outcome outcome, final String message, final OffsetDateTime occurredAt) {
		if (outcome == Outcome.SETTLED_TERMINATED) {
			return entry(ACTIVITY_TYPE_RECONCILIATION, null, properties.process().settledTerminated(), SEVERITY_ERROR, ERROR_CODE_TERMINATED, message, orNow(occurredAt));
		}
		return entry(ACTIVITY_TYPE_RECONCILIATION, null, properties.process().settledCompleted(), SEVERITY_WARN, null, message, orNow(occurredAt));
	}

	private String nameOf(final ExternalTask externalTask, final Outcome outcome) {
		final var activityId = externalTask.getActivityId();
		return stepText(activityId, outcome)
			.orElseGet(() -> orId(operatonIntegration.labelOf(externalTask.getProcessDefinitionId(), activityId), activityId));
	}

	private Optional<String> stepText(final String activityId, final Outcome outcome) {
		return Optional.ofNullable(properties.steps().get(activityId))
			.map(texts -> switch (outcome)
			{
				case DONE -> texts.done();
				case RETRY -> texts.retry();
				case FAILED -> texts.failed();
				case SKIPPED -> texts.skipped();
				case REJECTED -> texts.rejected();
				default -> null;
			});
	}

	private static String orId(final String name, final String id) {
		return Optional.ofNullable(name).orElse(id);
	}

	private static ProcessActivity entry(final String type, final String activityId, final String name, final String severity, final String errorCode,
		final String message, final OffsetDateTime occurredAt) {
		return new ProcessActivity()
			.activityType(type)
			.activityId(abbreviate(activityId, MAX_ID_LENGTH))
			.activityName(abbreviate(name, MAX_NAME_LENGTH))
			.severity(severity)
			.errorCode(abbreviate(errorCode, MAX_ERROR_CODE_LENGTH))
			.message(abbreviate(message, MAX_MESSAGE_LENGTH))
			.occurredAt(occurredAt);
	}

	private OffsetDateTime now() {
		return OffsetDateTime.now(clock.withZone(UTC));
	}

	/** Support Management requires occurredAt, but the engine fields it is read from are nullable. */
	private OffsetDateTime orNow(final OffsetDateTime occurredAt) {
		return Optional.ofNullable(occurredAt).orElseGet(this::now);
	}
}
