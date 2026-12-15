package se.sundsvall.alkt.businesslogic.worker;

import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.springframework.stereotype.Component;
import se.sundsvall.alkt.businesslogic.handler.FailureHandler;
import se.sundsvall.alkt.exception.NonRetryableException;
import se.sundsvall.alkt.service.CustomerMessageService;
import se.sundsvall.alkt.service.ProcessReportService;
import se.sundsvall.alkt.service.model.ProcessStateReport;

import static org.apache.commons.lang3.StringUtils.isBlank;
import static se.sundsvall.alkt.businesslogic.worker.NotifyCustomerWorker.INPUT_PARAMETER_MESSAGE;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;

@Component
@ExternalTaskSubscription(topicName = "PublishDocumentTask", lockDuration = AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS)
public class PublishDocumentWorker extends AbstractTaskWorker {

	static final String INPUT_PARAMETER_DOCUMENT_TITLE = "documentTitle";

	private final CustomerMessageService customerMessageService;

	PublishDocumentWorker(final ProcessReportService processReportService, final FailureHandler failureHandler, final CustomerMessageService customerMessageService) {
		super(processReportService, failureHandler);
		this.customerMessageService = customerMessageService;
	}

	@Override
	protected ProcessStateReport executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
		final String message = externalTask.getVariable(INPUT_PARAMETER_MESSAGE);
		final String documentTitle = externalTask.getVariable(INPUT_PARAMETER_DOCUMENT_TITLE);
		if (isBlank(message) || isBlank(documentTitle)) {
			throw new NonRetryableException("The step names no message or no document to send, see the input parameters in the bpmn schema");
		}

		final var report = running(externalTask);
		if (customerMessageService.sendDocument(getMunicipalityId(externalTask), getNamespace(externalTask), getErrandId(externalTask), message, documentTitle)) {
			logInfo("Document {} was sent to the customer of errand {}", sanitizeForLogging(documentTitle), sanitizeForLogging(getErrandId(externalTask)));
			return report.withLogMessage("Message '%s' sent with document '%s'".formatted(message, documentTitle));
		}

		logInfo("Document {} had already been sent to the customer of errand {}", sanitizeForLogging(documentTitle), sanitizeForLogging(getErrandId(externalTask)));
		return report.withLogMessage("Message '%s' already sent with document '%s', not sent again".formatted(message, documentTitle));
	}
}
