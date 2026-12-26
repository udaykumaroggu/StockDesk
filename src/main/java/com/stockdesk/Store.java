package com.stockdesk;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

final class Store {
    private final Db db;

    Store(Db db) { this.db = db; }

    record Choice(int id, String label, long pricePaise, int stock) {
        @Override public String toString() { return label; }
    }

    record Report(String title, String[] headers, String sql, int... moneyColumns) {}

    static final List<Report> REPORTS = List.of(
        new Report("Category sales", new String[]{"Category", "Units sold", "Revenue (₹)"}, """
            SELECT c.name,
                   COALESCE(SUM(CASE WHEN s.status = 'COMPLETED' THEN i.quantity ELSE 0 END), 0),
                   COALESCE(SUM(CASE WHEN s.status = 'COMPLETED' THEN i.quantity * i.unit_price_paise ELSE 0 END), 0)
            FROM categories c
            LEFT JOIN products p ON p.category_id = c.category_id
            LEFT JOIN sale_items i ON i.product_id = p.product_id
            LEFT JOIN sales s ON s.sale_id = i.sale_id
            GROUP BY c.category_id, c.name ORDER BY 3 DESC, c.name
            """, 2),
        new Report("Top selling products", new String[]{"SKU", "Product", "Units sold", "Revenue (₹)"}, """
            SELECT p.sku, p.name, SUM(i.quantity), SUM(i.quantity * i.unit_price_paise)
            FROM sale_items i
            JOIN products p ON p.product_id = i.product_id
            JOIN sales s ON s.sale_id = i.sale_id
            WHERE s.status = 'COMPLETED'
            GROUP BY p.product_id, p.sku, p.name ORDER BY 3 DESC, p.sku
            """, 3),
        new Report("Customers and spending", new String[]{"Customer", "Completed sales", "Amount spent (₹)"}, """
            SELECT c.name,
                   COUNT(t.sale_id),
                   COALESCE(SUM(t.total_paise), 0)
            FROM customers c LEFT JOIN sale_totals t
                ON t.customer_id = c.customer_id AND t.status = 'COMPLETED'
            GROUP BY c.customer_id, c.name ORDER BY 3 DESC, c.name
            """, 2),
        new Report("Above-average priced products", new String[]{"SKU", "Product", "Price (₹)"}, """
            SELECT sku, name, price_paise
            FROM products WHERE price_paise > (SELECT AVG(price_paise) FROM products)
            ORDER BY price_paise DESC
            """, 2),
        new Report("Customers without completed sales", new String[]{"Customer", "Email"}, """
            SELECT c.name, c.email FROM customers c
            WHERE NOT EXISTS (
                SELECT 1 FROM sales s WHERE s.customer_id = c.customer_id
                AND s.status = 'COMPLETED'
            ) ORDER BY c.name
            """),
        new Report("Low stock", new String[]{"SKU", "Product", "Stock", "Reorder level"}, """
            SELECT sku, name, stock_quantity, reorder_level
            FROM products WHERE stock_quantity <= reorder_level
            ORDER BY stock_quantity, name
            """),
        new Report("Daily sales (UTC)", new String[]{"Date", "Completed sales", "Revenue (₹)"}, """
            SELECT date(sold_at), COUNT(*), SUM(total_paise)
            FROM sale_totals WHERE status = 'COMPLETED'
            GROUP BY date(sold_at) ORDER BY date(sold_at) DESC
            """, 2)
    );

    List<Object[]> categories() throws SQLException {
        return query("SELECT category_id, name, description FROM categories ORDER BY name");
    }

    List<Object[]> products(String search) throws SQLException {
        String filter = "%" + search.trim() + "%";
        return query("""
            SELECT p.product_id, p.sku, p.name, c.name, p.price_paise, p.stock_quantity,
                   p.reorder_level, p.category_id
            FROM products p JOIN categories c ON c.category_id = p.category_id
            WHERE p.sku LIKE ? OR p.name LIKE ? OR c.name LIKE ?
            ORDER BY p.name, p.sku
            """, filter, filter, filter);
    }

    List<Object[]> customers() throws SQLException {
        return query("SELECT customer_id, name, email, phone FROM customers ORDER BY name");
    }

    List<Object[]> sales() throws SQLException {
        return query("""
            SELECT t.sale_id, c.name, t.sold_at, t.status, t.total_paise
            FROM sale_totals t JOIN customers c ON c.customer_id = t.customer_id
            ORDER BY t.sale_id DESC
            """);
    }

    List<Object[]> saleItems(int saleId) throws SQLException {
        return query("""
            SELECT p.sku, p.name, i.quantity, i.unit_price_paise,
                   i.quantity * i.unit_price_paise
            FROM sale_items i JOIN products p ON p.product_id = i.product_id
            WHERE i.sale_id = ? ORDER BY p.name
            """, saleId);
    }

    List<Choice> categoryChoices() throws SQLException {
        List<Choice> choices = new ArrayList<>();
        for (Object[] row : categories())
            choices.add(new Choice(number(row[0]), row[1].toString(), 0, 0));
        return choices;
    }

    List<Choice> customerChoices() throws SQLException {
        List<Choice> choices = new ArrayList<>();
        for (Object[] row : customers())
            choices.add(new Choice(number(row[0]), row[1] + " (" + row[2] + ")", 0, 0));
        return choices;
    }

    List<Choice> productChoices() throws SQLException {
        List<Choice> choices = new ArrayList<>();
        for (Object[] row : query("""
            SELECT product_id, sku, name, price_paise, stock_quantity
            FROM products WHERE stock_quantity > 0 ORDER BY name
            """))
            choices.add(new Choice(number(row[0]), row[1] + " · " + row[2] +
                    " | " + Money.format(longNumber(row[3])) + " | Stock: " + row[4],
                    longNumber(row[3]), number(row[4])));
        return choices;
    }

    void addCategory(String name, String description) throws SQLException {
        change("INSERT INTO categories(name, description) VALUES (?, ?)",
                required(name, 80, "Category name"), description.trim());
    }

    void updateCategory(int id, String name, String description) throws SQLException {
        change("UPDATE categories SET name = ?, description = ? WHERE category_id = ?",
                required(name, 80, "Category name"), description.trim(), id);
    }

    void deleteCategory(int id) throws SQLException {
        change("DELETE FROM categories WHERE category_id = ?", id);
    }

    void addProduct(String sku, String name, int categoryId, long price, int stock, int reorder) throws SQLException {
        change("""
            INSERT INTO products(sku, name, category_id, price_paise, stock_quantity, reorder_level)
            VALUES (?, ?, ?, ?, ?, ?)
            """, required(sku, 30, "SKU"), required(name, 100, "Product name"), categoryId,
                price, stock(stock), stock(reorder));
    }

    void updateProduct(int id, String sku, String name, int categoryId, long price,
                       int stock, int reorder, int originalStock) throws SQLException {
        int count = execute("""
            UPDATE products SET sku = ?, name = ?, category_id = ?, price_paise = ?,
                stock_quantity = ?, reorder_level = ?
            WHERE product_id = ? AND stock_quantity = ?
            """, required(sku, 30, "SKU"), required(name, 100, "Product name"), categoryId,
                price, stock(stock), stock(reorder), id, originalStock);
        if (count != 1) throw new SQLException("Product stock changed or product no longer exists. Refresh and try again.");
    }

    void deleteProduct(int id) throws SQLException {
        change("DELETE FROM products WHERE product_id = ?", id);
    }

    void addCustomer(String name, String email, String phone) throws SQLException {
        change("INSERT INTO customers(name, email, phone) VALUES (?, ?, ?)",
                required(name, 100, "Customer name"), email(email), optional(phone, 30, "Phone"));
    }

    void updateCustomer(int id, String name, String email, String phone) throws SQLException {
        change("UPDATE customers SET name = ?, email = ?, phone = ? WHERE customer_id = ?",
                required(name, 100, "Customer name"), email(email), optional(phone, 30, "Phone"), id);
    }

    void deleteCustomer(int id) throws SQLException {
        change("DELETE FROM customers WHERE customer_id = ?", id);
    }

    int createSale(int customerId, Map<Integer, Integer> items) throws SQLException {
        if (items == null || items.isEmpty()) throw new IllegalArgumentException("Add at least one product.");
        Map<Integer, Integer> order = new LinkedHashMap<>(items);
        for (Map.Entry<Integer, Integer> item : order.entrySet()) {
            if (item.getKey() == null || item.getKey() <= 0 ||
                    item.getValue() == null || item.getValue() < 1 || item.getValue() > 1_000_000)
                throw new IllegalArgumentException("Invalid product or quantity.");
        }

        try (Connection connection = db.connect()) {
            connection.setAutoCommit(false);
            try (PreparedStatement sale = connection.prepareStatement("INSERT INTO sales(customer_id) VALUES (?)");
                 PreparedStatement idQuery = connection.prepareStatement("SELECT last_insert_rowid()");
                 PreparedStatement reduce = connection.prepareStatement("""
                     UPDATE products SET stock_quantity = stock_quantity - ?
                     WHERE product_id = ? AND stock_quantity >= ?
                     """);
                 PreparedStatement price = connection.prepareStatement(
                         "SELECT price_paise, name FROM products WHERE product_id = ?");
                 PreparedStatement line = connection.prepareStatement("""
                     INSERT INTO sale_items(sale_id, product_id, quantity, unit_price_paise)
                     VALUES (?, ?, ?, ?)
                     """)) {

                // Insert first to obtain SQLite's write lock; no competing stock changes can
                // interleave while this transaction is writing.
                sale.setInt(1, customerId);
                sale.executeUpdate();

                int saleId;
                try (ResultSet result = idQuery.executeQuery()) {
                    if (!result.next()) throw new SQLException("Could not obtain sale ID.");
                    saleId = Math.toIntExact(result.getLong(1));
                }

                for (Map.Entry<Integer, Integer> item : order.entrySet()) {
                    int productId = item.getKey(), quantity = item.getValue();
                    reduce.setInt(1, quantity);
                    reduce.setInt(2, productId);
                    reduce.setInt(3, quantity);
                    if (reduce.executeUpdate() != 1)
                        throw new SQLException("Insufficient stock or missing product (ID " + productId + "). No sale was saved.");

                    price.setInt(1, productId);
                    long unitPrice;
                    try (ResultSet result = price.executeQuery()) {
                        if (!result.next()) throw new SQLException("Product no longer exists.");
                        unitPrice = result.getLong(1);
                    }

                    line.setInt(1, saleId);
                    line.setInt(2, productId);
                    line.setInt(3, quantity);
                    line.setLong(4, unitPrice);
                    line.executeUpdate();
                }

                connection.commit();
                return saleId;
            } catch (SQLException | RuntimeException ex) {
                Db.rollback(connection, ex);
                throw ex;
            }
        }
    }

    void cancelSale(int saleId) throws SQLException {
        try (Connection connection = db.connect()) {
            connection.setAutoCommit(false);
            try (PreparedStatement cancel = connection.prepareStatement("""
                     UPDATE sales SET status = 'CANCELLED'
                     WHERE sale_id = ? AND status = 'COMPLETED'
                     """);
                 PreparedStatement items = connection.prepareStatement(
                         "SELECT product_id, quantity FROM sale_items WHERE sale_id = ?");
                 PreparedStatement restore = connection.prepareStatement(
                         "UPDATE products SET stock_quantity = stock_quantity + ? WHERE product_id = ?")) {
                cancel.setInt(1, saleId);
                if (cancel.executeUpdate() != 1) throw new SQLException("Sale not found or already cancelled.");

                items.setInt(1, saleId);
                try (ResultSet result = items.executeQuery()) {
                    while (result.next()) {
                        restore.setInt(1, result.getInt("quantity"));
                        restore.setInt(2, result.getInt("product_id"));
                        if (restore.executeUpdate() != 1) throw new SQLException("Could not restore stock.");
                    }
                }
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                Db.rollback(connection, ex);
                throw ex;
            }
        }
    }

    List<Object[]> report(Report report) throws SQLException { return query(report.sql()); }

    Object[] metrics() throws SQLException {
        return query("""
            SELECT (SELECT COUNT(*) FROM products),
                   (SELECT COUNT(*) FROM products WHERE stock_quantity <= reorder_level),
                   (SELECT COUNT(*) FROM sales WHERE status = 'COMPLETED'),
                   (SELECT COALESCE(SUM(total_paise), 0) FROM sale_totals WHERE status = 'COMPLETED')
            """).get(0);
    }

    List<Object[]> recentSales() throws SQLException {
        return query("""
            SELECT t.sale_id, c.name, t.sold_at, t.status, t.total_paise
            FROM sale_totals t JOIN customers c ON c.customer_id = t.customer_id
            ORDER BY t.sale_id DESC LIMIT 8
            """);
    }

    List<Object[]> query(String sql, Object... parameters) throws SQLException {
        try (Connection connection = db.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            try (ResultSet result = statement.executeQuery()) {
                List<Object[]> rows = new ArrayList<>();
                int columns = result.getMetaData().getColumnCount();
                while (result.next()) {
                    Object[] row = new Object[columns];
                    for (int i = 0; i < columns; i++) row[i] = result.getObject(i + 1);
                    rows.add(row);
                }
                return rows;
            }
        }
    }

    private int execute(String sql, Object... parameters) throws SQLException {
        try (Connection connection = db.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            return statement.executeUpdate();
        }
    }

    private void change(String sql, Object... parameters) throws SQLException {
        if (execute(sql, parameters) != 1) throw new SQLException("Record not found.");
    }

    private static void bind(PreparedStatement statement, Object... parameters) throws SQLException {
        for (int i = 0; i < parameters.length; i++) statement.setObject(i + 1, parameters[i]);
    }

    static int number(Object value) { return ((Number) value).intValue(); }
    static long longNumber(Object value) { return ((Number) value).longValue(); }

    static String required(String value, int max, String field) {
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > max)
            throw new IllegalArgumentException(field + " must contain 1–" + max + " characters.");
        return trimmed;
    }

    private static String optional(String value, int max, String field) {
        String trimmed = value.trim();
        if (trimmed.length() > max) throw new IllegalArgumentException(field + " is too long.");
        return trimmed;
    }

    private static String email(String value) {
        String result = required(value, 120, "Email");
        if (!result.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
            throw new IllegalArgumentException("Enter a valid email address.");
        return result;
    }

    private static int stock(int value) {
        if (value < 0 || value > 1_000_000)
            throw new IllegalArgumentException("Stock and reorder level must be between 0 and 1000000.");
        return value;
    }
}
