package com.stockdesk;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

final class SelfTest {
    private static int checks;

    @FunctionalInterface interface Operation { void run() throws Exception; }

    static void run() throws Exception {
        checks = 0;
        Path directory = Files.createTempDirectory("stockdesk-test-");
        Path file = directory.resolve("test.db");
        try {
            Db db = Db.open(file);
            db.initialize(true);
            Store store = new Store(db);

            check(value(store, "SELECT COUNT(*) FROM products") == 6, "Sample products");
            check(value(store, "SELECT COUNT(*) FROM categories") == 3, "Sample categories");
            check(value(store, "SELECT COUNT(*) FROM customers") == 4, "Sample customers");
            check(value(store, "SELECT COUNT(*) FROM sales") == 3, "Sample sales");
            check(value(store, "SELECT SUM(total_paise) FROM sale_totals WHERE status = 'COMPLETED'") == 284200,
                    "Seed revenue excludes cancelled sales");
            db.initialize(true);
            check(value(store, "SELECT COUNT(*) FROM sales") == 3, "Initialization is idempotent");

            store.addCategory("Test category", "Created by self-test");
            int category = (int) value(store, "SELECT category_id FROM categories WHERE name = ?", "Test category");
            store.updateCategory(category, "Test category updated", "Updated description");
            check(value(store, "SELECT COUNT(*) FROM categories WHERE name = ?", "Test category updated") == 1,
                    "Category CRUD");
            store.addProduct("TEST-SKU", "Test product", category, 12500, 12, 2);
            int product = (int) value(store, "SELECT product_id FROM products WHERE sku = ?", "TEST-SKU");
            store.updateProduct(product, "TEST-SKU", "Updated product", category, 15000, 10, 3, 12);
            check(value(store, "SELECT price_paise FROM products WHERE product_id = ?", product) == 15000,
                    "Product update");
            check(stock(store, product) == 10, "Product stock update");
            rejects(() -> store.updateProduct(product, "TEST-SKU", "Stale", category, 15000, 9, 3, 12),
                    "Stale stock edit rejected");
            rejects(() -> store.addProduct("TEST-SKU", "Duplicate", category, 100, 1, 0),
                    "Unique SKU constraint");
            rejects(() -> store.addProduct("BAD-FK", "Bad category", -1, 100, 1, 0),
                    "Foreign-key constraint");
            rejects(() -> store.addProduct("BAD-PRICE", "Invalid price", category, -1, 1, 0),
                    "Price CHECK constraint");
            rejects(() -> store.deleteCategory(category), "Category deletion restricted by foreign key");
            store.deleteProduct(product);
            store.deleteCategory(category);
            check(value(store, "SELECT COUNT(*) FROM products WHERE sku = ?", "TEST-SKU") == 0, "Product delete");
            check(value(store, "SELECT COUNT(*) FROM categories WHERE category_id = ?", category) == 0, "Category delete");

            store.addCustomer("O'Brien", "test@example.com", "123456");
            int customer = (int) value(store, "SELECT customer_id FROM customers WHERE email = ?", "test@example.com");
            store.updateCustomer(customer, "O'Brien Updated", "test@example.com", "7890");
            check(value(store, "SELECT COUNT(*) FROM customers WHERE name = ?", "O'Brien Updated") == 1,
                    "Customer update and apostrophe handling");
            rejects(() -> store.addCustomer("Duplicate", "TEST@example.com", ""), "Email uniqueness");
            store.deleteCustomer(customer);
            check(value(store, "SELECT COUNT(*) FROM customers WHERE email = ?", "test@example.com") == 0, "Customer delete");
            check(store.products("' OR 1=1 --").isEmpty(), "Prepared search treats SQL text as data");

            int mouseStock = stock(store, 1), cableStock = stock(store, 2);
            long originalSales = value(store, "SELECT COUNT(*) FROM sales");
            long originalLines = value(store, "SELECT COUNT(*) FROM sale_items");
            LinkedHashMap<Integer, Integer> invalidOrder = new LinkedHashMap<>();
            invalidOrder.put(1, 1);
            invalidOrder.put(2, cableStock + 1);
            rejects(() -> store.createSale(1, invalidOrder), "Insufficient stock rejects sale");
            check(stock(store, 1) == mouseStock && stock(store, 2) == cableStock, "Rollback restores first product's stock");
            check(value(store, "SELECT COUNT(*) FROM sales") == originalSales, "Rollback removes sale header");
            check(value(store, "SELECT COUNT(*) FROM sale_items") == originalLines, "Rollback removes inserted line");

            LinkedHashMap<Integer, Integer> order = new LinkedHashMap<>();
            order.put(1, 2);
            order.put(2, 1);
            int sale = store.createSale(1, order);
            check(stock(store, 1) == mouseStock - 2 && stock(store, 2) == cableStock - 1, "Sale deducts stock");
            check(store.saleItems(sale).size() == 2, "Multi-product sale items");
            check(value(store, "SELECT total_paise FROM sale_totals WHERE sale_id = ?", sale) == 189700,
                    "Aggregate total uses saved item prices");
            store.updateProduct(1, "EL-101", "Wireless Mouse", 1, 90000, mouseStock - 2, 5, mouseStock - 2);
            check(value(store, "SELECT total_paise FROM sale_totals WHERE sale_id = ?", sale) == 189700,
                    "Historical sale price unchanged after product price edit");
            check(value(store, "SELECT SUM(total_paise) FROM sale_totals WHERE status = 'COMPLETED'") == 473900,
                    "Completed revenue includes new sale");
            rejects(() -> store.deleteProduct(1), "Sale history prevents product deletion");
            rejects(() -> store.deleteCustomer(1), "Sale history prevents customer deletion");

            store.cancelSale(sale);
            check(stock(store, 1) == mouseStock && stock(store, 2) == cableStock, "Cancellation restores stock");
            check(value(store, "SELECT COUNT(*) FROM sales WHERE sale_id = ? AND status = 'CANCELLED'", sale) == 1,
                    "Cancellation preserves history with status");
            rejects(() -> store.cancelSale(sale), "Double cancellation rejected");
            check(stock(store, 1) == mouseStock && stock(store, 2) == cableStock, "Double cancellation does not restock twice");
            check(value(store, "SELECT SUM(total_paise) FROM sale_totals WHERE status = 'COMPLETED'") == 284200,
                    "Revenue excludes cancelled sale");

            for (Store.Report report : Store.REPORTS) {
                store.report(report);
                check(true, "Report: " + report.title());
            }
            check(store.report(Store.REPORTS.get(5)).size() == 2, "Low stock result");
            check(value(store, "SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name LIKE 'idx_%'") == 5,
                    "Five explicit indexes");
            check(Money.parse("149.50") == 14950 && Money.input(14950).equals("149.50"), "Exact paise conversion");
            try {
                Money.parse("1.123");
                throw new AssertionError("Fractional paise accepted");
            } catch (IllegalArgumentException expected) { check(true, "Fractional paise rejected"); }
            Store reopened = new Store(Db.open(file));
            check(value(reopened, "SELECT COUNT(*) FROM sales WHERE sale_id = ?", sale) == 1, "Persistence on reconnect");
            check(store.query("PRAGMA foreign_key_check").isEmpty(), "No foreign key violations");

            System.out.printf("%nPASS: %d checks. Temporary database will be deleted.%n", checks);
        } finally {
            Files.deleteIfExists(directory.resolve("test.db-journal"));
            Files.deleteIfExists(directory.resolve("test.db-wal"));
            Files.deleteIfExists(directory.resolve("test.db-shm"));
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory);
        }
    }

    private static int stock(Store store, int productId) throws SQLException {
        return (int) value(store, "SELECT stock_quantity FROM products WHERE product_id = ?", productId);
    }

    private static long value(Store store, String sql, Object... args) throws SQLException {
        return Store.longNumber(store.query(sql, args).get(0)[0]);
    }

    private static void check(boolean passed, String label) {
        if (!passed) throw new AssertionError("FAIL: " + label);
        checks++;
        System.out.println("PASS: " + label);
    }

    private static void rejects(Operation operation, String label) throws Exception {
        try {
            operation.run();
        } catch (SQLException expected) {
            check(true, label);
            return;
        }
        throw new AssertionError("FAIL: " + label + " (operation should have failed)");
    }
}
