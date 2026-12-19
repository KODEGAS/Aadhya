package com.adhya.demo;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.ClinicalRecords.Record;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@Profile("!care-operations")
@RequestMapping("/api/v1")
class DemoApi {
    private static final List<String> CLINICAL_TYPES = List.of("mothers","pregnancies","observations","ultrasounds",
        "deliveries","postpartumVisits","appointments","medications","children","clinics");
    private static final Map<String, String> CHDR_PATHS = Map.of(
        "growth","growth","vaccinations","vaccines","visits","visits","feeding","feeding",
        "supplements","supplements","assessments","assessments","dental","dental","risks","risks",
        "special-care","special");
    private static final Set<String> CLEARABLE_CHDR_FIELDS = Set.of(
        "aefi","bcgScar","remarks","skin","eyes","cord","stool","complications","tempC","ebf",
        "attachment","nextClinic","nextEducation","recommendations","slot","cf","familyFood",
        "cfStartMonths","cfStartDays","bfStopYears","bfStopMonths","quantity","nextDue","followUp",
        "observations","referral","action","followUpResult","reason","abnormal","followObs",
        "heightCm","intervention","supplementDate");
    private static final Map<String, String> PREGNANCY_PATHS = Map.of(
        "observations","observations","ultrasounds","ultrasounds","delivery","deliveries","postpartum-visits","postpartumVisits");
    private final ActorContext actorContext;
    private final ClinicalRecords records;
    private final Operations operations;
    private final DemoEventWorker events;
    private final FhirAdapter fhir;
    private final CareCalendar calendar;

    DemoApi(ActorContext actorContext, ClinicalRecords records, Operations operations,
            DemoEventWorker events, FhirAdapter fhir, CareCalendar calendar) {
        this.actorContext = actorContext;
        this.records = records;
        this.operations = operations;
        this.events = events;
        this.fhir = fhir;
        this.calendar = calendar;
    }

    @GetMapping("/portal/summary")
    Map<String,Object> workspace(HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        var views = new LinkedHashMap<String,Object>();
        for (String type : CLINICAL_TYPES) {
            views.put(type, actor.admin() && !type.equals("clinics") ? List.of() :
                visible(type,actor).stream().map(this::view).toList());
        }
        if (actor.mother()) {
            // Publish only the mother's own, dated timeline, never group reporting.
            views.put("weightTrend", visible("observations", actor).stream()
                .filter(row -> "Weight".equalsIgnoreCase(row.data().path("type").asText()))
                .sorted(Comparator.comparing(row -> row.data().path("date").asText()))
                .map(this::weight).flatMap(Optional::stream).toList());
        } else views.put("weightTrend", List.of());
        var registrations = new TreeMap<String, Long>();
        if (actor.provider()) for (Record mother : visible("mothers", actor)) {
            String registered = mother.data().path("registeredAt").asText();
            if (registered.length() >= 7) registrations.merge(registered.substring(0, 7), 1L, Long::sum);
        }
        views.put("registrationsByMonth", registrations.entrySet().stream()
            .map(entry -> Map.of("month", entry.getKey(), "count", entry.getValue())).toList());
        List<Record> children = actor.admin() ? List.of() : visible("children",actor);
        var chdr = new LinkedHashMap<String,Object>();
        chdr.put("children", children.stream().map(this::view).toList());
        for (String kind : DemoSeed.CHILD_RECORDS) {
            chdr.put(kind, actor.admin() ? List.of() : visible(kind,actor).stream().map(row -> childView(row, actor)).toList());
        }
        var reminders = reminders(actor);
        chdr.put("reminders",reminders);
        chdr.put("forecasts",calendar.forecasts(children));
        chdr.put("acks",operations.reminderAcks(reminders.stream().map(CareCalendar.Reminder::scopeId).distinct().toList()));
        var audit = records.auditLog();
        var scopedChildAudit = new ArrayList<Map<String,Object>>();
        if (!actor.mother() && !children.isEmpty()) for (var item : audit) {
            String[] segments = item.get("resource").toString().split("/", 2);
            String action = item.get("action").toString();
            if (segments.length != 2 || !Set.of("UPDATE","CREATE","VERIFY").contains(action)) continue;
            Record subject = records.find(segments[0],segments[1]);
            if (subject != null && subject.child() != null
                && children.stream().anyMatch(child -> child.id().equals(subject.child()))) {
                scopedChildAudit.add(Map.of("id",item.get("id"),"at",item.get("at"),"by",item.get("actor"),
                    "action",action,"collection",segments[0],"recordId",subject.id(),"childId",subject.child()));
            }
        }
        Collections.reverse(scopedChildAudit);
        chdr.put("audit",scopedChildAudit);
        var alerts = operations.alerts(actor);
        var alertIds = alerts.stream().map(row -> "Alert/" + row.get("id")).toList();
        List<Map<String,Object>> scopedAudit = actor.admin() ?
            Stream.concat(audit.stream(),operations.auditLog().stream())
                .sorted(Comparator.comparing((Map<String,Object> item) -> item.get("at").toString()).reversed()).toList()
            : operations.auditLog().stream().filter(item -> alertIds.contains(item.get("resource"))).toList();
        return Map.of("clinical",views,"chdr",chdr,"alerts",alerts,"audit",scopedAudit);
    }

    @GetMapping("/patients/mothers")
    List<ObjectNode> mothers(@RequestParam(defaultValue = "") String q,
                             @RequestParam(defaultValue = "all") String risk,
                             @RequestParam(defaultValue = "0") int offset,
                             @RequestParam(defaultValue = "100") int limit, HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.provider() && !actor.midwife()) throw ApiProblem.forbidden();
        if (limit < 1 || limit > 100 || offset < 0 || q.length() > 100) throw ApiProblem.bad("Invalid pagination.");
        String query = q.strip().toLowerCase(Locale.ROOT);
        return visible("mothers",actor).stream().filter(row -> "all".equals(risk) || risk.equals(row.data().path("risk").asText()))
            .filter(row -> (row.data().path("name").asText() + " " + row.data().path("opd").asText())
                .toLowerCase(Locale.ROOT).contains(query)).skip(offset).limit(limit).map(this::view).toList();
    }

    @GetMapping("/internal/workspace/assignment")
    Map<String, String> assignment(@RequestParam String clinic, @RequestParam(defaultValue = "") String opd,
                                   HttpServletRequest request) {
        actorContext.requireGateway(request);
        if (records.findByValue("clinics", "name", clinic) == null) throw ApiProblem.absent();
        if (opd.isBlank()) return Map.of();
        var mother = records.findByValue("mothers", "opd", opd);
        if (mother == null || !clinic.equals(mother.data().path("clinic").asText())) throw ApiProblem.absent();
        return Map.of("patientId", mother.id());
    }

    @PostMapping("/admin/clinics")
    @ResponseStatus(HttpStatus.CREATED)
    ObjectNode clinic(@RequestBody ObjectNode body, HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.admin()) throw ApiProblem.forbidden();
        var value = fields(body,"name","district","type","address","phone","lead");
        value.put("name", text(value,"name",120));
        text(value,"district",100);
        choice(value,"type","MOH clinic","Hospital");
        text(value,"address",300);
        value.putArray("sessions");
        return write("clinics", command(request).toString(), "", null, value, body, actor, request);
    }

    @GetMapping("/patients/mothers/{id}")
    ObjectNode mother(@PathVariable String id, HttpServletRequest request) {
        var actor = actorContext.identity(request);
        var row = scoped("mothers",id,actor,request);
        records.audit(actor,"READ","Mother/" + id,"SUCCESS",ActorContext.requestId(request));
        return view(row);
    }

    @PostMapping("/patients/mothers")
    @ResponseStatus(HttpStatus.CREATED)
    ObjectNode mother(@RequestBody ObjectNode body, HttpServletRequest request) {
        Actor actor = provider(request);
        ObjectNode input = fields(body,"name","dob","phone","district","bloodGroup","midwife","risk","opd");
        text(input,"name",100);
        if (date(input,"dob").isAfter(today())) throw ApiProblem.bad("Date of birth cannot be in the future.");
        input.put("opd", text(input,"opd",64));
        input.put("clinic",actor.clinic()).put("registeredAt", today().toString());
        if (!input.has("risk")) input.put("risk","LOW");
        choice(input,"risk","LOW","MODERATE","HIGH");
        String id = command(request).toString();
        return write("mothers",id,id,null,input,body,actor,request);
    }

    @GetMapping("/pregnancies")
    List<ObjectNode> pregnancies(HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        return visible("pregnancies",actor).stream().map(this::view).toList();
    }

    @GetMapping("/pregnancies/{id}")
    ObjectNode pregnancy(@PathVariable String id, HttpServletRequest request) {
        return view(scoped("pregnancies",id,actorContext.identity(request),request));
    }

    @PostMapping("/patients/mothers/{id}/pregnancies")
    @ResponseStatus(HttpStatus.CREATED)
    ObjectNode pregnancy(@PathVariable String id,@RequestBody ObjectNode body,HttpServletRequest request) {
        Actor actor = provider(request);
        scoped("mothers",id,actor,request);
        ObjectNode input = fields(body,"lmp","gravida","para","risk","riskFactors");
        date(input,"lmp"); nonnegative(input,"gravida"); nonnegative(input,"para");
        choice(input,"risk","LOW","MODERATE","HIGH");
        if (input.path("para").asInt() > input.path("gravida").asInt()) throw ApiProblem.bad("Check pregnancy history.");
        if (!input.has("riskFactors")) input.putArray("riskFactors");
        if (!input.path("riskFactors").isArray()) throw ApiProblem.bad("Risk factors must be a list.");
        input.put("motherId",id).put("status","ACTIVE");
        return write("pregnancies",command(request).toString(),id,null,input,body,actor,request);
    }

    @GetMapping("/pregnancies/{id}/{section:observations|ultrasounds|delivery|postpartum-visits}")
    List<ObjectNode> pregnancyRecords(@PathVariable String id,@PathVariable String section,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        scoped("pregnancies",id,actor,request);
        return visible(PREGNANCY_PATHS.get(section),actor).stream()
            .filter(row -> row.data().path("pregnancyId").asText().equals(id)).map(this::view).toList();
    }

    @PostMapping("/pregnancies/{id}/{section:observations|ultrasounds|delivery|postpartum-visits}")
    @ResponseStatus(HttpStatus.CREATED)
    ObjectNode clinicalEntry(@PathVariable String id,@PathVariable String section,@RequestBody ObjectNode body,
                             HttpServletRequest request) {
        Actor actor = provider(request);
        Record pregnancy = scoped("pregnancies",id,actor,request);
        String kind = PREGNANCY_PATHS.get(section);
        ObjectNode input = switch (kind) {
            case "observations" -> {
                var value = fields(body,"date","type","value","unit","loinc","flag");
                text(value,"type",120); text(value,"value",120); text(value,"unit",32);
                if (value.hasNonNull("flag")) choice(value,"flag","HIGH","LOW");
                yield value.put("recordedBy",actor.name());
            }
            case "ultrasounds" -> {
                var value = fields(body,"date","type","gaWeeks","efwGrams","presentation","placenta","liquor","heartRate","findings","concern");
                choice(value,"type","Dating","Anomaly","Growth","Doppler");
                nonnegative(value,"gaWeeks"); nonnegative(value,"heartRate");
                yield value.put("sonographer",actor.name());
            }
            case "deliveries" -> fields(body,"date","time","gaWeeks","facility","mode","bloodLossMl","complications","baby")
                .put("attendant",actor.name());
            default -> {
                var value = fields(body,"date","dayAfterBirth","bp","temperatureC","uterus","lochia","breastfeeding","epds","contraception");
                nonnegative(value,"dayAfterBirth"); nonnegative(value,"epds");
                choice(value,"breastfeeding","Exclusive","Mixed","Not breastfeeding");
                yield value.put("provider",actor.name());
            }
        };
        date(input,"date");
        input.put("pregnancyId",id);
        String recordId = command(request).toString();
        if (kind.equals("deliveries")) {
            var existing = records.find("deliveries",id);
            if (existing != null && !command(request).toString().equals(existing.data().path("requestId").asText()))
                throw ApiProblem.conflict("A delivery has already been recorded.");
            text(input,"facility",120); text(input,"mode",120); time(input,"time");
            nonnegative(input,"gaWeeks"); nonnegative(input,"bloodLossMl");
            if (!(input.get("baby") instanceof ObjectNode baby)) throw ApiProblem.bad("Newborn details are required.");
            var details = fields(baby,"sex","weightKg","apgar1","apgar5","name");
            choice(details,"sex","F","M"); positive(details,"weightKg"); nonnegative(details,"apgar1"); nonnegative(details,"apgar5");
            if (details.path("apgar1").asInt() > 10 || details.path("apgar5").asInt() > 10)
                throw ApiProblem.bad("Check the newborn APGAR values.");
            String newborn = UUID.nameUUIDFromBytes(("newborn:" + id).getBytes(StandardCharsets.UTF_8)).toString();
            if (records.find("children", newborn) == null) {
                String motherName = records.require("mothers",pregnancy.mother()).data().path("name").asText();
                var child = instance.objectNode().put("id",newborn).put("childId",newborn)
                    .put("motherId",pregnancy.mother()).put("motherAccountId",pregnancy.mother())
                    .put("pregnancyId",id).put("motherName",motherName).put("clinic",actor.clinic())
                    .put("name",details.path("name").asText("Newborn of " + motherName))
                    .put("sex",details.path("sex").asText()).put("dob",input.path("date").asText())
                    .put("regDate",input.path("date").asText()).put("regNo","DELIVERY-" + id)
                    .put("birthWeightKg",details.path("weightKg").asDouble()).put("createdBy",actor.name())
                    .put("createdAt",OffsetDateTime.now().toString());
                child.putArray("specialCareReasons");
                records.save(UUID.nameUUIDFromBytes(("delivery-child:" + command(request)).getBytes(StandardCharsets.UTF_8)),
                    new Record("children",newborn,pregnancy.mother(),newborn,child,1),actor,"CREATE",details,true);
            }
            details.put("childId",newborn);
            input.set("baby",details);
            input.put("requestId",command(request).toString());
            if (!input.has("complications")) input.putArray("complications");
            recordId = id;
            var delivery = write(kind,recordId,pregnancy.mother(),null,input,body,actor,request);
            if (!"DELIVERED".equals(pregnancy.data().path("status").asText())) {
                var completed = pregnancy.data().deepCopy().put("status","DELIVERED");
                records.save(UUID.nameUUIDFromBytes(("delivery-pregnancy:" + command(request)).getBytes(StandardCharsets.UTF_8)),
                    new Record("pregnancies",id,pregnancy.mother(),null,completed,pregnancy.version()+1),
                    actor,"UPDATE",body,true);
            }
            return delivery;
        }
        return write(kind,recordId,pregnancy.mother(),null,input,body,actor,request);
    }

    @GetMapping("/children")
    List<ObjectNode> children(HttpServletRequest request) {
        return visible("children",actorContext.identity(request)).stream().map(this::view).toList();
    }

    @GetMapping("/children/{id}/overview")
    ObjectNode child(@PathVariable String id,HttpServletRequest request) {
        return view(scoped("children",id,actorContext.identity(request),request));
    }

    @GetMapping("/children/{id}/vaccine-forecast")
    CareCalendar.Forecast vaccineForecast(@PathVariable String id,HttpServletRequest request) {
        return calendar.forecast(scoped("children",id,actorContext.identity(request),request));
    }

    @PostMapping("/children/{id}/vaccine-forecast")
    ObjectNode publishForecast(@PathVariable String id,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.midwife() && !actor.provider()) throw ApiProblem.forbidden();
        Record child = scoped("children",id,actor,request);
        CareCalendar.Forecast forecast = calendar.forecast(child);
        if (forecast.policyVersion() == null || forecast.entries().isEmpty())
            throw ApiProblem.conflict("No active vaccination policy applies to this child.");
        var snapshot = instance.objectNode().put("policyVersion",forecast.policyVersion())
            .put("source",forecast.source()).put("asOf",forecast.asOf().toString());
        var doses = snapshot.putArray("entries");
        for (var dose : forecast.entries()) {
            var entry = doses.addObject().put("code",dose.code()).put("label",dose.label())
                .put("dose",dose.dose()).put("status",dose.status());
            if (dose.due() != null) entry.put("due",dose.due().toString());
            if (dose.immunizationId() != null) entry.put("immunizationId",dose.immunizationId());
        }
        Record previous = records.find("vaccineForecasts",id);
        return view(records.save(command(request),new Record("vaccineForecasts",id,child.mother(),id,
            snapshot,previous == null ? 1 : previous.version()+1),actor,
            previous == null ? "CREATE" : "UPDATE",snapshot,true));
    }

    @PostMapping("/children")
    @ResponseStatus(HttpStatus.CREATED)
    ObjectNode child(@RequestBody ObjectNode body,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.midwife() && !actor.provider()) throw ApiProblem.forbidden();
        ObjectNode value = fields(body,"regNo","birthRegNo","clinicRegNo","pregRegNo","name","sex","dob",
            "regDate","motherName","motherAccountId","address","birthHospital","moh","phmArea",
            "birthWeightKg","birthLengthCm","bfFirstHour","hypothyroidScreened","hypothyroidResult",
            "specialCareReasons","observations");
        text(value,"name",100); text(value,"motherName",100); text(value,"regNo",64); choice(value,"sex","M","F");
        LocalDate birth = date(value,"dob"); LocalDate registration = date(value,"regDate");
        if (registration.isBefore(birth) || registration.isAfter(today()) || !registration.isBefore(birth.plusMonths(61)))
            throw ApiProblem.bad("Registration must fall within the child's first 61 months and be dated today or earlier.");
        positive(value,"birthWeightKg"); positive(value,"birthLengthCm");
        String patient = value.path("motherAccountId").asText("");
        if (!patient.isBlank()) {
            var maternal = scoped("mothers",patient,actor,request);
            value.put("motherName",maternal.data().path("name").asText()).put("motherId",patient);
        }
        value.put("clinic",actor.clinic()).put("phmId",actor.id());
        if (!value.path("specialCareReasons").isArray()) value.putArray("specialCareReasons");
        String child = command(request).toString();
        return write("children",child,patient,child,value,body,actor,request);
    }

    @GetMapping("/children/{id}/{section:growth|vaccinations|visits|feeding|supplements|assessments|dental|risks|special-care}")
    List<ObjectNode> childRecords(@PathVariable String id,@PathVariable String section,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        scoped("children",id,actor,request);
        return visible(CHDR_PATHS.get(section),actor).stream().filter(row -> id.equals(row.child()))
            .map(row -> childView(row, actor)).toList();
    }

    @PostMapping("/children/{id}/{section:growth|vaccinations|visits|feeding|supplements|assessments|dental|risks|special-care}")
    @ResponseStatus(HttpStatus.CREATED)
    ObjectNode childEntry(@PathVariable String id,@PathVariable String section,@RequestBody ObjectNode body,
                          HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.midwife() && !(actor.mother() && section.equals("assessments"))) throw ApiProblem.forbidden();
        Record child = scoped("children",id,actor,request);
        String kind = CHDR_PATHS.get(section);
        var allowed = body.deepCopy();
        if (actor.mother()) allowed.remove(List.of("followUp","referral","reviewRequired","status"));
        var value = childInput(kind,allowed,child);
        if (kind.equals("assessments")) value.put("observer",actor.mother() ? "PARENT" : "PHM");
        if (kind.equals("vaccines") || kind.equals("special")) value.put("officer",actor.name());
        if (kind.equals("supplements")) value.put("worker",actor.name());
        return write(kind,command(request).toString(),child.mother(),id,value,body,actor,request);
    }

    @PatchMapping("/children/{id}/{section:growth|vaccinations|visits|feeding|supplements|assessments|dental|risks|special-care}/{entry}")
    ObjectNode correctChildEntry(@PathVariable String id,@PathVariable String section,@PathVariable String entry,
                                 @RequestBody ObjectNode body,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.midwife()) throw ApiProblem.forbidden();
        Record child = scoped("children",id,actor,request);
        String kind = CHDR_PATHS.get(section);
        Record before = scoped(kind,entry,actor,request);
        if (!Objects.equals(id,before.child())) throw ApiProblem.absent();
        var merged = before.data().deepCopy();
        merged.setAll(body);
        if (kind.equals("special") && !body.has("correctionReason") && body.has("reason")) {
            if (before.data().has("reason")) merged.set("reason",before.data().get("reason"));
            else merged.remove("reason");
        }
        if (kind.equals("assessments")) {
            merged.set("kind",before.data().get("kind"));
            merged.set("slot",before.data().get("slot"));
        }
        var changes = childInput(kind,merged,child);
        changes.remove("observer");
        if (kind.equals("assessments")) changes.put("status","DRAFT");
        return reviseChildRecord(before, changes, body, actor, false, request);
    }

    @PatchMapping("/children/{id}/{section:assessments|dental}/{entry}/verify")
    ObjectNode verifyChildEntry(@PathVariable String id,@PathVariable String section,@PathVariable String entry,
                                @RequestBody ObjectNode body,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.midwife() && !"DOCTOR".equals(actor.role())) throw ApiProblem.forbidden();
        scoped("children",id,actor,request);
        Record record = scoped(CHDR_PATHS.get(section),entry,actor,request);
        if (!Objects.equals(id,record.child())) throw ApiProblem.absent();
        var changes = fields(body,"referral","followUp","reviewRequired");
        if (changes.has("reviewRequired") && !changes.get("reviewRequired").isBoolean())
            throw ApiProblem.bad("Set whether the assessment needs review.");
        if (changes.has("followUp")) date(changes,"followUp");
        if (section.equals("assessments") && changes.has("referral"))
            choice(changes,"referral","NONE","REFERRED","COMPLETED");
        String verifier = actor.midwife() ? "phm" : "mo";
        changes.put(verifier + "Verified",actor.name());
        changes.put(verifier + "VerifiedBy",actor.id());
        changes.put(verifier + "VerifiedAt",OffsetDateTime.now().toString());
        changes.put("status","VERIFIED");
        return reviseChildRecord(record, changes, body, actor, true, request);
    }

    private ObjectNode reviseChildRecord(Record before,ObjectNode changes,ObjectNode body,Actor actor,
                                         boolean verification,HttpServletRequest request) {
        String reason = text(body,body.has("correctionReason") ? "correctionReason" : "reason",500);
        if (!body.path("version").isIntegralNumber() || body.path("version").asInt() < 1)
            throw ApiProblem.bad("The record version is required.");
        int version = body.path("version").asInt();
        var corrected = before.data().deepCopy();
        UUID command = command(request);
        if (before.version() != version && !command.toString().equals(corrected.path("lastCorrectionId").asText()))
            throw ApiProblem.conflict("Another editor changed this measurement. Reload before correcting it.");
        if (before.version() == version) {
            corrected.setAll(changes);
            var clearable = verification ? Set.of("referral","followUp") : CLEARABLE_CHDR_FIELDS;
            for (String field : clearable) {
                if (body.path(field).isNull() && !changes.has(field)) corrected.remove(field);
            }
            if (!verification && Set.of("assessments","dental").contains(before.kind())) {
                corrected.remove(List.of("phmVerified","phmVerifiedBy","phmVerifiedAt",
                    "moVerified","moVerifiedBy","moVerifiedAt"));
                corrected.put("status","DRAFT");
            }
            var history = corrected.withArray("history");
            var previous = before.data().deepCopy();
            previous.remove(List.of("history","lastCorrectionId"));
            history.addObject().put("at",OffsetDateTime.now().toString()).put("by",actor.name())
                .put("actorId",actor.id())
                .put("reason",reason).set("before",previous);
            corrected.put("lastCorrectionId",command.toString()).put("updatedAt",OffsetDateTime.now().toString());
        }
        return view(records.save(command,new Record(before.kind(),before.id(),before.mother(),before.child(),corrected,version+1),
            actor,verification ? "VERIFY" : "UPDATE",body,true));
    }

    private ObjectNode childInput(String kind,ObjectNode body,Record child) {
        ObjectNode value = switch(kind) {
            case "growth" -> {
                var item = fields(body,"date","weightKg","heightCm","method","observations","followUp",
                    "intervention","supplementDate","reviewRequired");
                positive(item,"weightKg"); if (item.hasNonNull("heightCm")) positive(item,"heightCm");
                choice(item,"method","STANDING","RECUMBENT"); yield item;
            }
            case "vaccines" -> {
                var item = fields(body,"date","code","batch","aefi","bcgScar","remarks");
                text(item,"code",64); text(item,"batch",120); yield item;
            }
            case "visits" -> {
                var item = fields(body,"date","n","skin","eyes","cord","stool","tempC","ebf","attachment",
                    "complications","nextClinic","nextEducation","recommendations");
                nonnegative(item,"n"); yield item;
            }
            case "feeding" -> fields(body,"date","slot","ebf","cf","familyFood","remarks",
                "cfStartMonths","cfStartDays","bfStopYears","bfStopMonths");
            case "supplements" -> {
                var item = fields(body,"date","type","slotMonths","quantity","nextDue","remarks");
                choice(item,"type","VITAMIN_A","MICRONUTRIENT","DEWORMING"); yield item;
            }
            case "assessments" -> {
                var item = fields(body,"date","kind","slot","answers","observer","status","remarks","followUp","referral");
                choice(item,"kind","vision","hearing","development");
                nonnegative(item,"slot");
                var answers = item.path("answers");
                if (!answers.isObject() || answers.isEmpty() || answers.size() > 80)
                    throw ApiProblem.bad("Provide the assessment answers.");
                answers.forEach(answer -> {
                    if (!answer.isTextual() || !Set.of("YES","NO","NA").contains(answer.asText()))
                        throw ApiProblem.bad("Check the assessment answers.");
                });
                if (item.has("referral")) choice(item,"referral","NONE","REFERRED","COMPLETED");
                yield item.put("status","DRAFT");
            }
            case "dental" -> {
                var item = fields(body,"date","slotMonths","teeth","condition","observations","followUp","referral");
                nonnegative(item,"teeth");
                choice(item,"condition","HEALTHY","UNHEALTHY");
                yield item.put("status","DRAFT");
            }
            case "risks" -> {
                var item = fields(body,"identified","code","description","visitDates","status","action","followUp","followUpResult");
                text(item,"code",64); text(item,"description",500);
                choice(item,"status","OPEN","MONITORING","RESOLVED");
                if (!item.path("visitDates").isArray()) item.putArray("visitDates");
                item.path("visitDates").forEach(visitDate -> date(instance.objectNode().set("date",visitDate),"date"));
                yield item;
            }
            default -> {
                var item = fields(body,"date","concern","condition","reason","abnormal","action","referral","followObs","followUp");
                text(item,"concern",400);
                choice(item,"condition","OPEN","IMPROVING","RESOLVED");
                yield item;
            }
        };
        for (String field : List.of("followUp","supplementDate","nextDue","nextClinic","nextEducation"))
            if (value.has(field)) date(value,field);
        LocalDate recorded = date(value, kind.equals("risks") ? "identified" : "date");
        LocalDate birth = LocalDate.parse(child.data().path("dob").asText());
        if (recorded.isBefore(birth) || recorded.isAfter(today()) || !recorded.isBefore(birth.plusMonths(61)))
            throw ApiProblem.bad("The record date is outside the CHDR age range or is in the future.");
        return value;
    }

    @GetMapping("/appointments")
    List<ObjectNode> appointments(HttpServletRequest request) {
        return visible("appointments",actorContext.identity(request)).stream().map(this::view).toList();
    }

    @PostMapping("/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    ObjectNode schedule(@RequestBody ObjectNode body,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.provider() && !actor.midwife()) throw ApiProblem.forbidden();
        var value = fields(body,"patientId","date","time","type","provider");
        String patient = text(value,"patientId",64);
        var mother = scoped("mothers",patient,actor,request);
        date(value,"date"); time(value,"time"); text(value,"type",100);
        value.put("patientName",mother.data().path("name").asText()).put("clinic",actor.clinic()).put("status","SCHEDULED");
        return write("appointments",command(request).toString(),patient,null,value,body,actor,request);
    }

    @PatchMapping("/appointments/{id}")
    ObjectNode appointment(@PathVariable String id,@RequestBody ObjectNode body,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.provider() && !actor.midwife()) throw ApiProblem.forbidden();
        var before = scoped("appointments",id,actor,request);
        var change = fields(body,"date","time","status");
        if (change.has("date")) date(change,"date");
        if (change.has("time")) time(change,"time");
        if (change.has("status")) choice(change,"status","SCHEDULED","COMPLETED","MISSED","CANCELLED");
        if (!"SCHEDULED".equals(before.data().path("status").asText()) &&
                !command(request).toString().equals(before.data().path("operationId").asText()))
            throw ApiProblem.conflict("Only scheduled appointments can be updated.");
        var updated = before.data().deepCopy();
        updated.setAll(change);
        updated.put("operationId",command(request).toString());
        return view(records.save(command(request),new Record("appointments",id,before.mother(),null,updated,before.version()+1),
            actor,"UPDATE",body,true));
    }

    @PostMapping("/medications")
    @ResponseStatus(HttpStatus.CREATED)
    ObjectNode prescribe(@RequestBody ObjectNode body,HttpServletRequest request) {
        Actor actor = provider(request);
        var value = fields(body,"patientId","name","dose","frequency","start","end");
        String patient = text(value,"patientId",64);
        scoped("mothers",patient,actor,request);
        text(value,"name",120); text(value,"dose",70); text(value,"frequency",100);
        if (date(value,"end").isBefore(date(value,"start"))) throw ApiProblem.bad("Check the prescription dates.");
        return write("medications",command(request).toString(),patient,null,value,body,actor,request);
    }

    @GetMapping("/medications/{id}/collection")
    Map<String,Boolean> collection(@PathVariable String id,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        scoped("medications",id,actor,request);
        return Map.of("collected",operations.collected(id));
    }

    @PatchMapping("/medications/{id}/collection")
    Map<String,Boolean> collection(@PathVariable String id,@RequestBody ObjectNode body,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.provider() && !actor.midwife()) throw ApiProblem.forbidden();
        var prescription = scoped("medications",id,actor,request);
        if (!body.path("collected").isBoolean()) throw ApiProblem.bad("Collection status is required.");
        boolean collected = body.path("collected").asBoolean();
        var dispense = records.find("dispenses",id);
        var payload = instance.objectNode().put("collected",collected).put("name",prescription.data().path("name").asText());
        records.save(command(request),new Record("dispenses",id,prescription.mother(),null,payload,
            dispense == null ? 1 : dispense.version()+1),actor,"COLLECTION",body,true);
        operations.collect(prescription,collected,actor,ActorContext.requestId(request));
        return Map.of("collected",collected);
    }

    @GetMapping({"/notifications","/alerts"})
    List<Map<String,Object>> alerts(HttpServletRequest request) { return operations.alerts(actorContext.identity(request)); }

    @GetMapping("/notifications/reminders")
    List<CareCalendar.Reminder> reminderList(HttpServletRequest request) {
        return reminders(actorContext.identity(request));
    }

    private List<CareCalendar.Reminder> reminders(Actor actor) {
        var reminders = calendar.reminders(actor);
        if (!reminders.isEmpty()) operations.deliverReminders(reminders,actor);
        return reminders;
    }

    @GetMapping(value="/notifications/stream",produces="text/event-stream")
    SseEmitter notifications(HttpServletRequest request) throws java.io.IOException {
        var scope = actorContext.identity(request);
        SseEmitter emitter = new SseEmitter(8000L);
        emitter.send(SseEmitter.event().name("alerts").reconnectTime(8000).data(operations.alerts(scope)));
        emitter.complete();
        return emitter;
    }

    @PostMapping("/alerts/{id}/acknowledge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void acknowledge(@PathVariable String id,HttpServletRequest request) {
        operations.acknowledgeAlert(id,actorContext.identity(request),ActorContext.requestId(request));
    }

    @PostMapping("/children/{id}/reminders/acknowledge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void acknowledgeReminder(@PathVariable String id,@RequestBody ObjectNode body,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        acknowledgeReminder(id, "children", body, actor, request);
    }

    @PostMapping("/appointments/{id}/reminders/acknowledge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void acknowledgeAppointmentReminder(@PathVariable String id,@RequestBody ObjectNode body,HttpServletRequest request) {
        acknowledgeReminder(id, "appointments", body, actorContext.identity(request), request);
    }

    private void acknowledgeReminder(String id,String kind,ObjectNode body,Actor actor,HttpServletRequest request) {
        if (!actor.midwife()) throw ApiProblem.forbidden();
        String key = text(body,"key",200);
        Record subject = scoped(kind,id,actor,request);
        if (calendar.reminders(actor).stream().noneMatch(reminder ->
            key.equals(reminder.key()) && id.equals(reminder.scopeId()))) throw ApiProblem.absent();
        operations.acknowledgeReminder(key,subject,actor,ActorContext.requestId(request));
    }

    @GetMapping(value="/fhir/Patient/{id}",produces="application/fhir+json")
    JsonNode patient(@PathVariable String id,HttpServletRequest request) { return export(id,false,request); }

    @GetMapping(value="/fhir/Patient/{id}/$everything",produces="application/fhir+json")
    JsonNode everything(@PathVariable String id,HttpServletRequest request) { return export(id,true,request); }

    private JsonNode export(String id,boolean everything,HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.provider() && !actor.mother()) throw ApiProblem.forbidden();
        scoped("mothers",id,actor,request);
        var verified = fhir.patient(id,everything);
        records.audit(actor,"EXPORT","Patient/" + id,"SUCCESS",ActorContext.requestId(request));
        return verified;
    }

    @GetMapping("/admin/audit-logs")
    List<Map<String,Object>> audit(HttpServletRequest request) {
        if (!actorContext.identity(request).admin()) throw ApiProblem.forbidden();
        return Stream.concat(records.auditLog().stream(), operations.auditLog().stream())
            .sorted(Comparator.comparing((Map<String,Object> row) -> row.get("at").toString()).reversed()).toList();
    }

    @GetMapping("/admin/health")
    Map<String,Object> health(HttpServletRequest request) {
        if (!actorContext.identity(request).admin()) throw ApiProblem.forbidden();
        boolean fhirReady;
        try { fhirReady = "4.0.1".equals(fhir.capabilities().path("fhirVersion").asText()); }
        catch (ApiProblem notReady) { fhirReady = false; }
        return Map.of("api","online","iam","online","clinical",fhirReady ? "online" : "degraded",
            "operations","online","kafka",events.brokerReady() ? "online" : "degraded",
            "processedEvents",operations.processedEvents(),"pendingEvents",events.pending(),
            "deadLetters",events.deadLetters());
    }

    @GetMapping("/reports/clinic-summary")
    Map<String,Object> reports(HttpServletRequest request) {
        Actor actor = provider(request);
        var pregnancies = visible("pregnancies",actor);
        var appointments = visible("appointments",actor);
        return Map.of("clinics",visible("clinics",actor).stream().map(this::view).toList(),
            "mothers",visible("mothers",actor).size(),
            "highRisk",pregnancies.stream().filter(row -> "HIGH".equals(row.data().path("risk").asText())).count(),
            "completedVisits",appointments.stream().filter(row -> "COMPLETED".equals(row.data().path("status").asText())).count(),
            "deliveries",visible("deliveries",actor).size());
    }

    private Actor provider(HttpServletRequest request) {
        Actor actor = actorContext.identity(request);
        if (!actor.provider()) throw ApiProblem.forbidden();
        return actor;
    }

    private Record scoped(String type,String id,Actor actor,HttpServletRequest request) {
        if (!id.matches("[A-Za-z0-9.-]{1,64}")) throw ApiProblem.absent();
        var entry = records.require(type,id);
        records.access(actor,entry,"READ",ActorContext.requestId(request));
        if ("GET".equals(request.getMethod()))
            records.audit(actor,"READ",type + "/" + id,"SUCCESS",ActorContext.requestId(request));
        return entry;
    }

    private List<Record> visible(String kind,Actor actor) {
        return records.listVisible(kind,actor);
    }

    private ObjectNode write(String kind,String id,String mother,String child,ObjectNode payload,ObjectNode submitted,
                             Actor actor,HttpServletRequest request) {
        payload.put("id",id);
        if (child != null) payload.put("childId",child).put("createdAt",OffsetDateTime.now().toString())
            .put("createdBy",actor.name());
        return view(records.save(command(request),new Record(kind,id,mother,child,payload,1),
            actor,"CREATE",submitted,true));
    }

    private ObjectNode view(Record row) {
        var payload = row.data().deepCopy().put("version",row.version());
        payload.remove(List.of("requestId","lastCorrectionId","operationId"));
        if (row.kind().equals("medications")) payload.put("collected",operations.collected(row.id()));
        return payload;
    }

    private ObjectNode childView(Record record, Actor actor) {
        ObjectNode payload = view(record);
        if (actor.mother()) payload.remove("history");
        return payload;
    }

    private Optional<Map<String,Object>> weight(Record row) {
        try {
            var lmp = records.require("pregnancies",row.data().path("pregnancyId").asText()).data().path("lmp").asText();
            long week = java.time.temporal.ChronoUnit.WEEKS.between(LocalDate.parse(lmp),LocalDate.parse(row.data().path("date").asText()));
            return Optional.of(Map.of("week",week,"weight",Double.parseDouble(row.data().path("value").asText())));
        } catch (RuntimeException invalid) {
            return Optional.empty();
        }
    }

    private static UUID command(HttpServletRequest request) {
        String value = request.getHeader("Idempotency-Key");
        if (value == null) value = ActorContext.requestId(request);
        return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
    }
    private static ObjectNode fields(ObjectNode input,String... names) {
        var result = instance.objectNode();
        for (String name : names) if (input.hasNonNull(name)) result.set(name,input.get(name));
        return result;
    }
    private static String text(JsonNode source,String field,int max) {
        String value = source.path(field).asText("").strip();
        if (!source.path(field).isTextual() || value.isBlank() || value.length() > max)
            throw ApiProblem.bad("Check the " + field + " field.");
        return value;
    }
    private static void choice(JsonNode source,String field,String... allowed) {
        if (!Set.of(allowed).contains(source.path(field).asText())) throw ApiProblem.bad("Check the " + field + " field.");
    }
    private static void positive(JsonNode source,String field) {
        if (!source.path(field).isNumber() || source.path(field).asDouble() <= 0 || source.path(field).asDouble() > 10000)
            throw ApiProblem.bad("Check the " + field + " measurement.");
    }
    private static void nonnegative(JsonNode source,String field) {
        if (!source.path(field).isIntegralNumber() || source.path(field).asInt(-1) < 0)
            throw ApiProblem.bad("Check the " + field + " value.");
    }
    private static LocalDate date(JsonNode source,String field) {
        try { return LocalDate.parse(text(source,field,10)); }
        catch (java.time.format.DateTimeParseException invalid) { throw ApiProblem.bad("Check the " + field + " date."); }
    }
    private static LocalDate today() {
        return LocalDate.now(java.time.ZoneId.of("Asia/Colombo"));
    }
    private static void time(JsonNode source,String field) {
        try { LocalTime.parse(text(source,field,5)); }
        catch (java.time.format.DateTimeParseException invalid) { throw ApiProblem.bad("Check the " + field + " time."); }
    }
}
