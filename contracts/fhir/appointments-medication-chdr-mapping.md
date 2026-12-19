# Appointments, Medication, and CHDR FHIR mapping

Status: implementation baseline pending CapabilityStatement/profile confirmation.

## Identity invariant

Every resource has a canonical Patient subject and an accountable authenticated
IAM actor. User accounts are not FHIR Patients. OPD numbers are identifiers, not
database primary keys. User-originated writes create Provenance; access/action
records create AuditEvent. Service-generated records identify the service
principal and originating event.

## Mappings

| Domain | FHIR resource | Canonical owner | Operational projection |
| --- | --- | --- | --- |
| Booking | Appointment | Care Operations workflow plus FHIR adapter command | appointment_workflow |
| Delivered visit | Encounter linked to the fulfilled Appointment | Maternal Clinical | appointment_workflow status only |
| Prescription | MedicationRequest/Medication | Maternal Clinical | medication request journal |
| Dispense | MedicationDispense | Care Operations after authorized collection | medication_collection |
| Administration | MedicationAdministration | Maternal Clinical | clinical journal |
| CHDR answers | QuestionnaireResponse | Maternal Clinical | clinical_chdr_record |
| Child measure | Observation | Maternal Clinical | clinical_chdr_record/read projection |
| Vaccine given | Immunization | Maternal Clinical | clinical_chdr_record/read projection |
| Vaccine forecast | ImmunizationRecommendation | Maternal Clinical; derived from policy and administration history | None independently editable |
| Child visit | Encounter | Maternal Clinical | operational_chdr_task when follow-up is needed |
| Clinical document | DocumentReference | Maternal Clinical | reference-only projection |
| Authorship | Provenance | originating service | provenance reference |
| Access/action | AuditEvent | each service | service-owned audit plus approved projection |

## Consistency

PostgreSQL and WSO2 FHIR are not one ACID transaction. Use a command journal,
stable logical IDs, idempotent PUT/conditional interactions, FHIR version metadata,
retry, and RECONCILIATION_REQUIRED state after an uncertain response. A command is
not successful until the FHIR write and service-owned persistence are confirmed.

Before production, verify Appointment, Medication*, QuestionnaireResponse,
Observation, Immunization, Encounter, Provenance, and transaction Bundle support
against the deployed CapabilityStatement.

The visit command uses the confirmed Appointment reference and writes one
Encounter per booking. If its FHIR write or index update fails, retry the
appointment completion. The command reuses the same clinical resource ID.
A cancelled or missed booking does not create an Encounter.

These mappings follow the R4 resource contracts for [Appointment](https://hl7.org/fhir/R4/appointment.html),
[MedicationDispense](https://hl7.org/fhir/R4/medicationdispense.html),
[Observation](https://hl7.org/fhir/R4/observation.html), and
[ImmunizationRecommendation](https://hl7.org/fhir/R4/immunizationrecommendation.html).
