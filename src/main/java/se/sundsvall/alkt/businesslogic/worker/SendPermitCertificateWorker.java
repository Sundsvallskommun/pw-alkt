package se.sundsvall.alkt.businesslogic.worker;

import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.springframework.stereotype.Component;
import se.sundsvall.alkt.businesslogic.handler.FailureHandler;
import se.sundsvall.alkt.service.PermitCertificateService;
import se.sundsvall.alkt.service.ProcessReportService;
import se.sundsvall.alkt.service.model.ProcessStateReport;

import static se.sundsvall.alkt.Constants.PROCESS_VARIABLE_ASSET_ID;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;

@Component
@ExternalTaskSubscription(topicName = "SendPermitCertificateTask", lockDuration = AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS)
public class SendPermitCertificateWorker extends AbstractTaskWorker {

	// The keys of the done texts of the step under process-log.
	private static final String DIGITAL_MAIL = "digital-mail";
	private static final String NO_MAILBOX = "no-mailbox";

	private final PermitCertificateService permitCertificateService;

	SendPermitCertificateWorker(final ProcessReportService processReportService, final FailureHandler failureHandler, final PermitCertificateService permitCertificateService) {
		super(processReportService, failureHandler);
		this.permitCertificateService = permitCertificateService;
	}

	@Override
	protected ProcessStateReport executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
		final var delivery = permitCertificateService.sendCertificate(getMunicipalityId(externalTask), getNamespace(externalTask), getErrandId(externalTask),
			getProcessType(externalTask), externalTask.getVariable(PROCESS_VARIABLE_ASSET_ID));
		final var errandId = sanitizeForLogging(getErrandId(externalTask));

		if (delivery.isEmpty()) {
			logInfo("Errand {} did not have its permit certificate sent, as the permit holder has no reachable mailbox", errandId);
			return running(externalTask).withDoneVariant(NO_MAILBOX)
				.withLogMessage("Permit certificate not sent as digital mail, the permit holder has no reachable mailbox");
		}
		final var report = running(externalTask).withDoneVariant(DIGITAL_MAIL);
		final var messageId = delivery.get().messageId();
		if (delivery.get().alreadySent()) {
			logInfo("Errand {} already had its permit certificate sent as digital mail", errandId);
			return report.withLogMessage("Permit certificate already sent as digital mail, message '%s', not sent again".formatted(messageId));
		}
		logInfo("Errand {} had its permit certificate sent as digital mail", errandId);
		return report.withLogMessage("Permit certificate sent as digital mail, message '%s'".formatted(messageId));
	}
}
