package com.company.hris.employee.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.employee.domain.Employee;

public interface EmployeeRepository extends JpaRepository<Employee, UUID> {

    boolean existsByEmployeeNumber(String employeeNumber);

    @Query("select e from Employee e where e.employeeNumber in :numbers")
    List<Employee> findByEmployeeNumbers(@Param("numbers") Collection<String> numbers);

    @Query("""
            select e from Employee e
            join fetch e.employment d join fetch d.department join fetch d.position
            where e.id = :id
            """)
    Optional<Employee> findDetailed(@Param("id") UUID id);

    /**
     * @param pattern lower-case LIKE pattern (with % wildcards, \ as escape), or null for all
     */
    @Query(value = """
            select e from Employee e
            join fetch e.employment d join fetch d.department dept join fetch d.position pos
            where (:pattern is null
                   or lower(e.employeeNumber) like :pattern escape '\\'
                   or lower(e.lastName) like :pattern escape '\\'
                   or lower(e.firstName) like :pattern escape '\\'
                   or lower(concat(e.firstName, ' ', e.lastName)) like :pattern escape '\\')
              and (:departmentId is null or dept.id = :departmentId)
              and (:status is null or d.employmentStatus = :status)
            """,
            countQuery = """
            select count(e) from Employee e join e.employment d
            where (:pattern is null
                   or lower(e.employeeNumber) like :pattern escape '\\'
                   or lower(e.lastName) like :pattern escape '\\'
                   or lower(e.firstName) like :pattern escape '\\'
                   or lower(concat(e.firstName, ' ', e.lastName)) like :pattern escape '\\')
              and (:departmentId is null or d.department.id = :departmentId)
              and (:status is null or d.employmentStatus = :status)
            """)
    Page<Employee> search(@Param("pattern") String pattern, @Param("departmentId") UUID departmentId,
                          @Param("status") EmploymentStatus status, Pageable pageable);

    @Query("select e.id from Employee e join e.employment d where d.employmentStatus in :statuses")
    List<UUID> findIdsByStatusIn(@Param("statuses") Collection<EmploymentStatus> statuses);

    @Query(value = "select nextval('employee_number_seq')", nativeQuery = true)
    long nextEmployeeNumberSequence();

    boolean existsByTinIndex(String index);

    boolean existsBySssIndex(String index);

    boolean existsByPhilhealthIndex(String index);

    boolean existsByPagibigIndex(String index);
}
