package com.billbuddy.util;

import com.billbuddy.model.Transaction;
import java.io.FileWriter;
import java.io.IOException;
import java.util.List;

public class FileExportUtil {
    private FileExportUtil() {
    }

    public static void exportTransactionsToCsv(List<Transaction> transactions, String filePath) throws IOException {
        try (FileWriter writer = new FileWriter(filePath)) {
            writer.write("ID,Type,Date,Category,Amount,Description\n");
            for (Transaction t : transactions) {
                StringBuilder line = new StringBuilder();
                line.append(t.getTransactionId()).append(",");
                line.append(t.getTransactionType()).append(",");
                line.append(t.getTransactionDate()).append(",");
                line.append(t.getCategoryName()).append(",");
                line.append(t.getAmount()).append(",");
                String desc = t.getDescription() != null ? t.getDescription().replace(",", " ") : "";
                line.append(desc).append("\n");
                writer.write(line.toString());
            }
        }
    }
}
