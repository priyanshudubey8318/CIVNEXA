package com.civnexa.service;

import com.civnexa.dto.AppealDTO;
import com.civnexa.entity.AppealRecord;
import com.civnexa.entity.CaseActivity;
import com.civnexa.entity.CaseRecord;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.AppealStatus;
import com.civnexa.exception.ApiException;
import com.civnexa.repository.AppealRecordRepository;
import com.civnexa.repository.CaseActivityRepository;
import com.civnexa.repository.CaseRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Service
public class AppealService {

    private static final Logger log = LoggerFactory.getLogger(AppealService.class);

    private final AppealRecordRepository appealRepository;
    private final CaseRecordRepository caseRepository;
    private final CaseActivityRepository activityRepository;
    private final AuditService auditService;

    public AppealService(AppealRecordRepository appealRepository,
                         CaseRecordRepository caseRepository,
                         CaseActivityRepository activityRepository,
                         AuditService auditService) {
        this.appealRepository = appealRepository;
        this.caseRepository = caseRepository;
        this.activityRepository = activityRepository;
        this.auditService = auditService;
    }

    @Transactional
    public AppealDTO.Response submitAppeal(AppealDTO.SubmitRequest request, User appellant) {
        if (request == null) {
            throw new ApiException("Appeal submission cannot be null", HttpStatus.BAD_REQUEST);
        }

        CaseRecord caseRecord = null;
        if (request.getCaseId() != null) {
            caseRecord = caseRepository.findById(request.getCaseId()).orElse(null);
        }
        if (caseRecord == null && request.getCaseNumber() != null && !request.getCaseNumber().isBlank()) {
            caseRecord = caseRepository.findByCaseNumber(request.getCaseNumber().trim()).orElse(null);
        }
        if (caseRecord == null) {
            throw new ApiException("Case record could not be found with provided identifier", HttpStatus.NOT_FOUND);
        }

        String appealNumber = generateUniqueAppealNumber();

        AppealRecord appeal = new AppealRecord();
        appeal.setAppealNumber(appealNumber);
        appeal.setCaseRecord(caseRecord);
        appeal.setAppellant(appellant);
        appeal.setStatus(AppealStatus.SUBMITTED);
        appeal.setGrounds(request.getGrounds());
        appeal.setExplanation(request.getExplanation());
        appeal.setReliefSought(request.getReliefSought());
        appeal.setOriginalDecisionSummary(caseRecord.getRemarks() != null ? caseRecord.getRemarks() : "Institutional review decision");
        appeal.setAppealDeadline(Instant.now().plus(30, ChronoUnit.DAYS));
        appeal.setSubmittedAt(Instant.now());

        AppealRecord saved = appealRepository.saveAndFlush(appeal);

        // Append Case activity
        CaseActivity activity = new CaseActivity(
                caseRecord,
                "APPEAL_SUBMITTED",
                appellant,
                appellant != null ? appellant.getName() : "APPELLANT",
                appellant != null && appellant.getRole() != null ? appellant.getRole().name() : "APPELLANT",
                "Formal appeal lodged under reference " + appealNumber + ". Grounds: " + request.getGrounds()
        );
        activityRepository.save(activity);

        if (auditService != null) {
            auditService.recordEvent("APPEAL_SUBMITTED", "APPEAL", appealNumber, appellant,
                    "Appeal submitted against case " + caseRecord.getCaseNumber());
        }

        log.info("Appeal {} submitted for case {}", appealNumber, caseRecord.getCaseNumber());
        return AppealDTO.Response.fromEntity(saved);
    }

    private boolean isStudentAppealOwner(AppealRecord appeal, User caller) {
        if (appeal == null || caller == null) return false;
        if (appeal.getAppellant() != null && appeal.getAppellant().getId().equals(caller.getId())) return true;
        CaseRecord c = appeal.getCaseRecord();
        if (c == null) return false;
        boolean isStudent = c.getStudent() != null && c.getStudent().getId().equals(caller.getId());
        boolean isReporter = c.getReporter() != null && c.getReporter().getId().equals(caller.getId());
        return isStudent || isReporter;
    }

    @Transactional(readOnly = true)
    public List<AppealDTO.Response> getAppeals(String caseIdentifier) {
        return getAppeals(caseIdentifier, null);
    }

    @Transactional(readOnly = true)
    public List<AppealDTO.Response> getAppeals(String caseIdentifier, User caller) {
        boolean isStudentCaller = caller != null && caller.getRole() == com.civnexa.entity.enums.RoleType.STUDENT;
        if (caseIdentifier != null && !caseIdentifier.isBlank()) {
            CaseRecord record = null;
            try {
                Long numericId = Long.parseLong(caseIdentifier.trim());
                record = caseRepository.findById(numericId).orElse(null);
            } catch (NumberFormatException ignored) {}
            if (record == null) {
                record = caseRepository.findByCaseNumber(caseIdentifier.trim()).orElse(null);
            }
            if (record != null) {
                if (isStudentCaller
                        && (record.getStudent() == null || !record.getStudent().getId().equals(caller.getId()))
                        && (record.getReporter() == null || !record.getReporter().getId().equals(caller.getId()))) {
                    throw new ApiException("Access denied: you may only view appeals for your own cases", HttpStatus.FORBIDDEN);
                }
                return appealRepository.findByCaseRecord(record)
                        .stream()
                        .filter(a -> !isStudentCaller || isStudentAppealOwner(a, caller))
                        .map(AppealDTO.Response::fromEntity)
                        .collect(Collectors.toList());
            }
        }
        return appealRepository.findAll()
                .stream()
                .filter(a -> !isStudentCaller || isStudentAppealOwner(a, caller))
                .map(AppealDTO.Response::fromEntity)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AppealDTO.Response> getAppeals(Long caseId) {
        return getAppeals(caseId != null ? String.valueOf(caseId) : null);
    }

    public AppealRecord resolveAppeal(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            throw new ApiException("Appeal identifier is required", HttpStatus.BAD_REQUEST);
        }
        try {
            Long numericId = Long.parseLong(identifier.trim());
            java.util.Optional<AppealRecord> byId = appealRepository.findById(numericId);
            if (byId.isPresent()) return byId.get();
        } catch (NumberFormatException ignored) {}
        return appealRepository.findByAppealNumber(identifier.trim())
                .orElseThrow(() -> new ApiException("Appeal not found with identifier: " + identifier, HttpStatus.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public AppealDTO.Response getAppealById(String identifier) {
        return getAppealById(identifier, null);
    }

    @Transactional(readOnly = true)
    public AppealDTO.Response getAppealById(String identifier, User caller) {
        AppealRecord record = resolveAppeal(identifier);
        if (caller != null && caller.getRole() == com.civnexa.entity.enums.RoleType.STUDENT
                && !isStudentAppealOwner(record, caller)) {
            throw new ApiException("Access denied: you may only view your own appeals", HttpStatus.FORBIDDEN);
        }
        return AppealDTO.Response.fromEntity(record);
    }

    @Transactional(readOnly = true)
    public AppealDTO.Response getAppealById(Long id) {
        return getAppealById(String.valueOf(id));
    }

    @Transactional
    public AppealDTO.Response reviewAppeal(String identifier, AppealDTO.ReviewRequest request, User reviewer) {
        AppealRecord record = resolveAppeal(identifier);

        record.setStatus(request.getStatus());
        record.setAssignedReviewer(reviewer);
        record.setDecidedBy(reviewer);
        record.setFinalOutcome(request.getFinalOutcome());
        record.setRecommendation(request.getRecommendation());
        record.setDecidedAt(Instant.now());

        AppealRecord saved = appealRepository.saveAndFlush(record);

        // Append Case activity
        CaseActivity activity = new CaseActivity(
                record.getCaseRecord(),
                "APPEAL_DETERMINED",
                reviewer,
                reviewer != null ? reviewer.getName() : "REVIEWER",
                reviewer != null && reviewer.getRole() != null ? reviewer.getRole().name() : "APPELLATE_AUTHORITY",
                "Appeal " + record.getAppealNumber() + " determination: " + request.getStatus() +
                        ". Outcome: " + request.getFinalOutcome()
        );
        activityRepository.save(activity);

        if (auditService != null) {
            auditService.recordEvent("APPEAL_REVIEWED", "APPEAL", record.getAppealNumber(), reviewer,
                    "Determination: " + request.getStatus());
        }

        return AppealDTO.Response.fromEntity(saved);
    }

    @Transactional
    public AppealDTO.Response reviewAppeal(Long id, AppealDTO.ReviewRequest request, User reviewer) {
        return reviewAppeal(String.valueOf(id), request, reviewer);
    }

    private String generateUniqueAppealNumber() {
        int currentYear = Year.now().getValue();
        for (int i = 0; i < 10; i++) {
            int randomVal = ThreadLocalRandom.current().nextInt(1000, 10000);
            String candidate = "AP-" + currentYear + "-" + randomVal;
            if (!appealRepository.existsByAppealNumber(candidate)) {
                return candidate;
            }
        }
        return "AP-" + currentYear + "-" + (System.currentTimeMillis() % 100000L);
    }
}
