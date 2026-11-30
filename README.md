# Chemical-Factory

### Chemical Manufacturing & Enterprise Resource Operations Platform

[![Java](https://img.shields.io/badge/Java-17-orange.svg)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.4-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16%20Alpine-blue.svg)](https://www.postgresql.org/)
[![JaCoCo Coverage](https://img.shields.io/badge/Coverage->93%25-success.svg)](build/reports/jacoco/test/html/index.html)
[![License](https://img.shields.io/badge/License-Proprietary-red.svg)]()

---

## 1. Executive Summary & Product Vision

**Chemical-Factory** is a purpose-built, production-grade operational backend and management platform engineered specifically for chemical manufacturing plants. Unlike generic, bloated enterprise ERP systems designed for generic commercial retail or assembly-line discrete manufacturing, Chemical-Factory is designed from the ground up around the strict physical, chemical, laboratory, and financial realities of chemical processing.

### Why Chemical Manufacturing Requires a Dedicated Platform
* **Strict Quality Isolation (Quarantine Gate)**: In a chemical plant, raw materials can never go directly to production. Unverified chemicals can contaminate reactors, ruin bulk batches, damage equipment, or trigger catastrophic safety hazards. Every incoming material must physically and logically enter **`QUARANTINE`** until certified by QC chemists.
* **Analytical Testing & COA Generation**: Acceptance is not a simple physical count. It requires analytical assays: purity percentages, pH measurements, appearance, and the official issuance of a **Certificate of Analysis (COA)** before a single liter or kilogram is released.
* **Physical Chemical Lot Genealogy**: Every delivery receives an internal tracked chemical lot number (`LOT-...`), linked to the supplier purchase order, external vendor batch, and storage zone.
* **Shelf Life & Hazardous Expiry Management**: Chemicals degrade, decompose, or become volatile over time. Expired lots must be automatically locked out of inventory, separated from available stock, and blocked from production consumption or customer dispatch.
* **Multi-Tier FIFO Landed Costing & Yield Economics**: Chemical manufacturing margins fluctuate with raw material feedstock pricing and reactor conversion energy costs. The system computes granular, multi-tier Cost of Goods Sold (COGS) based on First-In, First-Out (FIFO) lot depletion and chemical synthesis conversion costs.

---

## 2. Core Operational Lifecycle (The 8-Step Shop-Floor Flow)

The platform enforces a lean, 8-step end-to-end chemical manufacturing and fulfillment lifecycle:

```mermaid
flowchart TD
    A["1. Customer Demand Intake\n(B2B Portal / Direct Sales Order)"] --> B["2. Order Confirmation\n(SO-XXXX Created in INR ₹)"]
    B --> C["3. Material Requirement Planning (MRP)\n(Calculate Stock Shortage vs Demand)"]
    C --> D["4. Procurement Purchase Order\n(Approved Raw Material Supplier)"]
    D --> E["5. Direct Receiving into Quarantine\n(LOT-CHEM-... Generated, Status: QUARANTINE)"]
    E --> F["6. Lab Analytical Testing\n(Chemist measures Purity % & pH Value)"]
    F --> G["7. Quality Release & COA\n(Status: RELEASED, COA Generated, Warehouse Bay)"]
    G --> H["8. Dispatch & FIFO Inventory Deduction\n(Fulfill SO, Realize Gross Profit, Close Deal)"]
```

### Detailed Operational Step-by-Step Breakdown

| Step | Operation | Key Action & System Behavior | State Transition |
| :--- | :--- | :--- | :--- |
| **1** | **Customer Demand** | B2B client submits chemical demand via Self-Service Portal (`/customer-portal.html`) or Sales desk. | Client registered or matched by GSTIN. |
| **2** | **Sales Order Intake** | Sales order registered (`POST /api/v1/sales-orders`) with ordered quantity and agreed unit selling price. | `SalesOrder: CONFIRMED` |
| **3** | **MRP Shortage Check** | MRP engine evaluates physical released warehouse stock against the order (`GET /api/v1/material-requirements/{id}`). | If `Demand > Available Stock`, auto-creates `MaterialRequirement` in `PURCHASE_REQUISITION_RAISED`. |
| **4** | **Procurement PO** | Purchase order placed with the supplier (automatically for shortages, cheapest first, or manually via `POST /api/v1/purchase-orders`); the supplier is emailed. | `PurchaseOrder: SENT` |
| **4a** | **Supplier answer** | In the supplier portal the supplier accepts with a delivery date (`POST /api/v1/supplier-portal/purchase-orders/{id}/accept`), or rejects with a reason (`…/reject`), in which case the shortage is re-ordered from the next supplier. Later it marks the order shipped (`…/ship`). Staff can record an acceptance agreed by phone (`POST /api/v1/purchase-orders/{id}/accept`). | `ACCEPTED` → `SHIPPED`, or `REJECTED` |
| **5** | **Quarantine Receiving** | Bay operator receives a delivery (`POST /api/v1/inventory/receive`, optional `quantity` for a partial delivery). Assigns manufacturer expiry date and generates `LOT-<PRODUCT>-<PO_NUM>` (`-2`, `-3`, … for later deliveries). | `PurchaseOrder: PARTIALLY_RECEIVED` → `RECEIVED`<br>`MaterialLot: QUARANTINE` |
| **6** | **Lab QC Inspection** | QC Chemist samples quarantined lot, measures purity % and pH value (`POST /api/v1/qc-inspections`). | `QualityInspection: PASSED` (or `REJECTED`) |
| **7** | **COA Issuance & Release** | System issues unique Certificate of Analysis (`COA-QC-...`), moves lot to Main Chemical Warehouse, and increases available stock. | `MaterialLot: RELEASED` |
| **8** | **Dispatch & Realization** | Order fulfillment (`POST /api/v1/sales-orders/{id}/deliver`) consumes warehouse lots via FIFO, deducts physical stock, realizes P&L, and closes MRP. | `MaterialLot: CONSUMED`<br>`SalesOrder: DELIVERED`<br>`MaterialRequirement: STOCK_ALLOCATED` |
| **8a** | **Production** (finished products) | A product with a recipe (`PUT /api/v1/recipes/{productId}`) is made, not bought: the order plans a production batch and buys its raw materials. The batch is started (`POST /api/v1/production-batches/{id}/start`: raw material lots issued, earliest expiry first) and completed with the actual output (`…/complete`): a QUARANTINE lot costed from the lots used, with yield % and waste. It passes QC like any lot before dispatch. | `ProductionBatch: PLANNED → IN_PROGRESS → COMPLETED` |
| **9** | **GST Invoice** | Delivery issues a GST tax invoice automatically (`GET /api/v1/invoices/sales-order/{id}`): HSN codes, CGST + SGST for customers in the factory's state (dummy Karnataka, 29) or IGST for other states, rounded to the rupee, amount in words. Customers see their invoices in the portal. | `Invoice: ISSUED` |
| **10** | **Payment** | Payments are recorded against the invoice (`POST /api/v1/invoices/{id}/payments`), never more than outstanding; `GET /api/v1/invoices/outstanding` shows what each customer owes, aged by days overdue. | `PARTIALLY_PAID` → `PAID` |

---

## 3. Financial & Costing Engine: Deep Mathematical Model

Chemical-Factory features an institutional-grade financial engine in the `com.zs.costing` package. All financial computations are conducted in **Indian Rupees (₹ / INR)** using exact `BigDecimal` arithmetic with `RoundingMode.HALF_UP`.

### 3.1. Cost of Goods Sold (COGS) Formula

The true cost of a manufactured chemical product is not merely the purchase price of the raw feedstock. It comprises the landed raw material lot acquisition cost plus the reactor conversion cost (energy, catalysts, labor, and reaction overhead):

$$\text{Total COGS} = \sum (\text{Allocated Lot Quantity} \times \text{Lot Raw Material Unit Cost}) + (\text{Ordered Quantity} \times \text{Reactor Production Cost})$$

$$\text{Blended Unit Cost} = \frac{\text{Total COGS}}{\text{Ordered Quantity}}$$

$$\text{Total Revenue} = \text{Ordered Quantity} \times \text{Unit Selling Price}$$

$$\text{Gross Profit} = \text{Total Revenue} - \text{Total COGS}$$

$$\text{Profit Margin \%} = \left( \frac{\text{Gross Profit}}{\text{Total Revenue}} \right) \times 100$$

### 3.2. Multi-Tier FIFO Allocation Engine

When fulfilling a sales order, the factory may have partial inventory in the warehouse purchased at past rates, while the remainder must be procured at current supplier rates. The `ProfitCalculationService` breaks order fulfillment into discrete, auditable financial tiers:

1. **Tier 1: Warehouse Ready Stock (FIFO)**: Deducted from existing unexpired `RELEASED` lots in ascending order of receipt timestamp (`createdAt ASC`). Cost is based on the specific lot's historical landed purchase order rate.
2. **Tier 2: Pipeline Quarantine Lots**: Quarantined lots currently undergoing lab assay testing.
3. **Tier 3: Shortage Replenishment**: The shortfall that must be procured via new Purchase Orders, priced at benchmark raw material replacement cost + reactor conversion cost.

#### Concrete Financial Walkthrough Example

Assume a customer orders **500 Liters** of **Hydrochloric Acid 37% (CHEM-HCL-37)** at a selling price of **₹18.00/L**:
* Reactor Conversion Cost: **₹4.00/L**
* **Warehouse Stock**: 100 Liters available from Lot `LOT-CHEM-HCL-37-PO-1001`, purchased earlier at **₹8.00/L**.
* **Shortage**: 400 Liters must be procured via new PO at current supplier price of **₹9.00/L**.

The multi-tier financial engine calculates:

| Tier | Source / Allocation | Qty | Raw Mat Cost | Reactor Cost | Total Unit Cost | Tier Revenue | Tier Total Cost | Tier Gross Profit |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Tier 1** | Ready Stock (`LOT-...-1001`) | 100 L | ₹8.00 | ₹4.00 | ₹12.00 | ₹1,800.00 | ₹1,200.00 | **+₹600.00** (33.3% margin) |
| **Tier 2** | Shortage Replenishment PO | 400 L | ₹9.00 | ₹4.00 | ₹13.00 | ₹7,200.00 | ₹5,200.00 | **+₹2,000.00** (27.8% margin) |
| **Total** | **Blended Order Fulfillment** | **500 L** | — | — | **₹12.80/L** | **₹9,000.00** | **₹6,400.00** | **+₹2,600.00** (28.89% margin) |

### 3.3. Strict Post-Dispatch Profit Realization Gate
To prevent premature or inaccurate revenue recognition in ERP ledgers:
* Prior to dispatch, the order displays **projected** costs and margins.
* **Realized Gross Profit** and actual landed FIFO COGS are officially committed to the factory ledger **only when the order is physically dispatched** (`POST /api/v1/sales-orders/{id}/deliver`).
* The system verifies lot shelf life, deducts the physical lots, and records the exact batch lot numbers onto the order's fulfillment trail.

---

## 4. Industrial Chemical Catalog & Reaction Specifications

The platform is pre-seeded with 8 standard industrial chemicals, configured with realistic chemical synthesis routes, conversion economics, and baseline pricing:

| Chemical Code | Chemical Name & Grade | Primary Synthesis / Manufacturing Route | Raw Mat Cost (₹) | Reactor Cost (₹) | Std Cost (₹) | Benchmark Sell Price (₹) | Target Margin | UOM |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **`CHEM-HCL-37`** | Hydrochloric Acid 37% (Industrial) | Chlorine Gas + Hydrogen Gas Direct Synthesis ($Cl_2 + H_2 \rightarrow 2HCl$) | ₹8.00 | ₹4.00 | ₹12.00 | ₹18.00 | 33.3% | LITER |
| **`CHEM-H2SO4-98`** | Sulfuric Acid 98% (Technical) | Elemental Sulfur + Double Contact Double Absorption (DCDA) Catalytic Oxidation | ₹14.00 | ₹6.00 | ₹20.00 | ₹28.00 | 28.6% | LITER |
| **`CHEM-NAOH-48`** | Caustic Soda Lye 48% | Vacuum Salt Brine Membrane Chlor-Alkali Electrolysis ($2NaCl + 2H_2O \rightarrow 2NaOH + Cl_2 + H_2$) | ₹16.00 | ₹7.00 | ₹23.00 | ₹32.00 | 28.1% | KG |
| **`CHEM-ETHANOL-99`**| Ethanol Absolute 99.9% (Pharma) | Rectified Spirit 96% Molecular Sieve Zeolite Dehydration | ₹40.00 | ₹10.00 | ₹50.00 | ₹65.00 | 23.1% | LITER |
| **`CHEM-HNO3-68`** | Nitric Acid 68% (Reagent) | Anhydrous Ammonia Catalytic Oxidation (Ostwald Process) | ₹24.00 | ₹9.00 | ₹33.00 | ₹45.00 | 26.7% | LITER |
| **`CHEM-NAOCL-12`** | Sodium Hypochlorite 12% | Caustic Soda Lye + Chlorine Gas Absorption ($2NaOH + Cl_2 \rightarrow NaOCl + NaCl + H_2O$) | ₹7.00 | ₹3.50 | ₹10.50 | ₹16.00 | 34.4% | LITER |
| **`CHEM-CH3COOH-99`**| Acetic Acid Glacial 99.8% | Methanol Carbonylation with Carbon Monoxide (Monsanto/Cativa Route) | ₹30.00 | ₹10.00 | ₹40.00 | ₹55.00 | 27.3% | LITER |
| **`CHEM-H2O2-50`** | Hydrogen Peroxide 50% (Industrial) | Anthraquinone Working Solution Catalytic Hydrogenation & Auto-Oxidation | ₹18.00 | ₹7.00 | ₹25.00 | ₹35.00 | 28.6% | LITER |

---

## 5. Chemical Process Safety, Quality & Expiry Controls

### 5.1. Quarantine Lockdown
When materials arrive at the unloading bay, they are assigned to the `Quarantine Warehouse Zone` with status `QUARANTINE`.
* **Zero Premature Allocation**: Quarantined lots are strictly excluded from warehouse `availableStock`.
* **Dispatch Barrier**: The sales dispatch engine and production allocators throw hard exceptions if an attempt is made to allocate quarantined stock.

### 5.2. Analytical Lab Testing & Certificate of Analysis (COA)
The Quality Assurance module (`com.zs.quality`) enforces analytical lab verification:
* **Assays Recorded**: Assay Purity % (e.g. 37.2%) and Acidity/Alkalinity pH value (e.g. 1.2 or 13.5).
* **Inspector Attribution**: The Chemist/Inspector's credentials are permanently bound to the test record.
* **COA Generation**: Upon passing, an official COA document record (`COA-QC-...`) is generated with test metadata, date, and digital signature block.
* **Inventory Transition**: The lot status transitions from `QUARANTINE` $\rightarrow$ `RELEASED`, and its physical location updates to `Main Chemical Warehouse Bay-1`.

### 5.3. Shelf-Life Tracking & Expiry (not yet implemented)
> **Status:** planned, not in the current code. Lots carry no expiry date and there is no `EXPIRED` status, so dispatch does not check shelf life. An earlier version had expiry columns; they were removed from the entities (databases created back then may still contain the unused `expiry_date`, `shelf_life_days`, `retest_*` and `storage_condition` columns).

The intended design: a per-product shelf life sets each lot's expiry date at receiving; a daily job marks expired lots `EXPIRED`; expired lots are excluded from available stock and FIFO dispatch.

---

## 6. Technical Architecture & System Design

Chemical-Factory is built as a high-throughput, maintainable **Spring Boot Modular Monolith** adhering to Domain-Driven Design principles.

```
com.zs
├── ChemicalFactoryApplication.java   # Spring Boot Main Entry Point
├── auth                              # JWT Authentication, User Management, OTP & Security
│   ├── config                        # DataInitializer (Default Seed Credentials)
│   ├── controller                    # AuthController (/api/v1/auth)
│   ├── dto                           # Login, Register, VerifyOtp, AuthResponse
│   ├── enums                         # Role (ROLE_ADMIN, ROLE_MANUFACTURER, ROLE_CUSTOMER)
│   ├── model                         # User, OtpVerification
│   ├── repository                    # UserRepository, OtpVerificationRepository
│   ├── security                      # SecurityConfig, JwtTokenProvider, JwtAuthenticationFilter
│   └── service                       # AuthService, OtpService, EmailNotificationService
├── common                            # Core cross-cutting infrastructure
│   ├── config                        # OpenApiConfig, WebConfig (Static resource caching)
│   ├── enums                         # LotStatus, SalesOrderStatus, PurchaseOrderStatus, UnitOfMeasure
│   ├── exception                     # GlobalExceptionHandler, ResourceNotFoundException, DuplicateResourceException
│   ├── model                         # BaseEntity (Id, createdAt, updatedAt)
│   └── response                      # ApiResponse<T> Standard Envelope
├── costing                           # P&L Engine, Multi-Tier FIFO COGS & Margin Analysis
│   ├── controller                    # ProfitCalculationController (/api/v1/costing)
│   ├── dto                           # ProfitCalculationResponse, ProfitTier
│   └── service                       # ProfitCalculationService
├── customer                          # B2B Customer Account Management
├── inventory                         # Raw Material Lot Receiving, Stock Levels & FIFO Allocation
├── portal                            # B2B Self-Service Client Demand Intake (/customer-portal.html)
├── procurement                       # MRP Shortage Engine & Supplier Purchase Orders
├── product                           # Chemical Master Catalog & Synthesis Economics
├── quality                           # Lab QC Testing, COA Issuance, and Lot Release
├── sales                             # Customer Sales Orders & FIFO Order Dispatch
├── supplier                          # Raw Material Supplier Master
└── system                            # System Reset & Diagnostic Controls
```

### Database
The full schema, with an entity-relationship diagram, the table-by-table design, data flow, lifecycles and design rules, is documented in **[docs/DATABASE.md](docs/DATABASE.md)**. In short: orders are header + lines, stock is a set of lots with an append-only movement ledger, and every dispatch records exactly which lot fulfilled which order line.

### Object-oriented design
How inheritance, polymorphism, abstraction and encapsulation are used in this code base, with real examples and the recommended next improvement, is explained in simple words in **[docs/OOP_CONCEPTS.md](docs/OOP_CONCEPTS.md)**.

### Key Technical Patterns
* **Modular Monolith with enforced boundaries**: each module's repositories are used only inside that module; other modules call its service API (e.g. `InventoryStockService`, `ProductService.getProductEntity`). `ArchitectureTest` (ArchUnit) fails the build if this is violated.
* **Acyclic module dependencies**: `product → inventory(stock)`, `procurement → product, supplier`, `inventory(receiving) → procurement`, `sales → customer, product, inventory, costing`, `costing(analysis) → sales`, `quality → inventory, product`, `portal → customer, product, sales`.
* **Domain events instead of reverse dependencies**: dispatch publishes `SalesOrderDeliveredEvent`; procurement listens and closes the order's material requirements, synchronously and in the same transaction.
* **Single source of costing truth**: `ProfitCalculationService` computes both the projected (FIFO tiers) and the realized (consumed lots) cost; cost fallbacks live on the entities (`Product.fallbackRawMaterialCost()`, `MaterialLot.resolveRawMaterialUnitCost()`).
* **Concurrency safety**: dispatch and QC row-lock the lots they change (`SELECT … FOR UPDATE`), so concurrent requests cannot consume the same stock; all entities also carry an optimistic `@Version`.
* **Query efficiency**: list endpoints fetch their associations in one query (`@EntityGraph`), stock levels are aggregated in the database, and cost projections load stock once per product, not once per order.
* **Versioned schema**: Flyway migrations in `src/main/resources/db/migration` (V1–V6); Hibernate only validates the schema (`ddl-auto: validate`). See [docs/DATABASE.md](docs/DATABASE.md).
* **Stateless JWT Security**: Stateless authentication using `io.jsonwebtoken` (JJWT 0.12.6) and Spring Security 6. The signing secret has no default and is validated at startup.
* **Consistent errors**: business-rule conflicts → 409, invalid input → 400, bad credentials → 401 (one generic message), forbidden → 403; unexpected errors → 500 with a generic message (details only in server logs).
* **Strict DTO Encapsulation**: JPA entities are strictly internal to service boundaries. REST endpoints communicate via strongly typed, validated DTOs.
* **Unified API Envelope**: Every response is wrapped in `ApiResponse<T>`:
  ```json
  {
    "success": true,
    "message": "Operation completed successfully",
    "data": { ... },
    "timestamp": "2026-09-11T17:30:00"
  }
  ```
* **PostgreSQL in Docker**: Containerized relational database on port `5434` providing ACID transaction boundaries for multi-table inventory allocations.

---

## 7. User Interfaces & Client Portals

The application bundles three responsive, zero-dependency modern frontends served directly from Spring Boot static resources:

### 1. Plant Operations Web Console (`/index.html`)
The comprehensive shop-floor management console for plant managers, inventory supervisors, and QC chemists:
* **KPI Dashboard**: Real-time cards for Active Chemicals, Quarantined Lots, Warehouse Stock, Lab COA Certificates, and Realized Factory Profit (₹).
* **Chemical Catalog & Recipes**: View synthesis equations, raw material costs, conversion costs, and stock health (`HEALTHY`, `LOW STOCK`, `OUT OF STOCK`).
* **Customer Demand & MRP**: Live sales orders, shortage calculation badges, and one-click `+ Issue PO` shortage triggers.
* **Quarantine Bay & QC Testing**: Inspection queue, modal for analytical purity/pH entry, and interactive printable Certificate of Analysis (COA) modal with stamp and chemist signature.
* **P&L Costing Ledger**: Order Costing Breakdown modal displaying the exact FIFO lot allocation narrative and tier profits.

### 2. B2B Customer Self-Service Portal (`/customer-portal.html`)
A dedicated customer ordering portal:
* Allows clients (e.g. pharmaceutical laboratories, industrial processors) to register chemical demands.
* Auto-syncs customer identity by **Company Name**, **GSTIN**, and **Corporate Email**.
* Auto-generates confirmed sales orders and triggers real-time MRP shortage warnings in the factory dashboard.

### 3. Authentication & OTP Verification Screen (`/login.html`)
Minimalist authentication portal:
* **Sign In Tab**: Email and password authentication with automatic role-based redirection (Manufacturers $\rightarrow$ `/index.html`, Customers $\rightarrow$ `/customer-portal.html`).
* **Create Account Tab**: Self-registration with 6-digit email OTP verification backed by a 5-minute security countdown timer. Self-registration always creates a **customer** account; factory staff accounts are created by an administrator.

### Roles & Access Control

All rules are declared centrally in `SecurityConfig` and enforced on the server (the UI only hides controls a role cannot use).

| Role | How it is obtained | Can access |
| :--- | :--- | :--- |
| `ROLE_CUSTOMER` | Public self-registration (`/login.html`) | Product catalog, placing orders via the customer portal |
| `ROLE_MANUFACTURER` | Created by an admin (`POST /api/v1/admin/users`) | All factory operations APIs |
| `ROLE_ADMIN` | Seeded bootstrap account, or created by another admin | Everything a manufacturer can do (role hierarchy), plus user management and system reset |

Unauthenticated calls to protected endpoints return **401**; authenticated calls without the required role return **403**. Both use the standard `ErrorResponse` JSON body.

---

## 8. REST API Reference

All protected endpoints require an `Authorization: Bearer <JWT_TOKEN>` header.

### 8.1. Authentication & User Management (`/api/v1/auth`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/auth/register` | Register new account and dispatch 6-digit email OTP. | Public |
| `POST` | `/api/v1/auth/verify-otp` | Verify 6-digit OTP, activate account, and return JWT token. | Public |
| `POST` | `/api/v1/auth/resend-otp` | Resend a fresh OTP verification code. | Public |
| `POST` | `/api/v1/auth/login` | Authenticate with email/password and obtain JWT access token. | Public |
| `GET` | `/api/v1/auth/me` | Fetch authenticated user profile and roles. | Authenticated |
| `POST` | `/api/v1/auth/forgot-password` | Email a reset code (same response whether or not the account exists). | Public |
| `POST` | `/api/v1/auth/reset-password` | Set a new password with the emailed code; signs out all sessions. | Public |
| `POST` | `/api/v1/auth/change-password` | Change own password; returns a new token, other sessions are signed out. | Authenticated |
| `POST` | `/api/v1/auth/logout` | Sign out everywhere (revokes every token issued to the user). | Authenticated |

Passwords must be at least 8 characters with a letter and a digit.

**Abuse protection** (HTTP 429 with `Retry-After`; limits per client IP unless noted):
* Sign-in: 10 per minute. Wrong passwords: after 5 for one account from one network, that network is paused for that account for 15 minutes (other networks are unaffected, so an attacker cannot lock the real user out). After 20 across all networks the account locks for 15 minutes (HTTP 423).
* Sign-up / resend code / forgot password: 5 per 15 minutes, and at most 3 codes per email address per 15 minutes (forgot password always gives the same answer).
* Verify code / reset password: 10 per 15 minutes.
* Limits are kept in memory per instance; with several instances behind a load balancer, move `RateLimiter` to a shared store (e.g. Redis). Behind a reverse proxy set `SERVER_FORWARD_HEADERS_STRATEGY=framework` so the real client IP is used.

Responses carry security headers: a Content-Security-Policy (scripts, styles, connections and frames from this server only, plus Google Fonts), `X-Frame-Options: DENY`, `Referrer-Policy` and `Permissions-Policy`.

### 8.2. Customer Self-Service Portal (`/api/v1/customer-portal`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/customer-portal/catalog` | Get active chemical catalog for customer ordering. | Public |
| `POST` | `/api/v1/customer-portal/orders` | Submit customer chemical demand (auto-matches GSTIN). | Customer |

### 8.3. Product Master Catalog (`/api/v1/products`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/products` | Register new chemical product or raw material. | Manufacturer |
| `GET` | `/api/v1/products` | List all chemical products with real-time stock levels. | Manufacturer |
| `GET` | `/api/v1/products/{id}` | Get chemical details by database ID. | Manufacturer |
| `GET` | `/api/v1/products/code/{code}` | Look up chemical product by unique code. | Manufacturer |
| `PUT` | `/api/v1/products/{id}` | Edit name, costs, prices, description; `active=false` stops selling it (code and unit are fixed). | Manufacturer |

### 8.4. Customer Accounts (`/api/v1/customers`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/customers` | Register customer account (Name, GSTIN, Email, Address). | Manufacturer |
| `GET` | `/api/v1/customers` | List all registered customer accounts. | Manufacturer |
| `GET` | `/api/v1/customers/{id}` | Get customer account details by ID. | Manufacturer |
| `GET` | `/api/v1/customers/code/{customerCode}` | Look up a customer by unique code. | Manufacturer |
| `PUT` | `/api/v1/customers/{id}` | Edit details; `active=false` blocks new orders. | Manufacturer |

### 8.5. Raw Material Suppliers (`/api/v1/suppliers`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/suppliers` | Register qualified chemical supplier. | Manufacturer |
| `GET` | `/api/v1/suppliers` | List all registered suppliers. | Manufacturer |
| `GET` | `/api/v1/suppliers/{id}` | Get supplier details by ID. | Manufacturer |
| `GET` | `/api/v1/suppliers/code/{supplierCode}` | Look up a supplier by unique code. | Manufacturer |
| `PUT` | `/api/v1/suppliers/{id}` | Edit details and distance; `active=false` excludes it from sourcing and POs. | Manufacturer |
| `GET` | `/api/v1/suppliers/{id}/products` | Supplier catalog: chemicals it supplies, price per unit, max supply per order. | Manufacturer |
| `PUT` | `/api/v1/suppliers/{id}/products/{productId}` | Add or update a catalog entry (`unitPrice`, `maxSupplyQuantity`). | Manufacturer |
| `DELETE` | `/api/v1/suppliers/{id}/products/{productId}` | Remove a chemical from a supplier's catalog. | Manufacturer |
| `GET` | `/api/v1/suppliers/offers?productId=` | All offers for a chemical, cheapest first (nearest first on equal price). | Manufacturer |
| `GET` | `/api/v1/procurement/sourcing-plan?productId=&quantity=` | Preview how a quantity would be sourced; places nothing. | Manufacturer |

**Automatic sourcing.** When a sales order is placed (console or customer portal), the net shortage of its chemical is computed across all open orders (confirmed demand − released and quarantine stock − quantity on open purchase orders). It is filled from the supplier catalog: the cheapest supplier up to its maximum supply per order, then the next cheapest, and so on; on equal price the nearest supplier (`distanceKm`) goes first. One purchase order (`PO-AUTO-<order id>-<n>`) is placed per supplier. Any quantity no supplier can cover is reported in the order response (`procurementMessage`, staff only) and on the order's material requirement. Manual purchase orders are only allowed for chemicals in the supplier's catalog and up to its maximum supply.

### 8.6. Sales & Order Intake (`/api/v1/sales-orders`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/sales-orders` | Create customer sales order with automatic COGS calculation. | Manufacturer |
| `GET` | `/api/v1/sales-orders` | List all customer sales orders. | Manufacturer |
| `GET` | `/api/v1/sales-orders/{id}` | Get sales order details by ID. | Manufacturer |
| `GET` | `/api/v1/sales-orders/order-number/{orderNumber}` | Look up a sales order by order number. | Manufacturer |
| `POST` | `/api/v1/sales-orders/{id}/deliver` | Fulfill and dispatch order via FIFO inventory deduction. | Manufacturer |
| `POST` | `/api/v1/sales-orders/{id}/cancel` | Cancel a confirmed order with a `reason`. | Manufacturer |

### 8.7. Material Requirement Planning (`/api/v1/material-requirements`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/material-requirements/{salesOrderId}` | Calculate shortages against stock for a sales order. | Manufacturer |
| `GET` | `/api/v1/material-requirements` | List all open material shortages requiring PO issuance. | Manufacturer |

### 8.8. Procurement & Purchase Orders (`/api/v1/purchase-orders`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/purchase-orders` | Issue purchase order to supplier for shortage replenishment. | Manufacturer |
| `GET` | `/api/v1/purchase-orders` | List all procurement purchase orders. | Manufacturer |
| `GET` | `/api/v1/purchase-orders/{id}` | Get purchase order details by ID. | Manufacturer |
| `POST` | `/api/v1/purchase-orders/{id}/cancel` | Cancel a PO not yet received, with a `reason`. | Manufacturer |
| `GET` | `/api/v1/purchase-orders/po-number/{poNumber}` | Look up a purchase order by PO number. | Manufacturer |

### 8.9. Inventory & Chemical Lots (`/api/v1/inventory`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/inventory/lots/expiring?days=30` | Quarantined/released lots expiring within N days, soonest first. | Manufacturer |
| `POST` | `/api/v1/inventory/lots/expire` | Run the shelf-life check now (also runs daily at 00:05): lots past expiry become `EXPIRED`. | Manufacturer |
| `POST` | `/api/v1/inventory/receive` | Receive PO shipment into Quarantine with manufacturer expiry. | Manufacturer |
| `GET` | `/api/v1/inventory/lots` | List all tracked chemical lots across factory zones. | Manufacturer |
| `GET` | `/api/v1/inventory/lots/{id}` | Get chemical lot details by ID. | Manufacturer |

### 8.10. Quality Control & COA (`/api/v1/qc-inspections`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/qc-inspections` | Record lab assay (purity %, pH), release lot, issue COA. | Manufacturer |
| `GET` | `/api/v1/qc-inspections` | List all quality inspections performed. | Manufacturer |
| `GET` | `/api/v1/qc-inspections/{id}` | Get a quality inspection (with COA number) by ID. | Manufacturer |

### 8.11. Costing & Profit Ledger (`/api/v1/costing`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/costing/sales-orders/{id}` | Tier-by-tier FIFO COGS and profit breakdown for order. | Manufacturer |
| `GET` | `/api/v1/costing/sales-orders` | Complete P&L ledger across all sales orders. | Manufacturer |

### 8.12. System Diagnostic & Reset (`/api/v1/system`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/system/reset` | Cleans factory operational records and resets sequences. | Admin |

### 8.13. Supplier Portal (`/api/v1/supplier-portal`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/supplier-portal/profile` | The signed-in supplier's company profile. | Supplier |
| `GET` | `/api/v1/supplier-portal/products` | Chemicals the supplier supplies, with price and max supply. | Supplier |
| `GET` | `/api/v1/supplier-portal/purchase-orders` | Purchase orders placed with the supplier, newest first. | Supplier |
| `GET` | `/api/v1/supplier-portal/purchase-orders/{id}` | One of the supplier's purchase orders (others return 404). | Supplier |

### 8.14. User Administration (`/api/v1/admin/users`)
| Method | Endpoint | Description | Access |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/admin/users` | Create an account with an explicit role (e.g. a factory operator). Body: `email`, `password` (min 8), `fullName`, `role`, optional `companyName`. | Admin |
| `GET` | `/api/v1/admin/users` | List all user accounts (password hashes are never returned). | Admin |
| `PATCH` | `/api/v1/admin/users/{id}/status` | Activate/deactivate (`{"active": false}` signs the user out everywhere). | Admin |
| `POST` | `/api/v1/admin/users/{id}/unlock` | Lift a failed-sign-in lockout. | Admin |
| `POST` | `/api/v1/admin/users/{id}/reset-password` | Set a temporary password (signs the user out everywhere). | Admin |
| `GET` | `/api/v1/admin/audit-log` | Audit trail, newest first; filters `action`, `entityType`, `actor`; paging `page`, `size`. | Admin |

---

## 9. Getting Started & Local Setup

### Prerequisites
* **Java**: JDK 17 or higher (`java -version`)
* **Docker**: Docker & Docker Compose (`docker compose version`)
* **Gradle**: Handled via included Gradle Wrapper (`./gradlew`)

### Step 1: Clone
```bash
git clone git@github.com:sharath-gowda-g/chemical-factory.git
cd chemical-factory
```

### Step 2: Configure local secrets
Secrets are never committed. Copy the template and fill it in (the copy is git-ignored):
```bash
cp config/application-local.example.yml config/application-local.yml
# set app.jwt.secret (>= 32 chars, e.g. `openssl rand -base64 48`) and, optionally, Gmail SMTP credentials
```
The application **refuses to start without a JWT secret**. In deployed environments use environment variables instead:

| Variable | Purpose | Default |
| :--- | :--- | :--- |
| `JWT_SECRET` | JWT signing key (>= 32 chars) | none (required) |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | SMTP credentials for OTP email | empty (email fails gracefully) |
| `OTP_LOG_CODES` | Print OTP codes to the log (local dev only) | `false` |
| `SPRING_DATASOURCE_URL` / `_USERNAME` / `_PASSWORD` | Database connection | local Docker Postgres |
| `SERVER_PORT` | HTTP port | `8080` |
| `DB_POOL_MAX_SIZE` / `DB_POOL_MIN_IDLE` | Connection pool sizing | `10` / `2` |

### Step 3: Start PostgreSQL
The application utilizes PostgreSQL 16 running on host port `5434`:
```bash
docker compose up -d
```
A fresh volume also gets a separate `chemical_factory_test` database for the automated tests. For a volume created before that was added, create it once:
```bash
docker exec chemical-factory-db psql -U postgres -c "CREATE DATABASE chemical_factory_test;"
```

### Step 4: Run the application
```bash
./gradlew bootRun
```
The application starts at `http://localhost:8080`. On startup Flyway applies any pending migrations from `src/main/resources/db/migration`; an existing pre-Flyway database is baselined at version 1 automatically.

To run the application itself in a container as well:
```bash
JWT_SECRET=$(openssl rand -base64 48) docker compose --profile app up -d --build
```
Health probes for load balancers and orchestrators: `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`.

### Step 5: Access System Interfaces & Default Credentials

| Portal | URL | Default Credentials | Role |
| :--- | :--- | :--- | :--- |
| **Authentication Screen** | `http://localhost:8080/login.html` | — | Login & Registration |
| **Plant Operations Console** | `http://localhost:8080/index.html` | `admin@chemicalfactory.com` / `Admin@1234` | `ROLE_ADMIN` |
| **B2B Customer Portal** | `http://localhost:8080/customer-portal.html` | `customer@apexpharma.com` / `Customer@1234` | `ROLE_CUSTOMER` |
| **OpenAPI / Swagger UI** | `http://localhost:8080/swagger-ui.html` | Bearer Token from `/api/v1/auth/login` | API Explorer |
| **OpenAPI JSON Docs** | `http://localhost:8080/v3/api-docs` | — | Raw JSON Spec |

---

### Production checklist
1. **HTTPS**: run behind a reverse proxy or load balancer that terminates TLS (nginx, Caddy, a cloud load balancer) and set `SERVER_FORWARD_HEADERS_STRATEGY=framework` so client IPs in the audit log are correct.
2. **Secrets** only from the environment: `JWT_SECRET` (>= 32 random chars), `MAIL_USERNAME` / `MAIL_PASSWORD` (a transactional email service), database credentials.
3. **No demo accounts**: leave `SEED_DEMO_USERS` unset (default `false`). Create the first administrator with `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD` on first start, sign in, and change the password.
4. **Backups**: schedule `scripts/db-backup.sh` (e.g. nightly via cron; keeps the last 14 by default), copy the files off the server, and test `scripts/db-restore.sh <file> restore_check` regularly.
5. **Never set** `OTP_LOG_CODES=true` in production.

## 10. Automated Testing & Code Verification

Tests run against an isolated `chemical_factory_test` database (Spring profile `test`), never the development data. Every test that writes data runs in a transaction that is rolled back.

| Suite | What it guarantees |
| :--- | :--- |
| `ApiEndToEndContractTest` | Real HTTP stack (JWT login, security, controllers, JPA, PostgreSQL). Pins status codes, JSON fields and exact costing numbers for the full lifecycle, the customer portal, error responses and system reset. |
| `SecurityAccessRulesTest` | The role/endpoint access matrix (anonymous, customer, manufacturer, admin). |
| `AccountSecurityTest` | Lockout and unlock, logout and password change/reset revoking tokens, deactivation, password policy, audit entries (runs against committed data). |
| `ArchitectureTest` | Module boundaries: repositories are used only inside their own module; controllers never touch repositories or entities directly. |
| `ChemicalFactoryFlowIntegrationTest` | The 8-step lifecycle through the service layer. |
| Unit tests | Every service, controller and the costing engine, with collaborators mocked. |

CI (`.github/workflows/ci.yml`) runs the whole build against a fresh PostgreSQL on every push and pull request, which also verifies the Flyway migrations from scratch.

### Run Test Suite
```bash
./gradlew test
```

### Generate JaCoCo Code Coverage Report
```bash
./gradlew jacocoTestReport
```
View the report at `build/reports/jacoco/test/html/index.html`.

---

## 11. Project Roadmap & Future Evolution

| Phase | Title | Scope & Objectives | Status |
| :--- | :--- | :--- | :--- |
| **Phase 0** | **Baseline Flow & MRP** | Core Procurement, Inventory Quarantine, Lab QC, COA, Costing & P&L Engine. | **Completed** |
| **Phase 1** | **Formula & Recipe BOM** | Multi-component Bill of Materials, stoichiometry ratios, chemical reaction instructions. | *In Progress* |
| **Phase 2** | **Batch Manufacturing Execution** | Reactor batch scheduling, in-process testing, output yield vs wastage analysis. | Planned |
| **Phase 3** | **Bi-Directional Batch Genealogy**| Traceability from finished goods batch back to supplier raw material lots. | Planned |
| **Phase 4** | **EHS & Maintenance** | Safety Data Sheet (SDS) management, reactor maintenance schedules, regulatory compliance. | Planned |

---

## 12. License & Intellectual Property

Copyright © 2026 Chemical-Factory Platform. All rights reserved.  
Unauthorized copying, modification, distribution, or commercial deployment of this software without explicit authorization is strictly prohibited.
