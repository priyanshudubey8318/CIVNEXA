package com.civnexa.repository;

import com.civnexa.entity.Department;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.RoleType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByUserReference(String userReference);

    Optional<User> findByEmailIgnoreCase(String email);

    Optional<User> findByRollNumber(String rollNumber);

    Optional<User> findByEnrollmentNumber(String enrollmentNumber);

    Optional<User> findByQrToken(String qrToken);

    List<User> findByRole(RoleType role);

    List<User> findByRoleAndDepartment(RoleType role, Department department);

    List<User> findByDepartment(Department department);

    Page<User> findByRole(RoleType role, Pageable pageable);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByUserReference(String userReference);

    boolean existsByRollNumber(String rollNumber);

    boolean existsByRole(RoleType role);

    List<User> findByStatusIn(List<String> statuses);

    Page<User> findByStatus(String status, Pageable pageable);

    Page<User> findByStatusIn(List<String> statuses, Pageable pageable);

    @org.springframework.data.jpa.repository.Query("SELECT u FROM User u WHERE u.role = :role AND (" +
            "LOWER(u.name) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(COALESCE(u.rollNumber, '')) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(u.email) LIKE LOWER(CONCAT('%', :query, '%')))")
    List<User> searchByRoleAndQuery(@org.springframework.data.repository.query.Param("role") RoleType role,
                                   @org.springframework.data.repository.query.Param("query") String query);

    @org.springframework.data.jpa.repository.Query("SELECT u FROM User u WHERE " +
            "(:status IS NULL OR u.status = :status) AND " +
            "(:role IS NULL OR u.role = :role) AND " +
            "(:departmentId IS NULL OR (u.department IS NOT NULL AND u.department.id = :departmentId)) AND " +
            "(:query IS NULL OR :query = '' OR " +
            " LOWER(u.name) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            " LOWER(COALESCE(u.email, '')) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            " LOWER(COALESCE(u.rollNumber, '')) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            " LOWER(COALESCE(u.userReference, '')) LIKE LOWER(CONCAT('%', :query, '%')))")
    Page<User> findWithFilters(@org.springframework.data.repository.query.Param("status") String status,
                               @org.springframework.data.repository.query.Param("role") RoleType role,
                               @org.springframework.data.repository.query.Param("departmentId") Long departmentId,
                               @org.springframework.data.repository.query.Param("query") String query,
                               Pageable pageable);
}
