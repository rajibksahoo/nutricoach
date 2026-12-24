package com.nutricoach.client.service;

import com.nutricoach.billing.service.SubscriptionGate;
import com.nutricoach.client.dto.CreateClientRequest;
import com.nutricoach.client.dto.ImportClientsRequest;
import com.nutricoach.client.dto.ImportClientsResponse;
import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Adds clients from a coach's spreadsheet. Checking and importing apply the same rules. */
@Service
@RequiredArgsConstructor
public class ClientImportService {

    private static final int GROUP_NAME_MAX = 60;

    private final ClientRepository clientRepository;
    private final ClientService clientService;
    private final ClientGroupService groupService;
    private final SubscriptionGate subscriptionGate;
    private final Validator validator;

    @Transactional(readOnly = true)
    public ImportClientsResponse check(UUID coachId, ImportClientsRequest request) {
        int slots = subscriptionGate.clientSlotsLeft(coachId);
        int free = slots;
        Set<String> seen = new HashSet<>();
        List<ImportClientsResponse.Row> rows = new ArrayList<>();
        for (ImportClientsRequest.Row raw : request.rows()) {
            CreateClientRequest client = read(raw);
            String problem = problemWith(client, coachId, seen);
            if (problem == null && free-- <= 0) problem = "Your plan has no room for more clients";
            rows.add(new ImportClientsResponse.Row(client.name(), client.phone(), client.email(), client.goal(),
                    groups(raw.groups()), problem, note(raw, client), null));
        }
        return new ImportClientsResponse(slots == Integer.MAX_VALUE ? -1 : slots, rows);
    }

    /** Adds the rows without a problem and reports the rest. */
    @Transactional
    public ImportClientsResponse run(UUID coachId, ImportClientsRequest request) {
        ImportClientsResponse checked = check(coachId, request);
        List<ImportClientsResponse.Row> rows = new ArrayList<>();
        for (ImportClientsResponse.Row row : checked.rows()) {
            if (row.problem() != null) {
                rows.add(row);
                continue;
            }
            UUID id = clientService.create(request(row.name(), row.phone(), row.email(), row.goal()), coachId).id();
            row.groups().forEach(group -> groupService.addToNamed(coachId, group, id));
            rows.add(new ImportClientsResponse.Row(row.name(), row.phone(), row.email(), row.goal(), row.groups(),
                    null, row.note(), id));
        }
        return new ImportClientsResponse(checked.slotsLeft(), rows);
    }

    private String problemWith(CreateClientRequest client, UUID coachId, Set<String> seen) {
        // The same rules, and the same words, as adding a client by hand. Name first, then phone.
        Optional<String> invalid = validator.validate(client).stream()
                .sorted(Comparator.comparing(v -> v.getPropertyPath().toString()))
                .map(ConstraintViolation::getMessage).findFirst();
        if (invalid.isPresent()) return invalid.get();
        if (!seen.add(client.phone())) return "This number is in the list twice";
        if (clientRepository.existsByCoachIdAndPhoneAndDeletedAtIsNull(coachId, client.phone())) {
            return "Already your client";
        }
        if (clientRepository.existsByPhoneAndDeletedAtIsNull(client.phone())) {
            return "Already registered with another coach";
        }
        return null;
    }

    private static CreateClientRequest read(ImportClientsRequest.Row raw) {
        String email = text(raw.email());
        return request(text(raw.name()), phone(raw.phone()), email.isEmpty() ? null : email, goal(raw.goal()));
    }

    private static CreateClientRequest request(String name, String phone, String email, Client.Goal goal) {
        return new CreateClientRequest(phone, name, email, null, null, null, null, null, goal, null, null, null, null);
    }

    /** "+91 98765 43210", "098765-43210" and "9876543210" are the same number. */
    static String phone(String raw) {
        String digits = text(raw).replaceAll("[\\s().+-]", "");
        if (digits.length() == 12 && digits.startsWith("91")) return digits.substring(2);
        if (digits.length() == 11 && digits.startsWith("0")) return digits.substring(1);
        return digits;
    }

    /** What coaches write: "Weight loss", "fat loss", "muscle-gain", "MAINTENANCE". Null when unknown. */
    static Client.Goal goal(String raw) {
        String words = text(raw).toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", " ").strip();
        if (words.isEmpty()) return null;
        if (words.contains("loss") || words.contains("lose") || words.contains("cut")) return Client.Goal.WEIGHT_LOSS;
        if (words.contains("muscle") || words.contains("bulk") || words.contains("strength")) return Client.Goal.MUSCLE_GAIN;
        if (words.contains("gain")) return Client.Goal.WEIGHT_GAIN;
        if (words.contains("maint")) return Client.Goal.MAINTENANCE;
        return null;
    }

    private static List<String> groups(String raw) {
        Map<String, String> names = new LinkedHashMap<>();
        for (String part : text(raw).split("[,;]")) {
            String name = part.strip();
            if (name.length() > GROUP_NAME_MAX) name = name.substring(0, GROUP_NAME_MAX).strip();
            if (!name.isEmpty()) names.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
        }
        return List.copyOf(names.values());
    }

    private static String note(ImportClientsRequest.Row raw, CreateClientRequest client) {
        return client.goal() == null && !text(raw.goal()).isEmpty()
                ? "Goal left empty: \u201c" + text(raw.goal()) + "\u201d is not one we know" : null;
    }

    private static String text(String raw) {
        return raw == null ? "" : raw.strip();
    }
}
