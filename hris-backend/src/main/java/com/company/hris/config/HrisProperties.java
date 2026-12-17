package com.company.hris.config;

import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("hris")
public record HrisProperties(ZoneId timezone) {

    public HrisProperties {
        if (timezone == null) {
            timezone = ZoneId.of("Asia/Manila");
        }
    }
}
