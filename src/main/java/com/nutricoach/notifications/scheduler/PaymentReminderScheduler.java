package com.nutricoach.notifications.scheduler;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.notifications.entity.NotificationLog;
import com.nutricoach.notifications.repository.NotificationLogRepository;
import com.nutricoach.payments.entity.ClientPayment;
import com.nutricoach.payments.repository.ClientPaymentRepository;
import com.nutricoach.payments.service.PaymentNotifier;
import com.nutricoach.payments.service.PaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Stream;

@Component
@Slf4j
@RequiredArgsConstructor
public class PaymentReminderScheduler {

    /** Days after the due date. Three reminders once it is late, then it is the coach's turn to call. */
    private static final List<Integer> DAYS = List.of(-PaymentService.FIRST_REMINDER_DAYS, 0, 3, 7, 14);

    private final ClientPaymentRepository paymentRepository;
    private final ClientRepository clientRepository;
    private final NotificationLogRepository notificationLogRepository;
    private final PaymentNotifier paymentNotifier;

    /**
     * Runs daily at 10:00 AM IST. Reminds clients of payments that are due soon, due today or overdue,
     * unless they said they paid. At most one message a day per client, about the oldest one.
     */
    @Scheduled(cron = "0 0 10 * * *", zone = "Asia/Kolkata")
    public void sendPaymentReminders() {
        LocalDate today = LocalDate.now();
        Stream<LocalDate> dueDates = DAYS.stream().map(today::minusDays);
        List<ClientPayment> due = paymentRepository
                .findByDueOnInAndRemindTrueAndPaidOnIsNullAndReportedAtIsNullAndDeletedAtIsNullOrderByDueOnAsc(
                        dueDates.toList());
        int sent = 0;
        for (ClientPayment payment : due) {
            try {
                if (remind(payment)) sent++;
            } catch (Exception e) {
                log.warn("PaymentReminderScheduler: failed for client={}: {}", payment.getClientId(), e.getMessage());
            }
        }
        log.info("PaymentReminderScheduler: {} reminder(s) sent, {} payment(s) due a reminder", sent, due.size());
    }

    private boolean remind(ClientPayment payment) {
        Client client = clientRepository
                .findByIdAndCoachIdAndDeletedAtIsNull(payment.getClientId(), payment.getCoachId()).orElse(null);
        // ONBOARDING counts: it is where every client starts, and coaches often leave them there.
        if (client == null || client.getStatus() == Client.Status.INACTIVE) return false;
        if (notificationLogRepository.wasSentSince(payment.getCoachId(), payment.getClientId(),
                NotificationLog.Type.PAYMENT_REMINDER, Instant.now().minus(20, ChronoUnit.HOURS))) return false;
        paymentNotifier.remind(client, payment);
        return true;
    }
}
