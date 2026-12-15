package se.sundsvall.alkt.businesslogic.worker;

import org.camunda.bpm.client.spring.annotation.ExternalTaskSubscription;
import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.springframework.stereotype.Component;
import se.sundsvall.alkt.businesslogic.handler.FailureHandler;
import se.sundsvall.alkt.service.PartialApprovalService;
import se.sundsvall.alkt.service.ProcessReportService;
import se.sundsvall.alkt.service.model.ProcessStateReport;

import static se.sundsvall.alkt.Constants.PROCESS_VARIABLE_ASSET_ID;
import static se.sundsvall.dept44.util.LogUtils.sanitizeForLogging;

@Component
@ExternalTaskSubscription(topicName = "CreatePartialApprovalDocumentTask", lockDuration = AbstractTaskWorker.LOCK_DURATION_COVERING_TIMEOUTS_IN_MILLISECONDS)
public class CreatePartialApprovalDocumentWorker extends AbstractTaskWorker {

	private final PartialApprovalService partialApprovalService;

	CreatePartialApprovalDocumentWorker(final ProcessReportService processReportService, final FailureHandler failureHandler, final PartialApprovalService partialApprovalService) {
		super(processReportService, failureHandler);
		this.partialApprovalService = partialApprovalService;
	}

	@Override
	protected ProcessStateReport executeBusinessLogic(final ExternalTask externalTask, final ExternalTaskService externalTaskService) {
		final var attachmentId = partialApprovalService.createDocument(getMunicipalityId(externalTask), getNamespace(externalTask), getErrandId(externalTask),
			externalTask.getVariable(PROCESS_VARIABLE_ASSET_ID), getProcessType(externalTask).getAssetType().getSchema());

		logInfo("Errand {} has partial approval document {}", sanitizeForLogging(getErrandId(externalTask)), sanitizeForLogging(attachmentId));

		return running(externalTask)
			.withLogMessage("Partial approval document '%s' found or created".formatted(attachmentId));
	}
}
