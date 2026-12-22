package com.nutricoach.billing.repository;

import com.nutricoach.billing.entity.Invoice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

    List<Invoice> findByCoachIdOrderByInvoiceDateDesc(UUID coachId);

    Optional<Invoice> findByRazorpayPaymentId(String razorpayPaymentId);

    /**
     * Claims the next invoice number for a year. Deliberately global rather than
     * per coach: we are the seller on every one of these invoices. The row lock is
     * held until the caller commits, so numbers stay consecutive under concurrency.
     */
    @Query(value = """
            INSERT INTO invoice_counters (invoice_year, last_number) VALUES (:year, 1)
            ON CONFLICT (invoice_year) DO UPDATE SET last_number = invoice_counters.last_number + 1
            RETURNING last_number
            """, nativeQuery = true)
    int nextInvoiceNumber(@Param("year") int year);
}
