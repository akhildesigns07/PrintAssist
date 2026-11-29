package com.chithira.fierydesk.ui;

import com.chithira.fierydesk.hub.HubConnection;
import com.chithira.fierydesk.hub.HubCustomer;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import java.awt.*;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

/**
 * "Customer:" row of the Files waiting window: type part of the name, phone or code to filter the list
 * (from the hub, cached on this PC), pick the customer, or click "+ New" to add one to the hub.
 * Opening the list and clicking "+ New" both fetch the hub's latest customers first, so a customer just added
 * on the web or another desktop is offered instead of being added twice.
 */
class CustomerPicker extends JPanel {

    private static final int MAX_RESULTS = 200;

    private final HubConnection hub;
    private final JTextField searchField = new JTextField(12);
    private final JComboBox<HubCustomer> resultBox = new JComboBox<>();
    private final JButton newButton = new JButton("+ New");
    private Runnable onChange = () -> {};
    /** Refills the list when the hub's customers change; removed by {@link #stopListening()}. */
    private final Runnable customersChangedListener = () -> SwingUtilities.invokeLater(this::refreshResults);
    /** True while the open list is closed and reopened to fit new customers (that is not staff opening it). */
    private boolean reopeningPopup;

    CustomerPicker(HubConnection hub) {
        super(new BorderLayout(4, 0));
        this.hub = hub;
        searchField.setToolTipText("Search name, phone, company or code (e.g. C-0042)");
        resultBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                if (value == null) {
                    setText(hub.isCustomerRequired() ? "— choose the customer —" : "— no customer —");
                    setForeground(Color.GRAY);
                }
                return this;
            }
        });
        newButton.setToolTipText("Add a new customer to the Print Hub");

        add(searchField, BorderLayout.WEST);
        add(resultBox, BorderLayout.CENTER);
        add(newButton, BorderLayout.EAST);

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { refreshResults(); }
            @Override public void removeUpdate(DocumentEvent e) { refreshResults(); }
            @Override public void changedUpdate(DocumentEvent e) { refreshResults(); }
        });
        resultBox.addActionListener(e -> onChange.run());
        resultBox.addPopupMenuListener(new PopupMenuListener() {
            @Override public void popupMenuWillBecomeVisible(PopupMenuEvent e) { if (!reopeningPopup) hub.refreshCustomersNow(); }
            @Override public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {}
            @Override public void popupMenuCanceled(PopupMenuEvent e) {}
        });
        newButton.addActionListener(e -> refreshThenAddNewCustomer());
        hub.addCustomerListener(customersChangedListener);
        refreshResults();
    }

    /** The chosen customer, or null. */
    HubCustomer selected() { return (HubCustomer) resultBox.getSelectedItem(); }

    /** Back to "no customer" for the next batch, so a job is never booked to the previous customer. */
    void clear() {
        searchField.setText("");
        resultBox.setSelectedItem(null);
    }

    void setOnChange(Runnable onChange) { this.onChange = onChange; }

    /** For a picker in a window that is closed for good (the print-queue popup): stop following the hub. */
    void stopListening() { hub.removeCustomerListener(customersChangedListener); }

    /** Refills the list from the search text, keeping the current choice if it still matches. */
    private void refreshResults() {
        HubCustomer previous = selected();
        boolean popupWasOpen = resultBox.isPopupVisible();
        List<HubCustomer> matches = hub.customers().search(searchField.getText(), MAX_RESULTS);
        DefaultComboBoxModel<HubCustomer> model = new DefaultComboBoxModel<>();
        model.addElement(null);
        matches.forEach(model::addElement);
        resultBox.setModel(model);
        HubCustomer keep = previous == null ? null
                : matches.stream().filter(customer -> customer.id() == previous.id()).findFirst().orElse(null);
        boolean searching = !searchField.getText().isBlank();
        resultBox.setSelectedItem(keep != null ? keep : searching && matches.size() == 1 ? matches.get(0) : null);
        if (popupWasOpen) reopenPopupToFitNewList();
        else if (searching && keep == null && matches.size() > 1 && searchField.hasFocus()) resultBox.showPopup();
        onChange.run();
    }

    private void reopenPopupToFitNewList() {
        reopeningPopup = true;
        try {
            resultBox.hidePopup();
            resultBox.showPopup();
        } finally {
            reopeningPopup = false;
        }
    }

    /** "+ New": first fetch the hub's latest customers, then offer an existing customer with the typed name. */
    private void refreshThenAddNewCustomer() {
        newButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws InterruptedException {
                hub.refreshCustomersAndWait();
                return null;
            }

            @Override
            protected void done() {
                newButton.setEnabled(true);
                try {
                    get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (ExecutionException ignored) {
                    // the saved list is used; the hub still refuses a duplicate name
                }
                Optional<HubCustomer> sameName = findSameName(searchField.getText());
                if (sameName.isPresent() && confirmUseExisting(sameName.get())) select(sameName.get());
                else addNewCustomer();
            }
        }.execute();
    }

    private Optional<HubCustomer> findSameName(String typedText) {
        boolean looksLikePhone = looksLikePhone(typedText.trim());
        return looksLikePhone ? Optional.empty() : hub.customers().findByName(typedText);
    }

    private boolean confirmUseExisting(HubCustomer existing) {
        int answer = JOptionPane.showConfirmDialog(this,
                existing + "\nalready exists in the Print Hub.\n\nUse this customer?",
                "Customer already exists", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        return answer == JOptionPane.YES_OPTION;
    }

    private static boolean looksLikePhone(String text) { return text.matches("[+0-9 ()-]{6,}"); }

    private void addNewCustomer() {
        String typed = searchField.getText().trim();
        boolean looksLikePhone = looksLikePhone(typed);
        NewCustomerDialog dialog = new NewCustomerDialog(SwingUtilities.getWindowAncestor(this), hub,
                looksLikePhone ? "" : typed, looksLikePhone ? typed : "");
        HubCustomer created = dialog.showAndWait();
        if (created != null) select(created);
    }

    private void select(HubCustomer customer) {
        searchField.setText("");          // shows every customer again …
        DefaultComboBoxModel<HubCustomer> model = (DefaultComboBoxModel<HubCustomer>) resultBox.getModel();
        for (int i = 0; i < model.getSize(); i++) {
            if (model.getElementAt(i) != null && Objects.equals(model.getElementAt(i).id(), customer.id())) {
                resultBox.setSelectedIndex(i);          // … with the new one chosen
                return;
            }
        }
        model.addElement(customer);
        resultBox.setSelectedItem(customer);
    }
}
