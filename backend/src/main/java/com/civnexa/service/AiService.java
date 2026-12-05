package com.civnexa.service;

import com.civnexa.dto.AiDTO;
import com.civnexa.dto.CaseDTO;
import com.civnexa.entity.AiKnowledgeDocument;
import com.civnexa.entity.User;
import com.civnexa.exception.ApiException;
import com.civnexa.repository.AiKnowledgeDocumentRepository;
import com.civnexa.repository.CaseRecordRepository;
import com.civnexa.service.ai.AiProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class AiService {

    private static final Logger log = LoggerFactory.getLogger(AiService.class);

    private final AiProvider aiProvider;
    private final AiKnowledgeDocumentRepository knowledgeDocumentRepository;
    private final CaseService caseService;
    private final CaseRecordRepository caseRecordRepository;
    private final AuditService auditService;

    public AiService(AiProvider aiProvider,
                     AiKnowledgeDocumentRepository knowledgeDocumentRepository,
                     CaseService caseService,
                     CaseRecordRepository caseRecordRepository,
                     AuditService auditService) {
        this.aiProvider = aiProvider;
        this.knowledgeDocumentRepository = knowledgeDocumentRepository;
        this.caseService = caseService;
        this.caseRecordRepository = caseRecordRepository;
        this.auditService = auditService;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedDefaultKnowledgeDocuments() {
        if (knowledgeDocumentRepository.count() == 0) {
            log.info("Seeding initial institutional knowledge documents for AI Assistant RAG...");

            addSeedDoc(
                    "DOC-POLICY-001",
                    "CIVNEXA Student Code of Conduct & Academic Integrity Handbook (2026 Edition)",
                    "STUDENT_HANDBOOK",
                    "v4.2",
                    "2026-08-01",
                    "Governs academic honesty, examination integrity, campus decorum, and disciplinary sanctions.",
                    "Section 1: Core Values and Behavioral Expectations\n" +
                    "All enrolled scholars are expected to maintain the highest standards of intellectual honesty and campus decorum. Prohibited acts include plagiarism, unauthorized collaboration, misrepresentation, and examination misconduct.\n\n" +
                    "Section 2: Examination and Grading Integrity\n" +
                    "Possession of unauthorized electronic devices, calculators, smartwatches, or cheat sheets during invigilated examinations constitutes a Level 3 Academic Infraction, mandating an immediate hearing before the Academic Ethics Committee.\n\n" +
                    "Section 3: Disciplinary Sanctions\n" +
                    "Sanctions range from written reprimands and grade penalties to suspension and formal rustication depending on gravity and previous conduct record.",
                    "student_handbook_2026.txt"
            );

            addSeedDoc(
                    "DOC-POLICY-002",
                    "Institutional Anti-Ragging and Prohibition of Coercive Hazing Regulations",
                    "ANTI_RAGGING",
                    "v3.0",
                    "2026-07-15",
                    "Strict zero-tolerance guidelines, anonymous reporting protection, and mandatory police reporting.",
                    "Section 1: Zero-Tolerance Policy\n" +
                    "Ragging in any form—physical, psychological, verbal, or online—is strictly banned within the campus, hostels, transport vehicles, and affiliated university premises under Supreme Court directives.\n\n" +
                    "Section 2: Reporting Mechanism and Anonymity\n" +
                    "Victims or witnesses can lodge immediate confidential reports via the CIVNEXA Grievance Portal or the 24/7 Anti-Ragging Helpline. Anonymous reporting is explicitly protected by university bylaws.\n\n" +
                    "Section 3: Mandatory Police Reporting\n" +
                    "In cases of severe physical assault or extortion, the Proctorial Board is legally required to file a First Information Report (FIR) within twenty-four hours of preliminary verification.",
                    "anti_ragging_policy.txt"
            );

            addSeedDoc(
                    "DOC-POLICY-003",
                    "Internal Complaints Committee (ICC) & Gender Equity Safeguards",
                    "WOMEN_SAFETY",
                    "v2.5",
                    "2026-08-01",
                    "Statutory scope for gender equity, in-camera hearings, confidentiality, and non-retaliation.",
                    "Section 1: Statutory Scope\n" +
                    "The Internal Complaints Committee handles all grievances regarding gender harassment, hostile academic environments, and personal boundary violations in accordance with national statutory provisions.\n\n" +
                    "Section 2: Confidentiality and Non-Retaliation\n" +
                    "All inquiries are conducted in strict in-camera hearings. Retaliatory actions against appellants, witnesses, or support counselors carry automatic suspension from institutional privileges.",
                    "icc_gender_policy.txt"
            );

            addSeedDoc(
                    "DOC-POLICY-004",
                    "Disciplinary Grievance, Proctorial Hearings & Appellate Review Procedure",
                    "DISCIPLINARY_PROCEDURES",
                    "v5.1",
                    "2026-09-01",
                    "Minimum 48-hour hearing notice, formal defense submission, and 15-day appellate review.",
                    "Section 1: Procedural Fairness and Summons\n" +
                    "Every respondent receives minimum 48 hours notice prior to formal committee hearings. Respondents are entitled to submit a formal written explanation and inspect evidence in the vault.\n\n" +
                    "Section 2: Right to Appeal\n" +
                    "Students may lodge a formal appeal to the Dean of Student Affairs within 15 calendar days of sanction notification. Approved grounds include procedural irregularity, disproportionate penalty, or discovery of new material evidence.",
                    "proctorial_sop.txt"
            );
        }

        if (!knowledgeDocumentRepository.existsByDocumentCode("DOC-GUIDE-001")) {
            log.info("Seeding CIVNEXA Platform User Guide & Step-by-Step Tutorials (DOC-GUIDE-001)...");
            addSeedDoc(
                    "DOC-GUIDE-001",
                    "CIVNEXA Platform User Guide & Step-by-Step Tutorials",
                    "PLATFORM_GUIDE",
                    "v1.0",
                    "2026-10-01",
                    "Official step-by-step tutorials for filing complaints, submitting responses, lodging appeals, requesting counseling, using Digital Student ID, and resetting passwords.",
                    "Tutorial 1: How to File a Complaint or Raise a Grievance\n" +
                    "1. Sign in to your CIVNEXA Student Portal and click 'Raise a Grievance' in the left sidebar.\n" +
                    "2. Select the appropriate complaint category (e.g., Academic Integrity, Hostel & Facilities, Anti-Ragging, Harassment/ICC, Campus Safety) and priority level.\n" +
                    "3. Enter a clear title, incident date/location, and a detailed factual description of your complaint.\n" +
                    "4. Attach any supporting evidence if available, then click 'Submit Grievance'.\n" +
                    "5. Track status updates and assigned officers anytime from 'My Complaints' or 'My Cases' in the sidebar.\n\n" +
                    "Tutorial 2: How to Check Active Cases & Submit a Formal Response\n" +
                    "1. Open 'My Cases' from the sidebar to view all cases where you are a complainant or respondent.\n" +
                    "2. Click on a case reference to inspect the case details, timeline, and committee notices.\n" +
                    "3. To submit a written defense or formal statement, open 'Submit Response' in the sidebar (or click 'Submit Formal Response' on the case).\n" +
                    "4. Write your factual statement clearly, review it, and click 'Submit Response' to record it on the case docket.\n\n" +
                    "Tutorial 3: How to Lodge an Appeal\n" +
                    "1. Open 'Appeals & Reconsideration' from the left sidebar.\n" +
                    "2. Review eligible closed or sanctioned cases (appeals must be lodged within 14 days of the decision).\n" +
                    "3. Click 'File Appeal Petition', select the case, choose valid grounds (Procedural Irregularity, Disproportionate Sanction, or New Material Evidence), and explain your reasoning.\n" +
                    "4. Submit the petition to route it to the Dean and Appellate Committee for review.\n\n" +
                    "Tutorial 4: How to Request Counseling & Wellbeing Support\n" +
                    "1. Click 'Counseling & Wellbeing' in the left sidebar.\n" +
                    "2. Click 'Request Counseling Session' (or 'Book Appointment').\n" +
                    "3. Choose your preferred support focus (Academic Stress, Personal Wellbeing, Peer Conflict, or Confidential Trauma Support), preferred date/time, and mode.\n" +
                    "4. Submit your confidential request; a Wellbeing Coordinator will confirm your session schedule.\n\n" +
                    "Tutorial 5: How to View and Use Your Digital Student ID\n" +
                    "1. Open 'Digital Student ID' in the left sidebar.\n" +
                    "2. Your verified campus identity card displays your name, student roll number, department, status, and dynamic QR verification token.\n" +
                    "3. Present the QR code at campus gates, examination halls, or proctorial checkpoints for instant verification by authorized staff.\n\n" +
                    "Tutorial 6: How to Reset a Forgotten Password\n" +
                    "1. On the CIVNEXA Login page, click 'Forgot Password?' to open /forgot-password.\n" +
                    "2. Enter your registered university Email Address and click 'Continue' to load your security question.\n" +
                    "3. Enter your Date of Birth (DOB) and the exact answer to your Security Question.\n" +
                    "4. Set and confirm your new strong password, then sign in with your updated credentials.",
                    "civnexa_platform_user_guide.txt"
            );
        }
    }

    private void addSeedDoc(String code, String title, String category, String version, String effectiveDate, String summary, String content, String filename) {
        String checksum = computeSha256(content);
        AiKnowledgeDocument doc = new AiKnowledgeDocument(code, title, category, content, filename, checksum);
        doc.setVersion(version);
        doc.setEffectiveDate(effectiveDate);
        doc.setSummary(summary);
        knowledgeDocumentRepository.save(doc);
    }

    public AiDTO.ClassificationResponse classifyComplaint(AiDTO.ClassificationRequest request, User actor) {
        if (request == null) {
            throw new ApiException("Classification request cannot be null", HttpStatus.BAD_REQUEST);
        }
        AiDTO.ClassificationResponse resp = aiProvider.classifyComplaint(request.getTitle(), request.getDescription());
        if (auditService != null) {
            auditService.recordEvent("AI_CLASSIFICATION", "COMPLAINT", "ANALYSIS", actor,
                    "AI classification performed for category=" + resp.getSuggestedCategory());
        }
        return resp;
    }

    @Transactional(readOnly = true)
    public AiDTO.CaseSummaryResponse summarizeCase(String caseId, User actor) {
        if (caseId == null || caseId.isBlank()) {
            throw new ApiException("Case ID is required", HttpStatus.BAD_REQUEST);
        }
        CaseDTO.DetailResponse caseDetail = caseService.getCaseById(caseId, actor);
        AiDTO.CaseSummaryResponse summary = aiProvider.summarizeCase(caseDetail);

        if (auditService != null) {
            auditService.recordEvent("AI_CASE_SUMMARY", "CASE", caseDetail.getCaseNumber(), actor,
                    "AI generated case synopsis");
        }
        return summary;
    }

    @Transactional(readOnly = true)
    public AiDTO.CaseSummaryResponse summarizeCase(Long caseId, User actor) {
        return summarizeCase(caseId != null ? String.valueOf(caseId) : null, actor);
    }

    @Transactional(readOnly = true)
    public List<AiDTO.DuplicateMatch> detectDuplicates(AiDTO.DuplicateCheckRequest request) {
        if (request == null) {
            throw new ApiException("Request cannot be null", HttpStatus.BAD_REQUEST);
        }
        // Fetch recent cases for similarity comparison
        List<CaseDTO.DetailResponse> recentCases = caseRecordRepository.findAll(PageRequest.of(0, 50))
                .stream()
                .map(CaseDTO.DetailResponse::fromEntity)
                .collect(Collectors.toList());

        return aiProvider.findDuplicates(request.getTitle(), request.getDescription(), recentCases, request.getExcludeCaseId());
    }

    @Transactional
    public AiDTO.AskAssistantResponse askAssistant(AiDTO.AskAssistantRequest request, User actor) {
        if (request == null || request.getQuestion() == null || request.getQuestion().trim().isEmpty()) {
            throw new ApiException("Question is required", HttpStatus.BAD_REQUEST);
        }
        List<AiKnowledgeDocument> documents = knowledgeDocumentRepository.findByIsActiveTrue();
        AiDTO.AskAssistantResponse response = aiProvider.queryInstitutionalKnowledge(request.getQuestion().trim(), documents);

        if (auditService != null) {
            auditService.recordEvent("AI_ASSISTANT_QUERY", "KNOWLEDGE", "RAG", actor,
                    "User queried AI institutional assistant: grounded=" + response.isGrounded());
        }
        return response;
    }

    @Transactional(readOnly = true)
    public List<AiDTO.KnowledgeDocumentDTO> getKnowledgeDocuments() {
        return knowledgeDocumentRepository.findByIsActiveTrue()
                .stream()
                .map(AiDTO.KnowledgeDocumentDTO::fromEntity)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public AiDTO.KnowledgeDocumentDTO getPolicyById(Long id) {
        AiKnowledgeDocument doc = knowledgeDocumentRepository.findById(id)
                .filter(AiKnowledgeDocument::isActive)
                .orElseThrow(() -> new ApiException("Policy document not found", HttpStatus.NOT_FOUND));
        return AiDTO.KnowledgeDocumentDTO.fromEntity(doc);
    }

    @Transactional
    public AiDTO.KnowledgeDocumentDTO createPolicy(AiDTO.PolicyUpsertRequest req, User actor) {
        if (req == null) {
            throw new ApiException("Policy payload is required", HttpStatus.BAD_REQUEST);
        }
        String content = req.getContent().trim();
        String checksum = computeSha256(content);
        String code = "DOC-POL-" + System.currentTimeMillis();
        String filename = req.getTitle().trim().toLowerCase().replaceAll("[^a-z0-9]+", "_") + ".txt";

        AiKnowledgeDocument doc = new AiKnowledgeDocument(
                code,
                req.getTitle().trim(),
                req.getCategory().trim().toUpperCase(),
                content,
                filename,
                checksum
        );
        doc.setVersion(req.getVersion() != null && !req.getVersion().isBlank() ? req.getVersion().trim() : "v1.0");
        doc.setEffectiveDate(req.getEffectiveDate() != null && !req.getEffectiveDate().isBlank() ? req.getEffectiveDate().trim() : java.time.LocalDate.now().toString());
        if (req.getSummary() != null && !req.getSummary().isBlank()) {
            doc.setSummary(req.getSummary().trim());
        }
        doc.setUploadedBy(actor);
        AiKnowledgeDocument saved = knowledgeDocumentRepository.save(doc);

        if (auditService != null) {
            auditService.recordEvent("POLICY_CREATE", "KNOWLEDGE", code, actor,
                    "Created institutional policy: " + saved.getTitle());
        }
        return AiDTO.KnowledgeDocumentDTO.fromEntity(saved);
    }

    @Transactional
    public AiDTO.KnowledgeDocumentDTO updatePolicy(Long id, AiDTO.PolicyUpsertRequest req, User actor) {
        AiKnowledgeDocument doc = knowledgeDocumentRepository.findById(id)
                .filter(AiKnowledgeDocument::isActive)
                .orElseThrow(() -> new ApiException("Policy document not found", HttpStatus.NOT_FOUND));

        String content = req.getContent().trim();
        doc.setTitle(req.getTitle().trim());
        doc.setCategory(req.getCategory().trim().toUpperCase());
        if (req.getVersion() != null && !req.getVersion().isBlank()) {
            doc.setVersion(req.getVersion().trim());
        }
        if (req.getEffectiveDate() != null && !req.getEffectiveDate().isBlank()) {
            doc.setEffectiveDate(req.getEffectiveDate().trim());
        }
        doc.setSummary(req.getSummary() != null && !req.getSummary().isBlank() ? req.getSummary().trim() : null);
        doc.setContent(content);
        doc.setChecksumSha256(computeSha256(content));

        AiKnowledgeDocument saved = knowledgeDocumentRepository.save(doc);
        if (auditService != null) {
            auditService.recordEvent("POLICY_UPDATE", "KNOWLEDGE", saved.getDocumentCode(), actor,
                    "Updated institutional policy: " + saved.getTitle());
        }
        return AiDTO.KnowledgeDocumentDTO.fromEntity(saved);
    }

    @Transactional
    public void deletePolicy(Long id, User actor) {
        AiKnowledgeDocument doc = knowledgeDocumentRepository.findById(id)
                .orElseThrow(() -> new ApiException("Policy document not found", HttpStatus.NOT_FOUND));
        String code = doc.getDocumentCode();
        String title = doc.getTitle();
        knowledgeDocumentRepository.delete(doc);

        if (auditService != null) {
            auditService.recordEvent("POLICY_DELETE", "KNOWLEDGE", code, actor,
                    "Deleted institutional policy: " + title);
        }
    }

    @Transactional(readOnly = true)
    public String buildCompiledHandbook() {
        List<AiKnowledgeDocument> docs = knowledgeDocumentRepository.findByIsActiveTrue();
        StringBuilder sb = new StringBuilder();
        sb.append("================================================================================\n");
        sb.append("CIVNEXA UNIVERSITY — OFFICIAL INSTITUTIONAL POLICIES & PLATFORM HANDBOOK\n");
        sb.append("Total Active Documents: ").append(docs.size()).append("\n");
        sb.append("Generated: ").append(java.time.Instant.now().toString()).append("\n");
        sb.append("================================================================================\n\n");

        for (AiKnowledgeDocument doc : docs) {
            AiDTO.KnowledgeDocumentDTO dto = AiDTO.KnowledgeDocumentDTO.fromEntity(doc);
            sb.append("--------------------------------------------------------------------------------\n");
            sb.append("DOCUMENT CODE : ").append(dto.getDocumentCode()).append("\n");
            sb.append("TITLE         : ").append(dto.getTitle()).append("\n");
            sb.append("CATEGORY      : ").append(dto.getCategory()).append("\n");
            sb.append("VERSION       : ").append(dto.getVersion()).append("\n");
            sb.append("EFFECTIVE DATE: ").append(dto.getEffectiveDate()).append("\n");
            sb.append("--------------------------------------------------------------------------------\n\n");
            sb.append(doc.getContent()).append("\n\n\n");
        }
        return sb.toString();
    }

    @Transactional(readOnly = true)
    public AiDTO.KnowledgeDocumentDTO getPolicyDownloadData(Long id) {
        return getPolicyById(id);
    }

    @Transactional
    public AiDTO.KnowledgeDocumentDTO uploadKnowledgeDocument(MultipartFile file, String title, String category, User uploader) {
        return uploadKnowledgeDocument(file, title, category, null, null, null, uploader);
    }

    @Transactional
    public AiDTO.KnowledgeDocumentDTO uploadKnowledgeDocument(
            MultipartFile file,
            String title,
            String category,
            String version,
            String effectiveDate,
            String summary,
            User uploader) {
        if (file == null || file.isEmpty()) {
            throw new ApiException("Document file is required", HttpStatus.BAD_REQUEST);
        }
        try {
            String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document.txt";
            String content = extractReadableContent(file.getBytes(), originalName);
            if (content.isBlank()) {
                throw new ApiException("Uploaded document contains no readable text content", HttpStatus.BAD_REQUEST);
            }
            String checksum = computeSha256(content);
            String code = "DOC-MANUAL-" + System.currentTimeMillis();

            AiKnowledgeDocument doc = new AiKnowledgeDocument(
                    code,
                    (title != null && !title.trim().isEmpty()) ? title.trim() : originalName.replaceFirst("\\.[^.]+$", ""),
                    (category != null && !category.trim().isEmpty()) ? category.trim().toUpperCase() : "GENERAL_POLICY",
                    content,
                    originalName,
                    checksum
            );
            doc.setVersion(version != null && !version.isBlank() ? version.trim() : "v1.0");
            doc.setEffectiveDate(effectiveDate != null && !effectiveDate.isBlank() ? effectiveDate.trim() : java.time.LocalDate.now().toString());
            if (summary != null && !summary.isBlank()) {
                doc.setSummary(summary.trim());
            }
            doc.setUploadedBy(uploader);
            AiKnowledgeDocument saved = knowledgeDocumentRepository.save(doc);

            if (auditService != null) {
                auditService.recordEvent("AI_DOC_UPLOAD", "KNOWLEDGE", code, uploader,
                        "Uploaded institutional policy document: " + doc.getTitle());
            }

            return AiDTO.KnowledgeDocumentDTO.fromEntity(saved);
        } catch (IOException e) {
            throw new ApiException("Failed to read document content: " + e.getMessage(), HttpStatus.BAD_REQUEST);
        }
    }

    private String extractReadableContent(byte[] bytes, String filename) {
        String lower = filename != null ? filename.toLowerCase() : "";
        if (lower.endsWith(".pdf")) {
            String raw = new String(bytes, StandardCharsets.ISO_8859_1);
            // Extract parenthesized PDF text literals (Tj / TJ) if uncompressed, else keep printable ASCII lines
            StringBuilder extracted = new StringBuilder();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\(([^()]{3,})\\)").matcher(raw);
            while (m.find()) {
                String candidate = m.group(1).replaceAll("[\\x00-\\x1F\\x7F]+", " ").trim();
                if (candidate.matches(".*[a-zA-Z]{2,}.*")) {
                    extracted.append(candidate).append(" ");
                }
            }
            String text = extracted.toString().trim();
            if (text.length() >= 20) {
                return text;
            }
            // Fallback: strip non-printable bytes
            String printable = new String(bytes, StandardCharsets.UTF_8)
                    .replaceAll("[^\\x20-\\x7E\\r\\n\\t]", " ")
                    .replaceAll(" {2,}", " ")
                    .trim();
            return printable.isEmpty() ? "Uploaded PDF document: " + filename : printable;
        }
        return new String(bytes, StandardCharsets.UTF_8).trim();
    }

    private String computeSha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm unavailable", e);
        }
    }
}
