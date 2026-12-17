package com.company.hris.employee.infrastructure;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.company.hris.employee.domain.Position;

public interface PositionRepository extends JpaRepository<Position, UUID> {

    @Query("""
            select p from Position p join fetch p.department d
            where (:departmentId is null or d.id = :departmentId)
            order by d.name, p.title
            """)
    List<Position> search(@Param("departmentId") UUID departmentId);

    @Query("""
            select count(p) > 0 from Position p
            where p.department.id = :departmentId and lower(p.title) = lower(:title)
              and (:excludeId is null or p.id <> :excludeId)
            """)
    boolean existsTitleInDepartment(@Param("departmentId") UUID departmentId, @Param("title") String title,
                                    @Param("excludeId") UUID excludeId);

    /** Rows of [positionId, count] for employees not separated. */
    @Query("""
            select e.position.id, count(e) from EmploymentDetails e
            where e.employmentStatus not in (com.company.hris.contracts.employee.EmploymentStatus.RESIGNED,
                com.company.hris.contracts.employee.EmploymentStatus.TERMINATED,
                com.company.hris.contracts.employee.EmploymentStatus.END_OF_CONTRACT,
                com.company.hris.contracts.employee.EmploymentStatus.RETIRED,
                com.company.hris.contracts.employee.EmploymentStatus.DECEASED)
            group by e.position.id
            """)
    List<Object[]> countCurrentEmployeesByPosition();
}
