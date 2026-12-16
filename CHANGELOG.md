# Changelog

Every change to the service, newest date first. One short line per change.

## 2026-12-16

- Put the persons responsible for serving from the application on the serving permit.
- Stop sending the permit certificate as a letter, so a permit holder without a reachable mailbox gets it on Mina sidor only, and replace the done text `snail-mail` under `process-log` with `no-mailbox`.

## 2026-12-15

- Support the decision outcome `PARTIAL_APPROVAL` for new serving permits and additions, with a document on what differs from the application sent to Mina sidor.
- Send the permit certificate to Mina sidor as well as by digital mail or letter.

## 2026-12-10

- Show the category code on the serving permit certificate (DRAKEN-5509).
- Replace ternary operators with Optional chains.

## 2026-12-09

- Send the investigated companies and every knowledge test of a person of influence to the decision basis (DRAKEN-5468).
- Use version 2.2 of the templating API.

## 2026-11-23

- Bump dept44 to 8.2.0.

## 2026-11-20

- Leave unanswered referrals and the excise tax field out of the decision basis, and take the point of sale of a change errand from the permit when the form has none (DRAKEN-5444).
- Create the action errand without the parameter version (DRAKEN-5444).
- Fail the read of the premises section without retry when Support Management answers 404 (DRAKEN-5439).

## 2026-11-18

- Read the inspection date, right of disposal and serving area of the decision basis from the premises section JSON parameter (DRAKEN-5439).

## 2026-11-17

- Follow the renamed inspection protocol schemas and templates, and map Kronofogden among the coordinated authorities.

## 2026-11-16

- Send the customer a message when a notification is received and when it is registered (DRAKEN-5426).
- Read the schema versions and decision keys of the permit JSON from the environment configuration (DRAKEN-5440).

## 2026-11-12

- Add a nightly reconciliation with a seven-day window, and shorten the five-minute one to two hours.

## 2026-11-11

- Create the action errand without classification and read-only lists.
- Send the permit certificate to the permit holder by digital mail or letter when an application is approved (DRAKEN-5370).

## 2026-11-10

- Create notification assets with a JSON parameter (DRAKEN-5389).

## 2026-11-09

- Show the case worker's name in the decision basis (DRAKEN-5357).
- Resume a process standing on an incident when the errand is started again.
- Write a newly assigned restaurant number into the decision, and keep the permit certificate on the errand.

## 2026-11-05

- Give the permit its details as a JSON parameter built from the decision (DRAKEN-5369).

## 2026-11-04

- Create the decision basis PDF before the decision phase (DRAKEN-5350).

## 2026-11-03

- Create inspection protocols from the new templates (DRAKEN-5299).

## 2026-10-30

- Let manually created notifications wait in registration, and check the Timrå case number (DRAKEN-5268).
- Handle permits and documents in the premises municipality (DRAKEN-5248).

## 2026-10-28

- Save the application as a PDF on the errand (DRAKEN-5233).

## 2026-10-23

- Set the complete-at parameter of the errand in the investigation phase.
- Retry the steps of a process standing on an incident when the errand or its decision changes.
- Raise an incident at once when licensed business refuses an overlapping assignment.

## 2026-10-22

- Stop telling the customer that an inspection has started.

## 2026-10-19

- Rework process keys into the ProcessType enum.

## 2026-10-15

- Add the process for sales of tobacco-free nicotine products.

## 2026-10-14

- Add the action errand process and start it from the label of the errand.

## 2026-10-13

- Describe failures with the failing service and status, without the text of its response.

## 2026-10-12

- Assign restaurant numbers to alcohol serving permits (DRAKEN-5115).

## 2026-10-09

- Fetch a new Operaton token for every external task request.

## 2026-10-08

- Create permits for tobacco and e-cigarette sales (DRAKEN-5113).

## 2026-10-06

- Mark the kind of each permit in its party-assets type, and change only a permit of the process's type (DRAKEN-5112).

## 2026-10-05

- Add the alcohol serving addition process (DRAKEN-5062).
- Add the alcohol serving change process (DRAKEN-5061).

## 2026-10-02

- Long-poll Operaton for external tasks and back off only after failed fetches (DRAKEN-5063).
- Read the decision data from the decision parameters and pass the terms as conditions to the certificate (DRAKEN-5063).

## 2026-10-01

- Add the catering occasion notification process and bump dept44 to 8.0.11 (DRAKEN-5053).
- Fix the read of conversation messages from Support Management.

## 2026-09-30

- Tell the customer in the errand's conversation that processing has started, and render the permit certificate into the alcohol serving asset (DRAKEN-4989).
- Make the process log readable for case workers and fix the tenant scope (DRAKEN-5044).
- Act on the correct errand statuses (DRAKEN-5058).
- Turn the gates and the cancellation into signals, and settle cancelled or terminated incidents.

## 2026-09-29

- Add the process for sales and serving of low-alcohol beer.

## 2026-09-28

- Handle cancellation of a process, and fix a 412 on errand updates and the role of the applicant.

## 2026-09-25

- Approve low-alcohol beer notifications automatically and link permits to their errand (DRAKEN-4977).

## 2026-09-24

- Create an asset when the errand gets an approving decision, and alert incidents on Slack.

## 2026-09-21

- Replace the Support Management API specification with the real one.
- Roll back a created asset when attaching a file fails.

## 2026-09-18

- Add the party-assets integration (DRAKEN-4915).
- Add the licensed-business integration (DRAKEN-4916).
- Add the party integration (DRAKEN-4917).

## 2026-09-17

- Report the wait state of a process to Support Management (DRAKEN-4750).

## 2026-09-16

- Report incidents and settle ended instances through a reconciliation process (DRAKEN-4748).

## 2026-09-15

- Report each step to Support Management through a process state report (DRAKEN-4745).

## 2026-09-08

- Add the ten alcohol and tobacco processes, driven by errand events (DRAKEN-4868).
- Read and update errands in Support Management (DRAKEN-4744).

## 2026-09-07

- Find, wake and end the process of an errand in Operaton (DRAKEN-4742).

## 2026-08-31

- Bump dept44 to 8.0.10.

## 2026-08-25

- Generate the Operaton client from the Operaton 2.1.3 REST API specification.

## 2026-08-18

- Bump dept44 to 8.0.9.

## 2026-08-17

- Add the alkt process service.

