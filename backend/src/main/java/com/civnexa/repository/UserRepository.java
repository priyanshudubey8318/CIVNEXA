package com.civnexa.repository;

import com.civnexa.entity.Department;
import com.civnexa.entity.User;
import com.civnexa.entity.enums.RoleType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    @EntityGraph(attributePaths = {"department"})
    Optional<User> findByUserReference(String userReference);

    @EntityGraph(attributePaths = {"department"})
    Optional<User> findByEmailIgnoreCase(String email);

    @Query("SELECT u FROM User u LEFT JOIN FETCH u.department WHERE LOWER(u.email) = LOWER(:email)")
    Optional<User> findByEmailIgnoreCaseWithDepartment(@Param("email") String email);

    @Query("SELECT u FROM User u LEFT JOIN FETCH u.department WHERE u.userReference = :userReference")
    Optional<User> findByUserReferenceWithDepartment(@Param("userReference") String userReference);

    @Query("SELECT u FROM User u LEFT JOIN FETCH u.department WHERE u.id = :id")
    Optional<User> findByIdWithDepartment(@Param("id") Long id);

    Optional<User> findByRollNumber(String rollNumber);

    Optional<User> findByEnrollmentNumber(String enrollmentNumber);

    @EntityGraph(attributePaths = {"department"})
    Optional<User> findByQrToken(String qrToken);

    @EntityGraph(attributePaths = {"department"})
    List<User> findByRole(RoleType role);

    @EntityGraph(attributePaths = {"department"})
    List<User> findByRoleAndDepartment(RoleType role, Department department);

    @EntityGraph(attributePaths = {"department"})
    List<User> findByDepartment(Department department);

    long countByDepartment(Department department);

    long countByRole(RoleType role);

    long countByRoleAndStatus(RoleType role, String status);

    @Query("SELECT COUNT(u) FROM User u WHERE u.department.id = :departmentId")
    long countByDepartmentId(@Param("departmentId") Long departmentId);

    boolean existsByDepartmentId(Long departmentId);

    @EntityGraph(attributePaths = {"department"})
    Page<User> findByRole(RoleType role, Pageable pageable);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByUserReference(String userReference);

    boolean existsByRollNumber(String rollNumber);

    boolean existsByRollNumberIgnoreCase(String rollNumber);

    @EntityGraph(attributePaths = {"department"})
    Optional<User> findByRollNumberIgnoreCase(String rollNumber);

    boolean existsByRole(RoleType role);

    @EntityGraph(attributePaths = {"department"})
    List<User> findByStatusIn(List<String> statuses);

    @EntityGraph(attributePaths = {"department"})
    Page<User> findByStatus(String status, Pageable pageable);

    @EntityGraph(attributePaths = {"department"})
    Page<User> findByStatusIn(List<String> statuses, Pageable pageable);

    @Query("SELECT u FROM User u LEFT JOIN FETCH u.department WHERE u.role = :role AND (" +
            "LOWER(u.name) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(COALESCE(u.rollNumber, '')) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            "LOWER(u.email) LIKE LOWER(CONCAT('%', :query, '%')))")
    List<User> searchByRoleAndQuery(@Param("role") RoleType role,
                                   @Param("query") String query);

    @EntityGraph(attributePaths = {"department"})
    @Query("SELECT u FROM User u WHERE " +
            "(:status IS NULL OR u.status = :status) AND " +
            "(:role IS NULL OR u.role = :role) AND " +
            "(:departmentId IS NULL OR (u.department IS NOT NULL AND u.department.id = :departmentId)) AND " +
            "(:query IS NULL OR :query = '' OR " +
            " LOWER(u.name) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            " LOWER(COALESCE(u.email, '')) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            " LOWER(COALESCE(u.rollNumber, '')) LIKE LOWER(CONCAT('%', :query, '%')) OR " +
            " LOWER(COALESCE(u.userReference, '')) LIKE LOWER(CONCAT('%', :query, '%')))")
    Page<User> findWithFilters(@Param("status") String status,
                               @Param("role") RoleType role,
                               @Param("departmentId") Long departmentId,
                               @Param("query") String query,
                               Pageable pageable);
}
