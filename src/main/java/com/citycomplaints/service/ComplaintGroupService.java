package com.citycomplaints.service;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.citycomplaints.config.RlsJdbcTemplate;
import com.citycomplaints.dto.ComplaintResponse;
import com.citycomplaints.dto.GroupResponse;

/**
 * Group management queries — mirrors Python's app/routers/groups.py.
 *
 * All queries run inside RLS-scoped transactions so a tenant only sees
 * their own groups (PostgreSQL RLS policies enforce this automatically).
 */
@Service
public class ComplaintGroupService {

    private static final Logger log = LoggerFactory.getLogger(ComplaintGroupService.class);

    private static final String LIST_GROUPS_SQL = """
        SELECT
            id, city_id, department_id, category, representative_id,
            complaint_count, status, first_reported_at, last_reported_at
        FROM complaint_groups
        WHERE (? OR status = ?)
        ORDER BY last_reported_at DESC
        LIMIT ? OFFSET ?
        """;

    private static final String GET_GROUP_SQL = """
        SELECT
            id, city_id, department_id, category, representative_id,
            complaint_count, status, first_reported_at, last_reported_at
        FROM complaint_groups
        WHERE id = ?
        """;

    private static final String GET_MEMBERS_SQL = """
        SELECT
            c.id, c.city_id, c.department_id, c.category, c.title, c.description,
            ST_Y(c.location) AS latitude, ST_X(c.location) AS longitude,
            c.address, c.photo_urls, c.group_id, c.status,
            c.submitter_email, c.created_at, c.updated_at
        FROM complaint_group_members cgm
        JOIN complaints c ON c.id = cgm.complaint_id
        WHERE cgm.group_id = ?
        ORDER BY cgm.added_at DESC
        """;

    private static final String UPDATE_GROUP_STATUS_SQL = """
        UPDATE complaint_groups SET status = ? WHERE id = ?
        RETURNING id, city_id, department_id, category, representative_id,
                  complaint_count, status, first_reported_at, last_reported_at
        """;

    private static final String CASCADE_STATUS_SQL = """
        UPDATE complaints
        SET status = ?, updated_at = NOW()
        WHERE group_id = ? AND status != 'resolved'
        """;

    private final RlsJdbcTemplate rlsTemplate;

    public ComplaintGroupService(RlsJdbcTemplate rlsTemplate) {
        this.rlsTemplate = rlsTemplate;
    }

    public List<GroupResponse> listGroups(UUID tenantId, int page, int limit, String statusFilter) {
        int offset = (page - 1) * limit;
        boolean noFilter = statusFilter == null;
        String filterVal = noFilter ? "" : statusFilter;

        log.info("groups_list tenant_id={} page={} limit={} status={}", tenantId, page, limit, statusFilter);
        return rlsTemplate.withRls(tenantId, tenantId, jdbc ->
            jdbc.query(LIST_GROUPS_SQL, GroupResponse.ROW_MAPPER,
                noFilter, filterVal, limit, offset)
        );
    }

    public GroupResponse getGroup(UUID groupId, UUID tenantId) {
        log.debug("group_fetch group_id={}", groupId);
        return rlsTemplate.withRls(tenantId, tenantId, jdbc -> {
            List<GroupResponse> groups = jdbc.query(GET_GROUP_SQL, GroupResponse.ROW_MAPPER, groupId);
            if (groups.isEmpty()) return null;

            GroupResponse group = groups.get(0);
            List<ComplaintResponse> members = jdbc.query(GET_MEMBERS_SQL,
                ComplaintResponse.ROW_MAPPER, groupId);
            group.setMembers(members);
            log.info("group_fetched group_id={} members={}", groupId, members.size());
            return group;
        });
    }

    public GroupResponse updateStatus(UUID groupId, String newStatus, UUID tenantId) {
        log.info("group_status_update group_id={} new_status={}", groupId, newStatus);
        return rlsTemplate.withRls(tenantId, tenantId, jdbc -> {
            List<GroupResponse> updated = jdbc.query(UPDATE_GROUP_STATUS_SQL,
                GroupResponse.ROW_MAPPER, newStatus, groupId);
            if (updated.isEmpty()) return null;

            int cascaded = jdbc.update(CASCADE_STATUS_SQL, newStatus, groupId);
            log.info("group_status_updated group_id={} status={} complaints_cascaded={}",
                groupId, newStatus, cascaded);
            return updated.get(0);
        });
    }
}
