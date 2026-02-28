package com.rishik.fileuploadsystem.Repository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class DownloadRepo {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    public int getTotalCount() {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM csv_data",
                Integer.class
        );
    }

    public List<Map<String, Object>> fetchByIdRange(int fromId, int toId) {
        return jdbcTemplate.queryForList(
                "SELECT id, name, email, amount " +
                        "FROM csv_data " +
                        "WHERE id BETWEEN ? AND ? " +
                        "ORDER BY id",
                fromId, toId
        );
    }
}