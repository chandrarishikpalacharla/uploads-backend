package com.rishik.fileuploadsystem.Entity;

import com.rishik.fileuploadsystem.CheckpointId;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "upload_checkpoint")
public class CheckpointEntity {
    @EmbeddedId
    private CheckpointId id;

    @Column(name = "last_id")
    private int lastId;

    @Column(name = "status")
    private String status;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;


}
