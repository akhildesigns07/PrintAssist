package com.chithira.fierydesk.ui;

import com.chithira.fierydesk.core.CustomerRef;
import com.chithira.fierydesk.hub.HubConnection;
import com.chithira.fierydesk.hub.HubCustomer;
import com.chithira.fierydesk.printqueue.FieryJobMatch;
import com.chithira.fierydesk.printqueue.SpoolerJob;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Popup for one print sent from another program (seen in the Windows print queue): the file name is filled in,
 * front staff choose the customer, and the line under it shows whether the job was found on the Fiery.
 * Non-modal and always on top, so it appears next to the program that printed. Closing it (or "No customer")
 * still reports the job, without a customer: the hub never misses a job that was really printed.
 */
final class PrintQueueJobDialog extends JDialog {

    /** What staff confirmed: the file name to show in the hub and the customer (null = none). */
    record Answer(String fileName, CustomerRef customer) {}

    private static final DateTimeFormatter SUBMITTED_TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final HubConnection hub;
    private final JTextField fileNameField;
    private final CustomerPicker customerPicker;
    private final JLabel fieryStatusLabel = new JLabel("Looking for the job on the Fiery…");
    private final JButton saveButton = new JButton("Save");
    private final JButton noCustomerButton = new JButton("No customer");
    private final CompletableFuture<Answer> answer = new CompletableFuture<>();

    PrintQueueJobDialog(SpoolerJob printed, HubConnection hub, Image icon) {
        super((Frame) null, "New print – choose the customer", ModalityType.MODELESS);
        this.hub = hub;
        this.fileNameField = new JTextField(printed.documentName(), 30);
        this.customerPicker = new CustomerPicker(hub);
        setIconImage(icon);
        setAlwaysOnTop(true);
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { finishWithoutCustomer(); }
        });
        saveButton.addActionListener(e -> finish(chosenCustomer()));
        noCustomerButton.addActionListener(e -> finishWithoutCustomer());
        customerPicker.setOnChange(this::updateSaveButton);
        setContentPane(buildContent(printed));
        getRootPane().setDefaultButton(saveButton);
        updateSaveButton();
        pack();
    }

    /** Completes when staff click Save / No customer or close the popup. */
    CompletableFuture<Answer> answer() { return answer; }

    /** Shows what the Fiery lookup found (call on the Swing thread). */
    void showFieryResult(Optional<FieryJobMatch> fieryJob) {
        fieryStatusLabel.setText(fieryJob.map(FieryJobMatch::summary)
                .orElse("Not found on the Fiery – the print room will enter the counts"));
    }

    /** The app is closing: report the print without a customer instead of losing it. */
    void finishWithoutCustomer() { finish(null); }

    private JPanel buildContent(SpoolerJob printed) {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(10, 12, 6, 12));
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(3, 4, 3, 4);
        constraints.anchor = GridBagConstraints.WEST;
        int row = 0;
        row = addRow(form, constraints, row, "File name:", fileNameField);
        row = addRow(form, constraints, row, "Printer:", new JLabel(printed.printerName() + "   ·   " + pagesText(printed)
                + "   ·   " + printed.owner() + " at " + submittedTime(printed)));
        row = addRow(form, constraints, row, hub.isCustomerRequired() ? "Customer *:" : "Customer:", customerPicker);
        addRow(form, constraints, row, "Fiery:", fieryStatusLabel);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(noCustomerButton);
        buttons.add(saveButton);

        JPanel content = new JPanel(new BorderLayout());
        content.add(form, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        return content;
    }

    private static int addRow(JPanel form, GridBagConstraints constraints, int row, String label, JComponent field) {
        constraints.gridy = row;
        constraints.gridx = 0;
        constraints.weightx = 0;
        constraints.fill = GridBagConstraints.NONE;
        form.add(new JLabel(label), constraints);
        constraints.gridx = 1;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        form.add(field, constraints);
        return row + 1;
    }

    /** With {@code hub.require-customer}, Save needs a customer; "No customer" is always possible. */
    private void updateSaveButton() {
        saveButton.setEnabled(!hub.isCustomerRequired() || customerPicker.selected() != null);
    }

    private CustomerRef chosenCustomer() {
        HubCustomer customer = customerPicker.selected();
        return customer == null ? null : customer.toRef();
    }

    private void finish(CustomerRef customer) {
        answer.complete(new Answer(fileNameField.getText().trim(), customer));
        customerPicker.stopListening();
        dispose();
    }

    private static String pagesText(SpoolerJob printed) {
        return printed.totalPages() <= 0 ? "pages not counted yet"
                : printed.totalPages() + (printed.totalPages() == 1 ? " page" : " pages");
    }

    private static String submittedTime(SpoolerJob printed) {
        return printed.submittedAt().atZone(ZoneId.systemDefault()).format(SUBMITTED_TIME);
    }
}
