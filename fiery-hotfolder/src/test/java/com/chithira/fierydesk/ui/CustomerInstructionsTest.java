package com.chithira.fierydesk.ui;

import com.chithira.fierydesk.hub.HubCustomer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Tests the customer name that is auto-filled at the start of the instructions. */
class CustomerInstructionsTest {

    private static final List<String> CASH = List.of("Cash");

    private static HubCustomer customer(String code, String name) {
        return new HubCustomer(1, code, name, null, null, null, true, "");
    }

    @Test
    void realCustomerGetsNameAndSpace() {
        assertEquals("Anu Weddings ", CustomerInstructions.prefixFor(customer("C-0042", "Anu Weddings"), CASH));
    }

    @Test
    void cashCustomerAndNoCustomerGetNothing() {
        assertEquals("", CustomerInstructions.prefixFor(customer("C-0001", "cash"), CASH));
        assertEquals("", CustomerInstructions.prefixFor(customer("Cash", "Walk-in"), CASH));
        assertEquals("", CustomerInstructions.prefixFor(null, CASH));
    }

    @Test
    void nameGoesInFrontOfTypedText() {
        assertEquals("Anu matt finish", CustomerInstructions.replacePrefix("matt finish", "", "Anu "));
    }

    @Test
    void changingCustomerSwapsOnlyTheName() {
        assertEquals("Ravi matt finish", CustomerInstructions.replacePrefix("Anu matt finish", "Anu ", "Ravi "));
    }

    @Test
    void switchingToCashLeavesOnlyTheInstructions() {
        assertEquals("matt finish", CustomerInstructions.replacePrefix("Anu matt finish", "Anu ", ""));
    }

    @Test
    void sameCustomerAgainIsNotDoubled() {
        assertEquals("Anu matt", CustomerInstructions.replacePrefix("Anu matt", "Anu ", "Anu "));
        assertEquals("Anu matt", CustomerInstructions.replacePrefix("Anu matt", "", "Anu "));
    }

    @Test
    void editedNameIsLeftAndNewNameAdded() {
        assertEquals("Ravi Anoo matt", CustomerInstructions.replacePrefix("Anoo matt", "Anu ", "Ravi "));
    }
}
