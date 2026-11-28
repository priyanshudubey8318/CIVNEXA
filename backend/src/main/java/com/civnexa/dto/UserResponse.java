package com.civnexa.dto;

import com.civnexa.entity.Department;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.RoleType;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.hibernate.Hibernate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class UserResponse {

    private Long id;
    private String userReference;
    private String name;
    private String email;
    private RoleType role;
    private String status;
    private Long departmentId;
    private String departmentCode;
    private String departmentName;
    private String rollNumber;
    private String enrollmentNumber;
    private String course;
    private String semester;
    private String section;
    private BigDecimal cgpa;
    private Instant createdAt;
    private Boolean passwordChangeRequired;
    private String qrToken;
    private Boolean qrRevoked;
    private String emailDeliveryStatus;
    private String emailDeliveryMessage;
    private String temporaryPassword;
    private LocalDate dateOfBirth;
    private String securityQuestion;
    private String phone;

    public UserResponse() {
    }

    public static UserResponse fromEntity(User user) {
        if (user == null) {
            return null;
        }

        UserResponse response = new UserResponse();
        response.setId(user.getId());
        response.setUserReference(user.getUserReference());
        response.setName(user.getName());
        response.setEmail(user.getEmail());
        response.setRole(user.getRole());
        response.setStatus(user.getStatus());

        Department dept = user.getDepartment();
        if (dept != null) {
            try {
                if (Hibernate.isInitialized(dept)) {
                    response.setDepartmentId(dept.getId());
                    response.setDepartmentCode(dept.getCode());
                    response.setDepartmentName(dept.getName());
                } else {
                    response.setDepartmentId(dept.getId());
                }
            } catch (Exception ex) {
                try {
                    response.setDepartmentId(dept.getId());
                } catch (Exception ignored) {
                }
            }
        }

        response.setRollNumber(user.getRollNumber());
        response.setEnrollmentNumber(user.getEnrollmentNumber());
        response.setCourse(user.getCourse());
        response.setSemester(user.getSemester());
        response.setSection(user.getSection());
        response.setCgpa(user.getCgpa());
        response.setCreatedAt(user.getCreatedAt());
        response.setPasswordChangeRequired(user.isPasswordChangeRequired());
        response.setQrToken(user.getQrToken());
        response.setQrRevoked(user.isQrRevoked());
        response.setDateOfBirth(user.getDateOfBirth());
        response.setSecurityQuestion(user.getSecurityQuestion());
        response.setPhone(user.getPhone());

        return response;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUserReference() {
        return userReference;
    }

    public void setUserReference(String userReference) {
        this.userReference = userReference;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public RoleType getRole() {
        return role;
    }

    public void setRole(RoleType role) {
        this.role = role;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getDepartmentId() {
        return departmentId;
    }

    public void setDepartmentId(Long departmentId) {
        this.departmentId = departmentId;
    }

    public String getDepartmentCode() {
        return departmentCode;
    }

    public void setDepartmentCode(String departmentCode) {
        this.departmentCode = departmentCode;
    }

    public String getDepartmentName() {
        return departmentName;
    }

    public void setDepartmentName(String departmentName) {
        this.departmentName = departmentName;
    }

    public String getRollNumber() {
        return rollNumber;
    }

    public void setRollNumber(String rollNumber) {
        this.rollNumber = rollNumber;
    }

    public String getInstitutionalId() {
        return rollNumber;
    }

    public void setInstitutionalId(String institutionalId) {
        if (this.rollNumber == null || this.rollNumber.trim().isEmpty()) {
            this.rollNumber = institutionalId;
        }
    }

    public String getEnrollmentNumber() {
        return enrollmentNumber;
    }

    public void setEnrollmentNumber(String enrollmentNumber) {
        this.enrollmentNumber = enrollmentNumber;
    }

    public String getCourse() {
        return course;
    }

    public void setCourse(String course) {
        this.course = course;
    }

    public String getSemester() {
        return semester;
    }

    public void setSemester(String semester) {
        this.semester = semester;
    }

    public String getSection() {
        return section;
    }

    public void setSection(String section) {
        this.section = section;
    }

    public BigDecimal getCgpa() {
        return cgpa;
    }

    public void setCgpa(BigDecimal cgpa) {
        this.cgpa = cgpa;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Boolean getPasswordChangeRequired() {
        return passwordChangeRequired;
    }

    public void setPasswordChangeRequired(Boolean passwordChangeRequired) {
        this.passwordChangeRequired = passwordChangeRequired;
    }

    public String getQrToken() {
        return qrToken;
    }

    public void setQrToken(String qrToken) {
        this.qrToken = qrToken;
    }

    public Boolean getQrRevoked() {
        return qrRevoked;
    }

    public void setQrRevoked(Boolean qrRevoked) {
        this.qrRevoked = qrRevoked;
    }

    public String getEmailDeliveryStatus() {
        return emailDeliveryStatus;
    }

    public void setEmailDeliveryStatus(String emailDeliveryStatus) {
        this.emailDeliveryStatus = emailDeliveryStatus;
    }

    public String getEmailDeliveryMessage() {
        return emailDeliveryMessage;
    }

    public void setEmailDeliveryMessage(String emailDeliveryMessage) {
        this.emailDeliveryMessage = emailDeliveryMessage;
    }

    public String getTemporaryPassword() {
        return temporaryPassword;
    }

    public void setTemporaryPassword(String temporaryPassword) {
        this.temporaryPassword = temporaryPassword;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(LocalDate dateOfBirth) {
        this.dateOfBirth = dateOfBirth;
    }

    public String getSecurityQuestion() {
        return securityQuestion;
    }

    public void setSecurityQuestion(String securityQuestion) {
        this.securityQuestion = securityQuestion;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    @Override
    public String toString() {
        return "UserResponse{" +
                "id=" + id +
                ", userReference='" + userReference + '\'' +
                ", name='" + name + '\'' +
                ", email='" + email + '\'' +
                ", role=" + role +
                ", status='" + status + '\'' +
                ", rollNumber='" + rollNumber + '\'' +
                '}';
    }
}
