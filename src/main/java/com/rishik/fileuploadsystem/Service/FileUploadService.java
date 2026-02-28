package com.rishik.fileuploadsystem.Service;

import com.rishik.fileuploadsystem.Repository.CheckpointRepo;
import com.rishik.fileuploadsystem.Repository.ColumnMappingRepo;
import com.rishik.fileuploadsystem.Repository.FileUploadRepo;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.model.SharedStrings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

@Service
public class FileUploadService {

    @Autowired
    private FileUploadRepo fileUploadJdbcRepo;

    @Autowired
    private CheckpointRepo checkpointRepo;

    @Autowired
    private ColumnMappingRepo columnMappingRepo;

    private static final int BATCH_SIZE   = 5_000;
    private static final int THREAD_COUNT = 8;
    private static final int READER_COUNT = 4;

    private final ExecutorService executorService =
            Executors.newFixedThreadPool(THREAD_COUNT + READER_COUNT);


    public void uploadFile(MultipartFile file) throws Exception {

        long startTime = System.currentTimeMillis();
        String filename = file.getOriginalFilename();

        File tempFile;

        // ── Detect file type ─────────────────────────────
        if (filename.endsWith(".csv")) {

            tempFile = File.createTempFile("upload", ".csv");
            file.transferTo(tempFile);

            System.out.println("CSV file detected ✅");

        } else if (filename.endsWith(".xlsx") || filename.endsWith(".xls")) {

            System.out.println("Excel file detected → converting to CSV ✅");

            tempFile = convertExcelToCSV(file);

        } else {
            throw new RuntimeException("Only CSV or Excel allowed");
        }

        long fileSize = tempFile.length();

        System.out.println("File size = " + fileSize + " bytes");

        // ── Get column mappings from DB ───────────────────────────
        Map<String, String> columnMapping =
                columnMappingRepo.getMappings("csv_data");

        System.out.println("Column Mappings = " + columnMapping);

        if (columnMapping.isEmpty()) {
            throw new Exception(
                    "No column mappings found for csv_data table. " +
                            "Please insert mappings into column_mapping table."
            );
        }

        // ── Clear old checkpoint ──────────────────────────────────
        boolean alreadyExists =
                checkpointRepo.fileExists(filename);

        if(!alreadyExists){
            // Fresh upload
            checkpointRepo.deleteCheckpoint(filename);
            System.out.println("Fresh upload → checkpoint cleared ✅");
        }
        else{
            // Resume upload
            System.out.println("Resuming upload → checkpoint kept ✅");
        }

        // ── Read header FIRST separately before parallel readers ──
        String[] csvHeaders = readHeader(tempFile);
        System.out.println("CSV Headers = " + Arrays.toString(csvHeaders));

        // ── Phase 1: Read all rows with 4 parallel readers ───────
        List<String[]> allRows =
                Collections.synchronizedList(new ArrayList<>());

        List<Long> splitPoints =
                getSplitPoints(tempFile, fileSize, READER_COUNT);

        System.out.println("Split points = " + splitPoints);

        List<CompletableFuture<Void>> readers = new ArrayList<>();

        for (int i = 0; i < READER_COUNT; i++) {

            final long startByte  = splitPoints.get(i);
            final long endByte    = splitPoints.get(i + 1);
            final boolean isFirst = (i == 0);
            final int idx         = i;

            readers.add(
                    CompletableFuture.runAsync(() -> {
                        try {
                            long rs = System.currentTimeMillis();
                            readChunk(tempFile, startByte, endByte,
                                    isFirst, allRows);
                            System.out.println("Reader " + idx
                                    + " done in = "
                                    + (System.currentTimeMillis() - rs) + " ms");
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }, executorService)
            );
        }

        // Wait for ALL readers
        CompletableFuture.allOf(
                readers.toArray(new CompletableFuture[0])
        ).join();

        System.out.println("All readers done. Total rows = "
                + allRows.size());

        // ── Phase 2: Sort by ID column ────────────────────────────
        int idIndex = getColumnIndex(csvHeaders, columnMapping, "id");
        System.out.println("ID column index = " + idIndex);

        allRows.sort((a, b) ->
                Integer.parseInt(a[idIndex].trim()) -
                        Integer.parseInt(b[idIndex].trim())
        );
        System.out.println("Rows sorted ✅");

        int totalRows     = allRows.size();
        int rowsPerWorker = totalRows / THREAD_COUNT;

        // ── Phase 3: 8 workers each get fixed ID range ────────────
        List<CompletableFuture<Void>> futures = new ArrayList<>();

        for (int i = 0; i < THREAD_COUNT; i++) {

            final int workerId = i + 1;
            final int fromIdx  = i * rowsPerWorker;
            final int toIdx    = (i == THREAD_COUNT - 1)
                    ? totalRows
                    : (i + 1) * rowsPerWorker;

            final int endId = Integer.parseInt(
                    allRows.get(toIdx - 1)[idIndex].trim()
            );

            // Check checkpoint
            final int lastDoneId =
                    checkpointRepo.getWorkerCheckpoint(filename, workerId);

            if (lastDoneId >= endId) {
                System.out.println("Worker " + workerId
                        + " already completed → skipping ✅");
                continue;
            }

            final List<String[]> workerRows =
                    allRows.subList(fromIdx, toIdx);

            futures.add(
                    CompletableFuture.runAsync(() ->
                                    workerThread(
                                            workerId,
                                            filename,
                                            workerRows,
                                            lastDoneId,
                                            csvHeaders,
                                            columnMapping,
                                            idIndex
                                    ),
                            executorService
                    )
            );
        }

        // Wait for all workers
        CompletableFuture
                .allOf(futures.toArray(new CompletableFuture[0]))
                .join();

        checkpointRepo.markAllCompleted(filename);
        tempFile.delete();

        long timeTaken = System.currentTimeMillis() - startTime;

        System.out.println("===========================================");
        System.out.println("Total Records  = " + totalRows);
        System.out.println("Time Taken     = " + timeTaken + " ms");
        System.out.println("Throughput     = " +
                String.format("%.0f", totalRows / (timeTaken / 1000.0))
                + " records/sec");
        System.out.println("===========================================");
    }


    private File convertExcelToCSV(MultipartFile excelFile)
            throws Exception {

        File csvFile = File.createTempFile("excel_convert", ".csv");

        try (
                InputStream is = excelFile.getInputStream();
                BufferedWriter writer =
                        new BufferedWriter(new FileWriter(csvFile), 1024 * 1024)
        ) {

            OPCPackage pkg = OPCPackage.open(is);

            XSSFReader reader = new XSSFReader(pkg);

            SharedStrings sst = reader.getSharedStringsTable();

            XSSFReader.SheetIterator sheets = (XSSFReader.SheetIterator) reader.getSheetsData();

            if (sheets.hasNext()) {

                InputStream sheetStream = sheets.next();

                BufferedReader br =
                        new BufferedReader(
                                new InputStreamReader(sheetStream));

                String line;

                while ((line = br.readLine()) != null) {

                    writer.write(line);
                    writer.newLine();
                }

                sheetStream.close();
            }
        }

        System.out.println("Excel converted to CSV (Streaming) ✅");

        return csvFile;
    }

    // ── Read header from first line only ─────────────────────────
    // ── Read header using BufferedReader — consistent with readChunk ──
    private String[] readHeader(File file) throws Exception {
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(
                        new java.io.FileInputStream(file)
                )
        )) {
            String headerLine = br.readLine();
            return headerLine.split(",", -1);
        }
    }

    // ── Worker Thread ─────────────────────────────────────────────
    private void workerThread(int workerId,
                              String filename,
                              List<String[]> rows,
                              int lastDoneId,
                              String[] csvHeaders,
                              Map<String, String> columnMapping,
                              int idIndex) {

        List<Map<String, Object>> batch = new ArrayList<>(BATCH_SIZE);

        try {
            for (String[] fields : rows) {

                int recordId = Integer.parseInt(
                        fields[idIndex].trim()
                );

                // Skip already inserted
                if (recordId <= lastDoneId) continue;

                try {
                    // Map CSV columns → DB columns
                    Map<String, Object> record = new LinkedHashMap<>();

                    for (int i = 0; i < csvHeaders.length; i++) {
                        String csvCol = csvHeaders[i].trim();
                        String dbCol  = columnMapping.get(csvCol);

                        if (dbCol != null) {
                            record.put(dbCol, fields[i].trim());
                        }
                    }

                    batch.add(record);

                } catch (Exception parseError) {
                    System.out.println("Parse error at ID = " + recordId);
                }

                if (batch.size() == BATCH_SIZE) {
                    fileUploadJdbcRepo.dynamicBatchInsert(
                            "csv_data", batch
                    );

                    int lastId = Integer.parseInt(
                            batch.get(batch.size() - 1)
                                    .get("id").toString()
                    );
                    checkpointRepo.saveWorkerCheckpoint(
                            filename, workerId, lastId, "PENDING"
                    );
                    System.out.println("Worker " + workerId
                            + " checkpoint = " + lastId);

                    batch.clear();
                }
            }

            // Flush last batch
            if (!batch.isEmpty()) {
                fileUploadJdbcRepo.dynamicBatchInsert(
                        "csv_data", batch
                );

                int lastId = Integer.parseInt(
                        batch.get(batch.size() - 1)
                                .get("id").toString()
                );
                checkpointRepo.saveWorkerCheckpoint(
                        filename, workerId, lastId, "COMPLETED"
                );
                System.out.println("Worker " + workerId
                        + " COMPLETED ✅");
            }

        } catch (Exception e) {
            Thread.currentThread().interrupt();
            e.printStackTrace();
        }
    }


    // ── Find index of DB column in CSV headers ────────────────────
    private int getColumnIndex(String[] csvHeaders,
                               Map<String, String> mapping,
                               String dbColumn) {
        for (int i = 0; i < csvHeaders.length; i++) {
            String csvCol = csvHeaders[i].trim();
            if (mapping.containsKey(csvCol) &&
                    mapping.get(csvCol).equals(dbColumn)) {
                return i;
            }
        }
        return 0;
    }


    // ── Reader — all chunks skip first line ───────────────────────
    private void readChunk(File file,
                           long startByte,
                           long endByte,
                           boolean isFirstChunk,
                           List<String[]> allRows) throws Exception {

        long chunkSize = endByte - startByte;

        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {

            raf.seek(startByte);

            byte[] buffer = new byte[(int) chunkSize];
            raf.readFully(buffer);

            BufferedReader br = new BufferedReader(
                    new InputStreamReader(
                            new ByteArrayInputStream(buffer)
                    ),
                    1024 * 1024
            );

            // ALL chunks skip first line:
            // First chunk  → skips header ✅
            // Other chunks → skips partial line ✅
            br.readLine();

            String line;
            while ((line = br.readLine()) != null) {
                if (!line.trim().isEmpty()) {
                    allRows.add(line.split(",", -1));
                }
            }
        }
    }


    // ── Safe split points ─────────────────────────────────────────
    private List<Long> getSplitPoints(File file,
                                      long fileSize,
                                      int parts) throws Exception {
        List<Long> points = new ArrayList<>();
        points.add(0L);

        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            for (int i = 1; i < parts; i++) {
                long approx = (fileSize / parts) * i;
                raf.seek(approx);
                raf.readLine();
                points.add(raf.getFilePointer());
            }
        }

        points.add(fileSize);
        return points;
    }
}
