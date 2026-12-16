# PwAlkt

_PwAlkt runs the process models of the alcohol and tobacco unit (ALKT) in a shared Operaton process engine. Support
Management owns the errand, and this service owns the process behind it._

## Getting Started

### Prerequisites

- **Java 25 or higher**
- **Maven**
- **Git**
- **Operaton**
- **[Dependent Microservices](#dependencies)**

### Installation

1. **Clone the repository:**

   ```bash
   git clone git@github.com:Sundsvallskommun/pw-alkt.git
   ```
2. **Configure the application:**

   Before running the application, you need to set up configuration settings.
   See [Configuration](#configuration)

   **Note:** Ensure all required configurations are set; otherwise, the application may fail to start.

3. **Ensure dependent services are running:**

   Make sure the services below are up and accessible. See [Dependencies](#dependencies) for more details.

4. **Build and run the application:**

   ```bash
   mvn spring-boot:run
   ```

## Dependencies

This microservice depends on the following services:

- **Operaton**
  - **Purpose:** The process engine. The service deploys its models there on start and works the external tasks of
    tenant `ALKT`. Other services share the engine and its topic names.
  - **Repository:** [https://github.com/operaton/operaton](https://github.com/operaton/operaton)
- **Support Management**
  - **Purpose:** Owns the errand. Sends the errand events that start and move the processes, and receives the process
    state and the activity log.
  - **Repository:** [https://github.com/Sundsvallskommun/api-service-support-management](https://github.com/Sundsvallskommun/api-service-support-management)
- **Party Assets**
  - **Purpose:** Keeps the permits the processes create, change and end.
  - **Repository:** [https://github.com/Sundsvallskommun/api-service-party-assets](https://github.com/Sundsvallskommun/api-service-party-assets)
- **Licensed Business**
  - **Purpose:** Keeps the restaurant numbers of the premises.
  - **Repository:** [https://github.com/Sundsvallskommun/api-service-licensed-business](https://github.com/Sundsvallskommun/api-service-licensed-business)
- **Party**
  - **Purpose:** Looks up the organisation number of the permit holder, which licensed business keys the restaurant
    number on.
  - **Repository:** [https://github.com/Sundsvallskommun/api-service-party](https://github.com/Sundsvallskommun/api-service-party)
- **Templating**
  - **Purpose:** Renders the submission PDF, the decision basis, the permit certificate and the inspection protocol.
  - **Repository:** [https://github.com/Sundsvallskommun/api-service-templating](https://github.com/Sundsvallskommun/api-service-templating)
- **JsonSchema**
  - **Purpose:** Holds the schema and UI schema of the submission form, which the submission PDF and the decision basis
    are laid out by. party-assets validates the JSON parameter of a permit against its schema there.
  - **Repository:** [https://github.com/Sundsvallskommun/api-service-json-schema](https://github.com/Sundsvallskommun/api-service-json-schema)
- **Employee**
  - **Purpose:** Looks up the name of the case worker assigned to the errand, for the decision basis.
  - **Repository:** [https://github.com/Sundsvallskommun/api-service-employee](https://github.com/Sundsvallskommun/api-service-employee)
- **Messaging**
  - **Purpose:** Posts incident alerts to Slack.
  - **Repository:** [https://github.com/Sundsvallskommun/api-service-messaging](https://github.com/Sundsvallskommun/api-service-messaging)

Ensure that these services are running and properly configured before starting this microservice.

## API Documentation

Access the API documentation via Swagger UI:

- **Swagger UI:** [http://localhost:8080/api-docs](http://localhost:8080/api-docs)

## Usage

### API Endpoints

Refer to the [API Documentation](#api-documentation) for detailed information on available endpoints.

### Example Request

Support Management posts every event on an errand to one endpoint, which answers `202`. The event starts a process,
moves it on or deletes it.

```bash
curl -X POST http://localhost:8080/2281/ALKT/process/errand-events \
  -H 'Content-Type: application/json' \
  -d '{
        "eventId": "5b2e8c41-9a7d-4f3e-b1c6-0d8e2f4a6c13",
        "eventType": "CREATE",
        "eventSubType": "ERRAND",
        "errandId": "9d1c3b5a-7e2f-4a6c-8b0d-1e3f5a7c9b2d",
        "processKey": "alcohol-serving",
        "startAllowed": true
      }'
```

## Processes

The `processKey` of the event names the process. The models are in `src/main/resources/processmodels`, one folder
per table below.

In Timrå an application or notification leaves Review only once the errand parameter `externalCaseRegistrationNumber` holds
the case number from the records of Timrå. The municipality comes from the errand parameter `premisesMunicipalityId`.
An errand without it raises an incident.

### Applications

|        Process key         |                   Errand                    |                               What the service does                                | Permit in party-assets |
|----------------------------|---------------------------------------------|------------------------------------------------------------------------------------|------------------------|
| `alcohol-serving`          | Serving of alcoholic beverages              | Checks the decision, creates the permit, chooses and assigns the restaurant number | `AlcoholServingPermit` |
| `alcohol-serving-addition` | Addition to an existing serving permit      | Checks the decision, finds the holder's restaurant number, creates the permit      | `AlcoholServingPermit` |
| `alcohol-serving-change`   | Change of an existing serving permit        | Checks the decision, drafts the change, updates the permit                         | `AlcoholServingPermit` |
| `tobacco-sales`            | Sale of tobacco products                    | Checks the decision, creates the permit                                            | `TobaccoSalesPermit`   |
| `tobacco-sales-change`     | Change of permit-regulated sale of tobacco  | Checks the decision, drafts the change, updates the permit                         | `TobaccoSalesPermit`   |
| `tobacco-sales-closure`    | Closure of permit-regulated sale of tobacco | Checks the permit, checks the decision, ends the permit                            | `TobaccoSalesPermit`   |

Every application tells the customer that the processing has started.

A permit is built from the JSON parameter of its decision in Support Management, under the key `aot_alcohol_decision`
or `aot_tobacco_decision`, and saved in party-assets as a JSON parameter by the schema `aot_alcohol_party_asset` or
`aot_tobacco_party_asset`. The process sets what it owns: `errandId`, `caseRegistrationNumber`, the restaurant number
and the conditions from the terms of the decision. It leaves out what only a decision has, `premises.newRestaurantNumber`
and `decision.clauses`. The persons responsible for serving, `responsibleServingStaff`, are taken from the form of the
errand, and from the decision only when the form names none. A change puts the JSON parameter of the change decision on
top of the one of the permit, and leaves `errandId`, `caseRegistrationNumber`, `migration` and the restaurant number as
they are. A list in the change replaces the permit's, an empty list counts as left out, and only null removes a list.
The form of a change must therefore name every person responsible for serving, not only a new one. The certificate is
rendered from the JSON parameter. A decision without its JSON parameter, and a JSON parameter party-assets refuses,
raise an incident.

The certificate is attached to the permit in party-assets, and once it is there a copy is uploaded to the errand as an
attachment of its own, named `Tillståndsbevis <case number>.pdf` with a `/` or `\` of the case number as `-`, its quotes
left out and its control characters as spaces, as the decision basis and the inspection protocol are named. A change
uploads its new certificate the same way, so the copy on each errand is the certificate its decision gave. A rerun finds
a copy uploaded since the decision was created and uploads no second one, and a rerun that finds the permit already made
copies the certificate party-assets holds. party-assets also links the permit to the errand by a relation as the permit
is created.

The process then sends the certificate to the permit holder as digital mail when messaging finds a reachable mailbox. A
holder without one gets the certificate on Mina sidor only, where the next step publishes it for every holder. The
errand parameter `permitCertificateDelivery` keeps `DIGITAL_MAIL` and the message id in messaging, so a
rerun sends nothing. It holds `PENDING` from just before the send. When the answer from messaging
does not tell whether the certificate went out, `PENDING` stays and the step raises an incident instead of sending
again. The incident says how to set or remove the parameter.

The restaurant number and the premises it is kept at come from `premises` in the JSON parameter of the decision: the
number in `restaurantNumber` the case worker chose, a new one when `newRestaurantNumber` is `true`, and otherwise the
first free number at `address`, or a new one when none is free. The number and the address are kept in the process
once chosen, so when the premises of a decision are corrected after that, the process is restarted from
`ResolveRestaurantNumberTask` rather than retried at a later step. A number created for a permit that is never made
stays free at the address, where the next errand without a choice of its own can be given it.

When `newRestaurantNumber` is `true`, the process writes the new number into `premises.restaurantNumber` of the JSON
parameter of the decision once it is assigned, so that the decision names the number the permit got. A number beside
`newRestaurantNumber` `true` is therefore never read as the case worker's choice. A decision that chose its number, or
left the choice to the process, is not written to.

### Notifications

|              Process key              |                  Errand                   |         What the service does         |             Asset in party-assets             |
|---------------------------------------|-------------------------------------------|---------------------------------------|-----------------------------------------------|
| `catering-occasion`                   | Catering occasion                         | Makes the decision, creates the asset | `CateringOccasionNotification`                |
| `low-alcohol-beer-sales`              | Sale of low-alcohol beer                  | Makes the decision, creates the asset | `LowAlcoholBeerSalesNotification`             |
| `low-alcohol-beer-serving`            | Serving of low-alcohol beer               | Makes the decision, creates the asset | `LowAlcoholBeerServingNotification`           |
| `low-alcohol-beer-sales-and-serving`  | Sales and serving of low-alcohol beer     | Makes the decision, creates the asset | `LowAlcoholBeerSalesAndServingNotification`   |
| `e-cigarette-sales`                   | Sale of electronic cigarettes and refills | Makes the decision, creates the asset | `ECigaretteSalesNotification`                 |
| `tobacco-free-nicotine-product-sales` | Sale of tobacco-free nicotine products    | Makes the decision, creates the asset | `TobaccoFreeNicotineProductSalesNotification` |

A notification from the e-service needs no case worker in Sundsvall. One a case worker created waits in Registration
until the case worker completes it, and one in Timrå waits in Review.

An approved notification holds until further notice, except a catering occasion. Its decision and asset end on the date
in the errand parameter `occasionEndDate` (`yyyy-MM-dd`). An errand without that date, or with one that is not after
today, raises an incident before any decision is written.

### Inspections

|      Process key      |       Errand        |                     What the service does                     | Permit in party-assets |
|-----------------------|---------------------|---------------------------------------------------------------|------------------------|
| `external-inspection` | External inspection | Creates the protocol, creates the action errand when asked to | None                   |
| `internal-inspection` | Internal inspection | Creates the protocol, creates the action errand when asked to | None                   |
| `action-errand`       | Action errand       | Checks the decision                                           | None yet               |

The protocol is rendered from the answers in the JSON parameter of the completed investigation, under the key
`aot_external_inspection_protocol` for an investigation of type `external_inspection` and
`aot_internal_inspection_protocol` for one of type `internal_inspection`, with the checkpoints and observations of the
errand. An investigation without its JSON parameter raises an incident.

The action errand gets the title `Åtgärdsärende`, status `NEW`, priority `MEDIUM`, and the case worker assigned to
the inspection as reporter and assignee. An inspection without deficiencies or without an assigned case worker sends the process
back to the choice with a refusal in the activity log. An inspection without a permit holder raises an incident.

### Decision outcomes

|                    Process                    |                 Outcome                 |                                          Result                                           |
|-----------------------------------------------|-----------------------------------------|-------------------------------------------------------------------------------------------|
| Applications                                  | `APPROVAL`, `APPROVAL_WITH_CONDITIONS`  | Creates, changes or ends the permit                                                       |
| `alcohol-serving`, `alcohol-serving-addition` | `PARTIAL_APPROVAL`                      | Creates the permit and sends the customer a document on what differs from the application |
| Applications                                  | `REJECTED`, `DISMISSED`, `INADMISSIBLE` | Ends without a permit                                                                     |
| `action-errand`                               | `REPRIMAND`, `WARNING`, `REVOCATION`    | Ends the decision phase                                                                   |
| Any                                           | An outcome of another process           | Raises an incident                                                                        |

### Process reconciliation

`process-reconciliation` runs every five minutes in the engine and reports processes that ended or stopped without
telling Support Management, looking back `reconciliation.lookback` (two hours). `process-reconciliation-nightly` does the
same at 03:02, looking back `reconciliation.nightly-lookback` (seven days), to catch what was missed while Support
Management was down. Neither is started by an event.

### Incidents

A step that fails is tried again `camunda.worker.max.retries` times, `camunda.worker.retry.timeout` milliseconds apart,
before it raises an incident and alerts Slack. A failure no retry can fix raises the incident at once. Support
Management then holds the process as failed.

The step on an incident is tried once more when the errand or its decision is changed in Support Management, or when
the errand is started again there, which Support Management offers once the process has failed. The start takes up the
process that is already there. A change Support Management sends no event about, such as a change of an errand
parameter, needs the start.

## Configuration

Configuration is crucial for the application to run successfully. Ensure all necessary settings are configured in
`application.yaml`.

### Key Configuration Parameters

- **Server Port:**

  ```yaml
  server:
    port: 8080
  ```
- **Integrations:**

  Every integration takes a base url and OAuth2 client credentials.

  ```yaml
  config:
    support-management:
      base-url: http://dependency_service_url
      token-uri: http://token_url
      client-id: client-id
      client-secret: client-secret
    # the same for operaton, party-assets, licensed-business, party, templating, json-schema, employee and messaging
    messaging:
      slack:
        token: slack-token
        channel: slack-channel
  ```
- **Action errand:**

  ```yaml
  action-errand:
    label-id: a8561314-5335-40db-80a9-b7f426a4baa2
  ```

  The label the action errand gets. Its metadata in Support Management names the process key `action-errand`. Label ids
  differ between environments.

- **JSON parameter of a permit:**

  ```yaml
  permit-json:
    alcohol:
      schema-version: "0.1"
      decision-key: aot_alcohol_decision
    tobacco:
      schema-version: "0.1"
      decision-key: aot_tobacco_decision
  ```

  The version of the schema each permit is written by, as `{municipalityId}_aot_alcohol_party_asset_{version}` or
  `{municipalityId}_aot_tobacco_party_asset_{version}`, and the
  key of the JSON parameter of the decision. A new version is taken into use by changing it in the configuration of each
  environment, and the service does not start without these settings. The schema must be
  registered in json-schema for the municipality of the errands.

- **Permit certificate:**

  ```yaml
  permit-certificate:
    organization-number: "2120002411"
    department: "KSK(Alkohol och tobak)"
    support-info:
      text: Har du frågor om ditt tillstånd är du välkommen att kontakta alkohol- och tobaksenheten
      email-address: alkohol.tobak@sundsvall.se
      phone-number: "060-19 10 00"
      url: https://sundsvall.se/alkohol-och-tobak
    letters:
      alcohol-serving:
        subject: Bevis om serveringstillstånd
        body: Här kommer beviset på ditt serveringstillstånd.
  ```

  The sender of the certificate, and the subject and body of the digital mail per process key. Every process that sends
  the certificate needs its letter, or the service does not start.

- **Texts for the customer and the activity log:**

  ```yaml
  customer-message:
    texts:
      processing-started: Vi har nu börjat handlägga ditt ärende.
      partial-approval-decision: Din ansökan har delvis beviljats. I det bifogade dokumentet kan du läsa om beslutet, motiveringen och hur du överklagar.
      permit-certificate: Ditt tillståndsbevis är klart. Du hittar det i det bifogade dokumentet.
  process-log:
    steps:
      "[external_task_check_decision]":
        done: Beslutet i ärendet har kontrollerats
        retry: Beslutet kunde inte kontrolleras just nu, ett nytt försök görs automatiskt
        failed: Beslutet kunde inte kontrolleras. Processen har stannat och felet behöver åtgärdas
  ```

  A step listed under `steps` needs its `done`, `retry` and `failed` texts, or the service does not start. A step or
  phase without an entry is logged under its name in the model. `application-it.yaml` holds the full set. A key with an
  underscore must be in brackets. `done-variants` gives a step one done text per way it went, as
  `[external_task_send_permit_certificate]` does with `digital-mail` and `no-mailbox`.

### Additional Notes

- **Support Management:**

  The namespace needs the status `NEW`, the decision outcomes above and the label of the action errand.

- **Application Profiles:**

  Use Spring profiles (`dev`, `prod`, etc.) to manage different configurations for different environments.

- **Logging Configuration:**

  Adjust logging levels if necessary.

## Contributing

Contributions are welcome! Please
see [CONTRIBUTING.md](https://github.com/Sundsvallskommun/.github/blob/main/.github/CONTRIBUTING.md) for guidelines.

## License

This project is licensed under the [MIT License](LICENSE).

## Code status

[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_pw-alkt&metric=alert_status)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_pw-alkt)
[![Reliability Rating](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_pw-alkt&metric=reliability_rating)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_pw-alkt)
[![Security Rating](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_pw-alkt&metric=security_rating)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_pw-alkt)
[![Maintainability Rating](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_pw-alkt&metric=sqale_rating)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_pw-alkt)
[![Vulnerabilities](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_pw-alkt&metric=vulnerabilities)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_pw-alkt)
[![Bugs](https://sonarcloud.io/api/project_badges/measure?project=Sundsvallskommun_pw-alkt&metric=bugs)](https://sonarcloud.io/summary/overall?id=Sundsvallskommun_pw-alkt)

---

© 2026 Sundsvalls kommun
