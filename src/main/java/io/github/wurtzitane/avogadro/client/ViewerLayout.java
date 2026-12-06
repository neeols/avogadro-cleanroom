package io.github.wurtzitane.avogadro.client;

/**
 * Shared viewer grid in GUI units. A control is ten two-pixel cells high; icon buttons use one control unit and wider
 * actions use whole multiples of that unit. Content and footer bounds come from the same margins, so they cannot
 * overlap.
 *
 * @param width panel width
 * @param height panel height
 * @param windowButton whether this panel offers a separate-window action
 * @param closeButton whether the panel supplies its own close control
 */
record ViewerLayout(int width, int height, boolean windowButton, boolean closeButton) {
    ViewerLayout(int width, int height, boolean windowButton) {
        this(width, height, windowButton, true);
    }

    static ViewerLayout forViewer(int width, int height) {
        return new ViewerLayout(width, height, ViewerWindows.buttonAvailable(), ViewerWindows.currentWindow() == null);
    }

    private int headerEnd() {
        return width - MARGIN - (closeButton ? CONTROL + GAP : 0);
    }

    /** The two-pixel grid, shared outer margin, gutter and control height. */
    static final int CELL = 2, MARGIN = 4 * CELL, GAP = 2 * CELL, CONTROL = 10 * CELL;
    /** Widths of the primary and optional secondary header actions. */
    static final int SETTINGS = 4 * CONTROL, EXTRA = 5 * CONTROL;
    /** The model and reference columns keep a 3:2 width ratio. */
    static final int CARD = ElementCard.WIDTH, MODEL = CARD * 3 / 2;
    /** Complete inspector width, including both margins and the column gutter. */
    static final int INSPECTOR_WIDTH = 2 * MARGIN + MODEL + GAP + CARD;

    /** Required panel height preserves the complete measured card and a useful model viewport. */
    static int inspectorHeight(int cardHeight) {
        return Math.max(288, cardHeight + 2 * contentTop());
    }

    /** Content begins one gutter below the common header controls. */
    static int contentTop() {
        return MARGIN + CONTROL + GAP;
    }

    /** Remaining height between the header and footer gutters. */
    int contentHeight() {
        return height - 2 * contentTop();
    }

    /** Top edge shared by every footer control. */
    int footerY() {
        return height - MARGIN - CONTROL;
    }

    /** Right-aligned square close control. */
    int closeX() {
        return width - MARGIN - CONTROL;
    }

    /** Square pop-out control directly before Close. */
    int windowX() {
        return headerEnd() - CONTROL;
    }

    /** Left edge of a primary action, expressed in whole control-width units. */
    int actionX(int units) {
        return headerEnd() - units * CONTROL - (windowButton ? CONTROL + GAP : 0);
    }

    /** Places a secondary action immediately before the primary action. */
    int secondaryActionX(int primaryUnits, int units) {
        return actionX(primaryUnits) - GAP - units * CONTROL;
    }

    /** Places the square help cell before all present header actions. */
    int helpX(int primaryUnits, int secondaryUnits) {
        int actionEdge;
        if (primaryUnits > 0) {
            actionEdge = actionX(primaryUnits);
        } else if (windowButton) {
            actionEdge = windowX();
        } else {
            actionEdge = headerEnd() + GAP;
        }

        if (secondaryUnits > 0) {
            actionEdge -= GAP + secondaryUnits * CONTROL;
        }
        return actionEdge - GAP - CONTROL;
    }

    /** Space the title must leave for the actual header controls. */
    int headerInset(int primaryUnits, int secondaryUnits) {
        return width - helpX(primaryUnits, secondaryUnits) + GAP;
    }

    /** Left edge of the full-width reference column. */
    int sidebarX() {
        return width - MARGIN - CARD;
    }

    /** Model width after the reference column and gutter are reserved. */
    int modelWidth() {
        return sidebarX() - GAP - MARGIN;
    }

    /** Content width when the reference column is hidden. */
    int fullWidth() {
        return width - 2 * MARGIN;
    }

    /** Footer position after a measured number of control units and gutters. */
    int footerX(int precedingUnits, int precedingGaps) {
        return MARGIN + precedingUnits * CONTROL + precedingGaps * GAP;
    }
}
