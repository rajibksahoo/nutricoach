package com.nutricoach.forms.service;

import com.nutricoach.client.entity.Client;
import com.nutricoach.client.repository.ClientRepository;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.forms.dto.AnswerRequest;
import com.nutricoach.forms.dto.CheckInQuestionsResponse;
import com.nutricoach.forms.dto.ClientFormResponse;
import com.nutricoach.forms.dto.ClientFormsResponse;
import com.nutricoach.forms.dto.SendFormResponse;
import com.nutricoach.forms.entity.ClientForm;
import com.nutricoach.forms.entity.Form;
import com.nutricoach.forms.repository.ClientFormRepository;
import com.nutricoach.forms.repository.FormRepository;
import com.nutricoach.notifications.service.NotificationService;
import com.nutricoach.notifications.service.PortalLinks;
import com.nutricoach.notifications.service.PushMessage;
import com.nutricoach.notifications.service.WhatsAppTemplate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Questionnaires sent to clients, and which questions a client gets in their check-in. */
@Service
@RequiredArgsConstructor
public class ClientFormService {

    private final FormRepository formRepository;
    private final ClientFormRepository clientFormRepository;
    private final ClientRepository clientRepository;
    private final NotificationService notificationService;
    private final PortalLinks portalLinks;
    private final FormMapper formMapper;

    /** Sends a questionnaire and tells each client on WhatsApp. */
    @Transactional
    public SendFormResponse send(UUID formId, UUID coachId, List<UUID> clientIds) {
        Form form = requireForm(formId, coachId, Form.Type.QUESTIONNAIRE);
        List<UUID> chosen = clientIds.stream().distinct().toList();
        List<Client> clients = chosen.stream().map(id -> requireClient(id, coachId))
                .filter(c -> !clientFormRepository
                        .existsByClientIdAndCoachIdAndFormIdAndSubmittedAtIsNullAndDeletedAtIsNull(c.getId(), coachId, formId))
                .toList();
        clients.forEach(client -> {
            clientFormRepository.save(copyFor(client, form));
            notificationService.notifyClientInBackground(client, PushMessage.FORM, WhatsAppTemplate.FORM_REQUEST,
                    Map.of("name", client.getName(), "link", portalLinks.to("/portal/home")));
        });
        return new SendFormResponse(clients.size(), chosen.size() - clients.size());
    }

    /** Gives clients who were just added the coach's intake forms. The portal invite is their notification. */
    @Transactional
    public void sendIntakeForms(UUID coachId, List<Client> clients) {
        List<Form> forms = formRepository.findByCoachIdAndTypeAndAutomaticTrueAndDeletedAtIsNull(
                coachId, Form.Type.QUESTIONNAIRE);
        clientFormRepository.saveAll(clients.stream()
                .flatMap(client -> forms.stream().map(form -> copyFor(client, form))).toList());
    }

    @Transactional(readOnly = true)
    public ClientFormsResponse getForCoach(UUID clientId, UUID coachId) {
        Client client = requireClient(clientId, coachId);
        return new ClientFormsResponse(ownCheckInForm(client) == null ? null : client.getCheckInFormId(),
                list(clientId, coachId));
    }

    /** Takes back a questionnaire the client has not filled in, or removes one they have. */
    @Transactional
    public void remove(UUID id, UUID clientId, UUID coachId) {
        ClientForm form = require(id, clientId, coachId);
        form.setDeletedAt(Instant.now());
        clientFormRepository.save(form);
    }

    @Transactional
    public void setCheckInForm(UUID clientId, UUID coachId, UUID formId) {
        Client client = requireClient(clientId, coachId);
        if (formId != null) requireForm(formId, coachId, Form.Type.CHECK_IN);
        client.setCheckInFormId(formId);
        clientRepository.save(client);
    }

    @Transactional(readOnly = true)
    public List<ClientFormResponse> list(UUID clientId, UUID coachId) {
        return clientFormRepository
                .findByClientIdAndCoachIdAndDeletedAtIsNullOrderByCreatedAtDesc(clientId, coachId)
                .stream().map(formMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public ClientFormResponse get(UUID id, UUID clientId, UUID coachId) {
        return formMapper.toResponse(require(id, clientId, coachId));
    }

    @Transactional
    public ClientFormResponse submit(UUID id, UUID clientId, UUID coachId, List<AnswerRequest> answers) {
        ClientForm form = require(id, clientId, coachId);
        if (form.getSubmittedAt() != null) {
            throw NutriCoachException.conflict("You have already filled in this form");
        }
        form.setAnswers(FormAnswers.check(form.getQuestions(), answers));
        form.setSubmittedAt(Instant.now());
        return formMapper.toResponse(clientFormRepository.save(form));
    }

    /** The client's own check-in form if the coach picked one, otherwise the coach's usual one. */
    @Transactional(readOnly = true)
    public CheckInQuestionsResponse checkInQuestions(UUID clientId, UUID coachId) {
        Form form = ownCheckInForm(requireClient(clientId, coachId));
        if (form == null) {
            form = formRepository.findByCoachIdAndTypeAndAutomaticTrueAndDeletedAtIsNull(coachId, Form.Type.CHECK_IN)
                    .stream().findFirst().orElse(null);
        }
        return form == null ? new CheckInQuestionsResponse(null, List.of())
                : new CheckInQuestionsResponse(form.getDescription(), form.getQuestions());
    }

    /** Null when none was picked, or the one picked was deleted since. */
    private Form ownCheckInForm(Client client) {
        return client.getCheckInFormId() == null ? null : formRepository
                .findByIdAndCoachIdAndDeletedAtIsNull(client.getCheckInFormId(), client.getCoachId()).orElse(null);
    }

    private static ClientForm copyFor(Client client, Form form) {
        return ClientForm.builder()
                .coachId(client.getCoachId())
                .clientId(client.getId())
                .formId(form.getId())
                .name(form.getName())
                .description(form.getDescription())
                .questions(form.getQuestions())
                .build();
    }

    private ClientForm require(UUID id, UUID clientId, UUID coachId) {
        return clientFormRepository.findByIdAndClientIdAndCoachIdAndDeletedAtIsNull(id, clientId, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Form not found"));
    }

    private Form requireForm(UUID id, UUID coachId, Form.Type type) {
        return formRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId)
                .filter(f -> f.getType() == type)
                .orElseThrow(() -> NutriCoachException.notFound("Form not found"));
    }

    private Client requireClient(UUID id, UUID coachId) {
        return clientRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Client not found"));
    }
}
