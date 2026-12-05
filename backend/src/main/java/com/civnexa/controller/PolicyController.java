package com.civnexa.controller;

import com.civnexa.dto.AiDTO;
import com.civnexa.dto.ApiResponse;
import com.civnexa.entity.User;
import com.civnexa.security.CivnexaUserPrincipal;
import com.civnexa.service.AiService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping({"/policies", "/api/v1/policies"})
public class PolicyController {

    private final AiService aiService;

    public PolicyController(AiService aiService) {
        this.aiService = aiService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<AiDTO.KnowledgeDocumentDTO>>> getAllPolicies() {
        List<AiDTO.KnowledgeDocumentDTO> policies = aiService.getKnowledgeDocuments();
        return ResponseEntity.ok(ApiResponse.ok(policies, "Institutional policies retrieved successfully"));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<AiDTO.KnowledgeDocumentDTO>> getPolicyById(@PathVariable Long id) {
        AiDTO.KnowledgeDocumentDTO policy = aiService.getPolicyById(id);
        return ResponseEntity.ok(ApiResponse.ok(policy, "Policy retrieved successfully"));
    }

    @GetMapping("/handbook/download")
    public ResponseEntity<byte[]> downloadAllHandbooks() {
        String compiled = aiService.buildCompiledHandbook();
        byte[] bytes = compiled.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"CIVNEXA-Institutional-Policies-Handbook.txt\"")
                .contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
                .contentLength(bytes.length)
                .body(bytes);
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> downloadSinglePolicy(@PathVariable Long id) {
        AiDTO.KnowledgeDocumentDTO doc = aiService.getPolicyDownloadData(id);
        String body = "DOCUMENT CODE : " + doc.getDocumentCode() + "\n"
                + "TITLE         : " + doc.getTitle() + "\n"
                + "CATEGORY      : " + doc.getCategory() + "\n"
                + "VERSION       : " + doc.getVersion() + "\n"
                + "EFFECTIVE DATE: " + doc.getEffectiveDate() + "\n"
                + "================================================================================\n\n"
                + (doc.getContent() != null ? doc.getContent() : "");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String safeCode = (doc.getDocumentCode() != null ? doc.getDocumentCode() : "policy")
                .replaceAll("[^a-zA-Z0-9_-]", "_");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + safeCode + ".txt\"")
                .contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
                .contentLength(bytes.length)
                .body(bytes);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN')")
    public ResponseEntity<ApiResponse<AiDTO.KnowledgeDocumentDTO>> createPolicy(
            @Valid @RequestBody AiDTO.PolicyUpsertRequest request,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User caller = principal != null ? principal.getUser() : null;
        AiDTO.KnowledgeDocumentDTO created = aiService.createPolicy(request, caller);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(created, "Policy created and indexed successfully"));
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN')")
    public ResponseEntity<ApiResponse<AiDTO.KnowledgeDocumentDTO>> uploadPolicyFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "category", defaultValue = "GENERAL_POLICY") String category,
            @RequestParam(value = "version", required = false) String version,
            @RequestParam(value = "effectiveDate", required = false) String effectiveDate,
            @RequestParam(value = "summary", required = false) String summary,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User caller = principal != null ? principal.getUser() : null;
        AiDTO.KnowledgeDocumentDTO created = aiService.uploadKnowledgeDocument(file, title, category, version, effectiveDate, summary, caller);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(created, "Policy file uploaded and indexed successfully"));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN')")
    public ResponseEntity<ApiResponse<AiDTO.KnowledgeDocumentDTO>> updatePolicy(
            @PathVariable Long id,
            @Valid @RequestBody AiDTO.PolicyUpsertRequest request,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User caller = principal != null ? principal.getUser() : null;
        AiDTO.KnowledgeDocumentDTO updated = aiService.updatePolicy(id, request, caller);
        return ResponseEntity.ok(ApiResponse.ok(updated, "Policy updated successfully"));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'DEAN')")
    public ResponseEntity<ApiResponse<Void>> deletePolicy(
            @PathVariable Long id,
            @AuthenticationPrincipal CivnexaUserPrincipal principal) {
        User caller = principal != null ? principal.getUser() : null;
        aiService.deletePolicy(id, caller);
        return ResponseEntity.ok(ApiResponse.ok(null, "Policy deleted successfully"));
    }
}
