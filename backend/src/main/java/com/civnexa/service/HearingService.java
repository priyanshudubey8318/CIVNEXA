package com.civnexa.service;

import com.civnexa.dto.HearingDTO;
import com.civnexa.entity.*;
import com.civnexa.entity.enums.AttendanceStatus;
import com.civnexa.entity.enums.CaseStatus;
import com.civnexa.entity.enums.HearingStatus;
import com.civnexa.exception.ApiException;
import com.civnexa.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalTime;
import java.time.Year;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Service
public class HearingService {

    private static final Logger log = LoggerFactory.getLogger(HearingService.class);

    private final HearingRepository hearingRepository;
    private final HearingCommitteeMemberRepository memberRepository;
    private final CaseRecordRepository caseRepository;
    private final CaseActivityRepository activityRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    public HearingService(HearingRepository hearingRepository,
                          HearingCommitteeMemberRepository memberRepository,
                          CaseRecordRepository caseRepository,
                          CaseActivityRepository activityRepository,
                          UserRepository userRepository,
                          AuditService auditService) {
        this.hearingRepository = hearingRepository;
        this.memberRepository = memberRepository;
        this.caseRepository = caseRepository;
        this.activityRepository = activityRepository;
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    @Transactional
    public HearingDTO.Response scheduleHearing(HearingDTO.ScheduleRequest request, User scheduler) {
        if (request == null) {
            throw new ApiException("Schedule request cannot be null", HttpStatus.BAD_REQUEST);
        }

        CaseRecord caseRecord = null;
        if (request.getCaseId() != null) {
            caseRecord = caseRepository.findById(request.getCaseId()).orElse(null);
        }
        if (caseRecord == null && request.getCaseNumber() != null) {
            caseRecord = caseRepository.findByCaseNumber(request.getCaseNumber()).orElse(null);
        }
        if (caseRecord == null) {
            throw new ApiException("Case not found with ID / Reference: " + (request.getCaseId() != null ? request.getCaseId() : request.getCaseNumber()), HttpStatus.NOT_FOUND);
        }

        User presiding = null;
        if (request.getPresidingAuthorityId() != null) {
            presiding = userRepository.findById(request.getPresidingAuthorityId()).orElse(null);
        }
        if (presiding == null && request.getPresidingAuthorityEmail() != null && !request.getPresidingAuthorityEmail().isBlank()) {
            presiding = userRepository.findByEmailIgnoreCase(request.getPresidingAuthorityEmail().trim()).orElse(null);
        }
        if (presiding == null && request.getPresidingAuthorityName() != null && !request.getPresidingAuthorityName().isBlank()) {
            presiding = userRepository.findAll().stream()
                    .filter(u -> u.getName() != null && u.getName().equalsIgnoreCase(request.getPresidingAuthorityName().trim()))
                    .findFirst().orElse(null);
        }
        if (presiding == null) {
            presiding = scheduler;
        }
        if (presiding == null) {
            presiding = userRepository.findAll().stream().findFirst()
                    .orElseThrow(() -> new ApiException("Presiding authority user not found", HttpStatus.BAD_REQUEST));
        }

        java.time.LocalDate hearingDate = request.getHearingDate() != null ? request.getHearingDate() : java.time.LocalDate.now().plusDays(3);
        LocalTime startTime = request.getStartTime() != null ? request.getStartTime() : LocalTime.of(10, 0);
        LocalTime endTime = request.getEndTime() != null ? request.getEndTime() : startTime.plusHours(1);
        String venue = (request.getVenue() != null && !request.getVenue().isBlank())
                ? request.getVenue().trim()
                : "Proctorial Board Committee Room 101";

        String hearingNumber = generateUniqueHearingNumber();

        Hearing hearing = new Hearing();
        hearing.setHearingNumber(hearingNumber);
        hearing.setCaseRecord(caseRecord);
        hearing.setScheduledBy(scheduler);
        hearing.setPresidingAuthority(presiding);
        hearing.setHearingDate(hearingDate);
        hearing.setStartTime(startTime);
        hearing.setEndTime(endTime);
        hearing.setVenue(venue);
        hearing.setMode(request.getHearingMode());
        hearing.setStatus(HearingStatus.SCHEDULED);
        hearing.setRemarks(request.getRemarks());
        hearing.setCreatedAt(Instant.now());

        Hearing saved = hearingRepository.saveAndFlush(hearing);

        // Assign committee members if provided
        if (request.getCommitteeMemberIds() != null) {
            for (Long memberId : request.getCommitteeMemberIds()) {
                userRepository.findById(memberId).ifPresent(user -> {
                    HearingCommitteeMember member = new HearingCommitteeMember(
                            saved,
                            user,
                            AttendanceStatus.PENDING
                    );
                    memberRepository.save(member);
                });
            }
        }

        // Update case status to HEARING_SCHEDULED
        caseRecord.setStatus(CaseStatus.HEARING_SCHEDULED);
        caseRecord.setUpdatedAt(Instant.now());
        caseRepository.saveAndFlush(caseRecord);

        // Log case activity
        CaseActivity activity = new CaseActivity(
                caseRecord,
                "HEARING_SCHEDULED",
                scheduler,
                scheduler != null ? scheduler.getName() : "COORDINATOR",
                scheduler != null && scheduler.getRole() != null ? scheduler.getRole().name() : "ADMIN",
                "Hearing scheduled under " + hearingNumber + " on " + request.getHearingDate() + " at " + request.getVenue()
        );
        activityRepository.save(activity);

        if (auditService != null) {
            auditService.recordEvent("HEARING_SCHEDULED", "HEARING", hearingNumber, scheduler,
                    "Hearing convocation scheduled for case " + caseRecord.getCaseNumber());
        }

        log.info("Hearing {} scheduled for case {}", hearingNumber, caseRecord.getCaseNumber());
        return HearingDTO.Response.fromEntity(saved);
    }

    private boolean isStudentOwner(CaseRecord record, User caller) {
        if (record == null || caller == null) return false;
        boolean isStudent = record.getStudent() != null && record.getStudent().getId().equals(caller.getId());
        boolean isReporter = record.getReporter() != null && record.getReporter().getId().equals(caller.getId());
        return isStudent || isReporter;
    }

    @Transactional(readOnly = true)
    public List<HearingDTO.Response> getHearings(String caseIdentifier) {
        return getHearings(caseIdentifier, null);
    }

    @Transactional(readOnly = true)
    public List<HearingDTO.Response> getHearings(String caseIdentifier, User caller) {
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
                if (isStudentCaller && !isStudentOwner(record, caller)) {
                    throw new ApiException("Access denied: you may only view hearings for your own cases", HttpStatus.FORBIDDEN);
                }
                return hearingRepository.findByCaseRecord(record)
                        .stream().map(HearingDTO.Response::fromEntity).collect(Collectors.toList());
            }
        }
        return hearingRepository.findAll()
                .stream()
                .filter(h -> !isStudentCaller || isStudentOwner(h.getCaseRecord(), caller))
                .map(HearingDTO.Response::fromEntity)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<HearingDTO.Response> getHearings(Long caseId) {
        return getHearings(caseId != null ? String.valueOf(caseId) : null);
    }

    public Hearing resolveHearing(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            throw new ApiException("Hearing identifier is required", HttpStatus.BAD_REQUEST);
        }
        try {
            Long numericId = Long.parseLong(identifier.trim());
            java.util.Optional<Hearing> byId = hearingRepository.findById(numericId);
            if (byId.isPresent()) return byId.get();
        } catch (NumberFormatException ignored) {}
        return hearingRepository.findByHearingNumber(identifier.trim())
                .orElseThrow(() -> new ApiException("Hearing not found with identifier: " + identifier, HttpStatus.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public HearingDTO.Response getHearingById(String identifier) {
        return getHearingById(identifier, null);
    }

    @Transactional(readOnly = true)
    public HearingDTO.Response getHearingById(String identifier, User caller) {
        Hearing hearing = resolveHearing(identifier);
        if (caller != null && caller.getRole() == com.civnexa.entity.enums.RoleType.STUDENT
                && !isStudentOwner(hearing.getCaseRecord(), caller)) {
            throw new ApiException("Access denied: you may only view your own hearings", HttpStatus.FORBIDDEN);
        }
        return HearingDTO.Response.fromEntity(hearing);
    }

    @Transactional(readOnly = true)
    public HearingDTO.Response getHearingById(Long id) {
        return getHearingById(String.valueOf(id));
    }

    @Transactional
    public HearingDTO.Response updateHearing(String identifier, HearingDTO.UpdateRequest request, User actor) {
        Hearing hearing = resolveHearing(identifier);

        if (request.getStatus() != null) hearing.setStatus(request.getStatus());
        if (request.getVenue() != null && !request.getVenue().isBlank()) hearing.setVenue(request.getVenue());
        if (request.getRemarks() != null) hearing.setRemarks(request.getRemarks());
        if (request.getMinutesDraft() != null) hearing.setMinutesDraft(request.getMinutesDraft());
        if (request.getOutcome() != null) hearing.setOutcome(request.getOutcome());

        Hearing saved = hearingRepository.saveAndFlush(hearing);

        CaseActivity activity = new CaseActivity(
                saved.getCaseRecord(),
                "HEARING_UPDATED",
                actor,
                actor != null ? actor.getName() : "ADMIN",
                actor != null && actor.getRole() != null ? actor.getRole().name() : "ADMIN",
                "Hearing " + saved.getHearingNumber() + " updated" +
                        (request.getStatus() != null ? "; status=" + request.getStatus() : "")
        );
        activityRepository.save(activity);

        if (auditService != null) {
            auditService.recordEvent("HEARING_UPDATED", "HEARING", hearing.getHearingNumber(), actor,
                    "Hearing status/details updated to " + hearing.getStatus());
        }

        return HearingDTO.Response.fromEntity(saved);
    }

    @Transactional
    public HearingDTO.Response updateHearing(Long id, HearingDTO.UpdateRequest request, User actor) {
        return updateHearing(String.valueOf(id), request, actor);
    }

    private String generateUniqueHearingNumber() {
        int currentYear = Year.now().getValue();
        for (int i = 0; i < 10; i++) {
            int randomVal = ThreadLocalRandom.current().nextInt(1000, 10000);
            String candidate = "HR-" + currentYear + "-" + randomVal;
            if (!hearingRepository.existsByHearingNumber(candidate)) {
                return candidate;
            }
        }
        return "HR-" + currentYear + "-" + (System.currentTimeMillis() % 100000L);
    }
}
