package com.rishik.fileuploadsystem.Controller;

import com.rishik.fileuploadsystem.Service.CsvDownloadService;
import com.rishik.fileuploadsystem.Service.CsvService;
import com.rishik.fileuploadsystem.Service.FileUploadService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;

@RestController
@RequestMapping("/api/csv")
public class CsvController {

    @Autowired
    private CsvService csvService;

    @Autowired
    private CsvDownloadService csvDownloadService;

    @Autowired
    private FileUploadService fileUploadService;

    @PostMapping("/upload")
    public ResponseEntity<String> uploadFile(
            @RequestParam("file") MultipartFile file) {

        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body("File is empty");
        }

        try {
            fileUploadService.uploadFile(file); // ✅ pass MultipartFile directly
            return ResponseEntity.ok("Upload completed successfully");

        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity
                    .internalServerError()
                    .body("Upload failed: " + e.getMessage());
        }
    }


    @GetMapping("/download/excel")
    public void downloadExcel(HttpServletResponse response) {
        try {
            csvDownloadService.downloadExcel(response);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @GetMapping("/generate")
    public ResponseEntity<?>  uploadFile() throws Exception{
        csvService.generate();
        return ResponseEntity.ok("csv generate successfull");
    }

    @GetMapping("/dowload")
    public ResponseEntity<?>  downloadFile() throws Exception{
        File file = new File("fileupload.csv");

        InputStreamResource resource =
                new InputStreamResource(new FileInputStream(file));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=fileupload.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .contentLength(file.length())
                .body(resource);
    }
}
