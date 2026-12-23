package com.nutricoach.notifications.dto;

/** The key a browser subscribes with. Left out when browser push is not set up on this server. */
public record PushKeyResponse(String publicKey) {}
