-- StockDesk: read-only examples for a database containing sample data.
-- All monetary columns use paise; divide by 100.0 to display rupees.

-- INNER JOIN: show each product with its category.
SELECT p.sku, p.name, c.name AS category,
       p.price_paise / 100.0 AS price_rupees, p.stock_quantity
FROM products p JOIN categories c ON c.category_id = p.category_id
ORDER BY p.name;

-- JOIN and view: sales with customer names and calculated sale totals.
SELECT t.sale_id, c.name AS customer, t.status, t.sold_at,
       t.total_paise / 100.0 AS total_rupees
FROM sale_totals t JOIN customers c ON c.customer_id = t.customer_id
ORDER BY t.sale_id DESC;

-- LEFT JOIN, GROUP BY and aggregation: include categories with zero completed sales.
SELECT c.name AS category,
       COALESCE(SUM(CASE WHEN s.status = 'COMPLETED' THEN i.quantity ELSE 0 END), 0) AS units,
       COALESCE(SUM(CASE WHEN s.status = 'COMPLETED' THEN i.quantity*i.unit_price_paise ELSE 0 END), 0) / 100.0 AS revenue_rupees
FROM categories c
LEFT JOIN products p ON p.category_id = c.category_id
LEFT JOIN sale_items i ON i.product_id = p.product_id
LEFT JOIN sales s ON s.sale_id = i.sale_id
GROUP BY c.category_id, c.name
ORDER BY revenue_rupees DESC;

-- Aggregation: customer spending, including customers with no completed sales.
SELECT c.name, COUNT(t.sale_id) AS completed_sales, COALESCE(SUM(t.total_paise), 0) / 100.0 AS spent_rupees
FROM customers c LEFT JOIN sale_totals t
ON t.customer_id = c.customer_id AND t.status = 'COMPLETED'
GROUP BY c.customer_id, c.name
ORDER BY spent_rupees DESC;

-- Scalar subquery: products priced above average.
SELECT sku, name, price_paise / 100.0 AS price_rupees
FROM products
WHERE price_paise > (SELECT AVG(price_paise) FROM products)
ORDER BY price_paise DESC;

-- Correlated subquery: customers with no completed sale.
SELECT c.name, c.email
FROM customers c
WHERE NOT EXISTS (
    SELECT 1 FROM sales s WHERE s.customer_id = c.customer_id AND s.status = 'COMPLETED'
);

-- Low-stock inventory.
SELECT sku, name, stock_quantity, reorder_level
FROM products WHERE stock_quantity <= reorder_level
ORDER BY stock_quantity;

-- Query-plan inspection for an indexed customer lookup.
EXPLAIN QUERY PLAN SELECT * FROM sales WHERE customer_id = 1;

-- Inspect the five explicit indexes.
SELECT name, tbl_name, sql FROM sqlite_master
WHERE type = 'index' AND name LIKE 'idx_%' ORDER BY name;

-- Verify database integrity.
PRAGMA foreign_key_check;
PRAGMA integrity_check;
