package com.chithira.printhub.customers;

import com.chithira.printhub.common.BusinessException;

/** An active customer with the same phone number or the same name already exists. */
public class DuplicateCustomerException extends BusinessException {
    private final Customer existing;

    private DuplicateCustomerException(Customer existing, String message) {
        super(message);
        this.existing = existing;
    }

    /** Another active customer already has this phone number. */
    public static DuplicateCustomerException samePhone(Customer existing) {
        return new DuplicateCustomerException(existing,
                "Customer " + existing.getCode() + " " + existing.getName() + " already has this phone number");
    }

    /** Another active customer already has this name (ignoring upper/lower case and extra spaces). */
    public static DuplicateCustomerException sameName(Customer existing) {
        return new DuplicateCustomerException(existing,
                "Customer " + existing.getCode() + " " + existing.getName() + " already exists with this name");
    }

    public Customer existing() { return existing; }
}
