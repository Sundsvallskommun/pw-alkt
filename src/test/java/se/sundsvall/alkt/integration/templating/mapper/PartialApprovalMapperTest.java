package se.sundsvall.alkt.integration.templating.mapper;

import generated.se.sundsvall.supportmanagement.Decision;
import generated.se.sundsvall.supportmanagement.Errand;
import generated.se.sundsvall.supportmanagement.JsonParameter;
import generated.se.sundsvall.supportmanagement.Parameter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static se.sundsvall.alkt.integration.templating.mapper.PartialApprovalMapper.toPartialApprovalParameters;
import static se.sundsvall.alkt.service.model.PermitSchema.ALCOHOL;
import static se.sundsvall.alkt.service.model.PermitSchema.TOBACCO;

class PartialApprovalMapperTest {

	private static final Decision DECISION = new Decision().justification("Närboende störs efter klockan 03.");

	private static JsonNode json(final String json) {
		return JsonMapper.builder().build().readTree(json);
	}

	private static Errand errandWithForm(final String form) {
		return new Errand().errandNumber("ALKT-2026-000123")
			.parameters(List.of(new Parameter().key("premisesMunicipalityId").values(List.of("2281"))))
			.jsonParameters(List.of(new JsonParameter().key("form").value(json(form))));
	}

	@Test
	void mapsThePermitTheJustificationAndWhatDiffersFromTheApplication() {
		final var errand = errandWithForm("""
			{ "publicServingHoursIndoor": { "from": "11:00:00+02:00", "to": "04:00:00+02:00" }, "beverages": ["SPIRITS", "WINE"] }
			""");
		final var permit = json("""
			{
			  "permitHolder": {
			    "name": "Kajen AB", "organizationNumber": "556677-8899",
			    "address": { "careOf": "Anna Svensson", "street": "Hamngatan 4", "postalCode": "852 30", "city": "Sundsvall" }
			  },
			  "premises": { "name": "Restaurang Kajen", "address": { "street": "Kajplatsen 1", "postalCode": "852 31", "city": "Sundsvall" } },
			  "servingHours": [{ "audience": "PUBLIC", "location": "INDOOR", "from": "11:00", "to": "03:00" }],
			  "beverages": ["WINE"],
			  "decision": {
			    "decisionDate": "2026-11-03", "decisionMaker": "Individ- och arbetsmarknadsnämnden", "validFrom": "2026-12-01",
			    "issuedBy": { "name": "Erik Lindqvist", "unit": "Alkohol- och tobaksenheten" }
			  }
			}
			""");

		assertThat(toPartialApprovalParameters(ALCOHOL, permit, DECISION, errand)).contains(
			entry("caseNumber", "ALKT-2026-000123"),
			entry("permitHolderName", "Kajen AB"),
			entry("permitHolderOrgNumber", "556677-8899"),
			entry("permitHolderCareOf", "Anna Svensson"),
			entry("permitHolderStreet", "Hamngatan 4"),
			entry("permitHolderPostalAddress", "852 30 Sundsvall"),
			entry("premisesName", "Restaurang Kajen"),
			entry("premisesStreet", "Kajplatsen 1"),
			entry("premisesPostalAddress", "852 31 Sundsvall"),
			entry("decisionDate", "2026-11-03"),
			entry("decisionMaker", "Individ- och arbetsmarknadsnämnden"),
			entry("validFrom", "2026-12-01"),
			entry("issuedByName", "Erik Lindqvist"),
			entry("issuedByUnit", "Alkohol- och tobaksenheten"),
			entry("justification", "Närboende störs efter klockan 03."),
			entry("changes", List.of(
				Map.of("label", "Serveringstid inomhus, allmänheten", "applied", "11:00–04:00", "granted", "11:00–03:00"),
				Map.of("label", "Alkoholdrycker", "applied", "Spritdrycker, vin", "granted", "Vin"))));
	}

	@Test
	void hoursThePermitDoesNotHaveAreNotGranted() {
		final var errand = errandWithForm("""
			{
			  "publicServingHoursIndoor": { "from": "11:00", "to": "01:00" },
			  "publicServingHoursOutdoor": { "from": "11:00", "to": "23:00" }
			}
			""");
		final var permit = json("""
			{ "servingHours": [{ "audience": "PUBLIC", "location": "INDOOR", "from": "11:00", "to": "01:00" }] }
			""");

		assertThat(toPartialApprovalParameters(ALCOHOL, permit, DECISION, errand)).containsEntry("changes", List.of(
			Map.of("label", "Serveringstid utomhus, allmänheten", "applied", "11:00–23:00", "granted", "Ej beviljat")));
	}

	/** Hours without an audience or a location hold for all of them, and the order of the beverages tells nothing. */
	@Test
	void whatIsGrantedAsAppliedForIsNoChange() {
		final var errand = errandWithForm("""
			{
			  "publicServingHoursIndoor": { "from": "11:00:00+02:00", "to": "01:00:00+02:00" },
			  "closedCompanyServingHoursOutdoor": { "from": "11:00", "to": "01:00" },
			  "beverages": ["SPIRITS", "WINE"]
			}
			""");
		final var permit = json("""
			{ "servingHours": [{ "from": "11:00", "to": "01:00" }], "beverages": ["WINE", "SPIRITS"] }
			""");

		assertThat(toPartialApprovalParameters(ALCOHOL, permit, DECISION, errand)).containsEntry("changes", List.of());
	}

	@Test
	void aMissingJustificationIsToldInTheDocument() {
		assertThat(toPartialApprovalParameters(ALCOHOL, json("{}"), new Decision(), errandWithForm("{}")))
			.containsEntry("justification", "Motivering saknas i beslutet. Kontakta handläggaren för att få veta skälen.");
	}

	@Test
	void aTobaccoPermitNamesThePointOfSale() {
		final var permit = json("""
			{ "pointOfSale": { "name": "Tobakshörnan", "address": { "street": "Storgatan 33", "postalCode": "852 30", "city": "Sundsvall" } } }
			""");

		assertThat(toPartialApprovalParameters(TOBACCO, permit, DECISION, errandWithForm("{}")))
			.containsEntry("premisesName", "Tobakshörnan")
			.containsEntry("changes", List.of());
	}
}
