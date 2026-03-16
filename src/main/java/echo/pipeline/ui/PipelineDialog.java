package echo.pipeline.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * A custom Swing dialog replacing ImageJ's GenericDialog with a modern UI.
 * Supports builder-style addition of headers, toggles, text fields, numeric fields,
 * dropdowns, and buttons, with sequential GenericDialog-compatible value retrieval.
 *
 * <p>Usage:
 * <pre>
 *     PipelineDialog dialog = new PipelineDialog("My Settings");
 *     dialog.addHeader("Section");
 *     dialog.addToggle("Enable feature", true);
 *     dialog.addNumericField("Threshold", 0.5);
 *     dialog.showDialog();
 *     if (!dialog.wasCanceled()) {
 *         boolean enabled = dialog.getNextBoolean();
 *         double threshold = dialog.getNextNumber();
 *     }
 * </pre>
 */
public class PipelineDialog extends JDialog {

    private static final int DIALOG_WIDTH = 550;
    private static final int MAX_DIALOG_HEIGHT = 700;
    private static final int COMPONENT_GAP = 8;
    private static final int SECTION_GAP = 16;
    private static final int CONTENT_PADDING = 20;
    private static final Font HEADER_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 14);
    private static final Font LABEL_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    private static final Font HELP_FONT = new Font(Font.SANS_SERIF, Font.ITALIC, 11);
    private static final Color HELP_COLOR = new Color(0x888888);
    private static final Color SEPARATOR_COLOR = new Color(0xDDDDDD);
    private static final Color CONTENT_BACKGROUND = Color.WHITE;
    private static final Color BUTTON_BAR_BACKGROUND = new Color(0xF5F5F5);

    /** Tracks all interactive components for sequential retrieval. */
    private final List<Object> components = new ArrayList<>();

    /** Indices for sequential getNext* retrieval. */
    private int booleanIndex = 0;
    private int stringIndex = 0;
    private int numberIndex = 0;
    private int choiceIndex = 0;

    /** Ordered lists by type for sequential access. */
    private final List<ToggleSwitch> toggles = new ArrayList<>();
    private final List<JTextField> stringFields = new ArrayList<>();
    private final List<JTextField> numericFields = new ArrayList<>();
    private final List<JComboBox<String>> choices = new ArrayList<>();

    /** Content panel using GridBagLayout for form rows. */
    private final JPanel contentPanel;
    private final GridBagConstraints gbc;
    private int currentRow = 0;

    private boolean canceled = true;

    /**
     * Creates a new PipelineDialog with the given title.
     *
     * @param title the dialog window title
     */
    public PipelineDialog(String title) {
        super((Frame) null, title, true);

        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                canceled = true;
                dispose();
            }
        });

        // Content panel
        contentPanel = new JPanel(new GridBagLayout());
        contentPanel.setBackground(CONTENT_BACKGROUND);
        contentPanel.setBorder(new EmptyBorder(CONTENT_PADDING, CONTENT_PADDING,
                CONTENT_PADDING, CONTENT_PADDING));

        gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;

        // Scrollable wrapper
        JScrollPane scrollPane = new JScrollPane(contentPanel);
        scrollPane.setBorder(null);
        scrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);

        // Button bar
        JPanel buttonBar = createButtonBar();

        // Assemble layout
        setLayout(new BorderLayout());
        add(scrollPane, BorderLayout.CENTER);
        add(buttonBar, BorderLayout.SOUTH);
    }

    // ---------------------------------------------------------------
    //  Builder methods
    // ---------------------------------------------------------------

    /**
     * Adds a bold section header with a separator line beneath it.
     */
    public void addHeader(String text) {
        // Add extra top spacing if not the first row
        if (currentRow > 0) {
            addVerticalSpace(SECTION_GAP);
        }

        JLabel header = new JLabel(text);
        header.setFont(HEADER_FONT);

        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBackground(CONTENT_BACKGROUND);
        headerPanel.add(header, BorderLayout.WEST);

        // Separator line
        JSeparator separator = new JSeparator(SwingConstants.HORIZONTAL);
        separator.setForeground(SEPARATOR_COLOR);

        JPanel sectionPanel = new JPanel(new BorderLayout(0, 4));
        sectionPanel.setBackground(CONTENT_BACKGROUND);
        sectionPanel.add(headerPanel, BorderLayout.NORTH);
        sectionPanel.add(separator, BorderLayout.SOUTH);

        addFullWidthComponent(sectionPanel);
        addVerticalSpace(COMPONENT_GAP);
    }

    /**
     * Adds small italic gray help/description text that wraps.
     */
    public void addHelpText(String text) {
        // Use HTML for wrapping in JLabel
        JLabel help = new JLabel("<html><body style='width: "
                + (DIALOG_WIDTH - 2 * CONTENT_PADDING - 20) + "px'>"
                + escapeHtml(text) + "</body></html>");
        help.setFont(HELP_FONT);
        help.setForeground(HELP_COLOR);

        addFullWidthComponent(help);
        addVerticalSpace(COMPONENT_GAP / 2);
    }

    /**
     * Adds a label on the left and a ToggleSwitch on the right.
     */
    public void addToggle(String label, boolean defaultValue) {
        ToggleSwitch toggle = new ToggleSwitch(defaultValue);
        toggles.add(toggle);
        components.add(toggle);

        addLabeledRow(label, toggle);
    }

    /**
     * Adds a label on the left and a JTextField on the right.
     */
    public void addStringField(String label, String defaultValue) {
        JTextField field = new JTextField(defaultValue, 20);
        field.setFont(LABEL_FONT);
        stringFields.add(field);
        components.add(field);

        addLabeledRow(label, field);
    }

    /**
     * Adds a label on the left and a numeric JTextField on the right.
     */
    public void addNumericField(String label, double defaultValue) {
        String text;
        if (defaultValue == Math.floor(defaultValue) && !Double.isInfinite(defaultValue)) {
            text = String.valueOf((int) defaultValue);
        } else {
            text = String.valueOf(defaultValue);
        }

        JTextField field = new JTextField(text, 10);
        field.setFont(LABEL_FONT);
        field.setHorizontalAlignment(JTextField.RIGHT);
        numericFields.add(field);
        components.add(field);

        addLabeledRow(label, field);
    }

    /**
     * Adds a label on the left and a JComboBox on the right.
     */
    public void addChoice(String label, String[] items, String defaultItem) {
        JComboBox<String> combo = new JComboBox<>(items);
        combo.setFont(LABEL_FONT);
        if (defaultItem != null) {
            combo.setSelectedItem(defaultItem);
        }
        choices.add(combo);
        components.add(combo);

        addLabeledRow(label, combo);
    }

    /**
     * Adds a custom action button spanning the full width.
     */
    public void addButton(String label, Runnable action) {
        JButton button = new JButton(label);
        button.setFont(LABEL_FONT);
        button.addActionListener(e -> action.run());

        JPanel wrapper = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        wrapper.setBackground(CONTENT_BACKGROUND);
        wrapper.add(button);

        addFullWidthComponent(wrapper);
        addVerticalSpace(COMPONENT_GAP);
    }

    // ---------------------------------------------------------------
    //  Sequential value retrieval (GenericDialog pattern)
    // ---------------------------------------------------------------

    /**
     * Returns the next toggle (boolean) value in order of addition.
     */
    public boolean getNextBoolean() {
        if (booleanIndex >= toggles.size()) {
            throw new IndexOutOfBoundsException(
                    "No more boolean values. Called getNextBoolean() " + (booleanIndex + 1)
                    + " times but only " + toggles.size() + " toggles were added.");
        }
        return toggles.get(booleanIndex++).isSelected();
    }

    /**
     * Returns the next string field value in order of addition.
     */
    public String getNextString() {
        if (stringIndex >= stringFields.size()) {
            throw new IndexOutOfBoundsException(
                    "No more string values. Called getNextString() " + (stringIndex + 1)
                    + " times but only " + stringFields.size() + " string fields were added.");
        }
        return stringFields.get(stringIndex++).getText();
    }

    /**
     * Returns the next numeric field value in order of addition.
     *
     * @return the parsed double value
     * @throws NumberFormatException if the field content is not a valid number
     */
    public double getNextNumber() {
        if (numberIndex >= numericFields.size()) {
            throw new IndexOutOfBoundsException(
                    "No more numeric values. Called getNextNumber() " + (numberIndex + 1)
                    + " times but only " + numericFields.size() + " numeric fields were added.");
        }
        String text = numericFields.get(numberIndex++).getText().trim();
        return Double.parseDouble(text);
    }

    /**
     * Returns the next choice (dropdown) selection in order of addition.
     */
    public String getNextChoice() {
        if (choiceIndex >= choices.size()) {
            throw new IndexOutOfBoundsException(
                    "No more choice values. Called getNextChoice() " + (choiceIndex + 1)
                    + " times but only " + choices.size() + " choices were added.");
        }
        return (String) choices.get(choiceIndex++).getSelectedItem();
    }

    // ---------------------------------------------------------------
    //  Dialog control
    // ---------------------------------------------------------------

    /**
     * Displays the dialog modally, blocking until the user clicks OK or Cancel.
     * Resets all retrieval indices so getNext* calls start from the first component.
     */
    public void showDialog() {
        // Reset retrieval indices
        booleanIndex = 0;
        stringIndex = 0;
        numberIndex = 0;
        choiceIndex = 0;

        // Size and position
        pack();
        int preferredHeight = Math.min(getPreferredSize().height, MAX_DIALOG_HEIGHT);
        setSize(DIALOG_WIDTH, preferredHeight);
        setMinimumSize(new Dimension(DIALOG_WIDTH, 200));
        setLocationRelativeTo(null);

        // Show modal
        setVisible(true);
    }

    /**
     * Returns true if the dialog was canceled (Cancel button or window close).
     */
    public boolean wasCanceled() {
        return canceled;
    }

    // ---------------------------------------------------------------
    //  Internal layout helpers
    // ---------------------------------------------------------------

    /**
     * Adds a row with a label on the left and a control on the right.
     */
    private void addLabeledRow(String labelText, JComponent control) {
        JPanel row = new JPanel(new GridBagLayout());
        row.setBackground(CONTENT_BACKGROUND);

        GridBagConstraints rc = new GridBagConstraints();

        // Label (left, takes remaining space)
        rc.gridx = 0;
        rc.gridy = 0;
        rc.weightx = 1.0;
        rc.fill = GridBagConstraints.HORIZONTAL;
        rc.anchor = GridBagConstraints.WEST;
        rc.insets = new Insets(0, 0, 0, 12);

        JLabel label = new JLabel(labelText);
        label.setFont(LABEL_FONT);
        row.add(label, rc);

        // Control (right, preferred size)
        rc.gridx = 1;
        rc.weightx = 0;
        rc.fill = GridBagConstraints.NONE;
        rc.anchor = GridBagConstraints.EAST;
        rc.insets = new Insets(0, 0, 0, 0);
        row.add(control, rc);

        addFullWidthComponent(row);
        addVerticalSpace(COMPONENT_GAP);
    }

    /**
     * Adds a component spanning the full width of the content panel.
     */
    private void addFullWidthComponent(JComponent component) {
        gbc.gridy = currentRow++;
        gbc.weightx = 1.0;
        gbc.gridwidth = GridBagConstraints.REMAINDER;
        gbc.insets = new Insets(0, 0, 0, 0);
        contentPanel.add(component, gbc);
    }

    /**
     * Adds invisible vertical spacing between rows.
     */
    private void addVerticalSpace(int pixels) {
        gbc.gridy = currentRow++;
        gbc.weightx = 1.0;
        gbc.gridwidth = GridBagConstraints.REMAINDER;
        gbc.insets = new Insets(0, 0, 0, 0);
        contentPanel.add(Box.createVerticalStrut(pixels), gbc);
    }

    /**
     * Creates the OK/Cancel button bar at the bottom of the dialog.
     */
    private JPanel createButtonBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        bar.setBackground(BUTTON_BAR_BACKGROUND);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, SEPARATOR_COLOR),
                new EmptyBorder(4, CONTENT_PADDING, 4, CONTENT_PADDING)
        ));

        JButton cancelButton = new JButton("Cancel");
        cancelButton.setFont(LABEL_FONT);
        cancelButton.addActionListener(e -> {
            canceled = true;
            dispose();
        });

        JButton okButton = new JButton("OK");
        okButton.setFont(LABEL_FONT);
        okButton.addActionListener(e -> {
            canceled = false;
            dispose();
        });

        bar.add(cancelButton);
        bar.add(okButton);

        // Make OK the default button when Enter is pressed
        getRootPane().setDefaultButton(okButton);

        return bar;
    }

    /**
     * Escapes basic HTML special characters in text for safe embedding in HTML labels.
     */
    private static String escapeHtml(String text) {
        return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
