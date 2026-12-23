package com.nutricoach.notifications.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Links into the client portal for WhatsApp messages. */
@Component
public class PortalLinks {

    private final String portalUrl;

    public PortalLinks(@Value("${app.portal-url:}") String portalUrl) {
        this.portalUrl = portalUrl;
    }

    /** Reads "the app" when no portal URL is configured, so the sentence around it still makes sense. */
    public String to(String path) {
        return StringUtils.hasText(portalUrl) ? portalUrl.replaceAll("/+$", "") + path : "the app";
    }
}
