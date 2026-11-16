package com.company.project.module.eventfinance.repository;

import com.company.project.module.eventfinance.entity.EventFinanceProofUpload;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EventFinanceProofUploadRepository
        extends JpaRepository<EventFinanceProofUpload, Long> {
    @Query(
            "select p.id from EventFinanceProofUpload p where p.cashContribution.id=:id and"
                + " p.state='READY' order by p.id")
    List<Long> cashProofIds(@Param("id") Long id);

    @Query(
            "select p.id from EventFinanceProofUpload p where p.expense.id=:id and p.state='READY'"
                + " order by p.id")
    List<Long> expenseProofIds(@Param("id") Long id);

    Optional<EventFinanceProofUpload> findByIdAndPlanId(Long id, Long planId);
}
