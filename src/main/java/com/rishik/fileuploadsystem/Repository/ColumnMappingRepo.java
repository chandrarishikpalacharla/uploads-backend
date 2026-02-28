package com.rishik.fileuploadsystem.Repository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class ColumnMappingRepo {

    @Autowired
    private JdbcTemplate jdbcTemplate;


    // Get mappings for a specific table
    // Returns { csvColumn → dbColumn }
    public Map<String, String> getMappings(String dbTable) {

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT csv_column, db_column " +
                        "FROM column_mapping " +
                        "WHERE db_table = ? " +
                        "ORDER BY id",
                dbTable
        );

        // LinkedHashMap — maintains insertion order
        Map<String, String> mapping = new LinkedHashMap<>();

        for (Map<String, Object> row : rows) {
            mapping.put(
                    (String) row.get("csv_column"),
                    (String) row.get("db_column")
            );
        }

        return mapping;
    }
}
