package apptest;

import generated.se.sundsvall.operaton.HistoricActivityInstanceDto;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import se.sundsvall.alkt.Application;
import se.sundsvall.dept44.test.annotation.wiremock.WireMockAppTestSuite;
import tools.jackson.core.JacksonException;

import static com.github.tomakehurst.wiremock.client.WireMock.aMultipart;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.patchRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static se.sundsvall.alkt.service.model.ProcessType.ALCOHOL_SERVING;

@DirtiesContext
@WireMockAppTestSuite(files = "classpath:/AlcoholServingIT/", classes = Application.class, sharedContext = false)
class AlcoholServingIT extends AbstractOperatonAppTest {

	private static final String ERRAND_ID = "3f7d5c21-9a44-4c6e-8b52-1e9f0a2d7c31";
	private static final String DECISION_JSON_PARAMETER_PATH = "/api-support-management/2281/ALKT/errands/%s/decisions/7b2e1c90-4d3a-4f6e-9a21-5c8d0e7f1a42/json-parameters/aot_alcohol_decision"
		.formatted(ERRAND_ID);

	@Test
	void test001_processWithoutDeviation() throws JacksonException {
		final var processInstanceId = startProcess(ERRAND_ID, ALCOHOL_SERVING.getKey());

		// The PDF of the submission is on the errand before the registration waits
		awaitProcessState(processInstanceId, "await_registration_completed");
		wiremock.verify(postRequestedFor(urlPathEqualTo("/api-support-management/2281/ALKT/errands/%s/attachments".formatted(ERRAND_ID)))
			.withAnyRequestBodyPart(aMultipart().withHeader("Content-Disposition", containing("filename=\"Inkommet ärende ALKT-2026-000001.pdf\""))));

		// The decision phase moves on by a decision event
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "registration");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "review");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "investigation");
		completeDecision(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey());
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "follow_up");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "closure");

		awaitProcessCompleted(processInstanceId);

		assertWaitingReportsInOrder("registration_phase", "review_phase", "investigation_phase", "decision_phase", "follow_up_phase", "closure_phase");
		verifyAllStubs();

		// The decision basis is rendered and attached to the errand before the decision phase starts
		wiremock.verify(postRequestedFor(urlPathEqualTo("/api-templating/2262/render/pdf"))
			.withRequestBody(matchingJsonPath("$.identifier", equalTo("serving-permit-decision-basis"))));
		wiremock.verify(postRequestedFor(urlPathEqualTo("/api-support-management/2281/ALKT/errands/%s/attachments".formatted(ERRAND_ID)))
			.withAnyRequestBodyPart(aMultipart().withHeader("Content-Disposition", containing("filename=\"Beslutsunderlag TSN 2026-0153.pdf\""))));

		// Verify the activity log: the phases the process entered and the steps it took, named for the case worker
		wiremock.verify(putRequestedFor(urlPathMatching(".*/processes/[^/]+"))
			.withRequestBody(matchingJsonPath("$.activities[?(@.activityType == 'TASK' && @.activityId == 'external_task_create_decision_basis#done')].activityName",
				containing("Beslutsunderlaget har skapats och lagts till i ärendet"))));
		wiremock.verify(putRequestedFor(urlPathMatching(".*/processes/[^/]+"))
			.withRequestBody(matchingJsonPath("$.activities[?(@.activityType == 'PHASE' && @.activityId == 'registration_phase')].activityName",
				containing("Registrering har påbörjats"))));
		wiremock.verify(putRequestedFor(urlPathMatching(".*/processes/[^/]+"))
			.withRequestBody(matchingJsonPath("$.activities[?(@.activityType == 'TASK' && @.activityId == 'external_task_create_submission_pdf#done')]")));
		wiremock.verify(putRequestedFor(urlPathMatching(".*/processes/[^/]+"))
			.withRequestBody(matchingJsonPath("$.activities[?(@.activityType == 'TASK' && @.activityId == 'external_task_notify_processing_started#done')].activityName",
				containing("Kunden har fått besked om att handläggningen har börjat"))));
		wiremock.verify(putRequestedFor(urlPathMatching(".*/processes/[^/]+"))
			.withRequestBody(matchingJsonPath("$.activities[?(@.activityType == 'TASK' && @.activityId == 'external_task_create_asset#done' && @.severity == 'INFO')].message",
				containing("x-request-id"))));

		// The certificate went to the permit holder's digital mailbox, which the activity log names
		wiremock.verify(putRequestedFor(urlPathMatching(".*/processes/[^/]+"))
			.withRequestBody(matchingJsonPath("$.activities[?(@.activityType == 'TASK' && @.activityId == 'external_task_send_permit_certificate#done')].activityName",
				containing("Tillståndsbeviset har skickats till tillståndshavaren som digital post"))));
		wiremock.verify(patchRequestedFor(urlPathEqualTo("/api-support-management/2281/ALKT/errands/%s/parameters".formatted(ERRAND_ID)))
			.withRequestBody(matchingJsonPath("$[?(@.key == 'permitCertificateDelivery' && @.values[0] == 'DIGITAL_MAIL' && @.values[1] == '8f2a4c6e-0b1d-4e3f-a5c7-9d1e3f5a7b9c')]")));

		assertThat(getProcessInstanceRoute(processInstanceId))
			.extracting(HistoricActivityInstanceDto::getActivityName, HistoricActivityInstanceDto::getActivityId)
			.containsExactlyInAnyOrder(
				tuple("Start process", "start_process"),

				// Registration
				tuple("Registration", "registration_phase"),
				tuple("Start registration phase", "start_registration_phase"),
				tuple("Create submission PDF", "external_task_create_submission_pdf"),
				tuple("Registration completed", "await_registration_completed"),
				tuple("End registration phase", "end_registration_phase"),

				// Review
				tuple("Review", "review_phase"),
				tuple("Start review phase", "start_review_phase"),
				tuple("Notify customer processing started", "external_task_notify_processing_started"),
				tuple("Review completed", "await_review_completed"),
				tuple("Check case number", "external_task_check_case_number"),
				tuple("Case number accepted?", "gateway_case_number_accepted"),
				tuple("End review phase", "end_review_phase"),

				// Investigation
				tuple("Investigation", "investigation_phase"),
				tuple("Start investigation phase", "start_investigation_phase"),
				tuple("Set complete at", "external_task_set_complete_at"),
				tuple("Investigation completed", "await_investigation_completed"),
				tuple("Create decision basis", "external_task_create_decision_basis"),
				tuple("End investigation phase", "end_investigation_phase"),

				// Decision
				tuple("Decision", "decision_phase"),
				tuple("Start decision phase", "start_decision_phase"),
				tuple("Check decision", "external_task_check_decision"), // No decision yet
				tuple("Decision outcome", "gateway_decision_outcome"),
				tuple("Await decision", "gateway_await_decision"),
				tuple("Decision updated", "await_decision_updated"),
				tuple("Check decision", "external_task_check_decision"), // Approved
				tuple("Decision outcome", "gateway_decision_outcome"),
				tuple("Resolve restaurant number", "external_task_resolve_restaurant_number"),
				tuple("Create asset", "external_task_create_asset"),
				tuple("Assign restaurant number", "external_task_assign_restaurant_number"),
				tuple("Partial approval?", "gateway_partial_approval"),
				tuple("Send permit certificate", "external_task_send_permit_certificate"),
				tuple("Publish permit certificate", "external_task_publish_permit_certificate"),
				tuple("End decision phase", "end_decision_phase"),

				// Follow up
				tuple("Follow up", "follow_up_phase"),
				tuple("Start follow up phase", "start_follow_up_phase"),
				tuple("Follow up completed", "await_follow_up_completed"),
				tuple("End follow up phase", "end_follow_up_phase"),

				// Closure
				tuple("Closure", "closure_phase"),
				tuple("Start closure phase", "start_closure_phase"),
				tuple("Closure completed", "await_closure_completed"),
				tuple("End closure phase", "end_closure_phase"),

				// At end of process
				tuple("Complete process", "external_task_complete_process"), // Reports COMPLETED to Support Management
				tuple("End process", "end_process"));
	}

	@Test
	void test002_stopsInRegistration() throws JacksonException {
		final var processInstanceId = startProcess(ERRAND_ID, ALCOHOL_SERVING.getKey());

		awaitProcessState(processInstanceId, "await_registration_completed");
		awaitWaitingReportAt("registration_phase");

		// The WAITING report is asserted by its mapping: the phase, its name and the signal the button carries
		verifyAllStubs();

		assertThat(getProcessInstanceRoute(processInstanceId))
			.extracting(HistoricActivityInstanceDto::getActivityName, HistoricActivityInstanceDto::getActivityId)
			.containsExactlyInAnyOrder(
				tuple("Start process", "start_process"),
				tuple("Start registration phase", "start_registration_phase"),
				tuple("Create submission PDF", "external_task_create_submission_pdf"),
				tuple("No submission", "boundary_create_submission_pdf_skipped"));
	}

	@Test
	void test003_decisionRejectedBeforeThePhaseCreatesNoAssetAndDoesNotWait() throws JacksonException {
		final var processInstanceId = startProcess(ERRAND_ID, ALCOHOL_SERVING.getKey());

		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "registration");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "review");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "investigation");

		awaitProcessState(processInstanceId, "await_follow_up_completed");
		awaitWaitingReportAt("follow_up_phase");

		assertWaitingReportsInOrder("registration_phase", "review_phase", "investigation_phase", "follow_up_phase");
		verifyAllStubs();
		wiremock.verify(0, anyRequestedFor(urlPathMatching("/api-party-assets/.*")));
		wiremock.verify(0, anyRequestedFor(urlPathMatching("/api-licensed-business/.*")));

		assertThat(getProcessInstanceRoute(processInstanceId))
			.extracting(HistoricActivityInstanceDto::getActivityId)
			.contains("external_task_check_decision", "gateway_decision_outcome", "end_decision_phase")
			.doesNotContain("gateway_await_decision", "await_decision_updated", "external_task_create_asset", "external_task_send_permit_certificate");
	}

	@Test
	void test004_cancelledInRegistration() throws JacksonException {
		final var processInstanceId = startProcess(ERRAND_ID, ALCOHOL_SERVING.getKey());

		cancelProcess(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "registration");

		awaitProcessCompleted(processInstanceId);

		// The WAITING report is asserted by its mapping to offer the cancellation alongside the phase gate
		verifyAllStubs();

		assertCancelledRoute(processInstanceId,
			tuple("Start process", "start_process"),
			tuple("Registration", "registration_phase"),
			tuple("Start registration phase", "start_registration_phase"),
			tuple("Create submission PDF", "external_task_create_submission_pdf"),
			tuple("No submission", "boundary_create_submission_pdf_skipped"),
			tuple("Registration completed", "await_registration_completed"));
	}

	@Test
	void test005_cancelledInInvestigation() throws JacksonException {
		final var processInstanceId = startProcess(ERRAND_ID, ALCOHOL_SERVING.getKey());

		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "registration");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "review");
		cancelProcess(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "investigation");

		awaitProcessCompleted(processInstanceId);

		assertWaitingReportsInOrder("registration_phase", "review_phase", "investigation_phase");
		verifyAllStubs();

		assertCancelledRoute(processInstanceId,
			tuple("Start process", "start_process"),
			tuple("Registration", "registration_phase"),
			tuple("Start registration phase", "start_registration_phase"),
			tuple("Create submission PDF", "external_task_create_submission_pdf"),
			tuple("No submission", "boundary_create_submission_pdf_skipped"),
			tuple("Registration completed", "await_registration_completed"),
			tuple("End registration phase", "end_registration_phase"),
			tuple("Review", "review_phase"),
			tuple("Start review phase", "start_review_phase"),
			tuple("Notify customer processing started", "external_task_notify_processing_started"),
			tuple("Review completed", "await_review_completed"),
			tuple("Check case number", "external_task_check_case_number"),
			tuple("Case number accepted?", "gateway_case_number_accepted"),
			tuple("End review phase", "end_review_phase"),
			tuple("Investigation", "investigation_phase"),
			tuple("Start investigation phase", "start_investigation_phase"),
			tuple("Set complete at", "external_task_set_complete_at"),
			tuple("Investigation completed", "await_investigation_completed"));
	}

	@Test
	void test006_cancelledWhileAwaitingTheDecision() throws JacksonException {
		final var processInstanceId = startProcess(ERRAND_ID, ALCOHOL_SERVING.getKey());

		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "registration");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "review");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "investigation");

		// No decision yet, so the phase waits for one, and the cancellation is the only button it offers
		awaitProcessState(processInstanceId, "await_decision_updated");
		awaitReportAt("decision_phase");
		sendSignal(ERRAND_ID, ALCOHOL_SERVING.getKey(), "process_cancelled");

		awaitProcessCompleted(processInstanceId);

		assertWaitingReportsInOrder("registration_phase", "review_phase", "investigation_phase", "decision_phase");
		verifyAllStubs();

		assertCancelledRoute(processInstanceId,
			tuple("Start process", "start_process"),
			tuple("Registration", "registration_phase"),
			tuple("Start registration phase", "start_registration_phase"),
			tuple("Create submission PDF", "external_task_create_submission_pdf"),
			tuple("No submission", "boundary_create_submission_pdf_skipped"),
			tuple("Registration completed", "await_registration_completed"),
			tuple("End registration phase", "end_registration_phase"),
			tuple("Review", "review_phase"),
			tuple("Start review phase", "start_review_phase"),
			tuple("Notify customer processing started", "external_task_notify_processing_started"),
			tuple("Review completed", "await_review_completed"),
			tuple("Check case number", "external_task_check_case_number"),
			tuple("Case number accepted?", "gateway_case_number_accepted"),
			tuple("End review phase", "end_review_phase"),
			tuple("Investigation", "investigation_phase"),
			tuple("Start investigation phase", "start_investigation_phase"),
			tuple("Set complete at", "external_task_set_complete_at"),
			tuple("Investigation completed", "await_investigation_completed"),
			tuple("Create decision basis", "external_task_create_decision_basis"),
			tuple("End investigation phase", "end_investigation_phase"),
			tuple("Decision", "decision_phase"),
			tuple("Start decision phase", "start_decision_phase"),
			tuple("Check decision", "external_task_check_decision"),
			tuple("Decision outcome", "gateway_decision_outcome"),
			tuple("Await decision", "gateway_await_decision"));
	}

	/** An approval with conditions grants the permit as well, so the process takes the same path as an approval. */
	@Test
	void test007_approvalWithConditionsCreatesThePermit() throws JacksonException {
		final var processInstanceId = runUntilTheDecision();
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "follow_up");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "closure");

		awaitProcessCompleted(processInstanceId);

		assertWaitingReportsInOrder("registration_phase", "review_phase", "investigation_phase", "decision_phase", "follow_up_phase", "closure_phase");
		verifyAllStubs();

		assertThat(getProcessInstanceRoute(processInstanceId))
			.extracting(HistoricActivityInstanceDto::getActivityId)
			.contains("external_task_check_decision", "gateway_decision_outcome", "external_task_create_asset", "end_decision_phase", "end_process");
	}

	/** A decision not to try the errand grants no permit, so the phase ends without one and without waiting. */
	@Test
	void test008_inadmissibleDecisionCreatesNoPermit() throws JacksonException {
		final var processInstanceId = startProcess(ERRAND_ID, ALCOHOL_SERVING.getKey());

		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "registration");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "review");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "investigation");

		awaitProcessState(processInstanceId, "await_follow_up_completed");
		awaitWaitingReportAt("follow_up_phase");

		assertWaitingReportsInOrder("registration_phase", "review_phase", "investigation_phase", "follow_up_phase");
		verifyAllStubs();
		wiremock.verify(0, anyRequestedFor(urlPathMatching("/api-party-assets/.*")));
		wiremock.verify(0, anyRequestedFor(urlPathMatching("/api-licensed-business/.*")));

		assertThat(getProcessInstanceRoute(processInstanceId))
			.extracting(HistoricActivityInstanceDto::getActivityId)
			.contains("external_task_check_decision", "gateway_decision_outcome", "end_decision_phase")
			.doesNotContain("gateway_await_decision", "await_decision_updated", "external_task_create_asset", "external_task_send_permit_certificate");
	}

	/**
	 * An owner change: the case worker picks the number the premises already has and has ended the earlier holder's
	 * assignment, and it is assigned to the new holder.
	 */
	@Test
	void test009_chosenRestaurantNumberOfAnOwnerChangeIsAssigned() throws JacksonException {
		runThroughAnApproval();

		wiremock.verify(0, anyRequestedFor(urlPathMatching("/api-licensed-business/2281/restaurant-numbers/available")));
		wiremock.verify(0, postRequestedFor(urlPathMatching("/api-licensed-business/2281/restaurant-numbers")));
	}

	/** A new number is created at the premises although one there is free, since the case worker asked for a new one. */
	@Test
	void test010_newRestaurantNumberIsCreatedAndAssigned() throws JacksonException {
		runThroughAnApproval();

		wiremock.verify(1, postRequestedFor(urlPathMatching("/api-licensed-business/2281/restaurant-numbers")));
	}

	/** The number was free when it was chosen, but another errand assigned it before this one could. */
	@Test
	void test011_anotherErrandAssignedTheNumberFirstLeavesAnIncident() throws JacksonException {
		final var processInstanceId = runUntilTheDecision();

		awaitIncidentAt(ALCOHOL_SERVING.getKey(), processInstanceId, "external_task_assign_restaurant_number");

		assertWaitingReportsInOrder("registration_phase", "review_phase", "investigation_phase", "decision_phase");
		verifyAllStubs();
		wiremock.verify(0, postRequestedFor(urlPathMatching("/api-licensed-business/2281/assignments")));
	}

	/**
	 * The case worker has not written the JSON parameter of the decision, which no retry brings. The restaurant number is
	 * the first thing read from it, so neither a number nor a draft is made.
	 */
	@Test
	void test012_decisionWithoutJsonParameterLeavesAnIncidentAndNoPermit() throws JacksonException {
		final var processInstanceId = runUntilTheDecision();

		awaitIncidentAt(ALCOHOL_SERVING.getKey(), processInstanceId, "external_task_resolve_restaurant_number");

		assertWaitingReportsInOrder("registration_phase", "review_phase", "investigation_phase", "decision_phase");
		verifyAllStubs();
		wiremock.verify(1, getRequestedFor(urlPathEqualTo(DECISION_JSON_PARAMETER_PATH)));
		wiremock.verify(0, anyRequestedFor(urlPathMatching("/api-licensed-business/.*")));
		wiremock.verify(0, anyRequestedFor(urlPathMatching("/api-party-assets/2281/asset-drafts.*")));
		wiremock.verify(0, postRequestedFor(urlPathMatching("/api-templating/.*/render/pdf"))
			.withRequestBody(matchingJsonPath("$.identifier", equalTo("serving-permit-certificate"))));
	}

	/** party-assets validates the JSON parameter as the draft is created, so its refusal leaves no draft behind. */
	@Test
	void test013_jsonParameterRefusedByPartyAssetsLeavesAnIncidentAndNoDraft() throws JacksonException {
		final var processInstanceId = runUntilTheDecision();

		awaitIncidentAt(ALCOHOL_SERVING.getKey(), processInstanceId, "external_task_create_asset");

		assertWaitingReportsInOrder("registration_phase", "review_phase", "investigation_phase", "decision_phase");
		verifyAllStubs();
		wiremock.verify(1, postRequestedFor(urlPathEqualTo("/api-party-assets/2281/asset-drafts")));
		wiremock.verify(0, patchRequestedFor(urlPathMatching("/api-party-assets/2281/asset-drafts/.*")));
		wiremock.verify(0, postRequestedFor(urlPathMatching("/api-party-assets/2281/assets/.*/attachments")));
		wiremock.verify(0, deleteRequestedFor(urlPathMatching("/api-party-assets/2281/assets/.*")));
	}

	/**
	 * Applied for until 04:00 and granted until 03:00. Only the permit certificate goes as digital mail, while both
	 * documents go to the conversation with the customer.
	 */
	@Test
	void test014_partialApprovalPublishesTheDocument() throws JacksonException {
		final var processInstanceId = runUntilTheDecision();
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "follow_up");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "closure");

		awaitProcessCompleted(processInstanceId);

		assertWaitingReportsInOrder("registration_phase", "review_phase", "investigation_phase", "decision_phase", "follow_up_phase", "closure_phase");
		verifyAllStubs();
		wiremock.verify(1, postRequestedFor(urlPathMatching("/api-messaging/.*/digital-mail"))
			.withRequestBody(matchingJsonPath("$.attachments.length()", equalTo("1"))));

		assertThat(getProcessInstanceRoute(processInstanceId))
			.extracting(HistoricActivityInstanceDto::getActivityId)
			.containsSubsequence("external_task_create_asset", "external_task_assign_restaurant_number", "external_task_create_partial_approval_document",
				"external_task_publish_partial_approval_document", "external_task_send_permit_certificate", "external_task_publish_permit_certificate");
	}

	private String runUntilTheDecision() throws JacksonException {
		final var processInstanceId = startProcess(ERRAND_ID, ALCOHOL_SERVING.getKey());

		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "registration");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "review");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "investigation");
		completeDecision(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey());
		return processInstanceId;
	}

	private void runThroughAnApproval() throws JacksonException {
		final var processInstanceId = runUntilTheDecision();
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "follow_up");
		completePhase(ERRAND_ID, processInstanceId, ALCOHOL_SERVING.getKey(), "closure");

		awaitProcessCompleted(processInstanceId);

		assertWaitingReportsInOrder("registration_phase", "review_phase", "investigation_phase", "decision_phase", "follow_up_phase", "closure_phase");
		verifyAllStubs();

		// The route is ordered by end time, and the phase can end in the same millisecond as its last step, so only the steps
		// are held to their order.
		assertThat(getProcessInstanceRoute(processInstanceId))
			.extracting(HistoricActivityInstanceDto::getActivityId)
			.containsSubsequence("external_task_resolve_restaurant_number", "external_task_create_asset", "external_task_assign_restaurant_number", "external_task_send_permit_certificate")
			.contains("end_decision_phase");
	}
}
