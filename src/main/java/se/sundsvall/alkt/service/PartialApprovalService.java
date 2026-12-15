package se.sundsvall.alkt.service;

import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.stereotype.Service;
import se.sundsvall.alkt.exception.NonRetryableException;
import se.sundsvall.alkt.integration.partyassets.PartyAssetsIntegration;
import se.sundsvall.alkt.integration.supportmanagement.SupportManagementIntegration;
import se.sundsvall.alkt.integration.templating.TemplatingIntegration;
import se.sundsvall.alkt.service.model.PermitSchema;
import se.sundsvall.dept44.problem.Problem;

import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static se.sundsvall.alkt.integration.partyassets.mapper.PartyAssetsMapper.findPermitParameter;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.findAttachmentId;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.toCaseFileName;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.toPremisesMunicipalityId;
import static se.sundsvall.alkt.integration.templating.mapper.PartialApprovalMapper.toPartialApprovalParameters;

@Service
public class PartialApprovalService {

	private static final String DOCUMENT_TITLE = "Beslut om delvis bifall";
	private static final String TEMPLATE = "partial-approval-decision";

	private final SupportManagementIntegration supportManagementIntegration;
	private final PartyAssetsIntegration partyAssetsIntegration;
	private final TemplatingIntegration templatingIntegration;

	PartialApprovalService(final SupportManagementIntegration supportManagementIntegration, final PartyAssetsIntegration partyAssetsIntegration, final TemplatingIntegration templatingIntegration) {
		this.supportManagementIntegration = supportManagementIntegration;
		this.partyAssetsIntegration = partyAssetsIntegration;
		this.templatingIntegration = templatingIntegration;
	}

	/**
	 * Compares the application with the permit as it was granted. A rerun finds the document an earlier attempt uploaded by
	 * its file name and by it being uploaded after the decision was created.
	 */
	public String createDocument(final String municipalityId, final String namespace, final String errandId, final String assetId, final PermitSchema schema) {
		final var errand = supportManagementIntegration.getErrand(municipalityId, namespace, errandId);
		final var decision = supportManagementIntegration.getCompletedDecision(municipalityId, namespace, errandId)
			.orElseThrow(() -> Problem.valueOf(NOT_FOUND, "Errand '%s' has no completed decision to describe".formatted(errandId)));
		final var fileName = toCaseFileName(DOCUMENT_TITLE, errand);
		final var decisionCreated = Optional.ofNullable(decision.getCreated()).orElse(OffsetDateTime.MIN);

		return findAttachmentId(supportManagementIntegration.getAttachments(municipalityId, namespace, errandId), fileName, decisionCreated)
			.orElseGet(() -> {
				if (isBlank(decision.getJustification())) {
					throw new NonRetryableException("Decision of errand '%s' is a partial approval without a justification to give the permit holder".formatted(errandId));
				}
				final var permit = findPermitParameter(partyAssetsIntegration.getAsset(municipalityId, assetId).asset(), schema)
					.orElseThrow(() -> new NonRetryableException("Asset '%s' has no JSON parameter '%s' to compare the application with".formatted(assetId, schema.getName())));
				final var pdf = templatingIntegration.renderPdf(toPremisesMunicipalityId(errand), TEMPLATE, toPartialApprovalParameters(schema, permit.getValue(), decision, errand));
				return supportManagementIntegration.createPdfAttachment(municipalityId, namespace, errandId, fileName, pdf);
			});
	}
}
