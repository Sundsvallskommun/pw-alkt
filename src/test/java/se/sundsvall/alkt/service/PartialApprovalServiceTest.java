package se.sundsvall.alkt.service;

import generated.se.sundsvall.partyassets.Asset;
import generated.se.sundsvall.partyassets.AssetJsonParameter;
import generated.se.sundsvall.supportmanagement.Decision;
import generated.se.sundsvall.supportmanagement.Errand;
import generated.se.sundsvall.supportmanagement.ErrandAttachment;
import generated.se.sundsvall.supportmanagement.Parameter;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import se.sundsvall.alkt.exception.NonRetryableException;
import se.sundsvall.alkt.integration.partyassets.PartyAssetsIntegration;
import se.sundsvall.alkt.integration.partyassets.model.VersionedAsset;
import se.sundsvall.alkt.integration.supportmanagement.SupportManagementIntegration;
import se.sundsvall.alkt.integration.templating.TemplatingIntegration;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static se.sundsvall.alkt.service.model.PermitSchema.ALCOHOL;

@ExtendWith(MockitoExtension.class)
class PartialApprovalServiceTest {

	private static final String MUNICIPALITY_ID = "2281";
	private static final String NAMESPACE = "ALKT";
	private static final String ERRAND_ID = "c2b1f9a4-3d1e-4a57-9a0e-6f1e2b7d8c90";
	private static final String ASSET_ID = "9c8b7a6d-5e4f-4a3b-2c1d-0e9f8a7b6c5d";
	private static final String FILE_NAME = "Beslut om delvis bifall ALKT-2026-000123.pdf";
	private static final OffsetDateTime DECISION_CREATED = OffsetDateTime.parse("2026-11-03T09:00:00+01:00");
	private static final byte[] PDF = {
		37, 80, 68, 70
	};

	@Mock
	private SupportManagementIntegration supportManagementIntegrationMock;

	@Mock
	private PartyAssetsIntegration partyAssetsIntegrationMock;

	@Mock
	private TemplatingIntegration templatingIntegrationMock;

	@Captor
	private ArgumentCaptor<Map<String, Object>> parametersCaptor;

	@InjectMocks
	private PartialApprovalService service;

	private static Errand errand() {
		return new Errand().id(ERRAND_ID).errandNumber("ALKT-2026-000123")
			.parameters(List.of(new Parameter().key("premisesMunicipalityId").values(List.of("2281"))));
	}

	@Test
	void rendersTheDocumentFromThePermitAndUploadsItToTheErrand() {
		final var permit = JsonMapper.builder().build().readTree("{\"premises\":{\"name\":\"Restaurang Kajen\"}}");
		when(supportManagementIntegrationMock.getErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(errand());
		when(supportManagementIntegrationMock.getCompletedDecision(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.thenReturn(Optional.of(new Decision().created(DECISION_CREATED).justification("Närboende störs efter klockan 03.")));
		when(supportManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of());
		when(partyAssetsIntegrationMock.getAsset(MUNICIPALITY_ID, ASSET_ID))
			.thenReturn(new VersionedAsset(new Asset().jsonParameters(List.of(new AssetJsonParameter().key(ALCOHOL.getName()).value(permit))), "1"));
		when(templatingIntegrationMock.renderPdf(eq("2281"), eq("partial-approval-decision"), parametersCaptor.capture())).thenReturn(PDF);
		when(supportManagementIntegrationMock.createPdfAttachment(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, FILE_NAME, PDF)).thenReturn("attachment-id");

		assertThat(service.createDocument(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, ASSET_ID, ALCOHOL)).isEqualTo("attachment-id");

		assertThat(parametersCaptor.getValue())
			.containsEntry("premisesName", "Restaurang Kajen")
			.containsEntry("justification", "Närboende störs efter klockan 03.");
	}

	@Test
	void givesTheDocumentAnEarlierAttemptUploaded() {
		when(supportManagementIntegrationMock.getErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(errand());
		when(supportManagementIntegrationMock.getCompletedDecision(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(Optional.of(new Decision().created(DECISION_CREATED)));
		when(supportManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID))
			.thenReturn(List.of(new ErrandAttachment().id("uploaded-id").fileName(FILE_NAME).created(DECISION_CREATED.plusMinutes(5))));

		assertThat(service.createDocument(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, ASSET_ID, ALCOHOL)).isEqualTo("uploaded-id");

		verifyNoInteractions(partyAssetsIntegrationMock, templatingIntegrationMock);
		verify(supportManagementIntegrationMock, never()).createPdfAttachment(any(), any(), any(), any(), any());
	}

	@Test
	void failsWithoutRetryWhenTheDecisionHasNoJustification() {
		when(supportManagementIntegrationMock.getErrand(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(errand());
		when(supportManagementIntegrationMock.getCompletedDecision(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(Optional.of(new Decision().justification(" ")));
		when(supportManagementIntegrationMock.getAttachments(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID)).thenReturn(List.of());

		assertThatThrownBy(() -> service.createDocument(MUNICIPALITY_ID, NAMESPACE, ERRAND_ID, ASSET_ID, ALCOHOL))
			.isInstanceOf(NonRetryableException.class)
			.hasMessage("Decision of errand '%s' is a partial approval without a justification to give the permit holder".formatted(ERRAND_ID));

		verifyNoInteractions(templatingIntegrationMock);
	}
}
