package com.nutricoach.payments.repository;

import com.nutricoach.payments.entity.ClientPayment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClientPaymentRepository extends JpaRepository<ClientPayment, UUID> {

    List<ClientPayment> findByCoachIdAndPaidOnIsNullAndDeletedAtIsNullOrderByDueOnAsc(UUID coachId);

    List<ClientPayment> findByCoachIdAndClientIdAndDeletedAtIsNullOrderByDueOnDesc(UUID coachId, UUID clientId);

    /** For changing one. Locked, so marking it paid twice at once can't create two renewals. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ClientPayment p WHERE p.id = :id AND p.coachId = :coachId AND p.deletedAt IS NULL")
    Optional<ClientPayment> findForUpdate(UUID id, UUID coachId);

    Optional<ClientPayment> findByPreviousIdAndCoachIdAndDeletedAtIsNull(UUID previousId, UUID coachId);

    @Query("""
        SELECT COALESCE(SUM(p.amountPaise), 0) FROM ClientPayment p
        WHERE p.coachId = :coachId AND p.deletedAt IS NULL AND p.paidOn BETWEEN :from AND :to
        """)
    long sumPaid(UUID coachId, LocalDate from, LocalDate to);

    /** Open ones of every coach that the client has not said they paid. Only for the reminder job. */
    List<ClientPayment> findByDueOnInAndRemindTrueAndPaidOnIsNullAndReportedAtIsNullAndDeletedAtIsNullOrderByDueOnAsc(
            Collection<LocalDate> dueOn);
}
