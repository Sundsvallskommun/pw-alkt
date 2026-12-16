package se.sundsvall.alkt.integration.messaging.mapper;

import generated.se.sundsvall.messaging.DigitalMailAttachment;
import generated.se.sundsvall.messaging.DigitalMailParty;
import generated.se.sundsvall.messaging.DigitalMailRequest;
import generated.se.sundsvall.messaging.DigitalMailSender;
import generated.se.sundsvall.messaging.DigitalMailSenderSupportInfo;
import generated.se.sundsvall.supportmanagement.Stakeholder;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import se.sundsvall.alkt.configuration.PermitCertificateProperties.Letter;
import se.sundsvall.alkt.configuration.PermitCertificateProperties.SupportInfo;

import static generated.se.sundsvall.messaging.DigitalMailAttachment.ContentTypeEnum.APPLICATION_PDF;
import static generated.se.sundsvall.messaging.DigitalMailRequest.ContentTypeEnum.TEXT_PLAIN;

public final class MessagingMapper {

	private MessagingMapper() {}

	public static DigitalMailRequest toDigitalMailRequest(final Stakeholder permitHolder, final SupportInfo supportInfo, final String department, final Letter letter, final String fileName,
		final byte[] certificate) {
		return new DigitalMailRequest()
			.party(new DigitalMailParty().partyIds(List.of(UUID.fromString(permitHolder.getExternalId()))))
			.sender(new DigitalMailSender().supportInfo(new DigitalMailSenderSupportInfo()
				.text(supportInfo.text())
				.emailAddress(supportInfo.emailAddress())
				.phoneNumber(supportInfo.phoneNumber())
				.url(supportInfo.url())))
			.subject(letter.subject())
			.department(department)
			.contentType(TEXT_PLAIN)
			.body(letter.body())
			.attachments(List.of(new DigitalMailAttachment()
				.contentType(APPLICATION_PDF)
				.content(Base64.getEncoder().encodeToString(certificate))
				.filename(fileName)));
	}
}
