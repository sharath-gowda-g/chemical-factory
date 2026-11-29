# Object-Oriented Concepts in Chemical-Factory

This guide explains, in simple words, how the four main ideas of object-oriented programming (OOP)
are used in this project, with real examples from the code. It also says honestly where the code
could follow them better.

| Concept | One-line meaning | Everyday comparison |
| :--- | :--- | :--- |
| **Inheritance** | A class gets the fields and behaviour of a parent class. | A child inherits a family name: every child has it without writing it again. |
| **Polymorphism** | The same call does different things depending on the object or the inputs. | "Start" on a car, a phone and a washing machine: one word, different actions. |
| **Abstraction** | You use something through a simple interface without knowing how it works inside. | You drive with a steering wheel and pedals without knowing how the engine works. |
| **Encapsulation** | An object keeps its data private and only allows safe, meaningful actions on it. | An ATM: you can withdraw money, but you cannot open the safe and change your balance yourself. |

---

## 1. Inheritance

**Idea:** write common things once in a parent class, and let child classes reuse them with
`extends`. A child "is a" kind of its parent.

### 1.1 Every database table shares `BaseEntity`

Almost every table needs the same four columns: an id, when the row was created, when it was last
changed, and a version number. Instead of writing these in every class, they live in one parent
class.

```java
// common/model/BaseEntity.java
@MappedSuperclass
public abstract class BaseEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @CreationTimestamp private LocalDateTime createdAt;
    @UpdateTimestamp   private LocalDateTime updatedAt;
    @Version           private Long version;
}
```

```java
// product/model/Product.java
public class Product extends BaseEntity {   // Product IS A BaseEntity
    private String code;
    private String name;
    ...
}
```

`Product`, `Customer`, `Supplier`, `SalesOrder`, `SalesOrderLine`, `PurchaseOrder`,
`PurchaseOrderLine`, `MaterialLot`, `QualityInspection`, `User` and others all extend
`BaseEntity`.

**Why it helps:** the id, timestamps and version are written once. If we change how ids work, we
change one file, not fifteen.

### 1.2 Our own error types extend `RuntimeException`

```java
// common/exception/BusinessRuleViolationException.java
public class BusinessRuleViolationException extends RuntimeException { ... }
```

Other examples: `InvalidRequestException`, `ResourceNotFoundException`,
`DuplicateResourceException`, `AccountLockedException` and `TooManyRequestsException`. Each one
*is a* `RuntimeException`, so Java can throw it like any other error. The name tells everyone what
went wrong.

### 1.3 Reusing framework classes

| Our class | Extends | What we get for free |
| :--- | :--- | :--- |
| `JwtAuthenticationFilter` | Spring's `OncePerRequestFilter` | Runs exactly once per web request |
| `RateLimitFilter` | Spring's `OncePerRequestFilter` | Same |
| `AppUserDetails` | Spring's `User` | Everything Spring Security needs about a signed-in user; we only add `tokenVersion` |

### 1.4 What we avoid

Inheritance chains are kept **shallow** (one level). Deep chains such as
`A extends B extends C extends D` become hard to understand and change. For combining behaviour we
prefer **composition**: a service *has* other services. For example, `SalesOrderService` has a
`ProductService`, an `InventoryStockService` and a `ProfitCalculationService` that it uses, rather
than inheriting from them.

---

## 2. Polymorphism

**Idea:** one name, many forms. The same method call can run different code. There are three kinds
in this project.

### 2.1 Overloading: same name, different inputs

```java
// costing/service/ProfitCalculationService.java

// Version 1: loads the current stock itself
public ProfitCalculationResponse computeProfit(Product product, BigDecimal quantity, BigDecimal price) { ... }

// Version 2: uses stock that was already loaded (faster when costing many orders at once)
public ProfitCalculationResponse computeProfit(Product product, BigDecimal quantity, BigDecimal price, FifoLots stock) { ... }
```

Java picks the right version from the arguments you pass. Callers that cost one order use
version 1; the order list, which costs many orders, uses version 2.

### 2.2 Overriding: a child replaces a parent's method

```java
// auth/security/RateLimitFilter.java
public class RateLimitFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) {
        // our own rule: block too many attempts, then continue
    }
}
```

Spring calls `doFilterInternal(...)` on *every* filter in the same way, but each filter does
something different: `JwtAuthenticationFilter` checks the login token, `RateLimitFilter` counts
attempts. The same happens with `DataInitializer.run(...)`, which overrides `CommandLineRunner` to
create the first accounts at startup.

### 2.3 Interfaces: one object, many roles

```java
// auth/security/JsonSecurityErrorHandler.java
public class JsonSecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {
    public void commence(...) { /* "please sign in"   → 401 */ }
    public void handle(...)   { /* "not allowed"      → 403 */ }
}
```

Spring only knows "I need an `AuthenticationEntryPoint`" and "I need an `AccessDeniedHandler`". We
give it the same object for both roles.

### 2.4 Different reaction per error type

```java
// common/exception/GlobalExceptionHandler.java
@ExceptionHandler(BusinessRuleViolationException.class) → 409 Conflict
@ExceptionHandler(InvalidRequestException.class)        → 400 Bad Request
@ExceptionHandler(AuthenticationException.class)        → 401 Unauthorized
@ExceptionHandler(TooManyRequestsException.class)       → 429 Too Many Requests
```

Code anywhere just throws an error. Which response the user gets depends on the error's *type*.

### 2.5 Repositories: we write the interface, Spring writes the class

```java
// product/repository/ProductRepository.java
public interface ProductRepository extends JpaRepository<Product, Long> {
    Optional<Product> findByCode(String code);
}
```

There is no class in our code that implements this. At runtime Spring creates one. Our services
only know the interface, and the real object behind it can change (another database, or a mock in
tests) without our code changing. Unit tests use exactly this: they pass in fake (mock)
repositories.

---

## 3. Abstraction

**Idea:** show only *what* something does and hide *how* it does it. Callers depend on a simple
surface, so the inside can change freely.

### 3.1 Abstract class

`BaseEntity` (above) is `abstract`. Nobody can create a plain `BaseEntity`; it exists only to
describe what all entities have in common.

### 3.2 Module services hide their tables

The sales module needs stock, but it never touches inventory tables. It asks the inventory module:

```java
// sales/service/SalesOrderService.java (inside deliverSalesOrder)
List<MaterialLot> lots = inventoryStockService.lockReleasedLotsFifo(productId);
List<LotAllocation> taken = inventoryStockService.consumeFifo(lots, quantity, lineId, orderNumber);
```

Sales does not know about row locks, expiry filters, the stock ledger or the allocation table; it
asks for "released stock, oldest/earliest-expiring first" and gets it. `ArchitectureTest` fails the
build if one module reaches into another module's tables.

### 3.3 A business rule behind one call

```java
// procurement/service/SourcingPlanner.java
Plan plan = SourcingPlanner.plan(offers, shortage);
```

The whole rule ("cheapest supplier first, up to its maximum, then the next; on equal price the
nearest") is behind this one call. The planning service just uses the result.

### 3.4 Things we can swap later without touching callers

| Abstraction | Today | Could become |
| :--- | :--- | :--- |
| `RateLimiter.hit(key, limit, window)` | Counts in memory | Counts in Redis when there are several servers |
| `Clock` (injected "now") | The real system clock | A fixed date in tests, so shelf-life rules can be tested |
| `EmailNotificationService.sendOtpEmail(...)` | Gmail SMTP | A professional email service |
| Repository interfaces | PostgreSQL through JPA | Any other store, or mocks in tests |

---

## 4. Encapsulation

**Idea:** keep an object's data private, and let other code change it only through meaningful
actions that keep the data valid.

### 4.1 Rules live with the data they protect

Instead of every service re-implementing a rule, the entity that owns the data offers a method:

```java
// auth/model/User.java
public void revokeAllSessions() {           // "sign this user out everywhere"
    tokenVersion = tokenVersion + 1;
}

public void changePasswordHash(String newHash, LocalDateTime now) {
    passwordHash = newHash;
    passwordChangedAt = now;
    failedLoginAttempts = 0;                // a new password also clears any lockout
    lockedUntil = null;
    revokeAllSessions();                    // ...and signs out old sessions
}
```

Anyone who changes a password gets all four steps together; nobody can forget one.

More examples:

| Method | Rule it keeps in one place |
| :--- | :--- |
| `MaterialLot.isExpiredOn(today)` | What "expired" means |
| `MaterialLot.resolveRawMaterialUnitCost(fallback)` | Which cost to use for a lot: its own, else its PO line price, else a fallback |
| `Product.fallbackRawMaterialCost()` | The product's default raw material cost |
| `PurchaseOrder.addLine(line)` | Numbers lines, links them to the order, refuses duplicates, keeps the total in step |
| `PurchaseOrder.isFullyReceived()` | "Received" means every line received in full |

### 4.2 Private fields

All fields are `private`. Other classes read them through getters (generated by Lombok), never by
reaching into the object directly.

### 4.3 Objects that cannot change after creation

Some results are Java `record`s. A record is created once and can never be modified:

```java
// inventory/service/StockLevel.java
public record StockLevel(BigDecimal released, BigDecimal quarantine) { ... }
```

Other examples: `FifoLots`, `LotAllocation`, `RealizedProfit` and `SourcingOutcome`. Because they
cannot change, they can be passed around safely.

The audit trail goes further: `AuditLogEntry` has **no setters at all**, so a history row cannot be
altered by the code after it is written.

### 4.4 The API never exposes internal objects

The web API sends **response classes**, never the database entities themselves:

| Internal entity | What the API sends | What stays hidden |
| :--- | :--- | :--- |
| `User` | `UserSummaryResponse` / `AuthResponse` | `passwordHash`, `tokenVersion` |
| `SalesOrder` (for customers) | `CustomerOrderView` | Your costs and profit |
| `Product` | `ProductResponse` | Internal version field |

### 4.5 Encapsulation between modules

Each module's repositories are private to that module, and other modules use its service. This is
encapsulation at the level of whole modules, checked automatically by `ArchitectureTest`.

---

## 5. Rich domain model: entities guard their own state

Earlier, the core entities had public setters (Lombok `@Setter`), so a service *could* write:

```java
lot.setStatus(LotStatus.RELEASED);   // nothing stopped this, even if the lot was CONSUMED or EXPIRED
```

The rules lived in the services, and a future developer could skip a check by mistake.

**Now** `MaterialLot`, `SalesOrder`, `SalesOrderLine`, `PurchaseOrder` and `PurchaseOrderLine` have
**no setters**. Their state changes only through actions that check their own rules:

```java
// MaterialLot
public void release(LocalDate today) {
    requireStatus(LotStatus.QUARANTINE, "released");
    if (isExpiredOn(today)) throw new BusinessRuleViolationException("Lot ... expired ... and cannot be released.");
    status = LotStatus.RELEASED;
    location = RELEASED_LOCATION;
}
```

| Entity | Actions | Rule each one guarantees |
| :--- | :--- | :--- |
| `MaterialLot` | `receive(...)` (factory), `release(today)`, `reject()`, `consume(qty, ref)`, `expire(today)` | Allowed moves only: QUARANTINE → RELEASED / REJECTED / EXPIRED, RELEASED → CONSUMED / EXPIRED; never released once expired; never consumed below zero |
| `SalesOrder` | `addLine`, `recalculateTotals()`, `markDelivered()`, `cancel(reason)` | Totals always equal the lines; delivered only once; only confirmed orders cancelled, with a reason |
| `SalesOrderLine` | `recordCost(unitCost, lineCost)` | Cost is recorded as one step |
| `PurchaseOrder` | `addLine`, `recalculateTotal()`, `receive(line, qty)`, `cancel(reason)` | Never receives more than ordered; becomes RECEIVED only when every line is; no cancelling after goods arrive |

Services now just *ask* the entity (`order.cancel(reason)`) instead of setting fields. An invalid
change of state is impossible anywhere in the code, not just avoided by careful services. The rules
are tested directly, without Spring or a database, in `DomainModelTest`.

Margin maths moved to a tiny helper, `common/money/Money`, so entities can compute totals without
depending on a service.

**Still open:** other entities (`Product`, `Customer`, `Supplier`, `User`) keep setters, because
they are mostly edited as plain records from admin forms. They can follow the same pattern when
they gain real rules.

---

## 6. Quick reference

| Concept | Best examples to read first |
| :--- | :--- |
| Inheritance | `common/model/BaseEntity.java` and any entity, e.g. `product/model/Product.java` |
| Polymorphism | `costing/service/ProfitCalculationService.java` (overloads), `auth/security/RateLimitFilter.java` (override), `common/exception/GlobalExceptionHandler.java` |
| Abstraction | `inventory/service/InventoryStockService.java`, `procurement/service/SourcingPlanner.java`, `common/ratelimit/RateLimiter.java` |
| Encapsulation | `auth/model/User.java`, `inventory/model/MaterialLot.java`, `procurement/model/PurchaseOrder.java`, any `record` such as `inventory/service/StockLevel.java` |

All paths are under `src/main/java/com/zs/`.
