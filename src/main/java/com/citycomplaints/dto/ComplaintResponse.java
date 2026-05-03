package com.citycomplaints.dto;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;

import lombok.Data;

@Data
public class ComplaintResponse {

    private UUID id;
    private UUID cityId;
    private UUID departmentId;
    private String category;
    private String title;
    private String description;
    private double latitude;
    private double longitude;
    private String address;
    private List<String> photoUrls;
    private UUID groupId;
    private String status;
    private String submitterEmail;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    public static final RowMapper<ComplaintResponse> ROW_MAPPER = (rs, rowNum) -> mapRow(rs);

    public static ComplaintResponse mapRow(ResultSet rs) throws SQLException {
        ComplaintResponse r = new ComplaintResponse();
        r.id = (UUID) rs.getObject("id");
        r.cityId = (UUID) rs.getObject("city_id");
        r.departmentId = (UUID) rs.getObject("department_id");
        r.category = rs.getString("category");
        r.title = rs.getString("title");
        r.description = rs.getString("description");
        r.latitude = rs.getDouble("latitude");
        r.longitude = rs.getDouble("longitude");
        r.address = rs.getString("address");
        Array photoArray = rs.getArray("photo_urls");
        r.photoUrls = photoArray != null ? Arrays.asList((String[]) photoArray.getArray()) : List.of();
        r.groupId = (UUID) rs.getObject("group_id");
        r.status = rs.getString("status");
        r.submitterEmail = rs.getString("submitter_email");
        r.createdAt = rs.getObject("created_at", OffsetDateTime.class);
        r.updatedAt = rs.getObject("updated_at", OffsetDateTime.class);
        return r;
    }
}
