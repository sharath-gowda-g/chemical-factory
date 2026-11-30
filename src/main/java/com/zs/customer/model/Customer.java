package com.zs.customer.model;

import com.zs.common.tax.GstStates;
import com.zs.common.model.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;


@Entity
@Table(name = "customers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class Customer extends BaseEntity {

    @Column(name = "customer_code", nullable = false, unique = true, length = 50)
    private String customerCode;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "gst_number", length = 50)
    private String gstNumber;

    /** GST state code (2 digits, e.g. 29 = Karnataka). Set explicitly or taken from the GSTIN. */
    @Column(name = "state_code", length = 2)
    private String stateCode;

    @Column(name = "email", length = 100)
    private String email;

    @Column(name = "phone", length = 30)
    private String phone;

    @Column(name = "address", length = 500)
    private String address;
    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    /**
     * The state the customer is registered in for GST (decides CGST+SGST versus IGST): the explicit
     * state code if set, otherwise the first two digits of a valid GSTIN; null if unknown.
     */
    public String gstStateCode() {
        if (stateCode != null && !stateCode.isBlank()) {
            return stateCode;
        }
        return GstStates.stateCodeOfGstin(gstNumber);
    }
}
