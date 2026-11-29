package com.chithira.printhub.customers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Only one active customer per phone number, also when an old customer is reactivated. */
@SpringBootTest
@ActiveProfiles("test")
class CustomerReactivationTest {

    @Autowired private CustomerService customers;

    @Test
    void reactivatingIsRefusedWhenAnotherActiveCustomerHasThePhone() {
        String phone = "9" + (System.nanoTime() % 1_000_000_000L);
        Customer old = customers.create(form("Old Anu", phone), "WEB");
        customers.setActive(old.getId(), false);
        customers.create(form("New Anu", phone), "WEB");

        assertThatThrownBy(() -> customers.setActive(old.getId(), true)).isInstanceOf(DuplicateCustomerException.class);
        assertThat(customers.get(old.getId()).isActive()).isFalse();
    }

    private static CustomerForm form(String name, String phone) {
        CustomerForm form = new CustomerForm();
        form.setName(name);
        form.setPhone(phone);
        return form;
    }
}
