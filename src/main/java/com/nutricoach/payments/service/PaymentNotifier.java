package com.nutricoach.payments.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.notifications.entity.NotificationLog;
import com.nutricoach.notifications.service.NotificationService;
import com.nutricoach.notifications.service.PortalLinks;
import com.nutricoach.notifications.service.PushMessage;
import com.nutricoach.notifications.service.WhatsAppTemplate;
import com.nutricoach.payments.entity.ClientPayment;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/** Tells a client what is due, and a coach that a client says they paid. */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentNotifier {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    private final NotificationService notificationService;
    private final PortalLinks portalLinks;

    public void remind(Client client, ClientPayment payment) {
        String date = payment.getDueOn().format(DAY);
        notificationService.notifyClient(client,
                PushMessage.payment(date, payment.getDueOn().isBefore(LocalDate.now())),
                WhatsAppTemplate.PAYMENT_REMINDER,
                Map.of("name", client.getName(), "amount", rupees(payment.getAmountPaise()),
                        "date", date, "link", portalLinks.to("/portal/payments")));
    }

    /** {@link #remind} for when it must neither slow down nor fail what the coach is doing. */
    @Async
    public void remindInBackground(Client client, ClientPayment payment) {
        try {
            remind(client, payment);
        } catch (Exception e) {
            log.warn("PaymentNotifier: reminder failed for client={}: {}", client.getId(), e.getMessage());
        }
    }

    /** Push only: the dashboard shows it too. */
    @Async
    public void tellCoachInBackground(Client client) {
        try {
            notificationService.pushToCoach(client, PushMessage.paymentReported(client.getId(), client.getName()),
                    NotificationLog.Type.PAYMENT_REPORTED);
        } catch (Exception e) {
            log.warn("PaymentNotifier: coach alert failed for client={}: {}", client.getId(), e.getMessage());
        }
    }

    /** With Indian grouping, and paise only when there are any: 125000 paise is "₹1,250". */
    public static String rupees(long paise) {
        String whole = String.valueOf(paise / 100);
        String grouped = whole.length() <= 3 ? whole
                : whole.substring(0, whole.length() - 3).replaceAll("(?<=\\d)(?=(\\d\\d)+$)", ",")
                        + "," + whole.substring(whole.length() - 3);
        long rest = paise % 100;
        return "₹" + grouped + (rest == 0 ? "" : BigDecimal.valueOf(rest, 2).toPlainString().substring(1));
    }
}
