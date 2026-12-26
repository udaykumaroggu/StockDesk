# StockDesk — Inventory & Sales Management System

A complete Java desktop application demonstrating relational database design and JDBC integration. The application manages a small retail store's products, categories, customers and sales, with persistent storage using SQLite.

## Technologies

- Java 17 or later
- Swing (desktop graphical user interface)
- SQLite (embedded relational database)
- JDBC with Xerial SQLite JDBC
- Maven (build and dependency management)

No separate database server, web browser, account or password is needed. Maven needs internet access the first time it downloads dependencies.

## Run on Windows

1. Install a **JDK 17 or later** and **Apache Maven**. Make sure both are added to PATH.
2. Extract the ZIP completely. Open the extracted `StockDesk` folder (the folder containing `pom.xml`).
3. Open PowerShell in that folder and verify your installation:

   ```powershell
   java -version
   mvn -version
   ```

4. Build:

   ```powershell
   mvn clean package
   ```

5. Start the desktop application:

   ```powershell
   java -jar target/stockdesk.jar
   ```

Alternatively, double-click `run.bat` to build and launch automatically. Use `./run.sh` on macOS/Linux.

If you use IntelliJ IDEA or Eclipse, import the folder as a Maven project, synchronize dependencies and run `com.stockdesk.Main`.

**Important:** This delivery contains the complete source code and build configuration, not a pre-built JAR. The Maven package command creates the executable JAR on your machine.

### What you should see

On the first startup, the application creates `data/stockdesk.db` and inserts demonstration records. The initial dashboard is expected to display:

| Metric | Initial value |
|---|---:|
| Products | 6 |
| Low-stock products | 2 |
| Completed sales | 2 |
| Sales revenue | ₹2,842.00 |

There is one additional cancelled sale in the sales history, excluded from revenue. Sample names, emails and phone numbers are fictional.

## Features

| Module | What you can do |
|---|---|
| Dashboard | View inventory count, low-stock alerts, completed sales and revenue |
| Products | Add, search, view, edit and delete products; manage category, price and stock |
| Categories | Create, view, update and delete product categories |
| Customers | Create, view, update and delete customer records |
| Sales | Add multiple products, check stock, complete sales, view historical line items and cancel sales |
| Reports | Category sales, best-selling products, customer spending, above-average prices, non-buying customers, low stock and daily sales |

Foreign keys prevent records with dependent rows from being deleted. For auditability, sales are cancelled rather than physically deleted. Cancelled sales retain their line items, restore stock and do not contribute to completed-sale totals.

## Demonstration — recommended order

1. Open **Dashboard** and explain the four metrics.
2. Open **Categories** and create a category called Accessories.
3. Open **Products**, create SKU `AC-001` with name Phone Stand, price `249.00`, stock `10` and reorder level `3`. Assign it to Accessories.
4. Edit the product to change its price to `279.00`. Search by SKU. Show the search results.
5. Open **Customers** and add a customer with a unique email.
6. Open **Sales**. Select the new customer, choose Phone Stand and add quantity 2. Add another product, then complete the sale.
7. Return to **Products** and verify Phone Stand stock is 8.
8. Open **Reports** and demonstrate one JOIN/aggregation report and one subquery report.
9. Open **Sales**, select your sale and cancel it. Verify the stock returns to 10 and completed-sale revenue decreases appropriately.
10. Try deleting the sold product. It is rejected to preserve historical sales. For a successful delete demo, first create an unused product and then delete it.

## Project folder

```
StockDesk/
├── pom.xml
├── run.bat
├── run.sh
├── README.md
├── .gitignore
├── docs/
│   ├── PROJECT_REPORT.md
│   ├── queries.sql
│   └── VALIDATION.md
├── tests/
│   └── check_sql.py
└── src/main/
    ├── java/com/stockdesk/
    │   ├── Main.java           Application entry point
    │   ├── Db.java             JDBC connection and database initialization
    │   ├── Money.java          Exact currency conversion
    │   ├── Store.java          Data access and business transactions
    │   ├── StockDeskFrame.java Swing interface
    │   └── SelfTest.java       JDBC integration tests
    └── resources/sql/
        ├── schema.sql          DDL, constraints, indexes and view
        └── seed.sql            Demonstration data
```

## Application architecture

```
Swing interface (StockDeskFrame)
            |
            v
Data access / transaction logic (Store)
            |
            v
JDBC connection factory (Db)
            |
            v
SQLite database (data/stockdesk.db)
```

The GUI does not construct SQL from user input. It calls Store methods, which use JDBC PreparedStatement parameter binding.

## Database design summary

```
categories (1) --------< products (many)
customers  (1) --------< sales (many)
sales      (1) --------< sale_items (many)
products   (1) --------< sale_items (many)
```

The sales-to-products relationship is many-to-many, resolved by the `sale_items` bridge table with a composite primary key `(sale_id, product_id)`.

The schema uses primary keys, foreign keys, UNIQUE, NOT NULL and CHECK constraints. Monetary amounts are stored as integer paise, avoiding rounding errors with binary floating point. Historical sold prices live in the sale item records. Sale totals are calculated from the items rather than duplicated in the sales table.

See **docs/PROJECT_REPORT.md** for the ER diagram, 3NF explanation, data dictionary, SQL feature mapping and presentation explanation.

## Test the application

Run the JDBC integration self-test (uses an isolated temporary SQLite database, not your own data):

```powershell
mvn clean package
java -jar target/stockdesk.jar --self-test
```

The test covers CRUD, duplicate and invalid foreign keys, parameter binding, invalid prices, stale stock edits, multi-product checkout, rollback when stock is insufficient, historical prices, cancellation, reports, database integrity and persistence.

Run a quick text-mode summary without opening the GUI:

```powershell
java -jar target/stockdesk.jar --summary
```

Optional SQL-only verification if Python 3 is installed:

```powershell
python tests/check_sql.py
```

## Empty database and alternate database locations

To start with an empty, separate database rather than the demonstration database:

```powershell
java "-Dstockdesk.db=data/empty.db" -jar target/stockdesk.jar --empty
```

The application only seeds a brand-new database; subsequent startups keep existing data. You can also use a different file path through the `stockdesk.db` system property.

To reset your demo, close the application, **back up** the `data` directory, delete or move the original `data/stockdesk.db` file and start again. This removes data from that database, so only do it when you no longer need its records.

## SQL files

The application automatically reads the schema and seed scripts from its packaged resources. Do not import them manually into the application's own database. If you want to inspect them, use an independent SQLite database in DB Browser for SQLite or SQLite CLI. Enable foreign keys in your external SQLite connection using `PRAGMA foreign_keys = ON;`. The read-only examples in `docs/queries.sql` can be executed on a populated database.

## Troubleshooting

- **java is not recognized:** Install a JDK and add its bin directory to PATH. Open a new terminal.
- **mvn is not recognized:** Install Maven, add its bin directory to PATH, and open a new terminal.
- **No POM in this directory:** In PowerShell, change into the extracted StockDesk folder using `cd StockDesk` from its parent.
- **Unable to access jarfile:** Run `mvn clean package` and check that `target/stockdesk.jar` exists.
- **Dependency download failed:** Connect to the internet or configure your authorized Maven repository/proxy.
- **Database locked:** Close other tools or app instances editing the same file, then retry.
- **No graphical desktop:** Use `--summary` or `--self-test`.
- **Record cannot be deleted:** A related product or sale references it. This is intentional foreign-key protection.

This is an educational, local desktop project. There are no online accounts, payment integration, invoices or role-based permissions. The source and SQL are suitable for explaining and extending the requested database/JDBC concepts.
