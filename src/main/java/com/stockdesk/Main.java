package com.stockdesk;

import javax.swing.*;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.Arrays;

public final class Main {
    public static void main(String[] args) {
        boolean headless = GraphicsEnvironment.isHeadless();
        try {
            if (Arrays.asList(args).contains("--self-test")) {
                SelfTest.run();
                return;
            }
            Path file = Path.of(System.getProperty("stockdesk.db", "data/stockdesk.db"));
            Db db = Db.open(file);
            db.initialize(!Arrays.asList(args).contains("--empty"));
            Store store = new Store(db);
            if (Arrays.asList(args).contains("--summary")) {
                Object[] metrics = store.metrics();
                System.out.printf("Products: %s%nLow-stock products: %s%nCompleted sales: %s%nRevenue: %s%n",
                        metrics[0], metrics[1], metrics[2], Money.format(Store.longNumber(metrics[3])));
                return;
            }
            if (headless) {
                System.out.println("No graphical desktop is available. Use --summary or --self-test.");
                return;
            }
            SwingUtilities.invokeLater(() -> {
                try {
                    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                    new StockDeskFrame(store, file.toAbsolutePath().toString()).setVisible(true);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(null, ex.getMessage(), "Startup error", JOptionPane.ERROR_MESSAGE);
                }
            });
        } catch (Exception ex) {
            ex.printStackTrace(System.err);
            if (!headless && !Arrays.asList(args).contains("--self-test"))
                JOptionPane.showMessageDialog(null, ex.getMessage(), "StockDesk could not start", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }
    }
}
