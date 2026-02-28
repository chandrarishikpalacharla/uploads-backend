package com.rishik.fileuploadsystem.Repository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class FileUploadRepo {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static final int MAX_ROWS_PER_QUERY = 1_000;


    // ── Dynamic batch insert — works with any columns ─────────────
    public void dynamicBatchInsert(String tableName,
                                   List<Map<String, Object>> batch) {

        if (batch == null || batch.isEmpty()) return;

        for (int i = 0; i < batch.size(); i += MAX_ROWS_PER_QUERY) {

            List<Map<String, Object>> chunk =
                    batch.subList(i,
                            Math.min(i + MAX_ROWS_PER_QUERY, batch.size()));

            insertChunk(tableName, chunk);
        }
    }


    private void insertChunk(String tableName,
                             List<Map<String, Object>> chunk) {

        // Get column names from first record
        List<String> columns =
                new ArrayList<>(chunk.get(0).keySet());

        // Build SQL
        StringBuilder sql = new StringBuilder("INSERT INTO ")
                .append(tableName)
                .append(" (")
                .append(String.join(", ", columns))
                .append(") VALUES ");

        String placeholder = "(" +
                String.join(", ",
                        Collections.nCopies(columns.size(), "?"))
                + ")";

        for (int i = 0; i < chunk.size(); i++) {
            sql.append(placeholder);
            if (i < chunk.size() - 1) sql.append(",");
        }

        // Flatten values
        List<Object> params = new ArrayList<>();
        for (Map<String, Object> record : chunk) {
            for (String col : columns) {
                params.add(record.get(col));
            }
        }

        jdbcTemplate.update(sql.toString(), params.toArray());
    }
}