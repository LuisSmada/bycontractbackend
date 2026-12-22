package com.beyond.bycontract.support.application.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record SupportMessageResponse(UUID id, LocalDateTime receivedAt) {
}
