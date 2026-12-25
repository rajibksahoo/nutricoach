package com.nutricoach.client.service;

import com.nutricoach.billing.service.SubscriptionGate;
import com.nutricoach.client.dto.ClientResponse;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Adds clients from a coach's spreadsheet. Checking and importing apply the same rules. */
@Service
@RequiredArgsConstructor
public class ClientImportService {

    private static final int GROUP_NAME_MAX = 60;
    private static final Pattern INDIAN_MOBILE = Pattern.compile("(?:(?:00)?91)?0?([6-9]\\d{9})");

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
        Map<String, UUID> coachByPhone = coachByPhone(request);
        List<ImportClientsResponse.Row> rows = new ArrayList<>();
        for (ImportClientsRequest.Row raw : request.rows()) {
            CreateClientRequest client = read(raw);
            String problem = problemWith(client, coachId, coachByPhone, seen);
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
        Iterator<ClientResponse> added = clientService.addAll(checked.rows().stream()
                .filter(row -> row.problem() == null)
                .map(row -> request(row.name(), row.phone(), row.email(), row.goal())).toList(), coachId).iterator();
        List<ImportClientsResponse.Row> rows = new ArrayList<>();
        Map<String, List<UUID>> groups = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ImportClientsResponse.Row row : checked.rows()) {
            if (row.problem() != null) {
                rows.add(row);
                continue;
            }
            UUID id = added.next().id();
            row.groups().forEach(group -> groups.computeIfAbsent(group, name -> new ArrayList<>()).add(id));
            rows.add(new ImportClientsResponse.Row(row.name(), row.phone(), row.email(), row.goal(), row.groups(),
                    null, row.note(), id));
        }
        groups.forEach((name, clientIds) -> groupService.addToNamed(coachId, name, clientIds));
        return new ImportClientsResponse(checked.slotsLeft(), rows);
    }

    /** Which coach has each number in the list that is already someone's client. */
    private Map<String, UUID> coachByPhone(ImportClientsRequest request) {
        Set<String> phones = request.rows().stream().map(row -> phone(row.phone())).collect(Collectors.toSet());
        return clientRepository.findByPhoneInAndDeletedAtIsNull(phones).stream()
                .collect(Collectors.toMap(Client::getPhone, Client::getCoachId));
    }

    private String problemWith(CreateClientRequest client, UUID coachId, Map<String, UUID> coachByPhone, Set<String> seen) {
        // The same rules, and the same words, as adding a client by hand. Name first, then phone.
        Optional<String> invalid = validator.validate(client).stream()
                .sorted(Comparator.comparing(v -> v.getPropertyPath().toString()))
                .map(ConstraintViolation::getMessage).findFirst();
        if (invalid.isPresent()) return invalid.get();
        if (!seen.add(client.phone())) return "This number is in the list twice";
        UUID holder = coachByPhone.get(client.phone());
        if (holder == null) return null;
        return holder.equals(coachId) ? "Already your client" : "Already registered with another coach";
    }

    private static CreateClientRequest read(ImportClientsRequest.Row raw) {
        String email = text(raw.email());
        return request(text(raw.name()), phone(raw.phone()), email.isEmpty() ? null : email, goal(raw.goal()));
    }

    private static CreateClientRequest request(String name, String phone, String email, Client.Goal goal) {
        return new CreateClientRequest(phone, name, email, null, null, null, null, null, goal, null, null, null, null);
    }

    /**
     * "+91 98765 43210", "098765-43210", "9,876,543,210" and "9876543210.0" are the same number.
     * Anything that is not one Indian mobile number stays as it was written, so the coach can recognise it.
     */
    static String phone(String raw) {
        String written = text(raw);
        if (written.contains("/")) return written; // two numbers
        String digits = written.replaceFirst("\\.0+$", "").replaceAll("[^\\p{L}\\p{N}]", "");
        Matcher mobile = INDIAN_MOBILE.matcher(digits);
        return mobile.matches() ? mobile.group(1) : written;
    }

    /** What coaches write: "Weight loss", "fat loss", "muscle-gain", "MAINTENANCE". Null when unknown. */
    static Client.Goal goal(String raw) {
        String words = text(raw).toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", " ").strip();
        if (words.isEmpty()) return null;
        if (words.contains("loss") || words.contains("lose") || words.contains("cut")
                || words.contains("reduc") || words.contains("slim")) return Client.Goal.WEIGHT_LOSS;
        if (words.contains("muscle") || words.contains("bulk") || words.contains("strength")) return Client.Goal.MUSCLE_GAIN;
        if (words.contains("gain")) return Client.Goal.WEIGHT_GAIN;
        if (words.contains("maint")) return Client.Goal.MAINTENANCE;
        return null;
    }

    private static List<String> groups(String raw) {
        Map<String, String> names = new LinkedHashMap<>();
        for (String part : raw == null ? new String[0] : raw.split("[,;\\r\\n]")) {
            String name = text(part);
            if (name.length() > GROUP_NAME_MAX) name = name.substring(0, GROUP_NAME_MAX).strip();
            if (!name.isEmpty()) names.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
        }
        return List.copyOf(names.values());
    }

    private static String note(ImportClientsRequest.Row raw, CreateClientRequest client) {
        return client.goal() == null && !text(raw.goal()).isEmpty()
                ? "Goal left empty: \u201c" + text(raw.goal()) + "\u201d is not one we know" : null;
    }

    /**
     * Without what copying brings along unseen: text direction marks, line breaks, non-breaking spaces and
     * control characters. Joiners stay, because names in Indian scripts need them.
     */
    private static String text(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[\\u200b\\u200e\\u200f\\u202a-\\u202e\\u2060-\\u2069\\ufeff]", "")
                .replaceAll("[\\p{Z}\\p{Cc}]+", " ").strip();
    }
}
