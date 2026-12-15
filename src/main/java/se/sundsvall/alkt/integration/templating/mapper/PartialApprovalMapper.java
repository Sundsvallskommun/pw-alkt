package se.sundsvall.alkt.integration.templating.mapper;

import generated.se.sundsvall.supportmanagement.Decision;
import generated.se.sundsvall.supportmanagement.Errand;
import generated.se.sundsvall.supportmanagement.JsonParameter;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import se.sundsvall.alkt.service.model.PermitSchema;
import se.sundsvall.alkt.util.JsonText;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.MissingNode;

import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toCollection;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.findFormParameter;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.toCaseNumber;
import static se.sundsvall.alkt.integration.templating.mapper.DecisionBasisMapper.toCaseType;
import static se.sundsvall.alkt.integration.templating.mapper.DecisionBasisMapper.toTimeRange;
import static se.sundsvall.alkt.integration.templating.mapper.PermitCertificateMapper.put;
import static se.sundsvall.alkt.integration.templating.mapper.PermitCertificateMapper.putPermitHolder;
import static se.sundsvall.alkt.integration.templating.mapper.PermitCertificateMapper.putPlace;
import static se.sundsvall.alkt.util.JsonText.text;

/** Maps a permit granted in part to the document that tells the permit holder how it differs from the application. */
public final class PartialApprovalMapper {

	private static final String NOT_GRANTED = "Ej beviljat";
	private static final String NO_JUSTIFICATION = "Motivering saknas i beslutet. Kontakta handläggaren för att få veta skälen.";
	private static final String PUBLIC = "PUBLIC";
	private static final String CLOSED_COMPANY = "CLOSED_COMPANY";
	private static final String INDOOR = "INDOOR";
	private static final String OUTDOOR = "OUTDOOR";
	private static final String BEVERAGES = "beverages";

	private static final List<AppliedHours> APPLIED_HOURS = List.of(
		new AppliedHours("publicServingHoursIndoor", "Serveringstid inomhus, allmänheten", PUBLIC, INDOOR),
		new AppliedHours("publicServingHoursOutdoor", "Serveringstid utomhus, allmänheten", PUBLIC, OUTDOOR),
		new AppliedHours("closedCompanyServingHoursIndoor", "Serveringstid inomhus, slutet sällskap", CLOSED_COMPANY, INDOOR),
		new AppliedHours("closedCompanyServingHoursOutdoor", "Serveringstid utomhus, slutet sällskap", CLOSED_COMPANY, OUTDOOR),
		new AppliedHours("dailyServingHours", "Serveringstid", null, null),
		new AppliedHours("salesHours", "Försäljningstid", null, null));

	private static final Map<String, String> BEVERAGE_NAMES = Map.of(
		"STRONG_BEER", "starköl",
		"WINE", "vin",
		"SPIRITS", "spritdrycker",
		"OTHER_FERMENTED_BEVERAGES", "andra jästa alkoholdrycker",
		"ALCOHOLIC_BEVERAGE_LIKE_PREPARATIONS", "alkoholdrycksliknande preparat");

	/** Hours the form asks for, and the audience and location of the permit they are granted for, or none for any. */
	private record AppliedHours(String field, String label, String audience, String location) {}

	private PartialApprovalMapper() {}

	public static Map<String, Object> toPartialApprovalParameters(final PermitSchema schema, final JsonNode permit, final Decision decision, final Errand errand) {
		final var form = findFormParameter(errand).map(JsonParameter::getValue).orElse(MissingNode.getInstance());
		final var permitDecision = permit.path("decision");
		final var issuedBy = permitDecision.path("issuedBy");
		final var permitHolder = permit.path("permitHolder");

		final var parameters = new LinkedHashMap<String, Object>();
		parameters.put("caseNumber", toCaseNumber(errand));
		parameters.put("applicationType", toCaseType(errand));
		putPermitHolder(parameters, permitHolder);
		put(parameters, "permitHolderCareOf", text(permitHolder.path("address").path("careOf")));
		putPlace(parameters, toPlace(schema, permit));
		put(parameters, "decisionDate", text(permitDecision.path("decisionDate")));
		put(parameters, "decisionMaker", text(permitDecision.path("decisionMaker")));
		put(parameters, "validFrom", text(permitDecision.path("validFrom")));
		put(parameters, "issuedByName", text(issuedBy.path("name")));
		put(parameters, "issuedByUnit", text(issuedBy.path("unit")));
		parameters.put("justification", StringUtils.defaultIfBlank(decision.getJustification(), NO_JUSTIFICATION));
		parameters.put("changes", toChanges(form, permit));
		return parameters;
	}

	private static JsonNode toPlace(final PermitSchema schema, final JsonNode permit) {
		return switch (schema) {
			case ALCOHOL -> permit.path("premises");
			case TOBACCO -> permit.path("pointOfSale");
		};
	}

	private static List<Map<String, String>> toChanges(final JsonNode form, final JsonNode permit) {
		return Stream.concat(
			APPLIED_HOURS.stream().map(hours -> toChangedHours(hours, form, permit)),
			Stream.of(toChangedBeverages(form, permit)))
			.flatMap(Optional::stream)
			.toList();
	}

	private static Optional<Map<String, String>> toChangedHours(final AppliedHours hours, final JsonNode form, final JsonNode permit) {
		final var granted = permit.path("servingHours").values().stream()
			.filter(entry -> appliesTo(entry.path("audience"), hours.audience()) && appliesTo(entry.path("location"), hours.location()))
			.map(DecisionBasisMapper::toTimeRange)
			.flatMap(Optional::stream)
			.distinct()
			.collect(joining(", "));
		return toTimeRange(form.path(hours.field()))
			.filter(applied -> !applied.equals(granted))
			.map(applied -> toChange(hours.label(), applied, granted));
	}

	/** Hours of the permit without an audience or a location are granted for every one. */
	private static boolean appliesTo(final JsonNode granted, final String applied) {
		return applied == null || text(granted).map(applied::equals).orElse(true);
	}

	private static Optional<Map<String, String>> toChangedBeverages(final JsonNode form, final JsonNode permit) {
		final var granted = toBeverages(permit);
		return Optional.of(toBeverages(form))
			.filter(applied -> !applied.isEmpty() && !applied.equals(granted))
			.map(applied -> toChange("Alkoholdrycker", toNames(applied), toNames(granted)));
	}

	private static Set<String> toBeverages(final JsonNode node) {
		return node.path(BEVERAGES).values().stream()
			.map(JsonText::text)
			.flatMap(Optional::stream)
			.collect(toCollection(LinkedHashSet::new));
	}

	private static String toNames(final Set<String> beverages) {
		return StringUtils.capitalize(beverages.stream()
			.map(beverage -> BEVERAGE_NAMES.getOrDefault(beverage, beverage))
			.collect(joining(", ")));
	}

	private static Map<String, String> toChange(final String label, final String applied, final String granted) {
		return Map.of("label", label, "applied", applied, "granted", StringUtils.defaultIfEmpty(granted, NOT_GRANTED));
	}
}
