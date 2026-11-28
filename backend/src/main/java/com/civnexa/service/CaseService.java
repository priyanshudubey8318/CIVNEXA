package com.civnexa.service;

import com.civnexa.dto.CaseDTO;
import com.civnexa.entity.*;
import com.civnexa.entity.enums.CaseStatus;
import com.civnexa.entity.enums.CaseType;
import com.civnexa.entity.enums.Priority;
import com.civnexa.entity.enums.RoleType;
import com.civnexa.entity.enums.VerificationStatus;
import com.civnexa.exception.ApiException;
import com.civnexa.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.Year;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Service
public class CaseService {

    private static final Logger log = LoggerFactory.getLogger(CaseService.class);

    private final CaseRecordRepository caseRepository;
    private final CaseActivityRepository activityRepository;
    private final InvestigationNoteRepository noteRepository;
    private final StudentResponseRepository responseRepository;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final AuditService auditService;

    public CaseService(CaseRecordRepository caseRepository,
                       CaseActivityRepository activityRepository,
                       InvestigationNoteRepository noteRepository,
                       StudentResponseRepository responseRepository,
                       UserRepository userRepository,
                       DepartmentRepository departmentRepository,
                       AuditService auditService) {
        this.caseRepository = caseRepository;
        this.activityRepository = activityRepository;
        this.noteRepository = noteRepository;
        this.responseRepository = responseRepository;
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.auditService = auditService;
    }

    @Transactional
    public CaseDTO.DetailResponse createCase(CaseDTO.CreateRequest request, User reporter) {
        if (request == null) {
            throw new ApiException("Case creation request cannot be null", HttpStatus.BAD_REQUEST);
        }

        String prefix = (request.getCaseType() == CaseType.GRIEVANCE) ? "GR" : "CX";
        String caseNumber = generateUniqueCaseNumber(prefix);

        Department dept = null;
        if (request.getDepartmentId() != null) {
            dept = departmentRepository.findById(request.getDepartmentId()).orElse(null);
        } else if (request.getDepartmentName() != null && !request.getDepartmentName().isBlank()) {
            String dName = request.getDepartmentName().trim();
            dept = departmentRepository.findByNameIgnoreCase(dName)
                    .or(() -> departmentRepository.findByCodeIgnoreCase(dName))
                    .orElse(null);
        } else if (request.getDepartmentCode() != null && !request.getDepartmentCode().isBlank()) {
            String dCode = request.getDepartmentCode().trim();
            dept = departmentRepository.findByCodeIgnoreCase(dCode)
                    .or(() -> departmentRepository.findByNameIgnoreCase(dCode))
                    .orElse(null);
        }

        User student = null;
        if (request.getStudentRollOrEmail() != null && !request.getStudentRollOrEmail().isBlank()) {
            String idStr = request.getStudentRollOrEmail().trim();
            student = userRepository.findByEmailIgnoreCase(idStr)
                    .or(() -> userRepository.findByRollNumber(idStr))
                    .or(() -> userRepository.findByUserReference(idStr))
                    .orElse(null);
        }
        if (student == null && reporter != null && reporter.getRole() != null && reporter.getRole().name().equals("STUDENT")) {
            student = reporter;
        }

        if (dept == null && student != null && student.getDepartment() != null) {
            dept = student.getDepartment();
        } else if (dept == null && reporter != null && reporter.getDepartment() != null) {
            dept = reporter.getDepartment();
        }

        CaseRecord record = new CaseRecord();
        record.setCaseNumber(caseNumber);
        record.setCaseType(request.getCaseType() != null ? request.getCaseType() : CaseType.INCIDENT);
        record.setTitle(request.getTitle().trim());
        record.setCategory(request.getCategory());
        record.setSubcategory(request.getSubcategory());
        record.setPriority(request.getPriority() != null ? request.getPriority() : Priority.MEDIUM);
        record.setStatus(CaseStatus.PENDING_VERIFICATION);
        record.setVerificationStatus(VerificationStatus.PENDING);
        record.setDepartment(dept);
        record.setStudent(student);
        record.setReporter(reporter);
        record.setIncidentDate(request.getIncidentDate());
        record.setIncidentTime(request.getIncidentTime());
        record.setLocation(request.getLocation());
        record.setSummary(request.getSummary());
        record.setConfidential(request.isConfidential());
        record.setAnonymous(request.isAnonymous());
        record.setConcernedPerson(request.getConcernedPerson());
        record.setCreatedAt(Instant.now());
        record.setUpdatedAt(Instant.now());

        CaseRecord saved = caseRepository.saveAndFlush(record);

        // Record initial activity log
        CaseActivity activity = new CaseActivity(
                saved,
                "CASE_CREATED",
                reporter,
                reporter != null ? reporter.getName() : "ANONYMOUS",
                reporter != null && reporter.getRole() != null ? reporter.getRole().name() : "REPORTER",
                "Case intake initiated under reference " + caseNumber
        );
        activityRepository.save(activity);

        if (auditService != null) {
            auditService.recordEvent("CASE_CREATED", "CASE", caseNumber, reporter,
                    "New case logged: " + request.getTitle());
        }

        log.info("Created new case {} by actor {}", caseNumber, reporter != null ? reporter.getUserReference() : "ANONYMOUS");
        return assembleDetail(saved, reporter);
    }

    private boolean isStudentOwner(CaseRecord record, User caller) {
        if (record == null || caller == null) return false;
        boolean isStudent = record.getStudent() != null && record.getStudent().getId().equals(caller.getId());
        boolean isReporter = record.getReporter() != null && record.getReporter().getId().equals(caller.getId());
        return isStudent || isReporter;
    }

    @Transactional(readOnly = true)
    public Page<CaseDTO.DetailResponse> getAllCases(Pageable pageable, User caller) {
        if (caller != null && caller.getRole() == RoleType.STUDENT) {
            return caseRepository.findByStudentOrReporter(caller, caller, pageable)
                    .map(c -> assembleDetail(c, caller));
        }
        return caseRepository.findAll(pageable)
                .map(c -> assembleDetail(c, caller));
    }

    public CaseRecord resolveCaseRecord(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            throw new ApiException("Case identifier is required", HttpStatus.BAD_REQUEST);
        }
        try {
            Long numericId = Long.parseLong(identifier.trim());
            java.util.Optional<CaseRecord> byId = caseRepository.findById(numericId);
            if (byId.isPresent()) {
                return byId.get();
            }
        } catch (NumberFormatException ignored) {
            // Not numeric ID, lookup by caseNumber
        }
        return caseRepository.findByCaseNumber(identifier.trim())
                .orElseThrow(() -> new ApiException("Case not found with identifier: " + identifier, HttpStatus.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public CaseDTO.DetailResponse getCaseById(String identifier, User caller) {
        CaseRecord record = resolveCaseRecord(identifier);
        if (caller != null && caller.getRole() == RoleType.STUDENT && !isStudentOwner(record, caller)) {
            throw new ApiException("Access denied: you may only view your own case records", HttpStatus.FORBIDDEN);
        }
        return assembleDetail(record, caller);
    }

    @Transactional(readOnly = true)
    public CaseDTO.DetailResponse getCaseById(Long id, User caller) {
        return getCaseById(String.valueOf(id), caller);
    }

    @Transactional
    public CaseDTO.DetailResponse updateStatus(String identifier, CaseDTO.StatusUpdateRequest request, User actor) {
        CaseRecord record = resolveCaseRecord(identifier);

        CaseStatus prevStatus = record.getStatus();
        record.setStatus(request.getStatus());
        if (request.getRemarks() != null && !request.getRemarks().isBlank()) {
            record.setRemarks(request.getRemarks());
        }
        record.setUpdatedAt(Instant.now());
        CaseRecord saved = caseRepository.saveAndFlush(record);

        CaseActivity activity = new CaseActivity(
                saved,
                "STATUS_UPDATED",
                actor,
                actor != null ? actor.getName() : "SYSTEM",
                actor != null && actor.getRole() != null ? actor.getRole().name() : "ADMIN",
                "Status changed from " + prevStatus + " to " + request.getStatus() +
                        (request.getRemarks() != null ? ". Remarks: " + request.getRemarks() : "")
        );
        activityRepository.save(activity);

        if (auditService != null) {
            auditService.recordEvent("CASE_STATUS_UPDATED", "CASE", record.getCaseNumber(), actor,
                    "Status transitioned to " + request.getStatus());
        }

        return assembleDetail(saved, actor);
    }

    @Transactional
    public CaseDTO.DetailResponse updateStatus(Long id, CaseDTO.StatusUpdateRequest request, User actor) {
        return updateStatus(String.valueOf(id), request, actor);
    }

    @Transactional
    public CaseDTO.DetailResponse assignCase(String identifier, CaseDTO.AssignmentRequest request, User actor) {
        CaseRecord record = resolveCaseRecord(identifier);

        User assignee = userRepository.findById(request.getAssignedToUserId())
                .orElseThrow(() -> new ApiException("Assigned user not found", HttpStatus.BAD_REQUEST));

        record.setAssignedTo(assignee);
        if (record.getStatus() == CaseStatus.PENDING_VERIFICATION || record.getStatus() == CaseStatus.SUBMITTED) {
            record.setStatus(CaseStatus.ASSIGNED);
        }
        record.setUpdatedAt(Instant.now());
        CaseRecord saved = caseRepository.saveAndFlush(record);

        CaseActivity activity = new CaseActivity(
                saved,
                "CASE_ASSIGNED",
                actor,
                actor != null ? actor.getName() : "SYSTEM",
                actor != null && actor.getRole() != null ? actor.getRole().name() : "ADMIN",
                "Case assigned to " + assignee.getName() + " (" + assignee.getRole() + ")"
        );
        activityRepository.save(activity);

        if (auditService != null) {
            auditService.recordEvent("CASE_ASSIGNED", "CASE", record.getCaseNumber(), actor,
                    "Assigned to " + assignee.getUserReference());
        }

        return assembleDetail(saved, actor);
    }

    @Transactional
    public CaseDTO.DetailResponse assignCase(Long id, CaseDTO.AssignmentRequest request, User actor) {
        return assignCase(String.valueOf(id), request, actor);
    }

    @Transactional
    public CaseDTO.DetailResponse addInvestigationNote(String identifier, CaseDTO.NoteRequest request, User author) {
        CaseRecord record = resolveCaseRecord(identifier);

        InvestigationNote note = new InvestigationNote(
                record,
                author,
                request.getContent(),
                request.isConfidential()
        );
        noteRepository.save(note);

        CaseActivity activity = new CaseActivity(
                record,
                "NOTE_ADDED",
                author,
                author != null ? author.getName() : "INVESTIGATOR",
                author != null && author.getRole() != null ? author.getRole().name() : "OFFICER",
                "Investigation note appended" + (request.isConfidential() ? " (Confidential)" : "")
        );
        activityRepository.save(activity);

        return assembleDetail(record, author);
    }

    @Transactional
    public CaseDTO.DetailResponse addInvestigationNote(Long id, CaseDTO.NoteRequest request, User author) {
        return addInvestigationNote(String.valueOf(id), request, author);
    }

    @Transactional
    public CaseDTO.DetailResponse submitStudentResponse(String identifier, CaseDTO.ResponseRequest request, User student) {
        CaseRecord record = resolveCaseRecord(identifier);

        StudentResponse resp = new StudentResponse(
                record,
                student,
                request.getResponse(),
                true
        );
        responseRepository.save(resp);

        CaseActivity activity = new CaseActivity(
                record,
                "STUDENT_RESPONSE_SUBMITTED",
                student,
                student != null ? student.getName() : "STUDENT",
                "STUDENT",
                "Student representation response recorded"
        );
        activityRepository.save(activity);

        return assembleDetail(record, student);
    }

    @Transactional
    public CaseDTO.DetailResponse submitStudentResponse(Long id, CaseDTO.ResponseRequest request, User student) {
        return submitStudentResponse(String.valueOf(id), request, student);
    }

    @Transactional(readOnly = true)
    public CaseDTO.StatsResponse getStats() {
        return getStats(null);
    }

    @Transactional(readOnly = true)
    public CaseDTO.StatsResponse getStats(User caller) {
        if (caller != null && caller.getRole() == RoleType.STUDENT) {
            List<CaseRecord> ownCases = caseRepository.findByStudentOrReporter(caller, caller);
            java.util.Set<CaseStatus> openStatuses = java.util.Set.of(
                    CaseStatus.SUBMITTED,
                    CaseStatus.PENDING_VERIFICATION,
                    CaseStatus.VERIFIED,
                    CaseStatus.ASSIGNED,
                    CaseStatus.UNDER_INVESTIGATION,
                    CaseStatus.AWAITING_RESPONSE,
                    CaseStatus.HEARING_SCHEDULED,
                    CaseStatus.DECISION_PENDING
            );
            long total = ownCases.size();
            long open = ownCases.stream().filter(c -> openStatuses.contains(c.getStatus())).count();
            long underInv = ownCases.stream().filter(c -> c.getStatus() == CaseStatus.UNDER_INVESTIGATION).count();
            long closed = ownCases.stream().filter(c -> c.getStatus() == CaseStatus.RESOLVED || c.getStatus() == CaseStatus.CLOSED).count();
            long pending = ownCases.stream().filter(c -> c.getStatus() == CaseStatus.PENDING_VERIFICATION).count();
            long critical = ownCases.stream().filter(c -> c.getPriority() == Priority.CRITICAL).count();

            CaseDTO.StatsResponse resp = new CaseDTO.StatsResponse(total, open, underInv, closed, pending, critical);
            resp.setTotalStudents(0L);
            resp.setRegisteredStudents(0L);
            resp.setResolvedCases(closed);
            resp.setActiveCases(open);
            return resp;
        }

        long total = caseRepository.count();
        long open = caseRepository.countByStatusIn(List.of(
                CaseStatus.SUBMITTED,
                CaseStatus.PENDING_VERIFICATION,
                CaseStatus.VERIFIED,
                CaseStatus.ASSIGNED,
                CaseStatus.UNDER_INVESTIGATION,
                CaseStatus.AWAITING_RESPONSE,
                CaseStatus.HEARING_SCHEDULED,
                CaseStatus.DECISION_PENDING
        ));
        long underInv = caseRepository.countByStatus(CaseStatus.UNDER_INVESTIGATION);
        long closed = caseRepository.countByStatusIn(List.of(CaseStatus.RESOLVED, CaseStatus.CLOSED));
        long pending = caseRepository.countByStatus(CaseStatus.PENDING_VERIFICATION);
        long critical = caseRepository.countByPriority(Priority.CRITICAL);
        long totalStudents = userRepository.countByRole(RoleType.STUDENT);

        CaseDTO.StatsResponse resp = new CaseDTO.StatsResponse(total, open, underInv, closed, pending, critical);
        resp.setTotalStudents(totalStudents);
        resp.setRegisteredStudents(totalStudents);
        resp.setResolvedCases(closed);
        resp.setActiveCases(open);
        return resp;
    }

    private CaseDTO.DetailResponse assembleDetail(CaseRecord record, User caller) {
        CaseDTO.DetailResponse dto = CaseDTO.DetailResponse.fromEntity(record);

        // Fetch activities
        List<CaseActivity> activities = activityRepository.findByCaseRecordOrderByTimestampDesc(record);
        dto.setActivities(activities.stream().map(a -> new CaseDTO.ActivityItem(
                a.getId(),
                a.getAction(),
                a.getActorName(),
                a.getActorRole(),
                a.getDescription(),
                a.getTimestamp()
        )).collect(Collectors.toList()));

        // Fetch investigation notes (filtering confidential notes if student)
        boolean isStudent = (caller != null && caller.getRole() == RoleType.STUDENT);
        List<InvestigationNote> notes;
        if (isStudent) {
            notes = noteRepository.findByCaseRecordAndIsConfidentialFalseOrderByCreatedAtAsc(record);
        } else {
            notes = noteRepository.findByCaseRecordOrderByCreatedAtAsc(record);
        }
        dto.setInvestigationNotes(notes.stream().map(n -> new CaseDTO.NoteItem(
                n.getId(),
                n.getAuthor() != null ? n.getAuthor().getName() : "INVESTIGATOR",
                n.getAuthor() != null && n.getAuthor().getRole() != null ? n.getAuthor().getRole().name() : "OFFICER",
                n.getNote(),
                n.isConfidential(),
                n.getCreatedAt()
        )).collect(Collectors.toList()));

        // Fetch responses
        List<StudentResponse> responses = responseRepository.findByCaseRecordOrderBySubmittedAtAsc(record);
        dto.setResponses(responses.stream().map(r -> new CaseDTO.StudentResponseItem(
                r.getId(),
                r.getStudent() != null ? r.getStudent().getName() : "STUDENT",
                r.getResponseText(),
                r.getSubmittedAt()
        )).collect(Collectors.toList()));

        return dto;
    }

    public String generateUniqueCaseNumber(String prefix) {
        int currentYear = Year.now().getValue();
        for (int i = 0; i < 10; i++) {
            int randomVal = ThreadLocalRandom.current().nextInt(1000, 10000);
            String candidate = prefix + "-" + currentYear + "-" + randomVal;
            if (!caseRepository.existsByCaseNumber(candidate)) {
                return candidate;
            }
        }
        return prefix + "-" + currentYear + "-" + (System.currentTimeMillis() % 100000L);
    }
}
