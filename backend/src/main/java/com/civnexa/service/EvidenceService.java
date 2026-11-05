package com.civnexa.service;

import com.civnexa.dto.EvidenceDTO;
import com.civnexa.entity.*;
import com.civnexa.entity.enums.ReviewStatus;
import com.civnexa.exception.ApiException;
import com.civnexa.repository.CaseActivityRepository;
import com.civnexa.repository.CaseRecordRepository;
import com.civnexa.repository.EvidenceCustodyLogRepository;
import com.civnexa.repository.EvidenceItemRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.civnexa.storage.EvidenceStorageService;
import org.springframework.core.io.Resource;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.Year;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Service
public class EvidenceService {

    private static final Logger log = LoggerFactory.getLogger(EvidenceService.class);

    private final EvidenceItemRepository evidenceRepository;
    private final EvidenceCustodyLogRepository custodyLogRepository;
    private final CaseRecordRepository caseRepository;
    private final CaseActivityRepository activityRepository;
    private final AuditService auditService;
    private final EvidenceStorageService evidenceStorageService;

    public EvidenceService(EvidenceItemRepository evidenceRepository,
                           EvidenceCustodyLogRepository custodyLogRepository,
                           CaseRecordRepository caseRepository,
                           CaseActivityRepository activityRepository,
                           AuditService auditService,
                           EvidenceStorageService evidenceStorageService) {
        this.evidenceRepository = evidenceRepository;
        this.custodyLogRepository = custodyLogRepository;
        this.caseRepository = caseRepository;
        this.activityRepository = activityRepository;
        this.auditService = auditService;
        this.evidenceStorageService = evidenceStorageService;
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
            // Not numeric ID, search by caseNumber
        }
        return caseRepository.findByCaseNumber(identifier.trim())
                .orElseThrow(() -> new ApiException("Case not found with identifier: " + identifier, HttpStatus.NOT_FOUND));
    }

    @Transactional
    public EvidenceDTO.Response uploadEvidence(String caseIdentifier, MultipartFile file, User uploader) {
        if (file == null || file.isEmpty()) {
            throw new ApiException("Evidence file cannot be empty", HttpStatus.BAD_REQUEST);
        }

        CaseRecord caseRecord = resolveCaseRecord(caseIdentifier);

        // Strict role-based access control for students: students may only upload to their own cases
        if (uploader != null && uploader.getRole() == com.civnexa.entity.enums.RoleType.STUDENT) {
            boolean isStudent = caseRecord.getStudent() != null && caseRecord.getStudent().getId().equals(uploader.getId());
            boolean isReporter = caseRecord.getReporter() != null && caseRecord.getReporter().getId().equals(uploader.getId());
            if (!isStudent && !isReporter) {
                throw new ApiException("Students may only upload evidence to cases where they are the subject student or reporter", HttpStatus.FORBIDDEN);
            }
        }

        String checksum;
        byte[] fileBytes;
        try {
            fileBytes = file.getBytes();
            checksum = calculateSha256(fileBytes);
        } catch (Exception e) {
            throw new ApiException("Failed to process evidence file checksum: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        }

        String evidenceRef = generateUniqueEvidenceReference();
        String originalFilename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "evidence_file";
        String contentType = file.getContentType() != null ? file.getContentType() : "application/octet-stream";
        String safeExt = extractSafeExtension(originalFilename);
        String storageRef = "vault/" + caseRecord.getCaseNumber() + "/" + checksum.substring(0, 16) + "_" + UUID.randomUUID().toString().substring(0, 8) + safeExt;

        boolean storedInStorage = false;
        try {
            evidenceStorageService.store(storageRef, new ByteArrayInputStream(fileBytes), fileBytes.length, contentType);
            storedInStorage = true;

            EvidenceItem item = new EvidenceItem();
            item.setEvidenceReference(evidenceRef);
            item.setCaseRecord(caseRecord);
            item.setUploader(uploader);
            item.setFileName(originalFilename);
            item.setFileType(contentType);
            item.setFileSizeBytes((long) fileBytes.length);
            item.setSha256Checksum(checksum);
            item.setStorageReference(storageRef);
            item.setReviewStatus(ReviewStatus.PENDING);
            item.setUploadedAt(Instant.now());

            EvidenceItem saved = evidenceRepository.saveAndFlush(item);

            // Chain of custody log entry
            EvidenceCustodyLog custodyLog = new EvidenceCustodyLog(
                    saved,
                    uploader,
                    "INITIAL_UPLOAD",
                    "Uploaded with cryptographic SHA-256 verification: " + checksum
            );
            custodyLogRepository.save(custodyLog);

            // Append Case activity
            CaseActivity activity = new CaseActivity(
                    caseRecord,
                    "EVIDENCE_SUBMITTED",
                    uploader,
                    uploader != null ? uploader.getName() : "ANONYMOUS",
                    uploader != null && uploader.getRole() != null ? uploader.getRole().name() : "UPLOADER",
                    "Evidence vaulted under reference " + evidenceRef + " (" + originalFilename + ")"
            );
            activityRepository.save(activity);

            if (auditService != null) {
                auditService.recordEvent("EVIDENCE_UPLOADED", "EVIDENCE", evidenceRef, uploader,
                        "Cryptographic evidence item secured for case " + caseRecord.getCaseNumber());
            }

            log.info("Secured evidence {} for case {}", evidenceRef, caseRecord.getCaseNumber());
            return EvidenceDTO.Response.fromEntity(saved);
        } catch (Exception e) {
            if (storedInStorage) {
                evidenceStorageService.delete(storageRef);
            }
            if (e instanceof ApiException) throw (ApiException) e;
            throw new ApiException("Failed to vault evidence: " + e.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    public EvidenceItem resolveEvidence(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            throw new ApiException("Evidence identifier is required", HttpStatus.BAD_REQUEST);
        }
        try {
            Long numericId = Long.parseLong(identifier.trim());
            java.util.Optional<EvidenceItem> byId = evidenceRepository.findById(numericId);
            if (byId.isPresent()) return byId.get();
        } catch (NumberFormatException ignored) {}
        return evidenceRepository.findByEvidenceReference(identifier.trim())
                .orElseThrow(() -> new ApiException("Evidence item not found with identifier: " + identifier, HttpStatus.NOT_FOUND));
    }

    @Transactional
    public EvidenceDTO.DownloadResponse downloadEvidence(String identifier, User caller) {
        EvidenceItem item = resolveEvidence(identifier);

        CaseRecord caseRecord = item.getCaseRecord();
        if (caseRecord == null) {
            throw new ApiException("Evidence item is not associated with any case record", HttpStatus.NOT_FOUND);
        }

        // Strict role-based and case-level access control
        if (caller != null && caller.getRole() == com.civnexa.entity.enums.RoleType.STUDENT) {
            boolean isStudent = caseRecord.getStudent() != null && caseRecord.getStudent().getId().equals(caller.getId());
            boolean isReporter = caseRecord.getReporter() != null && caseRecord.getReporter().getId().equals(caller.getId());
            if (!isStudent && !isReporter) {
                throw new ApiException("Students may only download evidence from cases where they are the subject student or reporter", HttpStatus.FORBIDDEN);
            }
            if (caseRecord.isConfidential()) {
                throw new ApiException("Confidential evidence cannot be downloaded by students", HttpStatus.FORBIDDEN);
            }
        }

        if (!evidenceStorageService.exists(item.getStorageReference())) {
            throw new ApiException("Evidence binary file is not available in vault storage", HttpStatus.NOT_FOUND);
        }

        Resource resource = evidenceStorageService.retrieve(item.getStorageReference());

        // Verify SHA-256 integrity on download
        try (InputStream is = resource.getInputStream()) {
            byte[] bytes = is.readAllBytes();
            String downloadChecksum = calculateSha256(bytes);
            if (!downloadChecksum.equalsIgnoreCase(item.getSha256Checksum())) {
                log.error("Tampering detected on evidence {}: expected={}, actual={}", item.getEvidenceReference(), item.getSha256Checksum(), downloadChecksum);
                throw new ApiException("Cryptographic integrity violation: evidence checksum mismatch", HttpStatus.INTERNAL_SERVER_ERROR);
            }
        } catch (ApiException ae) {
            throw ae;
        } catch (Exception ex) {
            throw new ApiException("Failed to verify evidence binary integrity: " + ex.getMessage(), HttpStatus.INTERNAL_SERVER_ERROR);
        }

        // Record Chain of Custody log entry for download
        EvidenceCustodyLog custodyLog = new EvidenceCustodyLog(
                item,
                caller,
                "DOWNLOAD",
                "Evidence retrieved with verified SHA-256 integrity: " + item.getSha256Checksum()
        );
        custodyLogRepository.save(custodyLog);

        if (auditService != null) {
            auditService.recordEvent("EVIDENCE_DOWNLOADED", "EVIDENCE", item.getEvidenceReference(), caller,
                    "Cryptographic evidence retrieved for case " + caseRecord.getCaseNumber());
        }

        log.info("Evidence {} downloaded by user {}", item.getEvidenceReference(), caller != null ? caller.getEmail() : "ANONYMOUS");
        return new EvidenceDTO.DownloadResponse(
                resource,
                item.getFileName(),
                item.getFileType(),
                item.getFileSizeBytes(),
                item.getSha256Checksum(),
                item.getEvidenceReference()
        );
    }

    @Transactional
    public EvidenceDTO.DownloadResponse downloadEvidence(Long evidenceId, User caller) {
        return downloadEvidence(String.valueOf(evidenceId), caller);
    }

    private String extractSafeExtension(String filename) {
        if (filename == null || !filename.contains(".")) return ".dat";
        int lastDot = filename.lastIndexOf('.');
        String ext = filename.substring(lastDot).toLowerCase().replaceAll("[^a-z0-9]", "");
        return ext.isEmpty() ? ".dat" : "." + ext;
    }

    @Transactional
    public EvidenceDTO.Response uploadEvidence(Long caseId, MultipartFile file, User uploader) {
        return uploadEvidence(String.valueOf(caseId), file, uploader);
    }

    @Transactional(readOnly = true)
    public List<EvidenceDTO.Response> getEvidenceByCase(String caseIdentifier, User caller) {
        if (caseIdentifier != null && !caseIdentifier.isBlank()) {
            CaseRecord caseRecord = resolveCaseRecord(caseIdentifier);

            if (caller != null && caller.getRole() == com.civnexa.entity.enums.RoleType.STUDENT) {
                boolean isStudent = caseRecord.getStudent() != null && caseRecord.getStudent().getId().equals(caller.getId());
                boolean isReporter = caseRecord.getReporter() != null && caseRecord.getReporter().getId().equals(caller.getId());
                if (!isStudent && !isReporter) {
                    throw new ApiException("Unauthorized access to evidence for case: " + caseRecord.getCaseNumber(), HttpStatus.FORBIDDEN);
                }
            }

            return evidenceRepository.findByCaseRecordId(caseRecord.getId())
                    .stream()
                    .filter(item -> {
                        if (caller != null && caller.getRole() == com.civnexa.entity.enums.RoleType.STUDENT) {
                            return !caseRecord.isConfidential();
                        }
                        return true;
                    })
                    .map(EvidenceDTO.Response::fromEntity)
                    .collect(Collectors.toList());
        }

        List<EvidenceItem> allItems = evidenceRepository.findAll();
        if (caller != null && caller.getRole() == com.civnexa.entity.enums.RoleType.STUDENT) {
            return allItems.stream()
                    .filter(item -> {
                        CaseRecord c = item.getCaseRecord();
                        if (c == null || c.isConfidential()) return false;
                        boolean isStudent = c.getStudent() != null && c.getStudent().getId().equals(caller.getId());
                        boolean isReporter = c.getReporter() != null && c.getReporter().getId().equals(caller.getId());
                        return isStudent || isReporter;
                    })
                    .map(EvidenceDTO.Response::fromEntity)
                    .collect(Collectors.toList());
        }

        return allItems.stream()
                .map(EvidenceDTO.Response::fromEntity)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<EvidenceDTO.Response> getEvidenceByCase(Long caseId, User caller) {
        return getEvidenceByCase(caseId != null ? String.valueOf(caseId) : null, caller);
    }

    @Transactional(readOnly = true)
    public List<EvidenceDTO.Response> getEvidenceByCase(Long caseId) {
        return getEvidenceByCase(caseId, null);
    }

    @Transactional
    public EvidenceDTO.Response reviewEvidence(String identifier, EvidenceDTO.ReviewRequest request, User reviewer) {
        EvidenceItem item = resolveEvidence(identifier);

        item.setReviewStatus(request.getReviewStatus());
        EvidenceItem saved = evidenceRepository.saveAndFlush(item);

        // Chain of custody log
        EvidenceCustodyLog logEntry = new EvidenceCustodyLog(
                saved,
                reviewer,
                "REVIEW_COMPLETED",
                "Review status set to " + request.getReviewStatus() +
                        (request.getVerificationNotes() != null ? ". Notes: " + request.getVerificationNotes() : "")
        );
        custodyLogRepository.save(logEntry);

        if (auditService != null) {
            auditService.recordEvent("EVIDENCE_REVIEWED", "EVIDENCE", item.getEvidenceReference(), reviewer,
                    "Status updated to " + request.getReviewStatus());
        }

        return EvidenceDTO.Response.fromEntity(saved);
    }

    @Transactional
    public EvidenceDTO.Response reviewEvidence(Long evidenceId, EvidenceDTO.ReviewRequest request, User reviewer) {
        return reviewEvidence(String.valueOf(evidenceId), request, reviewer);
    }

    @Transactional(readOnly = true)
    public List<EvidenceDTO.CustodyLogItem> getCustodyLogs(String identifier, User caller) {
        EvidenceItem item = resolveEvidence(identifier);

        if (caller != null && caller.getRole() == com.civnexa.entity.enums.RoleType.STUDENT) {
            CaseRecord c = item.getCaseRecord();
            boolean isStudent = c != null && c.getStudent() != null && c.getStudent().getId().equals(caller.getId());
            boolean isReporter = c != null && c.getReporter() != null && c.getReporter().getId().equals(caller.getId());
            if (!isStudent && !isReporter) {
                throw new ApiException("Unauthorized access to chain of custody records", HttpStatus.FORBIDDEN);
            }
        }

        return custodyLogRepository.findByEvidenceItemIdOrderByTimestampAsc(item.getId())
                .stream()
                .map(EvidenceDTO.CustodyLogItem::fromEntity)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<EvidenceDTO.CustodyLogItem> getCustodyLogs(Long evidenceId, User caller) {
        return getCustodyLogs(String.valueOf(evidenceId), caller);
    }

    @Transactional(readOnly = true)
    public List<EvidenceDTO.CustodyLogItem> getCustodyLogs(Long evidenceId) {
        return getCustodyLogs(String.valueOf(evidenceId), null);
    }

    private String generateUniqueEvidenceReference() {
        int currentYear = Year.now().getValue();
        for (int i = 0; i < 10; i++) {
            int randomVal = ThreadLocalRandom.current().nextInt(1000, 10000);
            String candidate = "EV-" + currentYear + "-" + randomVal;
            if (!evidenceRepository.existsByEvidenceReference(candidate)) {
                return candidate;
            }
        }
        return "EV-" + currentYear + "-" + (System.currentTimeMillis() % 100000L);
    }

    private String calculateSha256(byte[] data) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(data);
        StringBuilder hex = new StringBuilder();
        for (byte b : hash) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }
}
