package com.zs.domain;

import com.zs.common.enums.LotStatus;
import com.zs.common.enums.PurchaseOrderStatus;
import com.zs.common.enums.SalesOrderStatus;
import com.zs.common.enums.UnitOfMeasure;
import com.zs.common.exception.BusinessRuleViolationException;
import com.zs.inventory.model.MaterialLot;
import com.zs.procurement.model.PurchaseOrder;
import com.zs.procurement.model.PurchaseOrderLine;
import com.zs.product.model.Product;
import com.zs.sales.model.SalesOrder;
import com.zs.sales.model.SalesOrderLine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The business rules that live inside the entities themselves (no Spring, no database). */
class DomainModelTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    private Product acid;
    private Product soda;

    @BeforeEach
    void setUp() {
        acid = Product.builder().code("CHEM-HCL").unitOfMeasure(UnitOfMeasure.LITER).build();
        acid.setId(1L);
        soda = Product.builder().code("CHEM-NAOH").unitOfMeasure(UnitOfMeasure.KG).build();
        soda.setId(2L);
    }

    @Nested
    @DisplayName("Material lot lifecycle")
    class Lots {

        private MaterialLot received(LocalDate expiry) {
            return MaterialLot.receive("LOT-1", acid, null, new BigDecimal("500"), new BigDecimal("4.00"),
                    UnitOfMeasure.LITER, TODAY.minusDays(10), expiry);
        }

        @Test
        @DisplayName("A received lot starts in quarantine; a positive quantity is required")
        void receiveStartsInQuarantine() {
            MaterialLot lot = received(TODAY.plusYears(1));
            assertThat(lot.getStatus()).isEqualTo(LotStatus.QUARANTINE);
            assertThat(lot.getLocation()).isEqualTo(MaterialLot.QUARANTINE_LOCATION);
            assertThatThrownBy(() -> MaterialLot.receive("LOT-0", acid, null, BigDecimal.ZERO, BigDecimal.ONE,
                    UnitOfMeasure.LITER, null, null)).isInstanceOf(BusinessRuleViolationException.class);
        }

        @Test
        @DisplayName("Release needs an unexpired quarantined lot, and happens only once")
        void releaseRules() {
            assertThatThrownBy(() -> received(TODAY.minusDays(1)).release(TODAY))
                    .hasMessageContaining("cannot be released");

            MaterialLot lot = received(TODAY.plusYears(1));
            lot.release(TODAY);
            assertThat(lot.getStatus()).isEqualTo(LotStatus.RELEASED);
            assertThat(lot.getLocation()).isEqualTo(MaterialLot.RELEASED_LOCATION);
            assertThatThrownBy(() -> lot.release(TODAY)).isInstanceOf(BusinessRuleViolationException.class);
            assertThatThrownBy(lot::reject).isInstanceOf(BusinessRuleViolationException.class);
        }

        @Test
        @DisplayName("Only released stock can be consumed; an emptied lot becomes CONSUMED")
        void consumeRules() {
            MaterialLot lot = received(TODAY.plusYears(1));
            assertThatThrownBy(() -> lot.consume(BigDecimal.TEN, "SO-1"))
                    .isInstanceOf(BusinessRuleViolationException.class);

            lot.release(TODAY);
            assertThat(lot.consume(new BigDecimal("200"), "SO-1")).isEqualByComparingTo("200");
            assertThat(lot.getStatus()).isEqualTo(LotStatus.RELEASED);
            assertThat(lot.consume(new BigDecimal("900"), "SO-2")).isEqualByComparingTo("300");
            assertThat(lot.getQuantity()).isEqualByComparingTo("0");
            assertThat(lot.getStatus()).isEqualTo(LotStatus.CONSUMED);
            assertThat(lot.getLocation()).endsWith("SO-2");
        }

        @Test
        @DisplayName("Rejected and expired lots are isolated")
        void rejectAndExpire() {
            MaterialLot rejected = received(TODAY.plusYears(1));
            rejected.reject();
            assertThat(rejected.getStatus()).isEqualTo(LotStatus.REJECTED);
            assertThatThrownBy(() -> rejected.expire(TODAY.plusYears(2)))
                    .isInstanceOf(BusinessRuleViolationException.class);

            MaterialLot old = received(TODAY.minusDays(1));
            old.expire(TODAY);
            assertThat(old.getStatus()).isEqualTo(LotStatus.EXPIRED);
            assertThat(old.getLocation()).isEqualTo(MaterialLot.EXPIRED_LOCATION);
        }
    }

    @Nested
    @DisplayName("Sales order")
    class Sales {

        private SalesOrder order;

        @BeforeEach
        void setUp() {
            order = SalesOrder.builder().orderNumber("SO-1").status(SalesOrderStatus.CONFIRMED).build();
            order.addLine(line(acid, "100", "10.00"));
            order.addLine(line(soda, "50", "20.00"));
        }

        private SalesOrderLine line(Product product, String qty, String price) {
            BigDecimal q = new BigDecimal(qty);
            BigDecimal p = new BigDecimal(price);
            return SalesOrderLine.builder().product(product).orderedQuantity(q).unitPrice(p)
                    .lineAmount(q.multiply(p)).unit(product.getUnitOfMeasure()).build();
        }

        @Test
        @DisplayName("Lines are numbered; the same chemical cannot appear twice")
        void addLine() {
            assertThat(order.getLines()).extracting(SalesOrderLine::getLineNumber).containsExactly(1, 2);
            assertThat(order.getLines().get(0).getSalesOrder()).isSameAs(order);
            assertThatThrownBy(() -> order.addLine(line(acid, "1", "1.00")))
                    .hasMessageContaining("only once");
        }

        @Test
        @DisplayName("Totals and margin are the sum of the lines")
        void totals() {
            order.getLines().get(0).recordCost(new BigDecimal("6.00"), new BigDecimal("600.00"));
            order.getLines().get(1).recordCost(new BigDecimal("15.00"), new BigDecimal("750.00"));
            order.recalculateTotals();
            assertThat(order.getTotalAmount()).isEqualByComparingTo("2000.00");
            assertThat(order.getTotalCost()).isEqualByComparingTo("1350.00");
            assertThat(order.getGrossProfit()).isEqualByComparingTo("650.00");
            assertThat(order.getProfitMarginPercentage()).isEqualByComparingTo("32.5");
        }

        @Test
        @DisplayName("Deliver once; a delivered order cannot be cancelled and vice versa")
        void deliverAndCancel() {
            order.markDelivered();
            assertThat(order.getStatus()).isEqualTo(SalesOrderStatus.DELIVERED);
            assertThatThrownBy(order::markDelivered).hasMessageContaining("already delivered");
            assertThatThrownBy(() -> order.cancel("late")).hasMessageContaining("Only confirmed orders");

            SalesOrder other = SalesOrder.builder().orderNumber("SO-2").status(SalesOrderStatus.CONFIRMED).build();
            assertThatThrownBy(() -> other.cancel(" ")).hasMessageContaining("reason is required");
            other.cancel("  Customer changed plans ");
            assertThat(other.getStatus()).isEqualTo(SalesOrderStatus.CANCELLED);
            assertThat(other.getCancellationReason()).isEqualTo("Customer changed plans");
            assertThatThrownBy(other::markDelivered).hasMessageContaining("Cannot deliver cancelled");
        }
    }

    @Nested
    @DisplayName("Purchase order")
    class Purchasing {

        private PurchaseOrder po;
        private PurchaseOrderLine acidLine;
        private PurchaseOrderLine sodaLine;

        @BeforeEach
        void setUp() {
            po = PurchaseOrder.builder().poNumber("PO-1").totalAmount(BigDecimal.ZERO).build();
            acidLine = line(acid, "100", "3.00");
            sodaLine = line(soda, "40", "10.00");
            po.addLine(acidLine);
            po.addLine(sodaLine);
            assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.SENT);
        }

        @Test
        @DisplayName("Supplier answers: accept needs a date not in the past; reject needs a reason; ship only after accepting")
        void supplierAnswers() {
            assertThatThrownBy(() -> po.accept(TODAY.minusDays(1), null, TODAY, TODAY.atStartOfDay()))
                    .hasMessageContaining("today or later");
            assertThatThrownBy(() -> po.markShipped(null, null, TODAY.atStartOfDay()))
                    .hasMessageContaining("only a ACCEPTED order");
            assertThatThrownBy(() -> po.reject(" ", TODAY.atStartOfDay())).hasMessageContaining("reason is required");

            po.accept(TODAY.plusDays(2), "  ", TODAY, TODAY.atStartOfDay());
            assertThat(po.getExpectedDeliveryDate()).isEqualTo(TODAY.plusDays(2));
            assertThat(po.getSupplierNote()).isNull();
            assertThatThrownBy(() -> po.reject("changed mind", TODAY.atStartOfDay()))
                    .hasMessageContaining("only a SENT order can be rejected");

            po.markShipped("KA-01-AB-1234", "2 tankers", TODAY.atStartOfDay());
            assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.SHIPPED);
            assertThat(po.getShipmentReference()).isEqualTo("KA-01-AB-1234");
            assertThatThrownBy(() -> po.cancel("too late")).hasMessageContaining("SHIPPED");
            po.receive(acidLine, new BigDecimal("100"));
            assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.PARTIALLY_RECEIVED);
        }

        @Test
        @DisplayName("A rejected order is closed: it cannot be received or answered again")
        void rejected() {
            po.reject("  No stock until next quarter ", TODAY.atStartOfDay());
            assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.REJECTED);
            assertThat(po.getRejectionReason()).isEqualTo("No stock until next quarter");
            assertThat(po.isOpen()).isFalse();
            assertThatThrownBy(() -> po.receive(acidLine, BigDecimal.ONE)).hasMessageContaining("cannot be received");
            assertThatThrownBy(() -> po.accept(TODAY, null, TODAY, TODAY.atStartOfDay()))
                    .isInstanceOf(BusinessRuleViolationException.class);
        }

        private PurchaseOrderLine line(Product product, String qty, String price) {
            BigDecimal q = new BigDecimal(qty);
            BigDecimal p = new BigDecimal(price);
            return PurchaseOrderLine.builder().product(product).orderedQuantity(q).unitPrice(p)
                    .lineAmount(q.multiply(p)).unit(product.getUnitOfMeasure()).receivedQuantity(BigDecimal.ZERO).build();
        }

        @Test
        @DisplayName("Adding lines keeps the total in step")
        void total() {
            assertThat(po.getTotalAmount()).isEqualByComparingTo("700.00");
            assertThat(po.getLines()).extracting(PurchaseOrderLine::getLineNumber).containsExactly(1, 2);
        }

        @Test
        @DisplayName("Cannot receive more than ordered; RECEIVED once every line is in")
        void receive() {
            assertThatThrownBy(() -> po.receive(acidLine, BigDecimal.ONE)).hasMessageContaining("waiting for the supplier");
            po.accept(TODAY.plusDays(5), null, TODAY, TODAY.atStartOfDay());
            assertThatThrownBy(() -> po.receive(acidLine, new BigDecimal("101")))
                    .hasMessageContaining("only 100 is outstanding");
            po.receive(acidLine, new BigDecimal("100"));
            assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.PARTIALLY_RECEIVED);
            po.receive(sodaLine, new BigDecimal("40"));
            assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
            assertThatThrownBy(() -> po.receive(sodaLine, BigDecimal.ONE)).hasMessageContaining("cannot be received");
        }

        @Test
        @DisplayName("Cancel only before anything is received, with a reason")
        void cancel() {
            assertThatThrownBy(() -> po.cancel("")).hasMessageContaining("reason is required");
            po.accept(TODAY.plusDays(5), null, TODAY, TODAY.atStartOfDay());
            po.receive(acidLine, BigDecimal.TEN);
            assertThatThrownBy(() -> po.cancel("too late")).hasMessageContaining("PARTIALLY_RECEIVED");
            assertThatThrownBy(() -> po.addLine(line(acid, "1", "1"))).isInstanceOf(BusinessRuleViolationException.class);
        }
    }
}
