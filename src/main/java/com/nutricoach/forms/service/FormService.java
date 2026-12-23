package com.nutricoach.forms.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.forms.dto.FormResponse;
import com.nutricoach.forms.dto.SaveFormRequest;
import com.nutricoach.forms.entity.Form;
import com.nutricoach.forms.entity.FormQuestion;
import com.nutricoach.forms.repository.FormRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The coach's own forms. What clients do with them is in {@link ClientFormService}. */
@Service
@RequiredArgsConstructor
public class FormService {

    private final FormRepository formRepository;
    private final FormMapper formMapper;

    @Transactional(readOnly = true)
    public List<FormResponse> list(UUID coachId) {
        return formRepository.findByCoachIdAndDeletedAtIsNullOrderByNameAsc(coachId)
                .stream().map(formMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public FormResponse get(UUID id, UUID coachId) {
        return formMapper.toResponse(require(id, coachId));
    }

    @Transactional
    public FormResponse create(UUID coachId, SaveFormRequest req) {
        return formMapper.toResponse(save(Form.builder().coachId(coachId).type(req.type()).build(), req));
    }

    @Transactional
    public FormResponse update(UUID id, UUID coachId, SaveFormRequest req) {
        Form form = require(id, coachId);
        if (form.getType() != req.type()) {
            throw NutriCoachException.badRequest("The type of a form can't be changed. Create a new form instead.");
        }
        return formMapper.toResponse(save(form, req));
    }

    /** Clients keep what they were already sent, and their answers. */
    @Transactional
    public void delete(UUID id, UUID coachId) {
        Form form = require(id, coachId);
        form.setDeletedAt(Instant.now());
        formRepository.save(form);
    }

    private Form save(Form form, SaveFormRequest req) {
        if (req.automatic() && req.type() == Form.Type.CHECK_IN) {
            // Only one check-in form can be the usual one, so this takes over from the last.
            formRepository.findByCoachIdAndTypeAndAutomaticTrueAndDeletedAtIsNull(form.getCoachId(), Form.Type.CHECK_IN)
                    .stream().filter(other -> !other.getId().equals(form.getId()))
                    .forEach(other -> other.setAutomatic(false));
            formRepository.flush();
        }
        form.setName(req.name().strip());
        form.setDescription(StringUtils.hasText(req.description()) ? req.description().strip() : null);
        form.setQuestions(prepare(req.questions()));
        form.setAutomatic(req.automatic());
        return formRepository.saveAndFlush(form);
    }

    /** Gives new questions an id and drops settings that do not belong to the question's type. */
    private static List<FormQuestion> prepare(List<FormQuestion> questions) {
        Set<String> ids = new HashSet<>();
        return questions.stream().map(q -> {
            boolean choice = q.type() == FormQuestion.Type.SINGLE_CHOICE || q.type() == FormQuestion.Type.MULTI_CHOICE;
            List<String> options = !choice || q.options() == null ? null
                    : q.options().stream().map(String::strip).distinct().toList();
            if (choice && (options == null || options.size() < 2)) {
                throw NutriCoachException.badRequest("Add at least two choices to: " + q.label());
            }
            String id = StringUtils.hasText(q.id()) && q.id().length() <= 36 && ids.add(q.id())
                    ? q.id() : UUID.randomUUID().toString();
            return new FormQuestion(id, q.type(), q.label().strip(), q.required(), options,
                    q.alertOnYes() && q.type() == FormQuestion.Type.YES_NO);
        }).toList();
    }

    private Form require(UUID id, UUID coachId) {
        return formRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Form not found"));
    }
}
