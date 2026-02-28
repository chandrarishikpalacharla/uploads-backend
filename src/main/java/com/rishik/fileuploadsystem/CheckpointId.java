package com.rishik.fileuploadsystem;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class CheckpointId implements Serializable {

    @Column(name = "filename")
    private String filename;

    @Column(name = "worker_id")
    private int workerId;


    // Constructors
    public CheckpointId() {}

    public CheckpointId(String filename, int workerId) {
        this.filename = filename;
        this.workerId = workerId;
    }


    // Getters and Setters
    public String getFilename() { return filename; }
    public void setFilename(String filename) { this.filename = filename; }

    public int getWorkerId() { return workerId; }
    public void setWorkerId(int workerId) { this.workerId = workerId; }


    // equals and hashCode — required for composite key
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CheckpointId)) return false;
        CheckpointId that = (CheckpointId) o;
        return workerId == that.workerId &&
                Objects.equals(filename, that.filename);
    }

    @Override
    public int hashCode() {
        return Objects.hash(filename, workerId);
    }
}
