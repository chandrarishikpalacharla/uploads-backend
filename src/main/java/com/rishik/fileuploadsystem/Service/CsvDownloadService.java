package com.rishik.fileuploadsystem.Service;

import com.rishik.fileuploadsystem.Repository.DownloadRepo;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import jakarta.servlet.http.HttpServletResponse;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

@Service
public class CsvDownloadService {

    @Autowired
    private DownloadRepo downloadRepo;

    private static final int THREAD_COUNT = 8;

    private final ExecutorService executorService =
            Executors.newFixedThreadPool(THREAD_COUNT);


    public void downloadExcel(HttpServletResponse response) throws Exception {

        long startTime = System.currentTimeMillis();

        // ── Step 1: Read from DB with 8 threads ───────────────────
        File csvFile = generateCsv();
        System.out.println("CSV generated in = "
                + (System.currentTimeMillis() - startTime) + " ms ✅");

        // ── Step 2: Convert CSV → Excel ───────────────────────────
        File excelFile = convertCsvToExcel(csvFile);
        System.out.println("Excel converted in = "
                + (System.currentTimeMillis() - startTime) + " ms ✅");

        // ── Step 3: Stream Excel to browser ───────────────────────
        response.setContentType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        );
        response.setHeader(
                "Content-Disposition",
                "attachment; filename=csv_data.xlsx"
        );

        try (FileInputStream fis = new FileInputStream(excelFile)) {
            byte[] buffer = new byte[1024 * 1024]; // 1MB chunks
            int bytesRead;
            while ((bytesRead = fis.read(buffer)) != -1) {
                response.getOutputStream().write(buffer, 0, bytesRead);
            }
        }

        // Cleanup temp files
        csvFile.delete();
        excelFile.delete();

        long timeTaken = System.currentTimeMillis() - startTime;

        System.out.println("===========================================");
        System.out.println("Time Taken = " + timeTaken + " ms");
        System.out.println("===========================================");
    }


    // ── Generate CSV using 8 parallel DB readers ──────────────────
    private File generateCsv() throws Exception {

        int totalRecords   = downloadRepo.getTotalCount();
        int rangePerThread = totalRecords / THREAD_COUNT;

        Map<Integer, List<Map<String, Object>>> resultMap =
                new ConcurrentHashMap<>();

        List<CompletableFuture<Void>> futures = new ArrayList<>();

        for (int i = 0; i < THREAD_COUNT; i++) {
            final int threadId = i;
            final int fromId   = (i * rangePerThread) + 1;
            final int toId     = (i == THREAD_COUNT - 1)
                    ? totalRecords
                    : (i + 1) * rangePerThread;

            futures.add(CompletableFuture.runAsync(() -> {
                try {
                    List<Map<String, Object>> rows =
                            downloadRepo.fetchByIdRange(fromId, toId);
                    resultMap.put(threadId, rows);
                    System.out.println("Thread " + threadId
                            + " read " + rows.size() + " rows ✅");
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }, executorService));
        }

        CompletableFuture.allOf(
                futures.toArray(new CompletableFuture[0])
        ).join();

        File csvFile = File.createTempFile("download", ".csv");

        try (BufferedWriter writer = new BufferedWriter(
                new FileWriter(csvFile),
                8 * 1024 * 1024 // ← 8MB outer buffer
        )) {
            // Header
            writer.write("id,name,email,amount");
            writer.newLine();

            int batchSize = 5_000; // ← inner batch

            for (int i = 0; i < THREAD_COUNT; i++) {

                StringBuilder sb = new StringBuilder();
                int count = 0;

                for (Map<String, Object> record : resultMap.get(i)) {

                    // ── Inner batch — append to StringBuilder ─────────
                    sb.append(record.get("id"))     .append(",")
                            .append(record.get("name"))   .append(",")
                            .append(record.get("email"))  .append(",")
                            .append(record.get("amount")) .append("\n");

                    count++;

                    // Flush every 5000 rows
                    if (count % batchSize == 0) {
                        writer.write(sb.toString()); // ← write 5000 at once
                        sb.setLength(0);             // ← clear StringBuilder
                    }
                }

                // Flush remaining rows
                if (sb.length() > 0) {
                    writer.write(sb.toString());
                    sb.setLength(0);
                }

                System.out.println("Thread " + i
                        + " written to CSV ✅");
            }
        }

        return csvFile;
    }


    // ── Convert CSV file to Excel file ────────────────────────────
    private File convertCsvToExcel(File csvFile) throws Exception {

        File excelFile = File.createTempFile("download", ".xlsx");

        SXSSFWorkbook workbook = new SXSSFWorkbook(5000); // ← 5000 rows in RAM
        Sheet sheet = workbook.createSheet("Data");

        // ── Create header style ONCE ──────────────────────────────
        CellStyle headerStyle = workbook.createCellStyle();
        Font headerFont = workbook.createFont();
        headerFont.setBold(true);
        headerStyle.setFont(headerFont);

        // ── Read ALL lines into memory first ──────────────────────
        List<String> lines = new ArrayList<>(1_000_001);

        try (BufferedReader reader = new BufferedReader(
                new FileReader(csvFile),
                8 * 1024 * 1024)) { // 8MB buffer
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        }

        System.out.println("Lines loaded = " + lines.size());

        // ── Write header ──────────────────────────────────────────
        String[] headers = lines.get(0).split(",", -1);
        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }

        // ── Write data rows using StringBuilder batch ─────────────
        int batchSize = 10_000;
        int totalLines = lines.size();

        for (int i = 1; i < totalLines; i++) {

            String[] fields = lines.get(i).split(",", -1);
            Row row = sheet.createRow(i);

            // ID — numeric
            row.createCell(0).setCellValue(
                    Double.parseDouble(fields[0].trim()));
            // Name — string
            row.createCell(1).setCellValue(fields[1].trim());
            // Email — string
            row.createCell(2).setCellValue(fields[2].trim());
            // Amount — numeric
            row.createCell(3).setCellValue(
                    Double.parseDouble(fields[3].trim()));

            if (i % batchSize == 0) {
                System.out.println("Converted " + i + " rows...");
            }
        }

        // ── Write to file ─────────────────────────────────────────
        try (FileOutputStream fos = new FileOutputStream(excelFile)) {
            workbook.write(fos);
        }

        workbook.close();
        workbook.dispose();

        return excelFile;
    }
}