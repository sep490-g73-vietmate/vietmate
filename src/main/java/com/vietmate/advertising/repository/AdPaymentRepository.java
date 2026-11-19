package com.vietmate.advertising.repository;

import com.vietmate.advertising.entity.AdPayment;
import com.vietmate.advertising.entity.AdEnums;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface AdPaymentRepository extends JpaRepository<AdPayment, Long> {

    /** UC143: the payments reported for the partner's statements, newest first. */
    List<AdPayment> findByStatementIdInOrderByIdDesc(Collection<Long> statementIds);

    /** UC142 / NFR-REL-04: a statement with a payment still waiting for the Admin cannot be reported again. */
    boolean existsByStatementIdAndStatus(Long statementId, AdEnums.PaymentStatus status);

    boolean existsByBankReferenceIgnoreCase(String bankReference);
}
