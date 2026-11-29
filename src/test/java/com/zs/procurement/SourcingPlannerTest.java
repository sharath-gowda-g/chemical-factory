package com.zs.procurement;

import com.zs.procurement.service.SourcingPlanner;
import com.zs.procurement.service.SourcingPlanner.Plan;
import com.zs.product.model.Product;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.model.SupplierProduct;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SourcingPlannerTest {

    private static final Product HCL = Product.builder().code("CHEM-HCL-37").build();

    private static SupplierProduct offer(long id, String code, String price, String max, String distanceKm) {
        Supplier supplier = Supplier.builder().supplierCode(code).name(code)
                .distanceKm(distanceKm != null ? new BigDecimal(distanceKm) : null).build();
        supplier.setId(id);
        return SupplierProduct.builder().supplier(supplier).product(HCL)
                .unitPrice(new BigDecimal(price)).maxSupplyQuantity(new BigDecimal(max)).build();
    }

    private static List<String> codes(Plan plan) {
        return plan.allocations().stream().map(a -> a.offer().getSupplier().getSupplierCode()).toList();
    }

    @Test
    @DisplayName("Cheapest supplier first up to its maximum, remainder from the next cheapest")
    void cheapestFirstThenNext() {
        Plan plan = SourcingPlanner.plan(List.of(
                offer(3, "C", "10", "2000", "5"),
                offer(1, "A", "8", "900", "50"),
                offer(2, "B", "9", "500", "10")), new BigDecimal("1000"));

        assertThat(codes(plan)).containsExactly("A", "B");
        assertThat(plan.allocations().get(0).quantity()).isEqualByComparingTo("900");
        assertThat(plan.allocations().get(1).quantity()).isEqualByComparingTo("100");
        assertThat(plan.fullyCovered()).isTrue();
        assertThat(plan.allocations().get(0).amount().add(plan.allocations().get(1).amount())).isEqualByComparingTo("8100");
    }

    @Test
    @DisplayName("Equal price: the nearest supplier goes first; unknown distance goes last")
    void equalPrice_nearestFirst() {
        Plan plan = SourcingPlanner.plan(List.of(
                offer(1, "FAR", "9", "100", "80"),
                offer(2, "UNKNOWN", "9", "100", null),
                offer(3, "NEAR", "9", "100", "10")), new BigDecimal("250"));

        assertThat(codes(plan)).containsExactly("NEAR", "FAR", "UNKNOWN");
        assertThat(plan.allocations().get(2).quantity()).isEqualByComparingTo("50");
    }

    @Test
    @DisplayName("Not enough total capacity: every supplier is used to its maximum and the rest is uncovered")
    void insufficientCapacity_reportsUncovered() {
        Plan plan = SourcingPlanner.plan(List.of(
                offer(1, "A", "8", "900", "50"),
                offer(2, "B", "9", "500", "10")), new BigDecimal("2000"));

        assertThat(codes(plan)).containsExactly("A", "B");
        assertThat(plan.coveredQuantity()).isEqualByComparingTo("1400");
        assertThat(plan.uncovered()).isEqualByComparingTo("600");
        assertThat(plan.fullyCovered()).isFalse();
    }

    @Test
    @DisplayName("A shortage the cheapest supplier can cover alone uses only that supplier")
    void cheapestCoversAll() {
        Plan plan = SourcingPlanner.plan(List.of(
                offer(1, "A", "8", "900", "50"),
                offer(2, "B", "9", "500", "10")), new BigDecimal("900"));

        assertThat(codes(plan)).containsExactly("A");
        assertThat(plan.fullyCovered()).isTrue();
    }

    @Test
    @DisplayName("No supplier offers the chemical: nothing is planned and all of it is uncovered")
    void noOffers() {
        Plan plan = SourcingPlanner.plan(List.of(), new BigDecimal("50"));

        assertThat(plan.allocations()).isEmpty();
        assertThat(plan.uncovered()).isEqualByComparingTo("50");
    }
}
