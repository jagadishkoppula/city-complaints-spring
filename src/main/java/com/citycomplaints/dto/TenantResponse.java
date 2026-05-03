package com.citycomplaints.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TenantResponse {

    private UUID id;
    private String city;
    private String department;
    private String webhookUrl;
    private OffsetDateTime createdAt;
}
