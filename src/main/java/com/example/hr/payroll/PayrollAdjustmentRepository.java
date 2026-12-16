package com.example.hr.payroll;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface PayrollAdjustmentRepository extends JpaRepository<PayrollAdjustment, UUID> {

    @Query("""
            select a from PayrollAdjustment a
              join fetch a.employee e
             where a.year = :year and a.month = :month
             order by a.createdAt desc
            """)
    List<PayrollAdjustment> findByPeriod(@Param("year") int year, @Param("month") int month);

    @Query("""
            select a from PayrollAdjustment a
              join fetch a.employee e
             where a.year = :year and a.month = :month and e.id = :employeeId
             order by a.createdAt desc
            """)
    List<PayrollAdjustment> findByPeriodAndEmployee(@Param("year") int year,
                                                    @Param("month") int month,
                                                    @Param("employeeId") UUID employeeId);

    @Query("""
            select a from PayrollAdjustment a
             where a.year = :year
               and a.month = :month
               and a.employee.id in :employeeIds
             order by a.createdAt asc, a.id asc
            """)
    List<PayrollAdjustment> findByPeriodAndEmployeeIds(@Param("year") int year,
                                                       @Param("month") int month,
                                                       @Param("employeeIds") Collection<UUID> employeeIds);
}
