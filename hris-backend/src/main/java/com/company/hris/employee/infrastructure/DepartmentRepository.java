package com.company.hris.employee.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.employee.domain.Department;

public interface DepartmentRepository extends JpaRepository<Department, UUID> {

    List<Department> findAllByOrderByNameAsc();

    boolean existsByCode(String code);

    @Query("select count(d) > 0 from Department d where lower(d.name) = lower(:name)")
    boolean existsByNameIgnoreCase(@Param("name") String name);

    /** Rows of [departmentId, count] for employees not separated. */
    @Query("""
            select e.department.id, count(e) from EmploymentDetails e
            where e.employmentStatus not in (com.company.hris.contracts.employee.EmploymentStatus.RESIGNED,
                com.company.hris.contracts.employee.EmploymentStatus.TERMINATED,
                com.company.hris.contracts.employee.EmploymentStatus.END_OF_CONTRACT,
                com.company.hris.contracts.employee.EmploymentStatus.RETIRED,
                com.company.hris.contracts.employee.EmploymentStatus.DECEASED)
            group by e.department.id
            """)
    List<Object[]> countCurrentEmployeesByDepartment();
}
