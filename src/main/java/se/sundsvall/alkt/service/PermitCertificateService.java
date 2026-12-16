package se.sundsvall.alkt.service;

import generated.se.sundsvall.messaging.DeliveryResult;
import generated.se.sundsvall.messaging.Mailbox;
import generated.se.sundsvall.messaging.MessageResult;
import generated.se.sundsvall.messaging.MessageStatus;
import generated.se.sundsvall.supportmanagement.Errand;
import generated.se.sundsvall.supportmanagement.Parameter;
import generated.se.sundsvall.supportmanagement.Stakeholder;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import se.sundsvall.alkt.configuration.PermitCertificateProperties;
import se.sundsvall.alkt.configuration.PermitCertificateProperties.Letter;
import se.sundsvall.alkt.exception.NonRetryableException;
import se.sundsvall.alkt.integration.messaging.MessagingIntegration;
import se.sundsvall.alkt.integration.partyassets.PartyAssetsIntegration;
import se.sundsvall.alkt.integration.supportmanagement.SupportManagementIntegration;
import se.sundsvall.alkt.service.model.CertificateDelivery;
import se.sundsvall.alkt.service.model.ProcessType;
import se.sundsvall.dept44.exception.ClientProblem;
import se.sundsvall.dept44.problem.Problem;

import static generated.se.sundsvall.messaging.MessageStatus.SENT;
import static java.lang.Boolean.TRUE;
import static java.util.Collections.emptyList;
import static java.util.function.Predicate.not;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.PRECONDITION_FAILED;
import static se.sundsvall.alkt.Constants.NO_PERMIT_HOLDER_MESSAGE;
import static se.sundsvall.alkt.integration.messaging.mapper.MessagingMapper.toDigitalMailRequest;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.findPermitHolder;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.toCaseFileName;
import static se.sundsvall.alkt.util.FailureDescription.describe;

@Service
public class PermitCertificateService {

	// Values: DIGITAL_MAIL, then the message id in messaging. PENDING from just before the send, and left in place when
	// the outcome is unknown.
	private static final String ERRAND_PARAMETER_PERMIT_CERTIFICATE_DELIVERY = "permitCertificateDelivery";
	private static final List<String> PENDING_MARKER = List.of("PENDING");
	private static final String DIGITAL_MAIL_MARKER = "DIGITAL_MAIL";
	private static final int MARKER_WRITE_ATTEMPTS = 3;

	private final SupportManagementIntegration supportManagementIntegration;
	private final PartyAssetsIntegration partyAssetsIntegration;
	private final MessagingIntegration messagingIntegration;
	private final PermitCertificateProperties properties;

	PermitCertificateService(final SupportManagementIntegration supportManagementIntegration, final PartyAssetsIntegration partyAssetsIntegration,
		final MessagingIntegration messagingIntegration, final PermitCertificateProperties properties) {
		this.supportManagementIntegration = supportManagementIntegration;
		this.partyAssetsIntegration = partyAssetsIntegration;
		this.messagingIntegration = messagingIntegration;
		this.properties = properties;
	}

	/** Empty when the permit holder has no reachable mailbox, and nothing was sent. */
	public Optional<CertificateDelivery> sendCertificate(final String municipalityId, final String namespace, final String errandId, final ProcessType processType, final String assetId) {
		final var errand = supportManagementIntegration.getErrand(municipalityId, namespace, errandId);
		final var marker = findMarker(errand);
		if (marker.filter(PENDING_MARKER::equals).isPresent()) {
			throw new NonRetryableException("""
				The permit certificate of errand '%s' may already have been sent, as an earlier attempt did not learn whether it was. \
				Check in messaging whether it reached the permit holder. If it did, set errand parameter '%s' to '%s' and \
				the message id, otherwise remove it to send the certificate again""".formatted(errandId, ERRAND_PARAMETER_PERMIT_CERTIFICATE_DELIVERY, DIGITAL_MAIL_MARKER));
		}
		final var alreadySent = marker.filter(values -> values.size() == 2)
			.map(values -> new CertificateDelivery(values.get(1), true));
		if (alreadySent.isPresent()) {
			return alreadySent;
		}
		final var letter = properties.letters().get(processType.getKey());
		final var permitHolder = findPermitHolder(errand)
			.orElseThrow(() -> new NonRetryableException(NO_PERMIT_HOLDER_MESSAGE.formatted(errandId)));
		if (!hasReachableMailbox(municipalityId, permitHolder)) {
			return Optional.empty();
		}
		final var certificate = partyAssetsIntegration.findCertificate(municipalityId, assetId)
			.orElseThrow(() -> new NonRetryableException("Asset '%s' has no permit certificate to send".formatted(assetId)));
		final var fileName = toCaseFileName("Tillståndsbevis", errand);

		writeMarker(municipalityId, namespace, errandId, PENDING_MARKER);
		return Optional.of(sendAndMark(new Target(municipalityId, namespace, errandId), () -> sendDigitalMail(municipalityId, permitHolder, letter, fileName, certificate)));
	}

	/**
	 * A result or a 4xx or an open circuit tells the send went nowhere. The marker is then removed for a retry. Any other
	 * failure keeps the marker and stops on an incident.
	 */
	private CertificateDelivery sendAndMark(final Target target, final Supplier<MessageResult> send) {
		final MessageResult message;
		try {
			message = send.get();
		} catch (final ClientProblem | CallNotPermittedException e) {
			writeMarker(target.municipalityId(), target.namespace(), target.errandId(), emptyList());
			throw e;
		} catch (final RuntimeException e) {
			throw new NonRetryableException("The permit certificate of errand '%s' may have been sent, as the answer from messaging does not tell: %s".formatted(target.errandId(), describe(e)), e);
		}
		if (isDelivered(message)) {
			return markSent(target, new CertificateDelivery(message.getMessageId().toString(), false));
		}
		writeMarker(target.municipalityId(), target.namespace(), target.errandId(), emptyList());
		throw Problem.valueOf(BAD_GATEWAY, "The permit certificate of errand '%s' was not delivered as digital mail, delivery statuses %s".formatted(target.errandId(), statusesOf(message)));
	}

	private static Optional<List<String>> findMarker(final Errand errand) {
		return Optional.ofNullable(errand.getParameters()).orElse(emptyList()).stream()
			.filter(parameter -> ERRAND_PARAMETER_PERMIT_CERTIFICATE_DELIVERY.equals(parameter.getKey()))
			.map(Parameter::getValues)
			.filter(Objects::nonNull)
			.findFirst();
	}

	private CertificateDelivery markSent(final Target target, final CertificateDelivery delivery) {
		try {
			writeMarker(target.municipalityId(), target.namespace(), target.errandId(), List.of(DIGITAL_MAIL_MARKER, delivery.messageId()));
		} catch (final RuntimeException e) {
			throw new NonRetryableException("The permit certificate of errand '%s' was sent as digital mail with message id '%s' but could not be marked on the errand: %s"
				.formatted(target.errandId(), delivery.messageId(), describe(e)), e);
		}
		return delivery;
	}

	/**
	 * Written with the version of a fresh read, so a change saved meanwhile is kept. A 412 is retried here rather than
	 * by the task, which would send the certificate again. No values removes the marker.
	 */
	private void writeMarker(final String municipalityId, final String namespace, final String errandId, final List<String> values) {
		for (var attempt = 1;; attempt++) {
			final var errand = supportManagementIntegration.getErrand(municipalityId, namespace, errandId);
			final var parameters = Stream.concat(
				Optional.ofNullable(errand.getParameters()).orElse(emptyList()).stream().filter(parameter -> !ERRAND_PARAMETER_PERMIT_CERTIFICATE_DELIVERY.equals(parameter.getKey())),
				Stream.of(values).filter(not(List::isEmpty)).map(markerValues -> new Parameter().key(ERRAND_PARAMETER_PERMIT_CERTIFICATE_DELIVERY).values(markerValues)))
				.toList();
			try {
				supportManagementIntegration.updateErrandParameters(municipalityId, namespace, errandId, errand.getVersion(), parameters);
				return;
			} catch (final ClientProblem e) {
				if (!PRECONDITION_FAILED.equals(e.getStatus()) || attempt == MARKER_WRITE_ATTEMPTS) {
					throw e;
				}
			}
		}
	}

	private static boolean isDelivered(final MessageResult message) {
		final var statuses = statusesOf(message);
		return !statuses.isEmpty() && statuses.stream().allMatch(SENT::equals);
	}

	private static List<MessageStatus> statusesOf(final MessageResult message) {
		return Optional.ofNullable(message.getDeliveries()).orElse(emptyList()).stream()
			.map(DeliveryResult::getStatus)
			.toList();
	}

	private boolean hasReachableMailbox(final String municipalityId, final Stakeholder permitHolder) {
		return messagingIntegration.getMailboxes(municipalityId, properties.organizationNumber(), permitHolder.getExternalId()).stream()
			.map(Mailbox::getReachable)
			.anyMatch(TRUE::equals);
	}

	private MessageResult sendDigitalMail(final String municipalityId, final Stakeholder permitHolder, final Letter letter, final String fileName, final byte[] certificate) {
		final var result = messagingIntegration.sendDigitalMail(municipalityId, properties.organizationNumber(),
			toDigitalMailRequest(permitHolder, properties.supportInfo(), properties.department(), letter, fileName, certificate));
		return Optional.ofNullable(result.getMessages()).orElse(emptyList()).stream().findFirst().orElseGet(MessageResult::new);
	}

	private record Target(String municipalityId, String namespace, String errandId) {}
}
