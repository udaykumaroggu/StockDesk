package com.stockdesk;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Arrays;

final class StockDeskFrame extends JFrame {
    private static final Color NAVY = new Color(25, 40, 56);
    private static final Color TEAL = new Color(0, 117, 111);
    private static final Color BG = new Color(244, 247, 249);
    private static final Color TEXT = new Color(33, 49, 65);
    private static final Color MUTED = new Color(91, 108, 123);

    private final Store store;
    private final JLabel status = new JLabel("Ready");
    private final JTabbedPane tabs = new JTabbedPane();
    private final JLabel[] metricValues = new JLabel[4];
    private final Rows dashboardSales = new Rows("Sale #", "Customer", "Sold at (UTC)", "Status", "Total (₹)");
    private final Rows lowStock = new Rows("SKU", "Product", "Stock", "Reorder level");
    private final Rows categories = new Rows("ID", "Category", "Description");
    private final Rows products = new Rows("ID", "SKU", "Product", "Category", "Price (₹)", "Stock", "Reorder");
    private final Rows customers = new Rows("ID", "Customer", "Email", "Phone");
    private final Rows sales = new Rows("Sale #", "Customer", "Sold at (UTC)", "Status", "Total (₹)");
    private final Rows cart = new Rows("Product", "Quantity", "Unit price (₹)", "Estimate (₹)");
    private final Rows reports = new Rows("Results");
    private final JTextField search = new JTextField(24);
    private final JComboBox<Store.Choice> customerSelect = new JComboBox<>();
    private final JComboBox<Store.Choice> productSelect = new JComboBox<>();
    private final JSpinner quantity = new JSpinner(new SpinnerNumberModel(1, 1, 1_000_000, 1));
    private final JComboBox<String> reportSelect = new JComboBox<>();
    private final JLabel cartTotal = new JLabel("Estimated total: ₹0.00");
    private final LinkedHashMap<Integer, CartLine> cartItems = new LinkedHashMap<>();

    record CartLine(Store.Choice product, int count) {}

    @FunctionalInterface interface Task { void run() throws SQLException; }

    StockDeskFrame(Store store, String databasePath) throws SQLException {
        super("StockDesk | Inventory & Sales");
        this.store = store;
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(980, 660));
        setSize(1220, 800);
        setLocationRelativeTo(null);
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG);
        root.add(header(), BorderLayout.NORTH);
        tabs.setFont(new Font("SansSerif", Font.BOLD, 13));
        tabs.addTab("Dashboard", dashboard());
        tabs.addTab("Products", productPage());
        tabs.addTab("Categories", categoryPage());
        tabs.addTab("Customers", customerPage());
        tabs.addTab("Sales", salesPage());
        tabs.addTab("Reports", reportPage());
        root.add(tabs, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setBorder(new EmptyBorder(9, 16, 9, 16));
        status.setForeground(TEAL);
        footer.add(status, BorderLayout.WEST);
        JLabel location = new JLabel(databasePath);
        location.setForeground(MUTED);
        location.setToolTipText(databasePath);
        footer.add(location, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);
        refreshAll();
    }

    private JPanel header() {
        JPanel panel = new JPanel(new BorderLayout(10, 0));
        panel.setBackground(NAVY);
        panel.setBorder(new EmptyBorder(18, 24, 18, 24));
        JPanel brand = new JPanel(new GridLayout(2, 1, 0, 3));
        brand.setOpaque(false);
        JLabel name = new JLabel("StockDesk");
        name.setFont(new Font("SansSerif", Font.BOLD, 28));
        name.setForeground(Color.WHITE);
        JLabel subtitle = new JLabel("Inventory & sales management");
        subtitle.setForeground(new Color(181, 202, 215));
        brand.add(name);
        brand.add(subtitle);
        panel.add(brand, BorderLayout.WEST);
        JButton refresh = button("Refresh all", () -> {
            refreshAll();
            status.setText("Data refreshed");
        });
        panel.add(refresh, BorderLayout.EAST);
        return panel;
    }

    private JPanel dashboard() {
        JPanel page = page("Dashboard", "Live overview of your stock and completed sales");
        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setOpaque(false);
        JPanel metrics = new JPanel(new GridLayout(1, 4, 12, 0));
        metrics.setOpaque(false);
        String[] labels = {"Products", "Low-stock products", "Completed sales", "Sales revenue"};
        for (int i = 0; i < labels.length; i++) {
            JPanel card = new JPanel(new BorderLayout(0, 6));
            card.setBackground(Color.WHITE);
            card.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(219, 229, 233)),
                    new EmptyBorder(15, 17, 15, 17)));
            JLabel label = new JLabel(labels[i]);
            label.setForeground(MUTED);
            metricValues[i] = new JLabel("—");
            metricValues[i].setFont(new Font("SansSerif", Font.BOLD, 26));
            metricValues[i].setForeground(TEAL);
            card.add(label, BorderLayout.NORTH);
            card.add(metricValues[i], BorderLayout.CENTER);
            metrics.add(card);
        }
        content.add(metrics, BorderLayout.NORTH);
        JPanel data = new JPanel(new GridLayout(2, 1, 0, 14));
        data.setOpaque(false);
        data.add(section("Recent sales", dashboardSales.scroll));
        data.add(section("Reorder attention", lowStock.scroll));
        content.add(data, BorderLayout.CENTER);
        page.add(content, BorderLayout.CENTER);
        return page;
    }

    private JPanel productPage() {
        JPanel page = page("Products", "Manage inventory, prices, categories and reorder levels");
        JPanel bar = toolbar();
        bar.add(new JLabel("Search:"));
        bar.add(search);
        search.addActionListener(e -> run(() -> refreshProducts()));
        bar.add(button("Search", this::refreshProducts));
        bar.add(button("Clear", () -> { search.setText(""); refreshProducts(); }));
        bar.add(button("Add product", () -> productDialog(false)));
        bar.add(button("Edit selected", () -> productDialog(true)));
        bar.add(button("Delete selected", () -> {
            Object[] selected = products.selected();
            if (confirm("Delete " + selected[2] + "? Products referenced by sales cannot be deleted."))
                mutate(() -> store.deleteProduct(Store.number(selected[0])), "Product deleted");
        }));
        page.add(tableContent(bar, products.scroll), BorderLayout.CENTER);
        return page;
    }

    private JPanel categoryPage() {
        JPanel page = page("Categories", "Group products and maintain category details");
        JPanel bar = toolbar();
        bar.add(button("Add category", () -> categoryDialog(false)));
        bar.add(button("Edit selected", () -> categoryDialog(true)));
        bar.add(button("Delete selected", () -> {
            Object[] selected = categories.selected();
            if (confirm("Delete " + selected[1] + "? Categories containing products cannot be deleted."))
                mutate(() -> store.deleteCategory(Store.number(selected[0])), "Category deleted");
        }));
        page.add(tableContent(bar, categories.scroll), BorderLayout.CENTER);
        return page;
    }

    private JPanel customerPage() {
        JPanel page = page("Customers", "Maintain customer records and contact information");
        JPanel bar = toolbar();
        bar.add(button("Add customer", () -> customerDialog(false)));
        bar.add(button("Edit selected", () -> customerDialog(true)));
        bar.add(button("Delete selected", () -> {
            Object[] selected = customers.selected();
            if (confirm("Delete " + selected[1] + "? Customers with sales history cannot be deleted."))
                mutate(() -> store.deleteCustomer(Store.number(selected[0])), "Customer deleted");
        }));
        page.add(tableContent(bar, customers.scroll), BorderLayout.CENTER);
        return page;
    }

    private JPanel salesPage() {
        JPanel page = page("Sales", "Create a multi-item sale or review and cancel existing transactions");
        JPanel body = new JPanel(new GridLayout(2, 1, 0, 14));
        body.setOpaque(false);
        JPanel checkout = new JPanel(new BorderLayout(0, 8));
        checkout.setOpaque(false);
        JPanel controls = new JPanel(new GridLayout(2, 1, 0, 3));
        controls.setOpaque(false);
        JPanel customerBar = toolbar();
        customerBar.add(new JLabel("Customer:"));
        customerSelect.setPreferredSize(new Dimension(360, 28));
        customerBar.add(customerSelect);
        controls.add(customerBar);
        JPanel productBar = toolbar();
        productBar.add(new JLabel("Product:"));
        productSelect.setPreferredSize(new Dimension(420, 28));
        productBar.add(productSelect);
        productBar.add(new JLabel("Qty:"));
        quantity.setPreferredSize(new Dimension(70, 28));
        productBar.add(quantity);
        productBar.add(button("Add item", this::addToCart));
        productBar.add(button("Remove selected", this::removeCartItem));
        controls.add(productBar);
        checkout.add(controls, BorderLayout.NORTH);
        checkout.add(cart.scroll, BorderLayout.CENTER);
        JPanel finish = toolbar();
        cartTotal.setFont(new Font("SansSerif", Font.BOLD, 15));
        cartTotal.setForeground(TEAL);
        finish.add(cartTotal);
        finish.add(button("Complete sale", this::completeSale));
        finish.add(button("Clear cart", () -> { cartItems.clear(); refreshCart(); }));
        checkout.add(finish, BorderLayout.SOUTH);
        body.add(section("New sale", checkout));

        JPanel history = new JPanel(new BorderLayout(0, 8));
        history.setOpaque(false);
        JPanel historyBar = toolbar();
        historyBar.add(button("View selected sale", this::viewSale));
        historyBar.add(button("Cancel selected sale", () -> {
            Object[] selected = sales.selected();
            int id = Store.number(selected[0]);
            if (confirm("Cancel sale #" + id + " and restore its stock?")) {
                mutate(() -> store.cancelSale(id), "Sale #" + id + " cancelled; stock restored");
            }
        }));
        history.add(historyBar, BorderLayout.NORTH);
        history.add(sales.scroll, BorderLayout.CENTER);
        body.add(section("Sales history", history));
        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private JPanel reportPage() {
        JPanel page = page("Reports", "Analyze sales, inventory and customers using SQL joins, groups and subqueries");
        JPanel bar = toolbar();
        for (Store.Report report : Store.REPORTS) reportSelect.addItem(report.title());
        reportSelect.setPreferredSize(new Dimension(330, 28));
        bar.add(new JLabel("Report:"));
        bar.add(reportSelect);
        bar.add(button("Run report", this::refreshReport));
        reportSelect.addActionListener(e -> run(this::refreshReport));
        page.add(tableContent(bar, reports.scroll), BorderLayout.CENTER);
        return page;
    }

    private void categoryDialog(boolean edit) throws SQLException {
        Object[] row = edit ? categories.selected() : null;
        JTextField name = field(edit ? row[1] : "");
        JTextField description = field(edit ? row[2] : "");
        if (form(edit ? "Edit category" : "Add category", new String[]{"Name", "Description"}, name, description))
            mutate(() -> {
                if (edit) store.updateCategory(Store.number(row[0]), name.getText(), description.getText());
                else store.addCategory(name.getText(), description.getText());
            }, edit ? "Category updated" : "Category added");
    }

    private void productDialog(boolean edit) throws SQLException {
        Object[] row = edit ? products.selected() : null;
        JComboBox<Store.Choice> categoriesCombo = new JComboBox<>();
        replaceChoices(categoriesCombo, store.categoryChoices());
        if (categoriesCombo.getItemCount() == 0) throw new IllegalArgumentException("Add a category first.");
        if (edit) selectId(categoriesCombo, Store.number(row[7]));
        JTextField sku = field(edit ? row[1] : "");
        JTextField name = field(edit ? row[2] : "");
        JTextField price = field(edit ? Money.input(Store.longNumber(row[4])) : "");
        JTextField stock = field(edit ? row[5] : "0");
        JTextField reorder = field(edit ? row[6] : "5");
        if (form(edit ? "Edit product" : "Add product",
                 new String[]{"SKU", "Name", "Category", "Price (₹)", "Stock quantity", "Reorder level"},
                 sku, name, categoriesCombo, price, stock, reorder)) {
            int categoryId = choice(categoriesCombo, "category").id();
            long amount = Money.parse(price.getText());
            int current = wholeNumber(stock.getText(), "Stock");
            int level = wholeNumber(reorder.getText(), "Reorder level");
            mutate(() -> {
                if (edit) store.updateProduct(Store.number(row[0]), sku.getText(), name.getText(),
                        categoryId, amount, current, level, Store.number(row[5]));
                else store.addProduct(sku.getText(), name.getText(), categoryId, amount, current, level);
            }, edit ? "Product updated" : "Product added");
        }
    }

    private void customerDialog(boolean edit) throws SQLException {
        Object[] row = edit ? customers.selected() : null;
        JTextField name = field(edit ? row[1] : "");
        JTextField email = field(edit ? row[2] : "");
        JTextField phone = field(edit ? row[3] : "");
        if (form(edit ? "Edit customer" : "Add customer", new String[]{"Name", "Email", "Phone"}, name, email, phone))
            mutate(() -> {
                if (edit) store.updateCustomer(Store.number(row[0]), name.getText(), email.getText(), phone.getText());
                else store.addCustomer(name.getText(), email.getText(), phone.getText());
            }, edit ? "Customer updated" : "Customer added");
    }

    private void addToCart() {
        Store.Choice product = choice(productSelect, "product");
        try { quantity.commitEdit(); }
        catch (java.text.ParseException ex) { throw new IllegalArgumentException("Enter a valid quantity."); }
        int count = (Integer) quantity.getValue();
        CartLine existing = cartItems.get(product.id());
        if (existing != null) count += existing.count();
        if (count > product.stock()) throw new IllegalArgumentException("Requested quantity exceeds available stock.");
        cartItems.put(product.id(), new CartLine(product, count));
        quantity.setValue(1);
        refreshCart();
    }

    private void removeCartItem() {
        Object[] row = cart.selected();
        cartItems.remove(Store.number(row[4]));
        refreshCart();
    }

    private void refreshCart() {
        List<Object[]> rows = new ArrayList<>();
        long total = 0;
        for (CartLine line : cartItems.values()) {
            long subtotal = line.product().pricePaise() * line.count();
            total = Math.addExact(total, subtotal);
            rows.add(new Object[]{line.product().label(), line.count(), line.product().pricePaise(),
                    subtotal, line.product().id()});
        }
        cart.set(rows, 2, 3);
        cartTotal.setText("Estimated total: " + Money.format(total));
    }

    private void completeSale() throws SQLException {
        Store.Choice customer = choice(customerSelect, "customer");
        if (cartItems.isEmpty()) throw new IllegalArgumentException("Add at least one product.");
        if (!confirm("Complete this sale for " + customer.label() + "? Current prices and stock will be checked.")) return;
        Map<Integer, Integer> order = new LinkedHashMap<>();
        cartItems.forEach((id, line) -> order.put(id, line.count()));
        int id = store.createSale(customer.id(), order);
        cartItems.clear();
        refreshCart();
        status.setText("Sale #" + id + " completed successfully");
        try {
            refreshAll();
            Object[] sale = store.query("SELECT total_paise FROM sale_totals WHERE sale_id = ?", id).get(0);
            JOptionPane.showMessageDialog(this, "Sale #" + id + " completed. Total: " +
                    Money.format(Store.longNumber(sale[0])), "Sale recorded", JOptionPane.INFORMATION_MESSAGE);
        } catch (SQLException ex) {
            showError("Sale #" + id + " was saved, but the screen could not refresh: " + ex.getMessage());
        }
    }

    private void viewSale() throws SQLException {
        Object[] selected = sales.selected();
        int id = Store.number(selected[0]);
        Rows details = new Rows("SKU", "Product", "Quantity", "Unit price (₹)", "Line total (₹)");
        details.set(store.saleItems(id), 3, 4);
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.add(new JLabel("Sale #" + id + "  |  " + selected[1] + "  |  " + selected[3] +
                "  |  " + Money.format(Store.longNumber(selected[4]))), BorderLayout.NORTH);
        panel.add(details.scroll, BorderLayout.CENTER);
        panel.setPreferredSize(new Dimension(720, 260));
        JOptionPane.showMessageDialog(this, panel, "Sale details", JOptionPane.PLAIN_MESSAGE);
    }

    private void refreshProducts() throws SQLException { products.set(store.products(search.getText()), 4); }

    private void refreshReport() throws SQLException {
        int index = reportSelect.getSelectedIndex();
        if (index < 0) return;
        Store.Report report = Store.REPORTS.get(index);
        reports.headers(report.headers());
        reports.set(store.report(report), report.moneyColumns());
    }

    private void refreshAll() throws SQLException {
        Object[] values = store.metrics();
        for (int i = 0; i < 3; i++) metricValues[i].setText(values[i].toString());
        metricValues[3].setText(Money.format(Store.longNumber(values[3])));
        dashboardSales.set(store.recentSales(), 4);
        lowStock.set(store.report(Store.REPORTS.get(5)));
        categories.set(store.categories());
        refreshProducts();
        customers.set(store.customers());
        sales.set(store.sales(), 4);
        replaceChoices(customerSelect, store.customerChoices());
        replaceChoices(productSelect, store.productChoices());
        refreshReport();
    }

    private void mutate(Task action, String message) throws SQLException {
        action.run();
        status.setText(message);
        try { refreshAll(); }
        catch (SQLException ex) { showError(message + ", but the screen could not refresh: " + ex.getMessage()); }
    }

    private void run(Task task) {
        try { task.run(); }
        catch (SQLException | RuntimeException ex) { showError(friendly(ex)); }
    }

    private static String friendly(Exception ex) {
        String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        if (message.contains("UNIQUE constraint failed")) return "That value already exists. Use a unique SKU, email or category name.";
        if (message.contains("FOREIGN KEY constraint failed")) return "This record is linked to another record and cannot be deleted, or the selected reference is invalid.";
        if (message.contains("CHECK constraint failed")) return "The value violates a database constraint. Check the allowed ranges.";
        return message;
    }

    private void showError(String message) {
        status.setText("Action needs attention");
        JOptionPane.showMessageDialog(this, message, "StockDesk", JOptionPane.ERROR_MESSAGE);
    }

    private boolean confirm(String message) {
        return JOptionPane.showConfirmDialog(this, message, "Confirm", JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION;
    }

    private boolean form(String title, String[] names, JComponent... fields) {
        JPanel panel = new JPanel(new GridLayout(names.length, 2, 8, 8));
        panel.setBorder(new EmptyBorder(8, 8, 8, 8));
        for (int i = 0; i < names.length; i++) {
            panel.add(new JLabel(names[i]));
            panel.add(fields[i]);
        }
        return JOptionPane.showConfirmDialog(this, panel, title, JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION;
    }

    private static JTextField field(Object value) { return new JTextField(String.valueOf(value), 20); }

    private static int wholeNumber(String input, String label) {
        try { return Integer.parseInt(input.trim()); }
        catch (NumberFormatException ex) { throw new IllegalArgumentException(label + " must be a whole number."); }
    }

    private static Store.Choice choice(JComboBox<Store.Choice> combo, String label) {
        Store.Choice result = (Store.Choice) combo.getSelectedItem();
        if (result == null) throw new IllegalArgumentException("Select a " + label + " first.");
        return result;
    }

    private static void replaceChoices(JComboBox<Store.Choice> combo, List<Store.Choice> choices) {
        Store.Choice selected = (Store.Choice) combo.getSelectedItem();
        combo.removeAllItems();
        choices.forEach(combo::addItem);
        if (selected != null) selectId(combo, selected.id());
    }

    private static void selectId(JComboBox<Store.Choice> combo, int id) {
        for (int i = 0; i < combo.getItemCount(); i++)
            if (combo.getItemAt(i).id() == id) { combo.setSelectedIndex(i); return; }
    }

    private JButton button(String label, Task task) {
        JButton button = new JButton(label);
        button.setFont(new Font("SansSerif", Font.BOLD, 12));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setMargin(new Insets(5, 10, 5, 10));
        button.addActionListener(e -> run(task));
        return button;
    }

    private static JPanel page(String title, String subtitle) {
        JPanel page = new JPanel(new BorderLayout(0, 14));
        page.setBackground(BG);
        page.setBorder(new EmptyBorder(20, 22, 18, 22));
        JPanel heading = new JPanel(new GridLayout(2, 1, 0, 3));
        heading.setOpaque(false);
        JLabel label = new JLabel(title);
        label.setFont(new Font("SansSerif", Font.BOLD, 24));
        label.setForeground(TEXT);
        JLabel sub = new JLabel(subtitle);
        sub.setForeground(MUTED);
        heading.add(label);
        heading.add(sub);
        page.add(heading, BorderLayout.NORTH);
        return page;
    }

    private static JPanel section(String title, JComponent content) {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);
        JLabel label = new JLabel(title);
        label.setFont(new Font("SansSerif", Font.BOLD, 15));
        label.setForeground(TEXT);
        panel.add(label, BorderLayout.NORTH);
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    private static JPanel toolbar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        bar.setOpaque(false);
        return bar;
    }

    private static JPanel tableContent(JComponent top, JComponent table) {
        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setOpaque(false);
        body.add(top, BorderLayout.NORTH);
        body.add(table, BorderLayout.CENTER);
        return body;
    }

    private static final class Rows {
        final JTable table;
        final JScrollPane scroll;
        final DefaultTableModel model;
        List<Object[]> raw = List.of();

        Rows(String... headers) {
            model = new DefaultTableModel(headers, 0) {
                @Override public boolean isCellEditable(int row, int column) { return false; }
            };
            table = new JTable(model);
            table.setRowHeight(27);
            table.setFont(new Font("SansSerif", Font.PLAIN, 13));
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            table.setFillsViewportHeight(true);
            table.setAutoCreateRowSorter(true);
            table.setGridColor(new Color(232, 238, 241));
            table.setSelectionBackground(new Color(207, 233, 230));
            table.setSelectionForeground(TEXT);
            JTableHeader head = table.getTableHeader();
            head.setFont(new Font("SansSerif", Font.BOLD, 12));
            head.setReorderingAllowed(false);
            scroll = new JScrollPane(table);
            scroll.setBorder(BorderFactory.createLineBorder(new Color(216, 226, 231)));
        }

        void headers(String[] headers) {
            model.setDataVector(new Object[0][], headers);
            raw = List.of();
        }

        void set(List<Object[]> data, int... currencyColumns) {
            raw = data;
            model.setRowCount(0);
            for (Object[] row : data) {
                Object[] display = Arrays.copyOf(row, model.getColumnCount());
                for (int index : currencyColumns)
                    display[index] = Money.format(Store.longNumber(row[index]));
                model.addRow(display);
            }
        }

        Object[] selected() {
            int selected = table.getSelectedRow();
            if (selected < 0) throw new IllegalArgumentException("Select a row first.");
            return raw.get(table.convertRowIndexToModel(selected));
        }
    }
}
