package com.chithira.printhub.customers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Only one active customer per name (upper/lower case and extra spaces ignored): create, edit and reactivate. */
@SpringBootTest
@ActiveProfiles("test")
class CustomerDuplicateNameTest {

    @Autowired private CustomerService customers;

    @Test
    void creatingTheSameNameWithOtherCaseAndSpacesIsRefused() {
        String uniqueName = uniqueName("Anu Weddings");
        customers.create(form(uniqueName), "WEB");

        assertThatThrownBy(() -> customers.create(form("  " + uniqueName.toUpperCase().replace(" ", "   ") + " "), "DESKTOP"))
                .isInstanceOf(DuplicateCustomerException.class)
                .hasMessageContaining("already exists with this name");
    }

    @Test
    void renamingToAnotherCustomersNameIsRefused() {
        String takenName = uniqueName("Bindu Studio");
        customers.create(form(takenName), "WEB");
        Customer other = customers.create(form(uniqueName("Cafe Coffee")), "WEB");

        assertThatThrownBy(() -> customers.update(other.getId(), form(takenName)))
                .isInstanceOf(DuplicateCustomerException.class);
    }

    @Test
    void savingACustomerUnderItsOwnNameWorks() {
        String ownName = uniqueName("Divya Prints");
        Customer customer = customers.create(form(ownName), "WEB");

        CustomerForm sameNameNewCompany = form(ownName);
        sameNameNewCompany.setCompany("Divya Prints Pvt Ltd");
        customers.update(customer.getId(), sameNameNewCompany);

        assertThat(customers.get(customer.getId()).getCompany()).isEqualTo("Divya Prints Pvt Ltd");
    }

    @Test
    void aDeactivatedCustomersNameCanBeReusedButNotReactivatedTwice() {
        String reusedName = uniqueName("Eldho Graphics");
        Customer old = customers.create(form(reusedName), "WEB");
        customers.setActive(old.getId(), false);

        customers.create(form(reusedName), "WEB");

        assertThatThrownBy(() -> customers.setActive(old.getId(), true)).isInstanceOf(DuplicateCustomerException.class);
        assertThat(customers.get(old.getId()).isActive()).isFalse();
    }

    private static String uniqueName(String name) { return name + " " + System.nanoTime(); }

    private static CustomerForm form(String name) {
        CustomerForm form = new CustomerForm();
        form.setName(name);
        return form;
    }
}
