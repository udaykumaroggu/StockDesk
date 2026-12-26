"""Verify the SQLite schema and SQL reports independently of Java/Maven."""
from pathlib import Path
import sqlite3
import re

root = Path(__file__).resolve().parents[1]
resources = root / "src/main/resources/sql"
connection = sqlite3.connect(":memory:")
connection.execute("PRAGMA foreign_keys = ON")
connection.executescript((resources / "schema.sql").read_text())
connection.executescript((resources / "seed.sql").read_text())

def scalar(sql, params=()):
    return connection.execute(sql, params).fetchone()[0]

def assert_rejected(sql, params=()):
    try:
        connection.execute(sql, params)
    except sqlite3.IntegrityError:
        connection.rollback()
        return
    raise AssertionError(f"Constraint not enforced: {sql}")

assert scalar("SELECT COUNT(*) FROM products") == 6
assert scalar("SELECT SUM(total_paise) FROM sale_totals WHERE status='COMPLETED'") == 284200
assert scalar("SELECT COUNT(*) FROM sqlite_master WHERE type='index' AND name LIKE 'idx_%'") == 5
assert not connection.execute("PRAGMA foreign_key_check").fetchall()
assert_rejected("INSERT INTO products(sku,name,category_id,price_paise,stock_quantity) VALUES ('BAD','Bad',999,100,1)")
assert_rejected("INSERT INTO categories(name) VALUES ('electronics')")
assert_rejected("UPDATE products SET stock_quantity=-1 WHERE product_id=1")
assert_rejected("DELETE FROM products WHERE product_id=1")
assert_rejected("INSERT INTO sale_items VALUES (1,1,1,100)")

# Use the exact report SQL text blocks from the Java DAO.
source = (root / "src/main/java/com/stockdesk/Store.java").read_text()
reports = re.findall(r'new Report\("([^"]+)",.*?"""(.*?)"""', source, flags=re.S)
assert len(reports) == 7
results = {}
for name, sql in reports:
    results[name] = connection.execute(sql).fetchall()
    print(f"PASS report: {name} ({len(results[name])} rows)")
assert results["Category sales"] == [
    ("Electronics", 4, 219600),
    ("Stationery", 4, 64600),
    ("Home & Living", 0, 0),
]
assert [row[0] for row in results["Customers without completed sales"]] == ["Priya Singh", "Walk-in Customer"]
assert len(results["Low stock"]) == 2
assert results["Daily sales (UTC)"][0][1:] == (2, 284200)

# Simulate the SQL steps of one failed sale, matching the Java transaction.
# The insert and first stock reduction should disappear after rollback.
stock_before = scalar("SELECT stock_quantity FROM products WHERE product_id=1")
sales_before = scalar("SELECT COUNT(*) FROM sales")
lines_before = scalar("SELECT COUNT(*) FROM sale_items")
try:
    with connection:
        sale_id = connection.execute("INSERT INTO sales(customer_id) VALUES (?)", (1,)).lastrowid
        cursor = connection.execute(
            "UPDATE products SET stock_quantity=stock_quantity-? WHERE product_id=? AND stock_quantity>=?",
            (1, 1, 1),
        )
        assert cursor.rowcount == 1
        connection.execute("INSERT INTO sale_items VALUES (?,?,?,?)", (sale_id, 1, 1, 79900))
        cursor = connection.execute(
            "UPDATE products SET stock_quantity=stock_quantity-? WHERE product_id=? AND stock_quantity>=?",
            (999, 2, 999),
        )
        if cursor.rowcount != 1:
            raise ValueError("Insufficient stock")
except ValueError:
    pass
assert scalar("SELECT COUNT(*) FROM sales") == sales_before
assert scalar("SELECT COUNT(*) FROM sale_items") == lines_before
assert scalar("SELECT stock_quantity FROM products WHERE product_id=1") == stock_before
assert connection.execute("PRAGMA integrity_check").fetchone()[0] == "ok"
connection.close()
print("PASS: SQLite schema, constraints, indexes, 7 report queries, seed totals, and rollback SQL.")
