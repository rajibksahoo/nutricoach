package com.nutricoach.messaging.service;

import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.messaging.dto.SaveReplyRequest;
import com.nutricoach.messaging.dto.SavedReplyResponse;
import com.nutricoach.messaging.entity.SavedReply;
import com.nutricoach.messaging.mapper.MessageMapper;
import com.nutricoach.messaging.repository.SavedReplyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The coach's own list of answers they send often. */
@Service
@RequiredArgsConstructor
public class SavedReplyService {

    private final SavedReplyRepository savedReplyRepository;
    private final MessageMapper messageMapper;

    @Transactional(readOnly = true)
    public List<SavedReplyResponse> list(UUID coachId) {
        return savedReplyRepository.findByCoachIdAndDeletedAtIsNullOrderByCreatedAtDesc(coachId).stream()
                .map(messageMapper::toResponse).toList();
    }

    @Transactional
    public SavedReplyResponse create(UUID coachId, SaveReplyRequest request) {
        return save(SavedReply.builder().coachId(coachId).build(), request);
    }

    @Transactional
    public SavedReplyResponse update(UUID id, UUID coachId, SaveReplyRequest request) {
        return save(require(id, coachId), request);
    }

    @Transactional
    public void delete(UUID id, UUID coachId) {
        SavedReply reply = require(id, coachId);
        reply.setDeletedAt(Instant.now());
        savedReplyRepository.save(reply);
    }

    private SavedReplyResponse save(SavedReply reply, SaveReplyRequest request) {
        reply.setContent(request.content().strip());
        return messageMapper.toResponse(savedReplyRepository.save(reply));
    }

    private SavedReply require(UUID id, UUID coachId) {
        return savedReplyRepository.findByIdAndCoachIdAndDeletedAtIsNull(id, coachId)
                .orElseThrow(() -> NutriCoachException.notFound("Saved reply not found"));
    }
}
