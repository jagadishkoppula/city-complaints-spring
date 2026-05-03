package com.citycomplaints.domain;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import lombok.Data;

@Data
public class Complaint {

    private UUID id;
    private UUID cityId;
    private UUID departmentId;
    private String category;
    private String title;
    private String description;
    private double latitude;
    private double longitude;
    private long h3Cell;
    private String address;
    private List<String> photoUrls;
    private UUID groupId;
    private String status;
    private String submitterEmail;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
