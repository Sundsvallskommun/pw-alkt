package se.sundsvall.alkt.businesslogic.worker;

import org.camunda.bpm.client.task.ExternalTask;
import org.camunda.bpm.client.task.ExternalTaskService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.alkt.businesslogic.handler.FailureHandler;
import se.sundsvall.alkt.exception.NonRetryableException;
import se.sundsvall.alkt.service.CustomerMessageService;
import se.sundsvall.alkt.service.ProcessReportService;
import se.sundsvall.alkt.service.model.ProcessStateReport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.alkt.Constants.PROCESS_VARIABLE_ERRAND_ID;
import static se.sundsvall.alkt.Constants.PROCESS_VARIABLE_MUNICIPALITY_ID;
import static se.sundsvall.alkt.Constants.PROCESS_VARIABLE_NAMESPACE;
import static se.sundsvall.alkt.businesslogic.worker.NotifyCustomerWorker.INPUT_PARAMETER_MESSAGE;
import static se.sundsvall.alkt.businesslogic.worker.PublishDocumentWorker.INPUT_PARAMETER_DOCUMENT_TITLE;

@ExtendWith(MockitoExtension.class)
class PublishDocumentWorkerTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "ALKT";
	private static final String ERRAND_ID = "c2b1f9a4-3d1e-4a57-9a0e-6f1e2b7d8c90";

	@Mock
	private ProcessReportService processReportServiceMock;

	@Mock
	private FailureHandler failureHandlerMock;

	@Mock
	private CustomerMessageService customerMessageServiceMock;

	@Mock
	private ExternalTask externalTaskMock;

	@Mock
	private ExternalTaskService externalTaskServiceMock;

	@InjectMocks
	private PublishDocumentWorker worker;

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '"', value = {
		"true|Message 'permit-certificate' sent with document 'Tillståndsbevis'",
		"false|Message 'permit-certificate' already sent with document 'Tillståndsbevis', not sent again"
	})
	void sendsTheDocumentNamedByTheStep(final boolean sent, final String logMessage) {
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_MUNICIPALITY_ID)).thenReturn(MUNICIPALITY_ID);
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_NAMESPACE)).thenReturn(NAMESPACE);
		when(externalTaskMock.getVariable(PROCESS_VARIABLE_ERRAND_ID)).thenReturn(ERRAND_ID);
		when(externalTaskMock.getVariable(INPUT_PARAMETER_MESSAGE)).thenReturn("permit-certificate");
		when(externalTaskMock.getVariable(INPUT_PARAMETER_DOCUMENT_TITLE)).thenReturn("Tillståndsbevis");
		when(externalTaskMock.getActivityId()).thenReturn("external_task_publish_permit_certificate");
		when(customerMessageServiceMock.sendDocument(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, "permit-certificate", "Tillståndsbevis")).thenReturn(sent);

		final var result = worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock);

		assertThat(result).isEqualTo(ProcessStateReport.running("external_task_publish_permit_certificate", null).withLogMessage(logMessage));
		verifyNoInteractions(failureHandlerMock, processReportServiceMock);
	}

	@Test
	void failsWithoutRetryWhenTheStepNamesNoDocument() {
		when(externalTaskMock.getVariable(INPUT_PARAMETER_MESSAGE)).thenReturn("permit-certificate");

		assertThatThrownBy(() -> worker.executeBusinessLogic(externalTaskMock, externalTaskServiceMock))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("The step names no message or no document to send, see the input parameters in the bpmn schema");

		verifyNoInteractions(customerMessageServiceMock);
	}
}
