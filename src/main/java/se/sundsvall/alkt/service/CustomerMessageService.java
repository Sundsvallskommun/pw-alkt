package se.sundsvall.alkt.service;

import generated.se.sundsvall.supportmanagement.Conversation;
import generated.se.sundsvall.supportmanagement.ConversationRequest;
import generated.se.sundsvall.supportmanagement.Decision;
import generated.se.sundsvall.supportmanagement.Errand;
import generated.se.sundsvall.supportmanagement.Identifier;
import generated.se.sundsvall.supportmanagement.Message;
import generated.se.sundsvall.supportmanagement.MessageRequest;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import se.sundsvall.alkt.configuration.CustomerMessageProperties;
import se.sundsvall.alkt.exception.NonRetryableException;
import se.sundsvall.alkt.integration.supportmanagement.SupportManagementIntegration;
import se.sundsvall.dept44.problem.Problem;

import static generated.se.sundsvall.supportmanagement.ConversationType.EXTERNAL;
import static generated.se.sundsvall.supportmanagement.Identifier.TypeEnum.PARTY_ID;
import static java.lang.Boolean.FALSE;
import static java.util.Collections.emptyList;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static se.sundsvall.alkt.Constants.NO_PERMIT_HOLDER_MESSAGE;
import static se.sundsvall.alkt.Constants.PROCESS_SERVICE;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.findAttachmentId;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.toCaseFileName;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.toPartyId;

@Service
public class CustomerMessageService {

	// Must match the topic Mina sidor gives the external conversation it creates.
	static final String CONVERSATION_TOPIC_CUSTOMER = "Mina Sidor";

	static final int MESSAGE_PAGE_SIZE = 100;
	// More pages than this is a paging that does not end, rather than a conversation that long.
	static final int MAX_MESSAGE_PAGES = 100;

	private final SupportManagementIntegration supportManagementIntegration;
	private final CustomerMessageProperties properties;

	CustomerMessageService(final SupportManagementIntegration supportManagementIntegration, final CustomerMessageProperties properties) {
		this.supportManagementIntegration = supportManagementIntegration;
		this.properties = properties;
	}

	/**
	 * Returns false when the same message is already in the conversation: a step that is run again must not send it twice.
	 */
	public boolean sendMessage(final String municipalityId, final String namespace, final String errandId, final String message) {
		final var request = new MessageRequest().content(textOf(message));
		return send(municipalityId, namespace, errandId, supportManagementIntegration.getErrand(municipalityId, namespace, errandId), request);
	}

	/**
	 * Sends the message with the PDF the process put on the errand under the title after its decision was created. Returns
	 * false when the message is already in the conversation.
	 */
	public boolean sendDocument(final String municipalityId, final String namespace, final String errandId, final String message, final String documentTitle) {
		final var content = textOf(message);
		final var errand = supportManagementIntegration.getErrand(municipalityId, namespace, errandId);
		final var fileName = toCaseFileName(documentTitle, errand);
		final var decisionCreated = supportManagementIntegration.getCompletedDecision(municipalityId, namespace, errandId)
			.map(Decision::getCreated)
			.orElse(OffsetDateTime.MIN);
		final var attachmentId = findAttachmentId(supportManagementIntegration.getAttachments(municipalityId, namespace, errandId), fileName, decisionCreated)
			.orElseThrow(() -> new NonRetryableException("Errand '%s' has no attachment '%s' to send to the customer".formatted(errandId, fileName)));

		return send(municipalityId, namespace, errandId, errand, new MessageRequest().content(content).attachmentIds(List.of(attachmentId)));
	}

	private String textOf(final String message) {
		return Optional.ofNullable(properties.texts().get(message))
			.orElseThrow(() -> new NonRetryableException("No text is configured for message '%s'".formatted(message)));
	}

	private boolean send(final String municipalityId, final String namespace, final String errandId, final Errand errand, final MessageRequest request) {
		final var conversationId = findOrCreateConversation(municipalityId, namespace, errandId, errand);

		if (isAlreadySent(municipalityId, namespace, errandId, conversationId, request.getContent())) {
			return false;
		}

		supportManagementIntegration.createConversationMessage(municipalityId, namespace, errandId, conversationId, request);
		return true;
	}

	private String findOrCreateConversation(final String municipalityId, final String namespace, final String errandId, final Errand errand) {
		final var partyId = toPartyId(errand)
			.orElseThrow(() -> Problem.valueOf(NOT_FOUND, NO_PERMIT_HOLDER_MESSAGE.formatted(errandId)));

		return supportManagementIntegration.getConversations(municipalityId, namespace, errandId).stream()
			.filter(conversation -> EXTERNAL == conversation.getType() && hasParticipant(conversation, partyId))
			.map(Conversation::getId)
			.findFirst()
			.orElseGet(() -> supportManagementIntegration.createConversation(municipalityId, namespace, errandId, new ConversationRequest()
				.topic(CONVERSATION_TOPIC_CUSTOMER)
				.type(EXTERNAL)
				.participants(List.of(new Identifier().type(PARTY_ID).value(partyId)))));
	}

	private static boolean hasParticipant(final Conversation conversation, final String partyId) {
		return Optional.ofNullable(conversation.getParticipants()).orElse(emptyList()).stream()
			.anyMatch(participant -> PARTY_ID == participant.getType() && partyId.equals(participant.getValue()));
	}

	private boolean isAlreadySent(final String municipalityId, final String namespace, final String errandId, final String conversationId, final String content) {
		for (var page = 0; page < MAX_MESSAGE_PAGES; page++) {
			final var messages = supportManagementIntegration.getConversationMessages(municipalityId, namespace, errandId, conversationId, page, MESSAGE_PAGE_SIZE);
			final var onPage = Optional.ofNullable(messages.content()).orElse(emptyList());
			if (onPage.stream().anyMatch(message -> isSentByProcess(message, content))) {
				return true;
			}
			// An empty page ends the search as well as the last one does
			if (onPage.isEmpty() || !FALSE.equals(messages.last())) {
				return false;
			}
		}
		// Sending now could send the message twice, so the step fails instead
		throw Problem.valueOf(BAD_GATEWAY, "The messages of conversation '%s' of errand '%s' did not end within %d pages".formatted(conversationId, errandId, MAX_MESSAGE_PAGES));
	}

	private static boolean isSentByProcess(final Message message, final String content) {
		return Optional.ofNullable(message.getCreatedBy())
			.map(Identifier::getValue)
			.filter(PROCESS_SERVICE::equals)
			.isPresent() && content.equals(message.getContent());
	}
}
