package com.nutricoach.payments.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.coach.entity.Coach;
import com.nutricoach.coach.repository.CoachRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.payments.dto.MyPaymentsResponse;
import com.nutricoach.payments.dto.PaymentResponse;
import com.nutricoach.payments.dto.PaymentsOverviewResponse;
import com.nutricoach.payments.dto.SavePaymentRequest;
import com.nutricoach.payments.entity.ClientPayment;
import com.nutricoach.payments.mapper.PaymentMapper;
import com.nutricoach.payments.repository.ClientPaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What clients owe their coach. The money goes straight to the coach's UPI ID, so nothing here moves or
 * checks it: the client can say they paid, and the coach confirms.
 */
@Service
@RequiredArgsConstructor
public class PaymentService {

    /** A new payment due this soon is announced at once; the reminder job starts at the same distance. */
    public static final int FIRST_REMINDER_DAYS = 3;

    private final ClientPaymentRepository paymentRepository;
    private final ClientRepository clientRepository;
    private final CoachRepository coachRepository;
    private final PaymentMapper paymentMapper;
    private final PaymentNotifier paymentNotifier;

    // ── Coach ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public PaymentsOverviewResponse overview(UUID coachId) {
        Map<UUID, Client> clients = clientRepository.findByCoachIdAndDeletedAtIsNull(coachId).stream()
                .collect(Collectors.toMap(Client::getId, Function.identity()));
        LocalDate today = LocalDate.now();
        return new PaymentsOverviewResponse(
                requireCoach(coachId).getUpiId(),
                paymentRepository.sumPaid(coachId, today.withDayOfMonth(1), today.withDayOfMonth(today.lengthOfMonth())),
                paymentRepository.findByCoachIdAndPaidOnIsNullAndDeletedAtIsNullOrderByDueOnAsc(coachId).stream()
                        .filter(p -> clients.containsKey(p.getClientId()))
                        .map(p -> paymentMapper.toResponse(p, clients.get(p.getClientId()).getName()))
                        .toList());
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> forClient(UUID clientId, UUID coachId) {
        Client client = requireClient(clientId, coachId);
        return sorted(coachId, clientId).stream().map(p -> paymentMapper.toResponse(p, client.getName())).toList();
    }

    @Transactional
    public PaymentResponse create(UUID clientId, UUID coachId, SavePaymentRequest req) {
        Client client = requireClient(clientId, coachId);
        ClientPayment payment = save(ClientPayment.builder().coachId(coachId).clientId(clientId).build(), req);
        if (payment.isRemind() && client.getStatus() != Client.Status.INACTIVE
                && !payment.getDueOn().isAfter(LocalDate.now().plusDays(FIRST_REMINDER_DAYS))) {
            paymentNotifier.remindInBackground(client, payment);
        }
        return paymentMapper.toResponse(payment, client.getName());
    }

    @Transactional
    public PaymentResponse update(UUID id, UUID coachId, SavePaymentRequest req) {
        return respond(save(requireOpen(id, coachId), req));
    }

    /** Removing the open payment of a repeating package also ends the renewals. */
    @Transactional
    public void delete(UUID id, UUID coachId) {
        ClientPayment payment = requireOpen(id, coachId);
        payment.setDeletedAt(Instant.now());
        paymentRepository.save(payment);
    }

    /** Confirms the money arrived. A repeating payment gets its next one right away. */
    @Transactional
    public PaymentResponse markPaid(UUID id, UUID coachId, LocalDate paidOn) {
        ClientPayment payment = requireOpen(id, coachId);
        payment.setPaidOn(paidOn);
        paymentRepository.save(payment);
        if (payment.getRepeatMonths() != null) paymentRepository.save(payment.renewal());
        return respond(payment);
    }

    /** For a slip: opens it again and takes back the renewal it created. */
    @Transactional
    public PaymentResponse undoPaid(UUID id, UUID coachId) {
        ClientPayment payment = require(id, coachId);
        if (payment.getPaidOn() == null) throw NutriCoachException.conflict("This payment is not marked as paid");
        paymentRepository.findByPreviousIdAndCoachIdAndDeletedAtIsNull(id, coachId).ifPresent(next -> {
            if (next.getPaidOn() != null) {
                throw NutriCoachException.conflict("The next payment is already marked as paid. Undo that one first.");
            }
            next.setDeletedAt(Instant.now());
            paymentRepository.save(next);
        });
        payment.setPaidOn(null);
        return respond(paymentRepository.save(payment));
    }

    /** The client said they paid, but it never arrived. Reminders start again. */
    @Transactional
    public PaymentResponse clearReport(UUID id, UUID coachId) {
        ClientPayment payment = requireOpen(id, coachId);
        payment.setReportedAt(null);
        return respond(paymentRepository.save(payment));
    }

    // ── Client ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public MyPaymentsResponse mine(UUID clientId, UUID coachId) {
        requireClient(clientId, coachId);
        Coach coach = requireCoach(coachId);
        String payee = StringUtils.hasText(coach.getBusinessName()) ? coach.getBusinessName() : coach.getName();
        return new MyPaymentsResponse(payee, coach.getUpiId(), sorted(coachId, clientId).stream()
                .map(p -> paymentMapper.toMyPayment(p, p.getPaidOn() != null || coach.getUpiId() == null ? null
                        : UpiLink.to(coach.getUpiId(), payee, p.getAmountPaise(), p.getName())))
                .toList());
    }

    /** The client says they paid. Safe to repeat; the coach is told once. */
    @Transactional
    public void report(UUID id, UUID clientId, UUID coachId) {
        Client client = requireClient(clientId, coachId);
        ClientPayment payment = paymentRepository.findForUpdate(id, coachId)
                .filter(p -> p.getClientId().equals(clientId))
                .orElseThrow(PaymentService::notFound);
        if (payment.getPaidOn() != null || payment.getReportedAt() != null) return;
        payment.setReportedAt(Instant.now());
        paymentRepository.save(payment);
        paymentNotifier.tellCoachInBackground(client);
    }

    // ─────────────────────────────────────────────────────────────────────

    private ClientPayment save(ClientPayment payment, SavePaymentRequest req) {
        // Otherwise saving a payment that a short month moved to the 28th would keep it there.
        if (!req.dueOn().equals(payment.getDueOn())) payment.setRenewalDay(req.dueOn().getDayOfMonth());
        payment.setName(req.name().strip());
        payment.setAmountPaise(req.amountPaise());
        payment.setDueOn(req.dueOn());
        payment.setRepeatMonths(req.repeatMonths());
        payment.setRemind(req.remind());
        return paymentRepository.save(payment);
    }

    /** Open ones first by due date, then paid ones, latest first. */
    private List<ClientPayment> sorted(UUID coachId, UUID clientId) {
        List<ClientPayment> all = paymentRepository
                .findByCoachIdAndClientIdAndDeletedAtIsNullOrderByDueOnDesc(coachId, clientId);
        return Stream.concat(
                all.stream().filter(p -> p.getPaidOn() == null).sorted(Comparator.comparing(ClientPayment::getDueOn)),
                all.stream().filter(p -> p.getPaidOn() != null)
                        .sorted(Comparator.comparing(ClientPayment::getPaidOn).reversed())).toList();
    }

    private PaymentResponse respond(ClientPayment payment) {
        return paymentMapper.toResponse(payment, requireClient(payment.getClientId(), payment.getCoachId()).getName());
    }

    private ClientPayment require(UUID id, UUID coachId) {
        return paymentRepository.findForUpdate(id, coachId).orElseThrow(PaymentService::notFound);
    }

    private ClientPayment requireOpen(UUID id, UUID coachId) {
        ClientPayment payment = require(id, coachId);
        if (payment.getPaidOn() != null) {
            throw NutriCoachException.conflict("This payment is already marked as paid");
        }
        return payment;
    }

    private Client requireClient(UUID clientId, UUID coachId) {
        return clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Client not found"));
    }

    private Coach requireCoach(UUID coachId) {
        return coachRepository.findById(coachId).orElseThrow(() -> NutriCoachException.notFound("Coach not found"));
    }

    private static NutriCoachException notFound() {
        return NutriCoachException.notFound("Payment not found");
    }
}
