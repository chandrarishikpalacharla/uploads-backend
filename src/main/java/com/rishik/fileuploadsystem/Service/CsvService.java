package com.rishik.fileuploadsystem.Service;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class CsvService {

    // ✅ class level — shared between ALL threads
    AtomicInteger totalWritten = new AtomicInteger(0);

    @Async
    public void generate() throws Exception {
        totalWritten.set(0);
        long s = System.currentTimeMillis();

        // delete old files
        File oldFile = new File("fileupload.csv");
        if (oldFile.exists()) {
            oldFile.delete();
        }
        for (int i = 1; i <= 10; i++) {
            File tempFile = new File("temp_" + i + ".csv");
            if (tempFile.exists()) tempFile.delete();
        }

        int totalRecords = 1000000;
        int threadCount = 10;
        int recordsPerThread = totalRecords / threadCount;

        ExecutorService executorService = Executors.newFixedThreadPool(threadCount);
        List<CompletableFuture<Void>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            int start = i * recordsPerThread + 1;
            int end = (i + 1) * recordsPerThread;
            int fileNumber = i + 1;

            CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
                try {
                    // ✅ APPROACH 1 — normal write
                    //generateBatchNormal(start, end, fileNumber);

                    // ✅ APPROACH 2 — batch write
                    generateBatchWithBatch(start, end, fileNumber);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }, executorService);

            futures.add(future);
        }

        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        executorService.shutdown();
        mergefiles(threadCount);

        long e = System.currentTimeMillis();
        long timeTaken = e - s;
        System.out.println("=====================================");
        System.out.println("Total time taken: " + timeTaken + " ms");
        System.out.println("Total time taken: " + timeTaken / 1000 + " seconds");
        System.out.println("=====================================");
    }

    // ✅ APPROACH 1 — normal write (no batch)
    public void generateBatchNormal(int start, int end, int fileNumber) throws Exception {
        BufferedWriter writer = new BufferedWriter(
                new FileWriter("temp_" + fileNumber + ".csv"),
                8 * 1024 * 1024
        );

        for (int i = start; i <= end; i++) {
            writer.write(i + ",User" + i + ",user" + i + "@gmail.com," + (i * 100.0));
            writer.newLine();

            if (i % 10000000 == 0) {
                System.out.println("Normal Thread " + fileNumber + " at " + i);
            }
        }

        writer.close();
        System.out.println("Normal Thread " + fileNumber + " finished!");
    }

    // ✅ APPROACH 2 — batch write with StringBuilder
    public void generateBatchWithBatch(int start, int end, int fileNumber) throws Exception {
        BufferedWriter writer = new BufferedWriter(
                new FileWriter("temp_" + fileNumber + ".csv"),
                8 * 1024 * 1024
        );

        int batchSize = 5000;
        StringBuilder sb = new StringBuilder();

        for (int i = start; i <= end; i++) {
            sb.append(i)
                    .append(",User").append(i)
                    .append(",user").append(i).append("@gmail.com,")
                    .append(i * 100.0)
                    .append("\n");

            if (i % batchSize == 0) {
                writer.write(sb.toString());
                sb.setLength(0);
            }

            if (i % 10000000 == 0) {
                System.out.println("Batch Thread " + fileNumber + " at " + i);
            }
        }

        if (sb.length() > 0) {
            writer.write(sb.toString());
        }

        writer.close();
        System.out.println("Batch Thread " + fileNumber + " finished!");
    }

    public void mergefiles(int totalfiles) throws Exception {
        BufferedWriter writer = new BufferedWriter(
                new FileWriter("fileupload.csv"),
                8 * 1024 * 1024
        );

        writer.write("ID,NAME,EMAIL,AMOUNT");
        writer.newLine();

        for (int i = 1; i <= totalfiles; i++) {
            File file = new File("temp_" + i + ".csv");
            BufferedReader reader = new BufferedReader(
                    new FileReader(file),
                    8 * 1024 * 1024
            );

            // ✅ APPROACH 1 — normal merge (no batch)
            //mergeNormal(reader, writer);

            // ✅ APPROACH 2 — batch merge
             mergeBatch(reader, writer);

            reader.close();
            file.delete();
            System.out.println("Merged file " + i);
        }

        writer.close();
        System.out.println("Merge complete!");
    }

    // ✅ APPROACH 1 — normal merge
    public void mergeNormal(BufferedReader reader, BufferedWriter writer) throws Exception {
        String line;
        while ((line = reader.readLine()) != null) {
            writer.write(line);
            writer.newLine();
        }
        System.out.println("Normal merge done!");
    }

    // ✅ APPROACH 2 — batch merge
    public void mergeBatch(BufferedReader reader, BufferedWriter writer) throws Exception {
        String line;
        StringBuilder sb = new StringBuilder();
        int count = 0;
        int batchSize = 5000;

        while ((line = reader.readLine()) != null) {
            sb.append(line).append("\n");
            count++;

            if (count % batchSize == 0) {
                writer.write(sb.toString());
                sb.setLength(0);
            }
        }

        // ✅ write remaining
        if (sb.length() > 0) {
            writer.write(sb.toString());
            sb.setLength(0);
        }

        System.out.println("Batch merge done!");
    }
}
