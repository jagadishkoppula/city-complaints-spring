package com.citycomplaints.domain;

import java.util.UUID;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TenantContext {

    private UUID cityId;
    private UUID departmentId;
    private String sub;
    private long expiration;

    public boolean isExpired() {
        return System.currentTimeMillis() > expiration;
    }
}
