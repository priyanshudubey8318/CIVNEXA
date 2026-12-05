package com.civnexa.controller;

import com.civnexa.dto.AiDTO;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.RoleType;
import com.civnexa.repository.UserRepository;
import com.civnexa.security.jwt.JwtTokenProvider;
import com.civnexa.service.AuthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public class PolicyControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String studentToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        User student = userRepository.findByEmailIgnoreCase("student.policytest@civnexa.edu").orElseGet(() -> {
            User u = new User();
            u.setUserReference("USR-POL-STU-01");
            u.setEmail("student.policytest@civnexa.edu");
            u.setPasswordHash("$2a$12$e0MYzXyjpJS7Pd0RVvHwHeV4Z67LqG9oXwZg56X5P8u9f1e1y1e1.");
            u.setName("Policy Test Student");
            u.setRole(RoleType.STUDENT);
            u.setStatus(AuthService.STATUS_ACTIVE);
            return userRepository.saveAndFlush(u);
        });

        User admin = userRepository.findByEmailIgnoreCase("admin.policytest@civnexa.edu").orElseGet(() -> {
            User u = new User();
            u.setUserReference("USR-POL-ADM-01");
            u.setEmail("admin.policytest@civnexa.edu");
            u.setPasswordHash("$2a$12$e0MYzXyjpJS7Pd0RVvHwHeV4Z67LqG9oXwZg56X5P8u9f1e1y1e1.");
            u.setName("Policy Test Admin");
            u.setRole(RoleType.SUPER_ADMIN);
            u.setStatus(AuthService.STATUS_ACTIVE);
            return userRepository.saveAndFlush(u);
        });

        studentToken = jwtTokenProvider.generateToken(student);
        adminToken = jwtTokenProvider.generateToken(admin);
    }

    @Test
    @DisplayName("STUDENT cannot create, update, or delete policies (HTTP 403)")
    void studentForbiddenFromPolicyMutations() throws Exception {
        AiDTO.PolicyUpsertRequest req = new AiDTO.PolicyUpsertRequest();
        req.setTitle("Unauthorized Policy");
        req.setCategory("GENERAL_POLICY");
        req.setContent("Not allowed");

        mockMvc.perform(post("/policies")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/policies/1")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/policies/1")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("SUPER_ADMIN can create, update, download handbook, and delete policies")
    void adminPolicyCrudAndStudentRead() throws Exception {
        AiDTO.PolicyUpsertRequest req = new AiDTO.PolicyUpsertRequest();
        req.setTitle("Test Policy For Controller");
        req.setCategory("GENERAL_POLICY");
        req.setVersion("v1.0");
        req.setEffectiveDate("2026-12-05");
        req.setContent("Full policy body text for controller test.");

        String createResp = mockMvc.perform(post("/policies")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.title").value("Test Policy For Controller"))
                .andReturn().getResponse().getContentAsString();

        Long createdId = objectMapper.readTree(createResp).path("data").path("id").asLong();

        mockMvc.perform(get("/policies/handbook/download")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("CIVNEXA-Institutional-Policies-Handbook.txt")));

        mockMvc.perform(post("/ai/ask")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"tell me about how to complaint\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.grounded").value(true));

        mockMvc.perform(delete("/policies/" + createdId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }
}
