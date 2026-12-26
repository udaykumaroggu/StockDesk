-- Example records. The stock balances already reflect the two completed sample sales.
INSERT INTO categories(category_id, name, description) VALUES
(1, 'Electronics', 'Computer and phone accessories'),
(2, 'Stationery', 'Office and school essentials'),
(3, 'Home & Living', 'Everyday household products');

INSERT INTO products(product_id, sku, name, category_id, price_paise, stock_quantity, reorder_level) VALUES
(1, 'EL-101', 'Wireless Mouse', 1, 79900, 23, 5),
(2, 'EL-102', 'USB-C Cable', 1, 29900, 3, 8),
(3, 'ST-201', 'A5 Notebook', 2, 14900, 47, 10),
(4, 'ST-202', 'Gel Pen Set', 2, 19900, 14, 5),
(5, 'HM-301', 'Steel Water Bottle', 3, 44900, 18, 5),
(6, 'HM-302', 'Desk Organizer', 3, 59900, 4, 5);

INSERT INTO customers(customer_id, name, email, phone) VALUES
(1, 'Ananya Sharma', 'ananya@example.com', '9000000001'),
(2, 'Rahul Reddy', 'rahul@example.com', '9000000002'),
(3, 'Priya Singh', 'priya@example.com', '9000000003'),
(4, 'Walk-in Customer', 'walkin@example.com', '');

INSERT INTO sales(sale_id, customer_id, status) VALUES
(1, 1, 'COMPLETED'),
(2, 2, 'COMPLETED'),
(3, 3, 'CANCELLED');

INSERT INTO sale_items(sale_id, product_id, quantity, unit_price_paise) VALUES
(1, 1, 2, 79900),
(1, 3, 3, 14900),
(2, 2, 2, 29900),
(2, 4, 1, 19900),
(3, 5, 1, 44900);
