package com.citycomplaints.dto;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;

import lombok.Data;

@Data
public class GroupResponse {

    private UUID id;
    private UUID cityId;
    private UUID departmentId;
    private String category;
    private UUID representativeId;
    private int complaintCount;
    private String status;
    private OffsetDateTime firstReportedAt;
    private OffsetDateTime lastReportedAt;
    private List<ComplaintResponse> members;

    public static final RowMapper<GroupResponse> ROW_MAPPER = (rs, rowNum) -> mapRow(rs);

    public static GroupResponse mapRow(ResultSet rs) throws SQLException {
        GroupResponse g = new GroupResponse();
        g.id = (UUID) rs.getObject("id");
        g.cityId = (UUID) rs.getObject("city_id");
        g.departmentId = (UUID) rs.getObject("department_id");
        g.category = rs.getString("category");
        g.representativeId = (UUID) rs.getObject("representative_id");
        g.complaintCount = rs.getInt("complaint_count");
        g.status = rs.getString("status");
        g.firstReportedAt = rs.getObject("first_reported_at", OffsetDateTime.class);
        g.lastReportedAt = rs.getObject("last_reported_at", OffsetDateTime.class);
        return g;
    }
}
