package com.nutricoach.notifications.service;

import com.nutricoach.common.config.PushProperties;
import com.nutricoach.common.exception.NutriCoachException;
import com.nutricoach.notifications.dto.PushDeviceResponse;
import com.nutricoach.notifications.dto.PushKeyResponse;
import com.nutricoach.notifications.dto.RegisterPushDeviceRequest;
import com.nutricoach.notifications.entity.PushDevice;
import com.nutricoach.notifications.mapper.PushDeviceMapper;
import com.nutricoach.notifications.repository.PushDeviceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The browsers and phones that get push notifications. A null {@code clientId} means the coach.
 *
 * <p>Nothing here opens a transaction around a send: that would hold a database connection for as long
 * as a push service takes to answer.
 */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(PushProperties.class)
public class PushService {

    /** More than anyone has. Every device is one more request per notification. */
    static final int MAX_DEVICES = 10;

    private final PushDeviceRepository deviceRepository;
    private final PushDeviceMapper deviceMapper;
    private final WebPushSender webPushSender;
    private final List<PushSender> senders;

    public PushKeyResponse publicKey() {
        return new PushKeyResponse(webPushSender.publicKey());
    }

    /** Safe to repeat. A device that belonged to someone else moves to whoever is signed in now. */
    public PushDeviceResponse register(UUID coachId, UUID clientId, RegisterPushDeviceRequest request) {
        boolean web = request.kind() == PushDevice.Kind.WEB;
        if (web && !WebPushSender.isValidSubscription(request.address(), request.p256dh(), request.auth())) {
            throw NutriCoachException.badRequest("This browser's notification details are not valid");
        }
        PushDevice device;
        try {
            device = save(coachId, clientId, request);
        } catch (DataIntegrityViolationException e) {
            // The same device registered twice at once. The other one is saved by now.
            device = save(coachId, clientId, request);
        }
        deviceRepository.findForPerson(coachId, clientId).stream().skip(MAX_DEVICES).forEach(this::remove);
        return deviceMapper.toResponse(device);
    }

    private PushDevice save(UUID coachId, UUID clientId, RegisterPushDeviceRequest request) {
        PushDevice device = deviceRepository.findByAddress(request.address()).orElseGet(PushDevice::new);
        device.setAddress(request.address());
        device.setKind(request.kind());
        device.setCoachId(coachId);
        device.setClientId(clientId);
        device.setP256dh(request.p256dh());
        device.setAuth(request.auth());
        device.setDeletedAt(null);
        return deviceRepository.saveAndFlush(device);
    }

    /** Turns off one of this person's devices. One that is already off, or not theirs, is a 404. */
    public void unregister(UUID coachId, UUID clientId, UUID deviceId) {
        remove(deviceRepository.findForPerson(coachId, clientId).stream()
                .filter(d -> d.getId().equals(deviceId)).findFirst()
                .orElseThrow(() -> NutriCoachException.notFound("Device not found")));
    }

    /** Sends to every device the person has. True if at least one push service accepted it. */
    public boolean send(UUID coachId, UUID clientId, PushMessage message) {
        boolean sent = false;
        for (PushDevice device : deviceRepository.findForPerson(coachId, clientId)) {
            PushSender sender = senders.stream().filter(s -> s.kind() == device.getKind()).findFirst().orElseThrow();
            switch (sender.send(device, message)) {
                case SENT -> sent = true;
                case GONE -> remove(device);
                case FAILED -> { /* logged by the sender; the next notification tries again */ }
            }
        }
        return sent;
    }

    private void remove(PushDevice device) {
        device.setDeletedAt(Instant.now());
        deviceRepository.save(device);
    }
}
