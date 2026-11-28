package com.civnexa.controller;

import com.civnexa.dto.QrDTO;
import com.civnexa.entity.Department;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.RoleType;
import com.civnexa.repository.DepartmentRepository;
import com.civnexa.repository.UserRepository;
import com.civnexa.security.jwt.JwtTokenProvider;
import com.civnexa.service.AuthService;
import com.civnexa.service.QrService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public class QrControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private QrService qrService;

    private User studentUser;
    private User facultyUser;
    private String facultyToken;
    private String studentToken;
    private String validQrToken;

    @BeforeEach
    void setUp() {
        Department dept = departmentRepository.saveAndFlush(
                new Department("QR_DEPT", "Computer Science", "Dr. Ada Lovelace", "cs.qr@civnexa.edu", "CS")
        );
        dept.setStatus("ACTIVE");
        dept = departmentRepository.saveAndFlush(dept);

        studentUser = new User();
        studentUser.setUserReference("STU-QRC-001");
        studentUser.setName("Meera Krishnan");
        studentUser.setEmail("meera.qrc@civnexa.edu");
        studentUser.setPasswordHash(passwordEncoder.encode("StudentP@ss2026"));
        studentUser.setRole(RoleType.STUDENT);
        studentUser.setStatus(AuthService.STATUS_ACTIVE);
        studentUser.setRollNumber("2026-CS-101");
        studentUser.setDepartment(dept);
        studentUser = userRepository.saveAndFlush(studentUser);
        studentToken = jwtTokenProvider.generateToken(studentUser);

        QrDTO.StudentCardResponse card = qrService.getOrCreateStudentCard(studentUser);
        validQrToken = card.getQrToken();

        facultyUser = new User();
        facultyUser.setUserReference("FAC-QRC-001");
        facultyUser.setName("Prof. Vikramaditya");
        facultyUser.setEmail("vikram.qrc@civnexa.edu");
        facultyUser.setPasswordHash(passwordEncoder.encode("FacultyP@ss2026"));
        facultyUser.setRole(RoleType.FACULTY);
        facultyUser.setStatus(AuthService.STATUS_ACTIVE);
        facultyUser.setDepartment(dept);
        facultyUser = userRepository.saveAndFlush(facultyUser);
        facultyToken = jwtTokenProvider.generateToken(facultyUser);
    }

    @Test
    @DisplayName("POST /api/v1/qr/verify-student with valid qrToken returns 200 and student details")
    void testVerifyStudentQrSuccess() throws Exception {
        mockMvc.perform(post("/api/v1/qr/verify-student")
                        .header("Authorization", "Bearer " + facultyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + validQrToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.valid", equalTo(true)))
                .andExpect(jsonPath("$.data.studentName", equalTo("Meera Krishnan")))
                .andExpect(jsonPath("$.data.studentId", equalTo(studentUser.getId().intValue())))
                .andExpect(jsonPath("$.data.rollNumber", equalTo("2026-CS-101")))
                .andExpect(jsonPath("$.data.department", equalTo("Computer Science")))
                .andExpect(jsonPath("$.data.departmentCode", equalTo("QR_DEPT")))
                .andExpect(jsonPath("$.data.status", equalTo("ACTIVE")))
                .andExpect(jsonPath("$.data.conductStanding", containsString("Good Standing")));
    }

    @Test
    @DisplayName("POST /api/v1/qr/verify-student with invalid qrToken returns 404")
    void testVerifyStudentQrInvalidTokenReturns404() throws Exception {
        mockMvc.perform(post("/api/v1/qr/verify-student")
                        .header("Authorization", "Bearer " + facultyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"DIGI-STU-INVALID-999999\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success", equalTo(false)))
                .andExpect(jsonPath("$.data.valid", equalTo(false)))
                .andExpect(jsonPath("$.message", containsString("Unrecognized or invalid")));
    }

    @Test
    @DisplayName("POST /api/v1/qr/verify-student with revoked qrToken returns 400")
    void testVerifyStudentQrRevokedTokenReturns400() throws Exception {
        qrService.revokeStudentQr(studentUser.getId(), facultyUser);

        mockMvc.perform(post("/api/v1/qr/verify-student")
                        .header("Authorization", "Bearer " + facultyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + validQrToken + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", equalTo(false)))
                .andExpect(jsonPath("$.data.valid", equalTo(false)))
                .andExpect(jsonPath("$.message", containsString("REVOKED")));
    }

    @Test
    @DisplayName("POST /api/v1/qr/verify-student with rollNumber fallback returns 200")
    void testVerifyStudentByRollNumberFallback() throws Exception {
        mockMvc.perform(post("/api/v1/qr/verify-student")
                        .header("Authorization", "Bearer " + facultyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rollNumber\":\"2026-CS-101\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.valid", equalTo(true)))
                .andExpect(jsonPath("$.data.studentName", equalTo("Meera Krishnan")));
    }

    @Test
    @DisplayName("POST /api/v1/qr/verify-student by STUDENT role returns 403 Forbidden")
    void testVerifyStudentQrForbiddenForStudentRole() throws Exception {
        mockMvc.perform(post("/api/v1/qr/verify-student")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrToken\":\"" + validQrToken + "\"}"))
                .andExpect(status().isForbidden());
    }
}
