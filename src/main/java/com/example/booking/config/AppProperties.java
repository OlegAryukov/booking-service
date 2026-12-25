package com.example.booking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String webhookUrl,
        String timezone,
        int slotHorizonDays,
        int retentionDays
) {}
