package se.sundsvall.alkt;

import java.util.Set;

public final class Constants {

	// Must match the process consumer configured for the namespace in Support Management, which rejects a report from
	// anyone else.
	public static final String PROCESS_SERVICE = "pw-alkt";
	public static final String SENT_BY = PROCESS_SERVICE + "; type=processEngine";

	// Must match process-engine.deployment.processes[].tenant in application.yaml.
	public static final String TENANT_ID_ALKT = "ALKT";

	// Outside ProcessType on purpose: it belongs to no errand and must not be startable from an errand event.
	public static final String PROCESS_KEY_RECONCILIATION = "process-reconciliation";
	public static final String PROCESS_KEY_RECONCILIATION_NIGHTLY = "process-reconciliation-nightly";

	public static final String PROCESS_VARIABLE_ERRAND_ID = "errandId";
	public static final String PROCESS_VARIABLE_MUNICIPALITY_ID = "municipalityId";
	public static final String PROCESS_VARIABLE_NAMESPACE = "namespace";
	public static final String PROCESS_VARIABLE_REQUEST_ID = "requestId";
	public static final String PROCESS_VARIABLE_RESTAURANT_NUMBER = "restaurantNumber";
	public static final String PROCESS_VARIABLE_RESTAURANT_NUMBER_LATEST_ASSIGNMENT = "restaurantNumberLatestAssignment";
	public static final String PROCESS_VARIABLE_RESTAURANT_NUMBER_ADDRESS_ID = "restaurantNumberAddressId";
	public static final String PROCESS_VARIABLE_ASSET_ID = "assetId";

	public static final String MESSAGE_ERRAND_UPDATED = "errandUpdated";
	public static final String MESSAGE_DECISION_UPDATED = "decision_updated";
	public static final String MESSAGE_PROCESS_CANCELLED = "process_cancelled";

	public static final String ERROR_CODE_RETRY = "RETRY";
	public static final String ERROR_CODE_INCIDENT = "INCIDENT";
	public static final String ERROR_CODE_TERMINATED = "TERMINATED";

	public static final String LOG_TASK_GONE = "Task {} of process instance {} is gone (cancelled, deleted or completed elsewhere)";

	// Set by CheckDecisionTask while there is no completed decision; not an outcome Support Management knows.
	public static final String DECISION_OUTCOME_NONE = "NONE";
	// Must match the outcomes registered for the namespace in Support Management, and the gateway of every permit model
	// that checks the decision.
	public static final String DECISION_OUTCOME_APPROVAL = "APPROVAL";
	public static final String DECISION_OUTCOME_APPROVAL_WITH_CONDITIONS = "APPROVAL_WITH_CONDITIONS";
	public static final String DECISION_OUTCOME_PARTIAL_APPROVAL = "PARTIAL_APPROVAL";
	public static final String DECISION_OUTCOME_REJECTED = "REJECTED";
	public static final String DECISION_OUTCOME_DISMISSED = "DISMISSED";
	public static final String DECISION_OUTCOME_INADMISSIBLE = "INADMISSIBLE";
	public static final Set<String> DECISION_OUTCOMES = Set.of(
		DECISION_OUTCOME_APPROVAL,
		DECISION_OUTCOME_APPROVAL_WITH_CONDITIONS,
		DECISION_OUTCOME_PARTIAL_APPROVAL,
		DECISION_OUTCOME_REJECTED,
		DECISION_OUTCOME_DISMISSED,
		DECISION_OUTCOME_INADMISSIBLE);
	public static final Set<String> DECISION_OUTCOMES_CREATING_ASSET = Set.of(
		DECISION_OUTCOME_APPROVAL,
		DECISION_OUTCOME_APPROVAL_WITH_CONDITIONS,
		DECISION_OUTCOME_PARTIAL_APPROVAL);
	// A change or a closure of a permit is granted whole or not at all.
	public static final Set<String> EXISTING_PERMIT_DECISION_OUTCOMES = Set.of(
		DECISION_OUTCOME_APPROVAL,
		DECISION_OUTCOME_APPROVAL_WITH_CONDITIONS,
		DECISION_OUTCOME_REJECTED,
		DECISION_OUTCOME_DISMISSED,
		DECISION_OUTCOME_INADMISSIBLE);
	// The outcomes of the action errand, which decides on a permit already granted instead of granting one.
	public static final String DECISION_OUTCOME_REPRIMAND = "REPRIMAND";
	public static final String DECISION_OUTCOME_WARNING = "WARNING";
	public static final String DECISION_OUTCOME_REVOCATION = "REVOCATION";
	public static final Set<String> ACTION_ERRAND_DECISION_OUTCOMES = Set.of(
		DECISION_OUTCOME_REPRIMAND,
		DECISION_OUTCOME_WARNING,
		DECISION_OUTCOME_REVOCATION);
	public static final String DECISION_STATUS_COMPLETED = "COMPLETED";
	public static final String DECISION_STATUS_DRAFT = "DRAFT";
	public static final String DECISION_METHOD_AUTOMATIC = "AUTOMATIC";

	public static final String STAKEHOLDER_ROLE_PERMIT_HOLDER = "PRIMARY";
	public static final String NO_PERMIT_HOLDER_MESSAGE = "Errand '%s' has no stakeholder with role '" + STAKEHOLDER_ROLE_PERMIT_HOLDER + "'";

	public static final String STAKEHOLDER_PARAMETER_PBI = "PBI";
	public static final String STAKEHOLDER_PARAMETER_PBI_ROLE = "PBI_ROLE";

	public static final String ERRAND_PARAMETER_ASSET_ID = "assetId";
	public static final String ERRAND_PARAMETER_PREMISES_NAME = "premisesName";
	public static final String ERRAND_PARAMETER_PREMISES_STREET_ADDRESS = "premisesStreetAddress";
	public static final String ERRAND_PARAMETER_PREMISES_POSTAL_CODE = "premisesPostalCode";
	public static final String ERRAND_PARAMETER_PREMISES_POSTAL_AREA = "premisesPostalArea";
	public static final String ERRAND_PARAMETER_PREMISES_MUNICIPALITY_ID = "premisesMunicipalityId";
	public static final String ERRAND_PARAMETER_RESTAURANT_NUMBER = "restaurantNumber";
	public static final String ERRAND_PARAMETER_NEW_RESTAURANT_NUMBER = "newRestaurantNumber";
	public static final String ERRAND_PARAMETER_EXTERNAL_CASE_REGISTRATION_NUMBER = "externalCaseRegistrationNumber";
	public static final String ERRAND_PARAMETER_COMPLETE_AT = "completeAt";

	public static final String MUNICIPALITY_ID_SUNDSVALL = "2281";
	public static final String MUNICIPALITY_ID_TIMRA = "2262";

	public static final String EXTERNAL_TAG_INSPECTION_ERRAND_ID = "inspectionErrandId";

	public static final String INVESTIGATION_SECTION_PREMISES = "premises";

	private Constants() {}
}
