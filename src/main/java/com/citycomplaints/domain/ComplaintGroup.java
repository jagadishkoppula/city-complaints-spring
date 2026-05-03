package com.citycomplaints.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

import lombok.Data;

@Data
public class ComplaintGroup {

    private UUID id;
    private UUID cityId;
    private UUID departmentId;
    private String category;
    private UUID representativeId;
    private int complaintCount;
    private String status;
    private OffsetDateTime firstReportedAt;
    private OffsetDateTime lastReportedAt;
}
