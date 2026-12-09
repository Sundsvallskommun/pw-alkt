package se.sundsvall.alkt.integration.templating.mapper;

import generated.se.sundsvall.supportmanagement.Errand;
import generated.se.sundsvall.supportmanagement.ErrandAttachment;
import generated.se.sundsvall.supportmanagement.ErrandAttachmentPurpose;
import generated.se.sundsvall.supportmanagement.ErrandLabel;
import generated.se.sundsvall.supportmanagement.Investigation;
import generated.se.sundsvall.supportmanagement.InvestigationSection;
import generated.se.sundsvall.supportmanagement.JsonParameter;
import generated.se.sundsvall.supportmanagement.Stakeholder;
import generated.se.sundsvall.supportmanagement.Statement;
import java.math.BigInteger;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import se.sundsvall.alkt.integration.supportmanagement.mapper.ErrandFormMapper;
import se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.MissingNode;

import static java.util.Collections.emptyList;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toList;
import static org.apache.commons.lang3.StringUtils.isNotBlank;
import static se.sundsvall.alkt.Constants.ERRAND_PARAMETER_COMPLETE_AT;
import static se.sundsvall.alkt.Constants.ERRAND_PARAMETER_PREMISES_NAME;
import static se.sundsvall.alkt.Constants.ERRAND_PARAMETER_PREMISES_POSTAL_AREA;
import static se.sundsvall.alkt.Constants.ERRAND_PARAMETER_PREMISES_POSTAL_CODE;
import static se.sundsvall.alkt.Constants.ERRAND_PARAMETER_PREMISES_STREET_ADDRESS;
import static se.sundsvall.alkt.Constants.INVESTIGATION_SECTION_PREMISES;
import static se.sundsvall.alkt.Constants.MUNICIPALITY_ID_SUNDSVALL;
import static se.sundsvall.alkt.Constants.MUNICIPALITY_ID_TIMRA;
import static se.sundsvall.alkt.Constants.STAKEHOLDER_PARAMETER_PBI_ROLE;
import static se.sundsvall.alkt.Constants.STAKEHOLDER_ROLE_PERMIT_HOLDER;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.ErrandFormMapper.findText;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.ErrandFormMapper.isYes;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.findFormParameter;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.toCaseNumber;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.toParameterValues;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.toPremisesMunicipalityId;
import static se.sundsvall.alkt.integration.supportmanagement.mapper.SupportManagementMapper.toStakeholderName;

public final class DecisionBasisMapper {

	private static final ZoneId SWEDISH_TIME = ZoneId.of("Europe/Stockholm");
	private static final String RESCUE_SERVICE = "Medelpads Räddningstjänstförbund";
	private static final String ISSUED_BY_UNIT = "Alkohol- och tobaksenheten";
	private static final Map<String, String> ISSUING_AUTHORITIES = Map.of(
		MUNICIPALITY_ID_SUNDSVALL, "Individ- och arbetsmarknadsförvaltningen, Sundsvalls kommun",
		MUNICIPALITY_ID_TIMRA, "Miljö- och byggkontoret, Timrå kommun");
	private static final String HANDLER_TITLE = "handläggare";
	private static final String KNOWLEDGE_TEST_APPROVED = "APPROVED";
	private static final String STATUS = "STATUS";
	private static final String PREMISES = "premises";
	private static final String STREET = "street";
	private static final String FROM_DATE = "fromDate";
	private static final String KNOWLEDGE_BASIS_APPROVED = "har godkänt kunskapsprov";
	private static final List<String> FLOOR_PLAN_PURPOSES = List.of("FLOOR_PLAN", "KITCHEN_FLOOR_PLAN");
	private static final List<String> PREMISES_PREFIXES = List.of(PREMISES, "pointOfSale");
	private static final Pattern CLOCK = Pattern.compile("^(\\d{2}:\\d{2}).*");
	private static final Pattern KNOWLEDGE_TEST = Pattern.compile("^PBI_KNOWLEDGE_TEST_(\\d+)_(TYPE|STATUS|DATE|COMMENT)$");
	private static final Pattern ENGAGEMENT = Pattern.compile("^PBI_ENGAGEMENT_(\\d+)_(ORG|NAME|ROLES)$");
	private static final String ORGANIZATION_NUMBER = "organizationNumber";

	private static final Map<String, String> RIGHTS_OF_DISPOSAL = Map.of(
		"PROVEN", "Ja",
		"PENDING", "Under utredning",
		"NOT_PROVEN", "Nej");

	private static final Map<String, String> KNOWLEDGE_TEST_STATUSES = Map.of(
		KNOWLEDGE_TEST_APPROVED, "Godkänt",
		"FAILED", "Underkänt",
		"BOOKED", "Bokat",
		"RETAKE", "Omprov",
		"NOT_APPLICABLE", "Ej aktuellt");

	private static final Map<String, String> KNOWLEDGE_TEST_TYPES = Map.of(
		"PERMANENT_PUBLIC", "Stadigvarande serveringstillstånd till allmänheten",
		"PERMANENT_CLOSED_CATERING", "Stadigvarande serveringstillstånd i slutet sällskap vid cateringverksamhet",
		"PERMANENT_CLOSED", "Stadigvarande serveringstillstånd i slutet sällskap utan cateringverksamhet",
		"TEMPORARY_PUBLIC", "Tillfälligt serveringstillstånd till allmänheten",
		"TEMPORARY_CLOSED", "Tillfälligt serveringstillstånd i slutet sällskap",
		"TASTING", "Tillstånd för provsmakning",
		"FARM_SALES", "Gårdsförsäljning");

	private static final Map<String, String> FINANCING = orderedMap(
		"ownFunds", "Egna medel",
		"bankLoans", "Banklån",
		"privateLoans", "Privatlån",
		"otherFinancing", "Annan finansiering");

	private static final Map<String, String> SERVING_HOURS = orderedMap(
		"publicServingHoursIndoor", "Inomhus, allmänheten",
		"publicServingHoursOutdoor", "Utomhus, allmänheten",
		"closedCompanyServingHoursIndoor", "Inomhus, slutet sällskap",
		"closedCompanyServingHoursOutdoor", "Utomhus, slutet sällskap",
		"dailyServingHours", "",
		"salesHours", "");

	private static final Map<String, String> SERVING_PERIODS = orderedMap(
		"publicServingPeriod", "publicServingPeriodDates",
		"closedCompanyServingPeriod", "closedCompanyServingPeriodDates",
		"salesPeriod", "salesPeriodDates");

	/** What the case worker found when examining the premises, and the permit an errand changes. */
	public record Premises(JsonNode examination, JsonNode permit) {}

	public record Lookups(JsonNode formSchema, Map<String, String> decisionOutcomes, Map<String, String> statementOutcomes, Map<String, String> legalIds,
		String handlerName) {}

	private DecisionBasisMapper() {}

	public static Map<String, Object> toTemplateParameters(final Errand errand, final Investigation investigation, final Premises premises,
		final List<Statement> statements, final List<ErrandAttachment> attachments, final Lookups lookups, final LocalDate today) {
		final var form = findFormParameter(errand).map(JsonParameter::getValue).orElse(MissingNode.getInstance());
		final var schema = lookups.formSchema();
		final var sections = Optional.ofNullable(investigation.getSections()).orElse(emptyList());
		final var premisesExamination = premises.examination();
		final var rightOfDisposal = premisesExamination.path("rightOfDisposal");
		final var stakeholders = Optional.ofNullable(errand.getStakeholders()).orElse(emptyList());
		final var applicant = stakeholders.stream().filter(stakeholder -> STAKEHOLDER_ROLE_PERMIT_HOLDER.equals(stakeholder.getRole())).findFirst();
		final var personsOfInfluence = stakeholders.stream().filter(SupportManagementMapper::isPersonOfSignificantInfluence).toList();
		final var applicantOrgNumber = applicant.map(stakeholder -> toParameterValues(stakeholder.getParameters()).getOrDefault(ORGANIZATION_NUMBER, "")).orElse("");
		final var errandValues = toParameterValues(errand.getParameters());
		final var permitPlace = findPremisesValue(premises.permit(), "");
		final var address = toPremisesAddress(form, permitPlace, applicant, errandValues);
		final var referrals = Optional.ofNullable(statements).orElse(emptyList());

		final var parameters = new LinkedHashMap<String, Object>();
		parameters.put("documentDate", today.toString());
		parameters.put("caseNumber", Objects.toString(toCaseNumber(errand), ""));
		parameters.put("caseType", toCaseType(errand));
		parameters.put("handlerName", lookups.handlerName());
		parameters.put("handlerTitle", HANDLER_TITLE);
		parameters.put("issuedByUnit", ISSUED_BY_UNIT);
		parameters.put("issuedByAuthority", ISSUING_AUTHORITIES.get(toPremisesMunicipalityId(errand)));
		parameters.put("communication", findSectionText(sections, "communication").map(HtmlSanitizer::toPlainTextLines).orElse(""));
		parameters.put("childPerspectiveHtml", toSectionText(sections, "child_perspective"));
		parameters.put("marketingHtml", toSectionText(sections, "marketing"));
		parameters.put("selfMonitoringHtml", toSectionText(sections, "self_monitoring"));
		parameters.put("legislationHtml", toSectionText(sections, "legal_basis"));
		parameters.put("proposal", Map.of("points", toProposalPoints(investigation, lookups)));
		parameters.put("applicant", Map.of(
			"name", applicant.map(SupportManagementMapper::toStakeholderName).orElse(""),
			"orgNumber", applicantOrgNumber,
			STREET, applicant.map(Stakeholder::getAddress).orElse(""),
			"postalAddress", applicant.map(stakeholder -> toPostalAddress(stakeholder.getZipCode(), stakeholder.getCity())).orElse("")));
		parameters.put("company", Map.of("ownershipHtml", toSectionText(sections, "ownership")));
		parameters.put("application", toApplication(errand, form, schema, sections, attachments, personsOfInfluence));
		parameters.put(PREMISES, Map.ofEntries(
			Map.entry("name", findText(findPremisesValue(form, "Name"))
				.or(() -> findText(permitPlace.path("name")))
				.or(() -> Optional.ofNullable(errandValues.get(ERRAND_PARAMETER_PREMISES_NAME)))
				.or(() -> applicant.map(Stakeholder::getOrganizationName))
				.orElse("")),
			Map.entry(STREET, address.street()),
			Map.entry("postalAddress", address.postalAddress()),
			Map.entry("seatsIndoor", findText(form.path("seating").path("seatsIndoor")).orElse("")),
			Map.entry("seatsOutdoor", findText(form.path("seating").path("seatsOutdoor")).orElse("")),
			Map.entry("maxPersons", findText(form.path("maxPersonsInPremises").path("maxPersons")).orElse("")),
			Map.entry("inspectedAt", findText(premisesExamination.path("inspectedAt")).orElse("")),
			Map.entry("rightOfDisposalLabel", toLabel(RIGHTS_OF_DISPOSAL, findText(rightOfDisposal.path("status")).orElse(""))),
			Map.entry("rightOfDisposalNote", findText(rightOfDisposal.path("note")).orElse("")),
			Map.entry("servingAreaDescription", findText(premisesExamination.path("servingArea").path("description")).orElse("")),
			Map.entry("salesAreaDescription", toHtml(form.path("salesAreaDescription"))),
			Map.entry("leaseHtml", toSectionText(sections, "lease")),
			Map.entry("floorPlanFiles", toFileNames(attachments, FLOOR_PLAN_PURPOSES)),
			Map.entry("fireSafety", toFireSafety(referrals, lookups)),
			Map.entry("fireSafetyHtml", toSectionText(sections, "fire_safety"))));
		parameters.put("personsOfInfluence", personsOfInfluence.stream().map(person -> toPersonOfInfluence(person, lookups.legalIds())).toList());
		parameters.put("investigatedCompanies", toInvestigatedCompanies(personsOfInfluence, applicantOrgNumber));
		parameters.put("statements", referrals.stream()
			.filter(statement -> isNotBlank(statement.getOutcome()) || isNotBlank(statement.getResponseText()))
			.map(statement -> toStatement(statement, lookups))
			.toList());
		parameters.put("investigation", Map.of(
			"recommendationLabel", toLabel(lookups.decisionOutcomes(), investigation.getRecommendation()),
			"financialAssessmentHtml", toSectionText(sections, "financial_suitability"),
			"premisesRemarksHtml", Optional.of(toSectionText(sections, INVESTIGATION_SECTION_PREMISES)).filter(StringUtils::isNotEmpty).orElseGet(() -> toSectionText(sections, "sales_point")),
			"conclusionHtml", toSanitizedHtml(investigation.getConclusion()),
			"recommendationMotivationHtml", toSanitizedHtml(investigation.getRecommendationMotivation())));
		return parameters;
	}

	private static Map<String, Object> toApplication(final Errand errand, final JsonNode form, final JsonNode schema, final List<InvestigationSection> sections,
		final List<ErrandAttachment> attachments, final List<Stakeholder> personsOfInfluence) {
		final var application = new LinkedHashMap<String, Object>();
		application.put("receivedAt", toDate(errand.getCreated()));
		application.put("completeAt", toParameterValues(errand.getParameters()).getOrDefault(ERRAND_PARAMETER_COMPLETE_AT, ""));
		application.put("servingTo", toChoice(form, schema, "servingAudience"));
		application.put("beverages", toChoices(form, schema, "beverages"));
		application.put("period", toPeriod(form, schema));
		application.put("servingHours", SERVING_HOURS.entrySet().stream()
			.map(hours -> toTimeRange(form.path(hours.getKey())).map(range -> Stream.of(hours.getValue(), range).filter(StringUtils::isNotEmpty).collect(joining(" "))))
			.flatMap(Optional::stream)
			.toList());
		application.put("orientation", toChoices(form, schema, "businessOrientationTypes"));
		application.put("orientationHtml", toHtml(form.path("businessOrientationDescription")));
		application.put("businessDescriptionHtml", toHtml(form.path("businessDescription")));
		application.put("orderAndSobrietyHtml", toHtml(form.path("orderAndSobriety")));
		application.put("rightOfDisposal", toChoices(form, schema, "premisesRightOfUseDocuments"));
		application.put("distanceSelling", toChoice(form, schema, "includesDistanceSelling"));
		application.put("distanceSellingWebsite", findText(form.path("distanceSellingWebsite")).orElse(""));
		application.put("particularlyDangerousProducts", toChoice(form, schema, "includesParticularlyDangerousProducts"));
		application.put("supplierAgreement", toChoice(form, schema, "hasSupplierAgreement"));
		application.put("knowledgeBasis", personsOfInfluence.stream()
			.flatMap(person -> toNumbered(person, KNOWLEDGE_TEST).values().stream())
			.anyMatch(test -> KNOWLEDGE_TEST_APPROVED.equals(test.get(STATUS))) ? KNOWLEDGE_BASIS_APPROVED : "");
		application.put("responsibleStaff", form.path("responsibleServingStaff").values().stream()
			.filter(JsonNode::isObject)
			.map(staff -> Map.of(
				"name", Stream.of(findText(staff.path("firstName")), findText(staff.path("lastName"))).flatMap(Optional::stream).collect(joining(" ")),
				"dateOfBirth", findText(staff.path("dateOfBirth")).orElse(""),
				FROM_DATE, findText(staff.path(FROM_DATE)).orElse("")))
			.toList());
		application.put("staffingHtml", toSectionText(sections, "staffing"));
		application.put("servesFood", toChoice(form, schema, "servesFood"));
		application.put("menuFiles", toFileNames(attachments, List.of("MENU")));
		application.put("drinksMenuFiles", toFileNames(attachments, List.of("DRINKS_MENU")));
		application.put("foodAndBeveragesHtml", toSectionText(sections, "food_and_beverages"));
		application.put("financing", Map.of(
			"sources", FINANCING.entrySet().stream()
				.flatMap(source -> form.path(source.getKey()).values().stream().map(entry -> Map.of(
					"kind", findText(entry.path("loanType")).orElse(source.getValue()),
					"amount", toAmount(entry.path("amountSek")),
					"lender", findText(entry.path("bank")).or(() -> findText(entry.path("lender"))).orElse(""))))
				.toList(),
			"notesHtml", toHtml(form.path("financingNotes"))));
		return application;
	}

	private static JsonNode findPremisesValue(final JsonNode node, final String field) {
		return PREMISES_PREFIXES.stream()
			.map(prefix -> node.path(prefix + field))
			.filter(value -> !value.isMissingNode())
			.findFirst()
			.orElse(MissingNode.getInstance());
	}

	private record Address(String street, String postalAddress) {}

	private static Address toPremisesAddress(final JsonNode form, final JsonNode permitPlace, final Optional<Stakeholder> applicant, final Map<String, String> errandValues) {
		if (isYes(findPremisesValue(form, "AddressSameAsCompany"))) {
			return applicant
				.map(owner -> new Address(Objects.toString(owner.getAddress(), ""), toPostalAddress(owner.getZipCode(), owner.getCity())))
				.orElse(new Address("", ""));
		}
		return toAddress(findPremisesValue(form, "Address"))
			.or(() -> toAddress(permitPlace.path("address")))
			.orElseGet(() -> new Address(errandValues.getOrDefault(ERRAND_PARAMETER_PREMISES_STREET_ADDRESS, ""),
				toPostalAddress(errandValues.get(ERRAND_PARAMETER_PREMISES_POSTAL_CODE), errandValues.get(ERRAND_PARAMETER_PREMISES_POSTAL_AREA))));
	}

	private static Optional<Address> toAddress(final JsonNode address) {
		final var street = findText(address.path(STREET));
		final var postalCode = findText(address.path("postalCode"));
		final var city = findText(address.path("city"));
		if (street.isEmpty() && postalCode.isEmpty() && city.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new Address(street.orElse(""), toPostalAddress(postalCode.orElse(null), city.orElse(null))));
	}

	private static String toPostalAddress(final String postalCode, final String city) {
		return Stream.of(postalCode, city).filter(StringUtils::isNotBlank).collect(joining(" "));
	}

	private static String toCaseType(final Errand errand) {
		final var labels = Optional.ofNullable(errand.getLabels()).orElse(emptyList());
		return Stream.of("SUBTYPE", "TYPE")
			.flatMap(classification -> labels.stream().filter(label -> classification.equals(label.getClassification())))
			.map(ErrandLabel::getDisplayName)
			.filter(StringUtils::isNotBlank)
			.findFirst()
			.map(name -> name.toLowerCase(Locale.forLanguageTag("sv-SE")))
			.orElse("");
	}

	private static String toSectionText(final List<InvestigationSection> sections, final String sectionKey) {
		return findSectionText(sections, sectionKey).map(HtmlSanitizer::sanitize).orElse("");
	}

	private static Optional<String> findSectionText(final List<InvestigationSection> sections, final String sectionKey) {
		return sections.stream()
			.filter(section -> sectionKey.equals(section.getSectionKey()))
			.findFirst()
			.map(InvestigationSection::getText)
			.filter(StringUtils::isNotBlank);
	}

	private static List<String> toProposalPoints(final Investigation investigation, final Lookups lookups) {
		final var points = toPlainTextLines(investigation.getRecommendationMotivation()).lines().filter(StringUtils::isNotBlank).toList();
		if (!points.isEmpty()) {
			return points;
		}
		return Optional.of(toLabel(lookups.decisionOutcomes(), investigation.getRecommendation())).filter(StringUtils::isNotEmpty).map(List::of).orElse(emptyList());
	}

	private static String toPeriod(final JsonNode form, final JsonNode schema) {
		return Stream.concat(
			SERVING_PERIODS.entrySet().stream().map(period -> Stream.of(Optional.of(toChoice(form, schema, period.getKey())).filter(StringUtils::isNotEmpty), toDateRange(form.path(period.getValue()))).flatMap(Optional::stream).collect(joining(", "))),
			toDateRange(form.path("permitPeriodDates")).stream())
			.filter(StringUtils::isNotEmpty)
			.collect(joining(". "));
	}

	private static Optional<String> toDateRange(final JsonNode range) {
		final var from = findText(range.path(FROM_DATE));
		final var to = findText(range.path("toDate"));
		return from.isEmpty() && to.isEmpty() ? Optional.empty() : Optional.of("%s – %s".formatted(from.orElse(""), to.orElse("")));
	}

	private static Optional<String> toTimeRange(final JsonNode range) {
		final var from = toClock(range.path("from"));
		final var to = toClock(range.path("to"));
		return from.isEmpty() && to.isEmpty() ? Optional.empty() : Optional.of("%s–%s".formatted(from.orElse(""), to.orElse("")));
	}

	private static Optional<String> toClock(final JsonNode time) {
		return findText(time).map(CLOCK::matcher).filter(Matcher::matches).map(matcher -> matcher.group(1));
	}

	private static String toAmount(final JsonNode amount) {
		final var given = findText(amount).orElse("");
		final var digits = StringUtils.deleteWhitespace(given);
		return StringUtils.isNumeric(digits) && !digits.isEmpty() ? NumberFormat.getIntegerInstance(Locale.forLanguageTag("sv-SE")).format(new BigInteger(digits)) + " kr" : given;
	}

	private static String toChoice(final JsonNode form, final JsonNode schema, final String field) {
		return findText(form.path(field)).map(code -> findTitle(schema.path("properties").path(field).path("oneOf"), code)).orElse("");
	}

	private static String toChoices(final JsonNode form, final JsonNode schema, final String field) {
		final var options = schema.path("properties").path(field).path("items").path("oneOf");
		return form.path(field).values().stream().map(ErrandFormMapper::findText).flatMap(Optional::stream).map(code -> findTitle(options, code)).collect(joining(", "));
	}

	private static String findTitle(final JsonNode options, final String code) {
		return options.values().stream()
			.filter(option -> code.equals(option.path("const").asString(null)))
			.map(option -> option.path("title").asString(null))
			.filter(StringUtils::isNotBlank)
			.findFirst()
			.orElse(code);
	}

	private static String toLabel(final Map<String, String> labels, final String code) {
		return Optional.ofNullable(code).filter(StringUtils::isNotBlank).map(name -> labels.getOrDefault(name, name)).orElse("");
	}

	private static String toHtml(final JsonNode value) {
		return findText(value).map(HtmlSanitizer::sanitize).orElse("");
	}

	private static List<String> toFileNames(final List<ErrandAttachment> attachments, final List<String> purposes) {
		return Optional.ofNullable(attachments).orElse(emptyList()).stream()
			.filter(attachment -> Optional.ofNullable(attachment.getPurpose()).map(ErrandAttachmentPurpose::getName).filter(purposes::contains).isPresent())
			.map(ErrandAttachment::getFileName)
			.filter(StringUtils::isNotBlank)
			.toList();
	}

	private static Map<String, Object> toPersonOfInfluence(final Stakeholder person, final Map<String, String> legalIds) {
		final var values = toParameterValues(person.getParameters());
		final var tests = toNumbered(person, KNOWLEDGE_TEST).values();
		final var shownTest = tests.stream()
			.filter(test -> KNOWLEDGE_TEST_APPROVED.equals(test.get(STATUS)))
			.reduce((earlier, later) -> later)
			.or(() -> tests.stream().reduce((earlier, later) -> later))
			.orElse(Map.of());
		return Map.of(
			"name", toPersonName(person),
			"personalNumber", Optional.ofNullable(person.getExternalId())
				.map(legalIds::get)
				.map(DecisionBasisMapper::toHyphenatedIdentity)
				.orElse(""),
			"roles", values.getOrDefault(STAKEHOLDER_PARAMETER_PBI_ROLE, ""),
			"motivation", toPlainTextLines(values.get("PBI_MOTIVATION")),
			"knowledgeTest", toKnowledgeTest(shownTest),
			"knowledgeTests", tests.stream().map(DecisionBasisMapper::toKnowledgeTest).toList());
	}

	private static Map<String, String> toKnowledgeTest(final Map<String, String> test) {
		return Map.of(
			"statusLabel", toLabel(KNOWLEDGE_TEST_STATUSES, test.get(STATUS)),
			"testType", toLabel(KNOWLEDGE_TEST_TYPES, test.get("TYPE")),
			"testedAt", test.getOrDefault("DATE", ""),
			"comment", test.getOrDefault("COMMENT", ""));
	}

	private static String toPersonName(final Stakeholder person) {
		return Optional.of(Stream.of(person.getFirstName(), person.getLastName()).filter(StringUtils::isNotBlank).collect(joining(" ")))
			.filter(StringUtils::isNotEmpty)
			.orElseGet(() -> toStakeholderName(person));
	}

	private record Engagement(String organizationNumber, String name, String connection) {}

	/**
	 * The companies the persons of influence were examined through, one row per organization number in the order they
	 * were chosen. The applicant's own company is left out.
	 */
	private static List<Map<String, String>> toInvestigatedCompanies(final List<Stakeholder> personsOfInfluence, final String applicantOrgNumber) {
		final var applying = StringUtils.getDigits(applicantOrgNumber);
		return personsOfInfluence.stream()
			.flatMap(person -> toNumbered(person, ENGAGEMENT).values().stream()
				.map(engagement -> new Engagement(StringUtils.getDigits(engagement.getOrDefault("ORG", "")), engagement.getOrDefault("NAME", ""), toConnection(person, engagement.get("ROLES")))))
			.filter(engagement -> !engagement.organizationNumber().isEmpty() && !engagement.organizationNumber().equals(applying))
			.collect(groupingBy(Engagement::organizationNumber, LinkedHashMap::new, toList()))
			.entrySet().stream()
			.map(company -> Map.of(
				"name", company.getValue().stream().map(Engagement::name).filter(StringUtils::isNotEmpty).findFirst().orElse(""),
				"orgNumber", toHyphenatedIdentity(company.getKey()),
				"connection", company.getValue().stream().map(Engagement::connection).collect(joining("; "))))
			.toList();
	}

	private static String toConnection(final Stakeholder person, final String roles) {
		return Stream.of(toPersonName(person), roles).filter(StringUtils::isNotBlank).collect(joining(", "));
	}

	/**
	 * Stakeholder parameters kept with a number in the key, PBI_KNOWLEDGE_TEST_1_STATUS = APPROVED, by number:
	 * { 1 = { STATUS = APPROVED, ... } } in number order.
	 */
	private static Map<Integer, Map<String, String>> toNumbered(final Stakeholder person, final Pattern key) {
		final var numbered = new TreeMap<Integer, Map<String, String>>();
		toParameterValues(person.getParameters()).forEach((name, value) -> Optional.of(key.matcher(name)).filter(Matcher::matches)
			.ifPresent(matcher -> numbered.computeIfAbsent(Integer.valueOf(matcher.group(1)), number -> new LinkedHashMap<>()).put(matcher.group(2), value)));
		return numbered;
	}

	private static String toHyphenatedIdentity(final String legalId) {
		return legalId.length() > 4 && StringUtils.isNumeric(legalId) ? legalId.substring(0, legalId.length() - 4) + "-" + legalId.substring(legalId.length() - 4) : legalId;
	}

	private static Map<String, Object> toStatement(final Statement statement, final Lookups lookups) {
		return Map.of(
			"counterparty", Objects.toString(statement.getCounterpartyName(), ""),
			"sentAt", toDate(statement.getSentAt()),
			"respondedAt", toDate(statement.getRespondedAt()),
			"status", Objects.toString(statement.getStatus(), ""),
			"outcomeLabel", toLabel(lookups.statementOutcomes(), statement.getOutcome()),
			"responseText", toPlainTextLines(statement.getResponseText()));
	}

	private static String toFireSafety(final List<Statement> statements, final Lookups lookups) {
		return statements.stream()
			.filter(statement -> RESCUE_SERVICE.equalsIgnoreCase(StringUtils.strip(statement.getCounterpartyName())) && isNotBlank(statement.getOutcome()))
			.max(Comparator.comparing(Statement::getRespondedAt, Comparator.nullsFirst(Comparator.naturalOrder())))
			.map(statement -> RESCUE_SERVICE + ": " + toLabel(lookups.statementOutcomes(), statement.getOutcome()))
			.orElse("");
	}

	private static String toDate(final OffsetDateTime timestamp) {
		return Optional.ofNullable(timestamp).map(time -> time.atZoneSameInstant(SWEDISH_TIME).toLocalDate().toString()).orElse("");
	}

	private static String toSanitizedHtml(final String html) {
		return Optional.ofNullable(html).filter(StringUtils::isNotBlank).map(HtmlSanitizer::sanitize).orElse("");
	}

	private static String toPlainTextLines(final String html) {
		return Optional.ofNullable(html).map(HtmlSanitizer::toPlainTextLines).orElse("");
	}

	private static Map<String, String> orderedMap(final String... keysAndValues) {
		final var map = new LinkedHashMap<String, String>();
		for (var i = 0; i < keysAndValues.length; i += 2) {
			map.put(keysAndValues[i], keysAndValues[i + 1]);
		}
		return Collections.unmodifiableMap(map);
	}
}
