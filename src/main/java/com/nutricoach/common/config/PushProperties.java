package com.nutricoach.common.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.push")
@Getter
@Setter
public class PushProperties {

    private String vapidPublicKey = "";
    private String vapidPrivateKey = "";
    private String vapidSubject = "";
    private String firebaseServiceAccount = "";
}
