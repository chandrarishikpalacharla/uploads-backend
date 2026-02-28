package com.rishik.fileuploadsystem.Repository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class CheckpointRepo {

    @Autowired
    private JdbcTemplate jdbcTemplate;


    // Save or update checkpoint for a specific worker
    public void saveWorkerCheckpoint(String filename,
                                     int workerId,
                                     int lastId,
                                     String status) {
        jdbcTemplate.update(
                "INSERT INTO upload_checkpoint " +
                        "(filename, worker_id, last_id, status) " +
                        "VALUES (?, ?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE last_id=?, status=?",
                filename, workerId, lastId, status,
                lastId, status
        );
    }


    public boolean fileExists(String filename) {
        Integer count= jdbcTemplate.queryForObject("SELECT count(*) FROM upload_checkpoint WHERE filename = ?", Integer.class, filename);
        return count!=null && count>0;
    }


    // Get last inserted ID for a specific worker
    public int getWorkerCheckpoint(String filename, int workerId) {
        try {
            Integer result = jdbcTemplate.queryForObject(
                    "SELECT last_id FROM upload_checkpoint " +
                            "WHERE filename=? AND worker_id=?",
                    Integer.class,
                    filename, workerId
            );
            return result != null ? result : 0;
        } catch (Exception e) {
            return 0; // no checkpoint — start from beginning
        }
    }


    // Mark all workers as completed
    public void markAllCompleted(String filename) {
        jdbcTemplate.update(
                "UPDATE upload_checkpoint SET status='COMPLETED' " +
                        "WHERE filename=?",
                filename
        );
    }


    // Delete checkpoint after full upload (optional cleanup)
    public void deleteCheckpoint(String filename) {
        jdbcTemplate.update(
                "DELETE FROM upload_checkpoint WHERE filename=?",
                filename
        );
    }
}
