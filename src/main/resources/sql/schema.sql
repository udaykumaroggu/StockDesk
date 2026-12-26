-- StockDesk database (SQLite).
-- Foreign key enforcement is enabled by Db.java on every JDBC connection.

CREATE TABLE IF NOT EXISTS categories (
    category_id INTEGER PRIMARY KEY,
    name TEXT NOT NULL COLLATE NOCASE UNIQUE CHECK (length(trim(name)) BETWEEN 1 AND 80),
    description TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS products (
    product_id INTEGER PRIMARY KEY,
    sku TEXT NOT NULL COLLATE NOCASE UNIQUE CHECK (length(trim(sku)) BETWEEN 1 AND 30),
    name TEXT NOT NULL CHECK (length(trim(name)) BETWEEN 1 AND 100),
    category_id INTEGER NOT NULL REFERENCES categories(category_id) ON DELETE RESTRICT,
    price_paise INTEGER NOT NULL CHECK (typeof(price_paise) = 'integer' AND price_paise BETWEEN 0 AND 100000000),
    stock_quantity INTEGER NOT NULL DEFAULT 0 CHECK (typeof(stock_quantity) = 'integer' AND stock_quantity BETWEEN 0 AND 1000000),
    reorder_level INTEGER NOT NULL DEFAULT 5 CHECK (typeof(reorder_level) = 'integer' AND reorder_level BETWEEN 0 AND 1000000)
);

CREATE TABLE IF NOT EXISTS customers (
    customer_id INTEGER PRIMARY KEY,
    name TEXT NOT NULL CHECK (length(trim(name)) BETWEEN 1 AND 100),
    email TEXT NOT NULL COLLATE NOCASE UNIQUE CHECK (length(trim(email)) BETWEEN 3 AND 120),
    phone TEXT NOT NULL DEFAULT '' CHECK (length(phone) <= 30)
);

CREATE TABLE IF NOT EXISTS sales (
    sale_id INTEGER PRIMARY KEY AUTOINCREMENT,
    customer_id INTEGER NOT NULL REFERENCES customers(customer_id) ON DELETE RESTRICT,
    sold_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status TEXT NOT NULL DEFAULT 'COMPLETED' CHECK (status IN ('COMPLETED', 'CANCELLED'))
);

CREATE TABLE IF NOT EXISTS sale_items (
    sale_id INTEGER NOT NULL REFERENCES sales(sale_id) ON DELETE RESTRICT,
    product_id INTEGER NOT NULL REFERENCES products(product_id) ON DELETE RESTRICT,
    quantity INTEGER NOT NULL CHECK (typeof(quantity) = 'integer' AND quantity BETWEEN 1 AND 1000000),
    unit_price_paise INTEGER NOT NULL CHECK (typeof(unit_price_paise) = 'integer' AND unit_price_paise BETWEEN 0 AND 100000000),
    PRIMARY KEY (sale_id, product_id)
);

CREATE INDEX IF NOT EXISTS idx_products_category ON products(category_id);
CREATE INDEX IF NOT EXISTS idx_products_name ON products(name COLLATE NOCASE);
CREATE INDEX IF NOT EXISTS idx_sales_customer ON sales(customer_id);
CREATE INDEX IF NOT EXISTS idx_sales_status_date ON sales(status, sold_at);
CREATE INDEX IF NOT EXISTS idx_sale_items_product ON sale_items(product_id);

CREATE VIEW IF NOT EXISTS sale_totals AS
SELECT s.sale_id, s.customer_id, s.sold_at, s.status,
       COALESCE(SUM(i.quantity * i.unit_price_paise), 0) AS total_paise
FROM sales s LEFT JOIN sale_items i ON i.sale_id = s.sale_id
GROUP BY s.sale_id, s.customer_id, s.sold_at, s.status;
