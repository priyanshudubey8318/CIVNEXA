package com.civnexa.controller;

import com.civnexa.entity.CaseRecord;
import com.civnexa.entity.Department;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.CaseCategory;
import com.civnexa.entity.enums.CaseStatus;
import com.civnexa.entity.enums.CaseType;
import com.civnexa.entity.enums.Priority;
import com.civnexa.entity.enums.RoleType;
import com.civnexa.repository.CaseRecordRepository;
import com.civnexa.repository.DepartmentRepository;
import com.civnexa.repository.UserRepository;
import com.civnexa.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public class StudentPrivacyScopingTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private CaseRecordRepository caseRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private User studentA;
    private User studentB;
    private User deanUser;
    private String studentAToken;
    private CaseRecord studentACase;
    private CaseRecord studentBCase;

    @BeforeEach
    void setUp() {
        Department dept = new Department("CSE_PRIV", "Computer Science Privacy", "Dr. Ada", "ada@civnexa.edu", "CSE");
        dept.setStatus("ACTIVE");
        dept = departmentRepository.saveAndFlush(dept);

        studentA = new User();
        studentA.setUserReference("STU-PRIV-001");
        studentA.setName("Student Alpha");
        studentA.setEmail("student.alpha@civnexa.edu");
        studentA.setPasswordHash(passwordEncoder.encode("Pass@2026!"));
        studentA.setRole(RoleType.STUDENT);
        studentA.setStatus("ACTIVE");
        studentA.setRollNumber("ROLL-PRIV-001");
        studentA.setDepartment(dept);
        studentA = userRepository.saveAndFlush(studentA);
        studentAToken = jwtTokenProvider.generateToken(studentA);

        studentB = new User();
        studentB.setUserReference("STU-PRIV-002");
        studentB.setName("Student Beta");
        studentB.setEmail("student.beta@civnexa.edu");
        studentB.setPasswordHash(passwordEncoder.encode("Pass@2026!"));
        studentB.setRole(RoleType.STUDENT);
        studentB.setStatus("ACTIVE");
        studentB.setRollNumber("ROLL-PRIV-002");
        studentB.setDepartment(dept);
        studentB = userRepository.saveAndFlush(studentB);

        deanUser = new User();
        deanUser.setUserReference("DEN-PRIV-001");
        deanUser.setName("Dean Privacy");
        deanUser.setEmail("dean.priv@civnexa.edu");
        deanUser.setPasswordHash(passwordEncoder.encode("Pass@2026!"));
        deanUser.setRole(RoleType.DEAN);
        deanUser.setStatus("ACTIVE");
        deanUser.setDepartment(dept);
        deanUser = userRepository.saveAndFlush(deanUser);

        studentACase = new CaseRecord();
        studentACase.setCaseNumber("CX-PRIV-001");
        studentACase.setTitle("Alpha Own Case");
        studentACase.setSummary("Alpha own case details");
        studentACase.setCategory(CaseCategory.DISCIPLINE);
        studentACase.setStatus(CaseStatus.UNDER_INVESTIGATION);
        studentACase.setPriority(Priority.MEDIUM);
        studentACase.setStudent(studentA);
        studentACase.setReporter(deanUser);
        studentACase.setDepartment(dept);
        studentACase = caseRepository.saveAndFlush(studentACase);

        studentBCase = new CaseRecord();
        studentBCase.setCaseNumber("CX-PRIV-002");
        studentBCase.setTitle("Beta Confidential Case");
        studentBCase.setSummary("Beta private case details");
        studentBCase.setCategory(CaseCategory.DISCIPLINE);
        studentBCase.setStatus(CaseStatus.UNDER_INVESTIGATION);
        studentBCase.setPriority(Priority.HIGH);
        studentBCase.setStudent(studentB);
        studentBCase.setReporter(deanUser);
        studentBCase.setDepartment(dept);
        studentBCase = caseRepository.saveAndFlush(studentBCase);
    }

    @Test
    @DisplayName("STUDENT GET /api/v1/cases only returns own cases and GET /cases/{otherId} returns 403")
    void testStudentCasesListAndByIdAreStrictlyScoped() throws Exception {
        mockMvc.perform(get("/api/v1/cases")
                        .header("Authorization", "Bearer " + studentAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].caseNumber", equalTo("CX-PRIV-001")));

        mockMvc.perform(get("/api/v1/cases/" + studentACase.getId())
                        .header("Authorization", "Bearer " + studentAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.caseNumber", equalTo("CX-PRIV-001")));

        mockMvc.perform(get("/api/v1/cases/" + studentBCase.getId())
                        .header("Authorization", "Bearer " + studentAToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success", equalTo(false)));
    }

    @Test
    @DisplayName("STUDENT GET /api/v1/admin/users/students returns 403 Forbidden")
    void testStudentCannotAccessStudentDirectoryEndpoint() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users/students")
                        .header("Authorization", "Bearer " + studentAToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("STUDENT GET /api/v1/cases/stats returns only personal counts and zero totalStudents")
    void testStudentStatsReturnsOnlyPersonalCounts() throws Exception {
        mockMvc.perform(get("/api/v1/cases/stats")
                        .header("Authorization", "Bearer " + studentAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", equalTo(true)))
                .andExpect(jsonPath("$.data.totalCases", equalTo(1)))
                .andExpect(jsonPath("$.data.totalStudents", equalTo(0)))
                .andExpect(jsonPath("$.data.registeredStudents", equalTo(0)));
    }
}
