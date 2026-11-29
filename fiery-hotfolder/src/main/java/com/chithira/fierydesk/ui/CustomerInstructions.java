package com.chithira.fierydesk.ui;

import com.chithira.fierydesk.hub.HubCustomer;

import java.util.List;

/**
 * Auto-fills the customer's name as the first word of the job instructions ("Anu Weddings 2 sets, matt"),
 * so the print room sees who the job is for. A walk-in cash customer (setting {@code hub.cash-customers})
 * gets no name: the instructions stay exactly as typed.
 */
final class CustomerInstructions {

    private CustomerInstructions() {}

    /** "Name " for a real customer, "" for no customer or a cash customer. */
    static String prefixFor(HubCustomer customer, List<String> cashCustomerNames) {
        if (customer == null || customer.name() == null || customer.name().isBlank()) return "";
        if (isCash(customer, cashCustomerNames)) return "";
        return customer.name().trim() + " ";
    }

    /** True if the customer's name or code is one of the cash customer names (ignoring case). */
    static boolean isCash(HubCustomer customer, List<String> cashCustomerNames) {
        for (String cashName : cashCustomerNames) {
            if (cashName.equalsIgnoreCase(trimmed(customer.name())) || cashName.equalsIgnoreCase(trimmed(customer.code()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Swaps the customer name this window put in earlier for the new one, keeping the rest of the text.
     * If staff already changed that name, the new name is just put in front of their text.
     */
    static String replacePrefix(String text, String previousPrefix, String newPrefix) {
        String rest = !previousPrefix.isEmpty() && text.startsWith(previousPrefix)
                ? text.substring(previousPrefix.length())
                : text;
        if (!newPrefix.isEmpty() && rest.startsWith(newPrefix)) return rest;   // name already there
        return newPrefix + rest;
    }

    private static String trimmed(String text) { return text == null ? "" : text.trim(); }
}
