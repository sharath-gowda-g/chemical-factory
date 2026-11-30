package com.zs.customer.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;


@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CustomerResponse {

    private Long id;
    private String customerCode;
    private String name;
    private String gstNumber;
    /** GST state code used on invoices (explicit, or from the GSTIN). */
    private String stateCode;
    private String stateName;
    private String email;
    private String phone;
    private String address;
    private Boolean isActive;
}
